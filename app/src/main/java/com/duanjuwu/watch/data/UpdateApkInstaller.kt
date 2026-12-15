package com.duanjuwu.watch.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import com.duanjuwu.watch.BuildConfig
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * 将 GitHub Release APK 下载到应用私有目录，再经 FileProvider 调起系统安装。
 * 安装成功启动后会清理残留；冷启动 / 首页恢复也会再扫一遍。
 */
object UpdateApkInstaller {
    private const val TAG = "UpdateApk"
    private const val DIR_NAME = "updates"
    private const val AUTHORITY_SUFFIX = ".fileprovider"
    private const val PREFS = "update_apk_installer"
    private const val KEY_PENDING_CLEANUP = "pending_cleanup"
    private const val KEY_LAST_CLEANED_VERSION = "last_cleaned_version_code"
    private const val KEY_PENDING_DELETED_TOAST = "pending_deleted_toast"
    /** 速率采样间隔：太短会让数字乱跳，太长则反应迟钝。 */
    private const val SPEED_SAMPLE_MS = 600L

    private val cleanupExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "update-apk-cleanup").apply { isDaemon = true }
    }

    /** 串行化清盘，避免 Application 异步与首页 onResume 竞态丢掉 toast 标记。 */
    private val cleanupLock = Any()

    /**
     * GitHub 直连/镜像在国内时通时不通，串行盲试会让用户卡在第一条死线上等满 60 秒。
     * 这里缩短单次连接与读超时，并让候选线路并发竞速（见 [download]）。
     */
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    /** 当前正在执行的所有更新包下载请求（竞速时可能同时有多条）；取消时全部中断。 */
    private val activeCalls = java.util.concurrent.CopyOnWriteArraySet<okhttp3.Call>()

    /**
     * 中断正在进行的更新包下载（只影响更新下载，不影响播放缓存）。
     * 关闭底层连接后 `read()` 会立即抛 IO，配合取消标志让协程秒退，
     * 避免旧协程滞留继续写 `.part`。
     */
    fun abortActiveDownload() {
        val snapshot = activeCalls.toList()
        activeCalls.clear()
        for (call in snapshot) {
            runCatching { call.cancel() }
        }
    }

    fun updatesDir(context: Context): File {
        val dir = File(context.filesDir, DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /** 所有可能落下更新包的目录（files / external-files / cache）。 */
    fun candidateUpdateDirs(context: Context): List<File> {
        val app = context.applicationContext
        val dirs = ArrayList<File>(4)
        dirs.add(File(app.filesDir, DIR_NAME))
        app.getExternalFilesDir(null)?.let { dirs.add(File(it, DIR_NAME)) }
        dirs.add(File(app.cacheDir, DIR_NAME))
        app.externalCacheDir?.let { dirs.add(File(it, DIR_NAME)) }
        return dirs
    }

    /**
     * 删除各 updates 目录内残留安装包（含 `.part`），以及 cache 根下的孤立 apk/part。
     * 永不抛错；删失败只打日志。
     */
    fun clearDownloadedUpdates(context: Context): Int {
        synchronized(cleanupLock) {
            var removed = 0
            for (dir in candidateUpdateDirs(context)) {
                removed += clearUpdatesDirectory(dir)
            }
            removed += clearOrphanUpdateFiles(context.applicationContext.cacheDir)
            context.applicationContext.externalCacheDir?.let {
                removed += clearOrphanUpdateFiles(it)
            }
            if (removed > 0) {
                Log.i(TAG, "cleared $removed update artifact(s)")
                markPendingDeletedToast(context)
            }
            markCleaned(context, stillHasArtifacts = hasAnyUpdateArtifacts(context))
            return removed
        }
    }

    /** 任一候选目录里是否还剩 apk/part。 */
    fun hasAnyUpdateArtifacts(context: Context): Boolean {
        for (dir in candidateUpdateDirs(context)) {
            if (!dir.exists() || !dir.isDirectory) continue
            val children = dir.listFiles() ?: continue
            if (children.any { it.isFile && isUpdateArtifactName(it.name) }) return true
        }
        val cache = context.applicationContext.cacheDir
        if (orphanUpdateCount(cache) > 0) return true
        context.applicationContext.externalCacheDir?.let {
            if (orphanUpdateCount(it) > 0) return true
        }
        return false
    }

    private fun orphanUpdateCount(dir: File?): Int {
        if (dir == null || !dir.exists() || !dir.isDirectory) return 0
        val children = dir.listFiles() ?: return 0
        return children.count { file ->
            file.isFile && isUpdateArtifactName(file.name) &&
                (file.name.lowercase().contains("hongguo") ||
                    file.name.lowercase().startsWith("update"))
        }
    }

    /** 纯文件逻辑，便于单测；只删本目录下的 apk / part，不递归。 */
    fun clearUpdatesDirectory(dir: File): Int {
        if (!dir.exists() || !dir.isDirectory) return 0
        var removed = 0
        val children = dir.listFiles() ?: return 0
        for (file in children) {
            if (!file.isFile) continue
            if (!isUpdateArtifactName(file.name)) continue
            if (deleteQuietly(file)) {
                removed++
            }
        }
        return removed
    }

    /** cache 根目录里误落的更新包（非 updates/ 子目录）。 */
    fun clearOrphanUpdateFiles(dir: File?): Int {
        if (dir == null || !dir.exists() || !dir.isDirectory) return 0
        var removed = 0
        val children = dir.listFiles() ?: return 0
        for (file in children) {
            if (!file.isFile) continue
            if (!isUpdateArtifactName(file.name)) continue
            // 只清看起来像本应用更新包的名字，避免误删无关缓存
            val lower = file.name.lowercase()
            if (!lower.contains("hongguo") && !lower.startsWith("update")) continue
            if (deleteQuietly(file)) {
                removed++
            }
        }
        return removed
    }

    fun isUpdateArtifactName(name: String): Boolean {
        return name.endsWith(".apk", ignoreCase = true) ||
            name.endsWith(".part", ignoreCase = true)
    }

    private fun deleteQuietly(file: File): Boolean {
        return try {
            if (!file.exists()) return true
            if (file.delete()) return true
            // 部分手表 ROM 上刚被安装器打开过的文件需可写后再删
            file.setWritable(true)
            if (file.delete()) return true
            if (!file.exists()) return true
            Log.w(TAG, "failed to delete ${file.absolutePath}")
            false
        } catch (t: Throwable) {
            Log.w(TAG, "delete error ${file.absolutePath}: ${t.message}")
            false
        }
    }

    fun resolveLocalFile(context: Context, apkName: String?, versionName: String): File {
        val safe = sanitizeFileName(
            apkName?.takeIf { it.endsWith(".apk", ignoreCase = true) }
                ?: "hongguo-watch-$versionName.apk",
        )
        return File(updatesDir(context), safe)
    }

    fun sanitizeFileName(name: String): String {
        val base = name.substringAfterLast('/').ifBlank { "update.apk" }
        return base.replace(Regex("[^A-Za-z0-9._-]"), "_")
    }

    /** 把字节速率格式化成紧凑文案，供进度页与通知复用。 */
    fun formatSpeed(bytesPerSecond: Long): String = when {
        bytesPerSecond >= 1024L * 1024L ->
            String.format(Locale.US, "%.1f MB/s", bytesPerSecond / (1024f * 1024f))
        bytesPerSecond >= 1024L ->
            String.format(Locale.US, "%.0f KB/s", bytesPerSecond / 1024f)
        bytesPerSecond > 0L ->
            String.format(Locale.US, "%d B/s", bytesPerSecond)
        else -> "0 KB/s"
    }

    /**
     * 本地缓存是否可作为安装包复用：非空，且与发布资产 [expectedSize] / [expectedSha256] 一致。
     * [expectedSize] ≤0 时只要求文件非空；有 SHA 则再核摘要。
     */
    fun isAcceptableApk(
        file: File?,
        expectedSize: Long = 0L,
        expectedSha256: String? = null,
    ): Boolean {
        if (file == null || !file.isFile || !file.exists()) return false
        val length = file.length()
        if (length <= 0L) return false
        if (expectedSize > 0L && length != expectedSize) return false
        val wantSha = expectedSha256?.trim()?.lowercase().orEmpty()
        if (wantSha.isNotEmpty()) {
            val actual = sha256Hex(file) ?: return false
            if (actual != wantSha) return false
        }
        return true
    }

    /** 计算文件 SHA-256 小写十六进制；失败返回 null。 */
    fun sha256Hex(file: File): String? {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    digest.update(buf, 0, n)
                }
            }
            digest.digest().joinToString("") { b -> "%02x".format(b) }
        } catch (_: Exception) {
            null
        }
    }

    /** 竞速单条线路的最终结果。 */
    private sealed class RaceOutcome {
        data class Success(val index: Int, val file: File) : RaceOutcome()
        data class Fail(val index: Int, val error: Exception) : RaceOutcome()
        data class Lost(val index: Int) : RaceOutcome()
        data class Cancelled(val index: Int) : RaceOutcome()
    }

    /** 非胜者线路主动退出用的内部异常（不算失败，换轮时仍可重试）。 */
    private class LostRaceException : Exception("lost race")

    /**
     * 同步下载。返回目标文件；[cancel] 为 true 时中止并删除半成品。
     * [onProgress] 进度 0–100；未知总长时按已下字节估算上限 99。
     * [onSpeed] 每约 600ms 回传一次平滑后的字节速率（bytes/s），换线路时回传 0。
     * [urls] 可含镜像与官方候选：**全部并发起跑，谁先收到第一块响应体谁中选**，
     * 其余线路立即取消连接，不用再串行等第一条死线超时（此前会卡在「线路 1/4」一分钟）。
     * 若中选线路中途失败，用剩余未失败线路再竞速一轮。
     * [expectedSize] / [expectedSha256] 来自 Releases 资产元数据：短包或不匹配则丢弃并试下一轮。
     */
    fun download(
        context: Context,
        url: String,
        apkName: String?,
        versionName: String,
        cancel: AtomicBoolean = AtomicBoolean(false),
        urls: List<String> = listOf(url),
        expectedSize: Long = 0L,
        expectedSha256: String? = null,
        onProgress: (percent: Int) -> Unit = {},
        onStage: (attempt: Int, total: Int) -> Unit = { _, _ -> },
        onSpeed: (bytesPerSecond: Long) -> Unit = {},
    ): File {
        val target = resolveLocalFile(context, apkName, versionName)
        if (isAcceptableApk(target, expectedSize, expectedSha256)) {
            onProgress(100)
            return target
        }
        if (target.exists()) {
            Log.w(TAG, "discard cached apk length=${target.length()} expected=$expectedSize")
            target.delete()
        }
        val candidates = urls.map { it.trim() }.filter { it.isNotEmpty() }
            .ifEmpty { listOf(url).map { it.trim() }.filter { it.isNotEmpty() } }
        if (candidates.isEmpty()) throw IllegalStateException("空下载地址")
        clearStaleParts(target)

        // 优先尝试分段并行：按 Range 切段、分摊到多条镜像同时拉取，速度叠加。
        // 总长未知 / 镜像不支持 Range / 分段失败时，自动回退到下面的单连接竞速。
        if (expectedSize > 0L) {
            val segmented = try {
                downloadSegmented(
                    target = target,
                    candidates = candidates,
                    expectedSize = expectedSize,
                    expectedSha256 = expectedSha256,
                    cancel = cancel,
                    onStage = onStage,
                    onProgress = onProgress,
                    onSpeed = onSpeed,
                )
            } catch (e: InterruptedException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "segmented download failed: ${e.message}")
                null
            }
            if (segmented != null) return segmented
            if (cancel.get()) throw InterruptedException("cancelled")
            onProgress(0)
            onSpeed(0L)
        }

        val pool = Executors.newFixedThreadPool(candidates.size) { r ->
            Thread(r, "update-download").apply { isDaemon = true }
        }
        val failed = BooleanArray(candidates.size)
        var lastError: Exception? = null
        try {
            while (true) {
                if (cancel.get()) throw InterruptedException("cancelled")
                val remaining = candidates.indices.filter { !failed[it] }
                if (remaining.isEmpty()) throw lastError ?: IllegalStateException("下载失败")
                val race = DownloadRace()
                val roundCalls = java.util.concurrent.ConcurrentHashMap<Int, okhttp3.Call>()
                val queue = java.util.concurrent.LinkedBlockingQueue<RaceOutcome>()
                for (index in remaining) {
                    pool.execute {
                        try {
                            val file = downloadOnce(
                                target = target,
                                url = candidates[index],
                                index = index,
                                cancel = cancel,
                                race = race,
                                roundCalls = roundCalls,
                                expectedSize = expectedSize,
                                expectedSha256 = expectedSha256,
                                onSelected = { onStage(index + 1, candidates.size) },
                                onProgress = onProgress,
                                onSpeed = onSpeed,
                            )
                            queue.offer(RaceOutcome.Success(index, file))
                        } catch (cancelled: InterruptedException) {
                            queue.offer(RaceOutcome.Cancelled(index))
                        } catch (lost: LostRaceException) {
                            queue.offer(RaceOutcome.Lost(index))
                        } catch (error: Exception) {
                            if (cancel.get()) {
                                queue.offer(RaceOutcome.Cancelled(index))
                            } else if (race.isLost(index)) {
                                // 别的线路已经中选并被取消：不算这条线路的失败，下一轮还能用
                                queue.offer(RaceOutcome.Lost(index))
                            } else {
                                queue.offer(RaceOutcome.Fail(index, error))
                            }
                        }
                    }
                }
                var received = 0
                while (received < remaining.size) {
                    if (cancel.get()) {
                        roundCalls.values.forEach { runCatching { it.cancel() } }
                        throw InterruptedException("cancelled")
                    }
                    val outcome = queue.poll(200, TimeUnit.MILLISECONDS) ?: continue
                    received++
                    when (outcome) {
                        is RaceOutcome.Success -> {
                            roundCalls.values.forEach { runCatching { it.cancel() } }
                            return outcome.file
                        }
                        is RaceOutcome.Fail -> {
                            failed[outcome.index] = true
                            lastError = outcome.error
                            Log.w(TAG, "download candidate ${outcome.index + 1}/${candidates.size} failed: ${outcome.error.message}")
                            if (outcome.index == race.winnerIndex()) {
                                // 中选线路中途失败：立刻取消其余线路，用未失败线路再竞一轮
                                roundCalls.values.forEach { runCatching { it.cancel() } }
                            }
                        }
                        is RaceOutcome.Lost, is RaceOutcome.Cancelled -> Unit
                    }
                }
            }
        } finally {
            pool.shutdownNow()
        }
    }

    /**
     * 分段并行下载：按 [DownloadSegments.plan] 把文件切成若干段，每段用独立连接
     * + `Range: bytes=start-end` 请求，分摊到多条镜像（仅镜像，GitHub 直连留给回退竞速）。
     * 全部段完成后按序拼接并通过大小 / SHA-256 校验才算成功。
     *
     * 返回 null 表示「不适用或失败」，调用方回退到单连接竞速；
     * 用户取消时抛 [InterruptedException]。
     */
    private fun downloadSegmented(
        target: File,
        candidates: List<String>,
        expectedSize: Long,
        expectedSha256: String?,
        cancel: AtomicBoolean,
        onStage: (attempt: Int, total: Int) -> Unit,
        onProgress: (percent: Int) -> Unit,
        onSpeed: (bytesPerSecond: Long) -> Unit,
    ): File? {
        val segments = DownloadSegments.plan(expectedSize) ?: return null
        val mirrors = candidates.filterNot { it.startsWith("https://github.com/") }
        if (mirrors.isEmpty()) return null
        val dir = target.parentFile ?: return null
        val parts = segments.map { File(dir, "${target.name}.seg${it.index}.part") }
        parts.forEach { runCatching { it.delete() } }

        val done = AtomicLong(0L)
        val stopped = AtomicBoolean(false)
        val segCalls = java.util.concurrent.ConcurrentHashMap.newKeySet<okhttp3.Call>()
        val progressLock = Any()
        var lastPercent = -1
        var lastTick = SystemClock.elapsedRealtime()
        var lastSampledBytes = 0L
        var smoothedSpeed = 0L

        fun report(force: Boolean = false) {
            synchronized(progressLock) {
                val total = done.get()
                val percent = ((total * 100L) / expectedSize).toInt().coerceIn(0, 99)
                if (force || percent != lastPercent) {
                    lastPercent = percent
                    onProgress(percent)
                }
                val now = SystemClock.elapsedRealtime()
                val elapsed = now - lastTick
                if (elapsed >= SPEED_SAMPLE_MS) {
                    val instant = (total - lastSampledBytes) * 1000L / elapsed
                    smoothedSpeed = if (smoothedSpeed <= 0L) {
                        instant
                    } else {
                        (smoothedSpeed * 6 + instant * 4) / 10
                    }
                    onSpeed(smoothedSpeed)
                    lastTick = now
                    lastSampledBytes = total
                }
            }
        }

        val pool = Executors.newFixedThreadPool(segments.size) { r ->
            Thread(r, "update-seg").apply { isDaemon = true }
        }
        try {
            if (cancel.get()) throw InterruptedException("cancelled")
            onStage(1, mirrors.size)
            onProgress(0)
            onSpeed(0L)

            val futures = segments.mapIndexed { i, seg ->
                pool.submit {
                    val part = parts[i]
                    var lastError: Exception? = null
                    for (round in 0 until mirrors.size) {
                        if (cancel.get()) throw InterruptedException("cancelled")
                        if (stopped.get()) return@submit
                        val url = mirrors[(i + round) % mirrors.size]
                        if (part.exists()) part.delete()
                        var written = 0L
                        try {
                            val request = Request.Builder()
                                .url(url)
                                .header("Accept", "application/octet-stream")
                                .header("User-Agent", "HongguoWatch/${BuildConfig.VERSION_NAME}")
                                .header("Range", "bytes=${seg.start}-${seg.endInclusive}")
                                .get()
                                .build()
                            val call = http.newCall(request)
                            segCalls.add(call)
                            activeCalls.add(call)
                            try {
                                call.execute().use { response ->
                                    if (response.code != 206) {
                                        throw IllegalStateException("不支持分段（HTTP ${response.code}）")
                                    }
                                    if (!DownloadSegments.contentRangeMatches(
                                            response.header("Content-Range"),
                                            seg.start,
                                            seg.endInclusive,
                                            expectedSize,
                                        )
                                    ) {
                                        throw IllegalStateException("分片范围不匹配")
                                    }
                                    val body = response.body ?: throw IllegalStateException("空响应")
                                    val declared = body.contentLength()
                                    if (declared > 0L && declared != seg.length) {
                                        throw IllegalStateException("分片长度不匹配（$declared ≠ ${seg.length}）")
                                    }
                                    body.byteStream().use { input ->
                                        FileOutputStream(part).use { output ->
                                            val buf = ByteArray(16 * 1024)
                                            while (true) {
                                                if (cancel.get()) throw InterruptedException("cancelled")
                                                if (stopped.get()) throw InterruptedException("stopped")
                                                val n = input.read(buf)
                                                if (n < 0) break
                                                output.write(buf, 0, n)
                                                written += n
                                                if (written > seg.length) {
                                                    throw IllegalStateException("分片超出范围")
                                                }
                                                done.addAndGet(n.toLong())
                                                report()
                                            }
                                            output.flush()
                                        }
                                    }
                                }
                            } finally {
                                segCalls.remove(call)
                                activeCalls.remove(call)
                            }
                            if (written != seg.length) {
                                throw IllegalStateException("分片不完整（$written ≠ ${seg.length}）")
                            }
                            lastError = null
                            return@submit
                        } catch (e: InterruptedException) {
                            done.addAndGet(-written)
                            runCatching { part.delete() }
                            throw e
                        } catch (e: Exception) {
                            done.addAndGet(-written)
                            runCatching { part.delete() }
                            lastError = e
                            Log.w(
                                TAG,
                                "segment ${seg.index} via mirror ${(i + round) % mirrors.size} failed: ${e.message}",
                            )
                        }
                    }
                    // 这条分段所有镜像都失败：终止整次分段下载，交给回退逻辑
                    stopped.set(true)
                    throw lastError ?: IllegalStateException("分段下载失败")
                }
            }

            for (future in futures) {
                while (true) {
                    if (cancel.get()) throw InterruptedException("cancelled")
                    try {
                        future.get(200, TimeUnit.MILLISECONDS)
                        break
                    } catch (_: java.util.concurrent.TimeoutException) {
                        // 继续等这一轮，200ms 后再检查取消
                    } catch (e: java.util.concurrent.ExecutionException) {
                        val cause = e.cause
                        if (cancel.get()) throw InterruptedException("cancelled")
                        throw (cause as? Exception) ?: IllegalStateException("分段下载失败")
                    }
                }
            }
        } catch (e: InterruptedException) {
            stopped.set(true)
            segCalls.forEach { runCatching { it.cancel() } }
            parts.forEach { runCatching { it.delete() } }
            throw InterruptedException("cancelled")
        } catch (e: Exception) {
            stopped.set(true)
            segCalls.forEach { runCatching { it.cancel() } }
            parts.forEach { runCatching { it.delete() } }
            Log.w(TAG, "segmented download aborted: ${e.message}")
            return null
        } finally {
            pool.shutdownNow()
        }

        if (cancel.get()) {
            parts.forEach { runCatching { it.delete() } }
            throw InterruptedException("cancelled")
        }

        // 按序拼接各段
        val merged = File(dir, "${target.name}.merge.part")
        runCatching { merged.delete() }
        try {
            FileOutputStream(merged).use { out ->
                for (seg in segments) {
                    val part = parts[seg.index]
                    if (!part.exists() || part.length() != seg.length) {
                        throw IllegalStateException("分片缺失（${seg.index}）")
                    }
                    FileInputStream(part).use { input -> input.copyTo(out, 32 * 1024) }
                }
            }
        } catch (e: Exception) {
            runCatching { merged.delete() }
            parts.forEach { runCatching { it.delete() } }
            Log.w(TAG, "segmented merge failed: ${e.message}")
            return null
        }
        parts.forEach { runCatching { it.delete() } }
        if (target.exists()) target.delete()
        if (!merged.renameTo(target)) {
            merged.copyTo(target, overwrite = true)
            merged.delete()
        }
        if (!isAcceptableApk(target, expectedSize, expectedSha256)) {
            val got = if (target.exists()) target.length() else -1L
            target.delete()
            Log.w(TAG, "segmented verify failed: got=$got expected=$expectedSize")
            return null
        }
        onProgress(100)
        return target
    }

    /** 清理某目标安装包上次残留的临时分片（`<name>.<index>.part`）。 */
    private fun clearStaleParts(target: File) {
        val dir = target.parentFile ?: return
        val prefix = target.name + "."
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.name.startsWith(prefix) && file.name.endsWith(".part")) {
                runCatching { file.delete() }
            }
        }
    }

    private fun downloadOnce(
        target: File,
        url: String,
        index: Int,
        cancel: AtomicBoolean,
        race: DownloadRace,
        roundCalls: java.util.concurrent.ConcurrentHashMap<Int, okhttp3.Call>,
        expectedSize: Long,
        expectedSha256: String?,
        onSelected: () -> Unit,
        onProgress: (percent: Int) -> Unit,
        onSpeed: (bytesPerSecond: Long) -> Unit,
    ): File {
        val partial = File(target.parentFile, "${target.name}.$index.part")
        if (partial.exists()) partial.delete()

        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/octet-stream")
            .header("User-Agent", "HongguoWatch/${BuildConfig.VERSION_NAME}")
            .get()
            .build()

        val call = http.newCall(request)
        roundCalls[index] = call
        activeCalls.add(call)
        try {
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("HTTP ${response.code}")
                    }
                    val body = response.body ?: throw IllegalStateException("空响应")
                    val declared = body.contentLength()
                    // 镜像若恒回短包（如 meali ~2KB），Content-Length 会先暴露，直接换源
                    if (expectedSize > 0L && declared > 0L && declared != expectedSize) {
                        throw IllegalStateException("响应长度不匹配（$declared ≠ $expectedSize）")
                    }
                    val progressTotal = when {
                        expectedSize > 0L -> expectedSize
                        declared > 0L -> declared
                        else -> -1L
                    }
                    body.byteStream().use { input ->
                        FileOutputStream(partial).use { output ->
                            val buf = ByteArray(16 * 1024)
                            var complete = 0L
                            var selected = false
                            var lastPercent = -1
                            var lastTick = SystemClock.elapsedRealtime()
                            var lastSampledBytes = 0L
                            var smoothedSpeed = 0L
                            while (true) {
                                if (cancel.get()) {
                                    throw InterruptedException("cancelled")
                                }
                                if (race.isLost(index)) throw LostRaceException()
                                val n = input.read(buf)
                                if (!selected && n < 0) throw IllegalStateException("空响应体")
                                if (n < 0) break
                                output.write(buf, 0, n)
                                complete += n
                                if (!selected) {
                                    if (cancel.get()) throw InterruptedException("cancelled")
                                    // 拿到第一块数据才参与竞速：谁先真正有字节谁中选
                                    if (!race.tryWin(index)) throw LostRaceException()
                                    selected = true
                                    // 取消其余线路，避免继续消耗流量
                                    roundCalls.forEach { (other, otherCall) ->
                                        if (other != index) runCatching { otherCall.cancel() }
                                    }
                                    onSelected()
                                    onProgress(0)
                                    onSpeed(0L)
                                    lastTick = SystemClock.elapsedRealtime()
                                    lastSampledBytes = complete
                                }
                                if (expectedSize > 0L && complete > expectedSize) {
                                    throw IllegalStateException("下载超出预期大小")
                                }
                                val percent = when {
                                    progressTotal > 0L ->
                                        // 循环内最高 99%：只有校验通过后才允许 100%
                                        ((complete * 100L) / progressTotal).toInt().coerceIn(0, 99)
                                    else -> (complete / (256L * 1024L)).toInt().coerceIn(0, 99)
                                }
                                if (percent != lastPercent) {
                                    lastPercent = percent
                                    onProgress(percent)
                                }
                                // 按真实经过时间采样并轻度平滑，避免速度数字来回乱跳。
                                val now = SystemClock.elapsedRealtime()
                                val elapsed = now - lastTick
                                if (elapsed >= SPEED_SAMPLE_MS) {
                                    val instant = (complete - lastSampledBytes) * 1000L / elapsed
                                    smoothedSpeed = if (smoothedSpeed <= 0L) {
                                        instant
                                    } else {
                                        (smoothedSpeed * 6 + instant * 4) / 10
                                    }
                                    onSpeed(smoothedSpeed)
                                    lastTick = now
                                    lastSampledBytes = complete
                                }
                            }
                            output.flush()
                        }
                    }
                }
            } finally {
                roundCalls.remove(index)
                activeCalls.remove(call)
            }
        } catch (error: Exception) {
            partial.delete()
            throw error
        }

        if (cancel.get()) {
            partial.delete()
            throw InterruptedException("cancelled")
        }
        if (race.isLost(index)) {
            partial.delete()
            throw LostRaceException()
        }
        if (target.exists()) target.delete()
        if (!partial.renameTo(target)) {
            partial.copyTo(target, overwrite = true)
            partial.delete()
        }
        if (!isAcceptableApk(target, expectedSize, expectedSha256)) {
            val got = if (target.exists()) target.length() else -1L
            target.delete()
            throw IllegalStateException(
                if (expectedSize > 0L) "安装包校验失败（$got ≠ $expectedSize）"
                else "文件写入失败",
            )
        }
        onProgress(100)
        return target
    }

    fun canRequestInstall(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openUnknownSourcesSettings(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(intent) }.isSuccess) return
        // 部分手表 ROM 裁掉了单应用授权页，退到应用设置列表
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    fun install(context: Context, apkFile: File, cleanupAfter: Boolean = true) {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            throw IllegalStateException("安装包不存在")
        }
        if (!canRequestInstall(context)) {
            openUnknownSourcesSettings(context)
            throw SecurityException("need_install_permission")
        }
        val uri = FileProvider.getUriForFile(
            context,
            context.packageName + AUTHORITY_SUFFIX,
            apkFile,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        if (!cleanupAfter) return
        // 安装器已拿到 URI：立刻记待清理，并尽快删盘（再加冷启动兜底）
        markPendingCleanup(context)
        scheduleCleanupAfterInstall(context)
    }

    /** 安装 Intent 已发出：后台立刻清一次（失败不抛）。 */
    fun scheduleCleanupAfterInstall(context: Context) {
        val app = context.applicationContext
        markPendingCleanup(app)
        cleanupExecutor.execute {
            try {
                // 稍等：给安装器一点打开流的时间，再删文件
                Thread.sleep(1_500L)
                val n = clearDownloadedUpdates(app)
                Log.i(TAG, "post-install cleanup removed=$n")
            } catch (t: Throwable) {
                Log.w(TAG, "post-install cleanup failed: ${t.message}")
            }
        }
    }

    /**
     * 冷启动：无条件扫盘（覆盖安装后旧进程可能没来得及删）。
     * 若实际删了文件，会置 [consumeDeletedToast] 标记供首页提示。
     */
    fun cleanupOnAppStart(context: Context): Int {
        return try {
            clearDownloadedUpdates(context.applicationContext)
        } catch (t: Throwable) {
            Log.w(TAG, "cleanupOnAppStart failed: ${t.message}")
            0
        }
    }

    /**
     * 是否有「已删除更新包」待提示。消费即清零；无删除时不会置位，避免每次冷启动 toast。
     */
    fun consumeDeletedToast(context: Context): Boolean {
        return try {
            // 等正在进行的清盘写完标记，避免与 Application 异步竞态
            synchronized(cleanupLock) {
                val p = prefs(context.applicationContext)
                if (!p.getBoolean(KEY_PENDING_DELETED_TOAST, false)) return false
                p.edit().putBoolean(KEY_PENDING_DELETED_TOAST, false).apply()
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * 首页恢复：仅在「待清理」或 versionCode 相对上次清理已变化时扫盘，
     * 避免每次 onResume 都打盘。
     */
    fun cleanupAfterVersionBumpIfNeeded(context: Context): Int {
        return try {
            val app = context.applicationContext
            val prefs = prefs(app)
            val pending = prefs.getBoolean(KEY_PENDING_CLEANUP, true) // 缺省 true：旧安装无标记时也扫一次
            val last = prefs.getInt(KEY_LAST_CLEANED_VERSION, -1)
            val current = BuildConfig.VERSION_CODE
            if (!pending && last == current) return 0
            clearDownloadedUpdates(app)
        } catch (t: Throwable) {
            Log.w(TAG, "cleanupAfterVersionBumpIfNeeded failed: ${t.message}")
            0
        }
    }

    fun hasPendingCleanup(context: Context): Boolean =
        prefs(context).getBoolean(KEY_PENDING_CLEANUP, false)

    private fun markPendingCleanup(context: Context) {
        runCatching {
            prefs(context).edit().putBoolean(KEY_PENDING_CLEANUP, true).apply()
        }
    }

    private fun markPendingDeletedToast(context: Context) {
        runCatching {
            prefs(context).edit().putBoolean(KEY_PENDING_DELETED_TOAST, true).apply()
        }
    }

    private fun markCleaned(context: Context, stillHasArtifacts: Boolean) {
        runCatching {
            val editor = prefs(context).edit()
            if (stillHasArtifacts) {
                // 仍有残留：保持待清理，下次冷启动 / onResume 再试
                editor.putBoolean(KEY_PENDING_CLEANUP, true)
                Log.w(TAG, "update artifacts still present; pending cleanup kept")
            } else {
                editor.putBoolean(KEY_PENDING_CLEANUP, false)
                    .putInt(KEY_LAST_CLEANED_VERSION, BuildConfig.VERSION_CODE)
                Log.d(TAG, "update dirs clean @${BuildConfig.VERSION_NAME}")
            }
            editor.apply()
        }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
