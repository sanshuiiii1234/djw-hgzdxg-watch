package com.duanjuwu.watch.data

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import com.duanjuwu.watch.BuildConfig
import java.io.File

/**
 * 本地安装包更新。
 *
 * 短剧屋不依赖任何在线更新服务：把新的 APK 用手机传到手表的 Download 目录
 * （或用系统的文件选择器直接选），应用内自己解析版本、比对、复制到私有目录再调起安装器。
 *
 * 只认自己的包名，避免误装成其它应用。
 */
object LocalUpdate {

    /** 过滤掉明显不是安装包的小文件，减少解析开销。 */
    private const val MIN_APK_BYTES = 2L * 1024 * 1024

    /** 单次最多解析多少个候选包，防止根目录文件太多拖慢。 */
    private const val MAX_CANDIDATES = 24

    data class Package(
        val file: File,
        val versionName: String,
        val versionCode: Long,
    )

    /** 扫描常见目录，返回比当前版本新的最高版本安装包。 */
    fun findNewer(context: Context): Package? =
        candidates(context)
            .mapNotNull { inspect(context, it) }
            .filter { it.versionCode > BuildConfig.VERSION_CODE.toLong() }
            .maxByOrNull { it.versionCode }

    /** 解析单个 APK；包名不匹配或解析失败返回 null。 */
    fun inspect(context: Context, file: File): Package? {
        if (!file.isFile || file.length() <= 0L) return null
        val info = runCatching {
            context.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
        }.getOrNull() ?: return null
        if (info.packageName != context.packageName) return null
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
        val name = info.versionName?.takeIf { it.isNotBlank() } ?: code.toString()
        return Package(file = file, versionName = name, versionCode = code)
    }

    /**
     * 通过文件选择器拿到的 URI 导入：先落到私有 updates 目录，再解析校验。
     * 校验不通过会把临时文件删掉。
     */
    fun importFromUri(context: Context, uri: Uri): Package? {
        val dir = UpdateApkInstaller.updatesDir(context)
        val temp = File(dir, "imported-update.apk")
        val stream = runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
            ?: return null
        val copied = runCatching {
            stream.use { input -> temp.outputStream().use { output -> input.copyTo(output) } }
        }.isSuccess
        if (!copied) {
            temp.delete()
            return null
        }
        val pkg = inspect(context, temp)
        if (pkg == null) {
            temp.delete()
            return null
        }
        return pkg
    }

    /**
     * 复制到 FileProvider 能共享的私有目录，返回可直接交给安装器的文件。
     * 已经在 updates 目录里的包不再复制。
     */
    fun stage(context: Context, pkg: Package): File {
        val dir = UpdateApkInstaller.updatesDir(context)
        val target = File(dir, "local-${pkg.versionCode}.apk")
        if (pkg.file.absolutePath == target.absolutePath && target.isFile) return target
        if (target.exists() && target.length() == pkg.file.length()) return target
        dir.mkdirs()
        pkg.file.copyTo(target, overwrite = true)
        return target
    }

    private fun candidates(context: Context): List<File> {
        val found = LinkedHashSet<File>()
        appDirs(context).forEach { collect(it, depth = 2, out = found) }
        // 公共目录只扫一层：全盘递归在手表上太慢
        publicDirs().forEach { collect(it, depth = 1, out = found) }
        return found
            .asSequence()
            .filter { it.length() >= MIN_APK_BYTES }
            .sortedByDescending { it.lastModified() }
            .take(MAX_CANDIDATES)
            .toList()
    }

    private fun appDirs(context: Context): List<File> = buildList {
        add(UpdateApkInstaller.updatesDir(context))
        context.getExternalFilesDir(null)?.let {
            add(it)
            add(File(it, "updates"))
        }
        context.cacheDir?.let { add(it) }
    }

    @Suppress("DEPRECATION")
    private fun publicDirs(): List<File> = buildList {
        val root = Environment.getExternalStorageDirectory()
        // QQ / 微信 的文件接收目录：群里下载的安装包默认落在这里，优先级高于 Download
        add(File(root, "QQfile_recv"))
        add(File(root, "tencent/QQfile_recv"))
        add(File(root, "Tencent/QQfile_recv"))
        add(File(root, "Android/data/com.tencent.mobileqq/Tencent/QQfile_recv"))
        add(File(root, "tencent/MicroMsg/Download"))
        add(File(root, "Android/data/com.tencent.mm/MicroMsg/Download"))
        add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS))
        add(File(root, "Download"))
        add(root)
    }

    private fun collect(root: File, depth: Int, out: MutableSet<File>) {
        if (out.size >= MAX_CANDIDATES) return
        if (!root.isDirectory || !root.canRead()) return
        val children = runCatching { root.listFiles() }.getOrNull() ?: return
        for (child in children) {
            if (out.size >= MAX_CANDIDATES) return
            if (child.isDirectory) {
                if (depth > 1) collect(child, depth - 1, out)
            } else if (isApkLike(child.name)) {
                out.add(child)
            }
        }
    }

    /**
     * QQ / 微信 有时把安装包存成 `xxx.apk.1` 以阻止自动安装，只认 `.apk` 结尾会漏。
     * 放宽后缀不影响安全：真正是否为本应用的包，由 [inspect] 校验包名决定。
     */
    private fun isApkLike(name: String): Boolean {
        val lower = name.lowercase()
        return lower.endsWith(".apk") || lower.contains(".apk.")
    }
}
