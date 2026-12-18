// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.duanjuwu.watch.BuildConfig
import com.duanjuwu.watch.R
import com.duanjuwu.watch.data.AppRelease
import com.duanjuwu.watch.data.AppReleases
import com.duanjuwu.watch.data.DownloadProgressRules
import com.duanjuwu.watch.data.LocalUpdate
import com.duanjuwu.watch.data.RemoteUpdate
import com.duanjuwu.watch.data.UpdateApkInstaller
import com.duanjuwu.watch.data.UpdateDownloadManager
import com.duanjuwu.watch.data.UpdateDownloadService
import com.duanjuwu.watch.databinding.ActivityUpdateBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * 独立「检查更新 / 下载 / 安装」页面。
 *
 * 整条流程都在页面内呈现，不用弹窗——避免误触空白区域把弹窗关掉。
 * 下载仍由应用级 [UpdateDownloadManager] + 前台服务承载，离开页面也不会中断；
 * 本页只订阅状态、渲染进度，并在完成时消费结果拉起安装。
 * 继承 [WatchDisplayActivity] 自动获得全场景自绘转场动画。
 */
class UpdateActivity : WatchDisplayActivity() {
    private lateinit var binding: ActivityUpdateBinding

    private var handledEvent = -1L

    /** 当前更新通道：正式版只推正式版，测试版检测 beta。 */
    private var channel: RemoteUpdate.Channel = RemoteUpdate.Channel.STABLE

    /** 每次检查自增；切换通道后旧请求的结果直接作废，避免串台。 */
    private var checkGeneration = 0

    private val requestNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private val pickApkLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) inspectPickedApk(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityUpdateBinding.inflate(layoutInflater)
        setContentView(binding.root)
        if (WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
        WatchUi.applySafePadding(binding.updateRoot, topChrome = binding.updateToolbar)
        WatchToolbarClock(this, binding.toolbarClock)

        onBackPressedDispatcher.addCallback(this) { finish() }
        binding.backButton.setOnClickListener { finish() }

        channel = RemoteUpdate.channel(this)
        applyChannelUi()
        binding.channelStable.setOnClickListener { selectChannel(RemoteUpdate.Channel.STABLE) }
        binding.channelBeta.setOnClickListener { selectChannel(RemoteUpdate.Channel.BETA) }

        observeDownloadState()
        // 从历史版本列表点「回退」进入：展示指定历史版本，复用同一套下载/安装流程。
        val rollbackVersion = intent.getStringExtra(EXTRA_ROLLBACK_VERSION)
        if (!rollbackVersion.isNullOrBlank() && !shouldResume()) {
            showRollbackTarget(rollbackVersion)
            return
        }
        // 通知点击回来：按全局状态恢复；否则自动检查一次。
        if (shouldResume()) {
            resumeFromState()
        } else {
            checkForUpdate()
        }
    }

    /**
     * 历史版本回退：由 [AppRelease.versionName] 推出 GitHub Release 的 tag / asset，
     * 构造一个 [RemoteUpdate.Release] 交给现有下载链路。assetSize=0 时校验只保证文件非空，
     * 下载失败会在 FetchFailed 分支提示用户打开下载页手动安装。
     */
    private fun showRollbackTarget(versionName: String) {
        val release = RemoteUpdate.Release(
            versionName = versionName,
            tag = RemoteUpdate.rollbackTag(versionName),
            assetName = RemoteUpdate.rollbackAsset(versionName),
            assetSize = 0L,
            assetDigest = null,
            notes = AppReleases.ALL.firstOrNull { it.versionName == versionName }?.notes.orEmpty(),
            pageUrl = RemoteUpdate.rollbackPageUrl(versionName),
            prerelease = RemoteUpdate.isPrereleaseVersion(versionName),
        )
        binding.versionTitle.text = getString(R.string.rollback_title, versionName)
        binding.versionMeta.text = getString(
            R.string.rollback_meta,
            BuildConfig.VERSION_NAME,
            versionName,
        )
        binding.versionSize.visibility = View.GONE
        binding.versionNotes.text = buildList {
            add(getString(R.string.rollback_hint))
            addAll(release.notes)
        }.joinToString("\n") { "• $it" }
        only(binding.infoState)

        primary(
            label = getString(R.string.rollback_download_action),
            onClick = { startDownload(release) },
        )
        secondary(
            label = getString(R.string.remote_update_open_page),
            onClick = { openReleasePage(release) },
        )
    }

    private fun shouldResume(): Boolean {
        val status = UpdateDownloadManager.state.value.status
        if (status == UpdateDownloadManager.Status.IDLE) return false
        // 已终态但已消费/已提示过，也当作新检查处理，避免停在一张旧卡片上。
        return status == UpdateDownloadManager.Status.DOWNLOADING ||
            status == UpdateDownloadManager.Status.SUCCEEDED ||
            status == UpdateDownloadManager.Status.FAILED ||
            status == UpdateDownloadManager.Status.CANCELLED
    }

    private fun resumeFromState() {
        val state = UpdateDownloadManager.state.value
        when (state.status) {
            UpdateDownloadManager.Status.DOWNLOADING -> {
                showProgress()
                renderProgress(state)
            }
            UpdateDownloadManager.Status.SUCCEEDED -> {
                if (state.eventId != handledEvent) {
                    handledEvent = state.eventId
                    consumeAndInstall()
                }
            }
            UpdateDownloadManager.Status.FAILED -> {
                if (state.eventId != handledEvent) {
                    handledEvent = state.eventId
                    showMessage(state.message ?: getString(R.string.error_generic))
                }
            }
            UpdateDownloadManager.Status.CANCELLED -> {
                showMessage(getString(R.string.remote_update_bg_cancelled_body))
            }
            else -> checkForUpdate()
        }
    }

    // ---------- 在线检查 ----------

    /** 切换更新通道：持久化并立刻按新通道重检；下载进行中只改偏好，不打断当前任务。 */
    private fun selectChannel(next: RemoteUpdate.Channel) {
        if (channel == next) return
        channel = next
        RemoteUpdate.setChannel(this, next)
        applyChannelUi()
        if (UpdateDownloadManager.state.value.status == UpdateDownloadManager.Status.DOWNLOADING) {
            return
        }
        checkForUpdate()
    }

    private fun applyChannelUi() {
        val stable = channel == RemoteUpdate.Channel.STABLE
        binding.channelStable.apply {
            setBackgroundResource(if (stable) R.drawable.bg_chip_outline_on else R.drawable.bg_chip_outline_off)
            setTextColor(ContextCompat.getColor(context, if (stable) R.color.accent else R.color.text_primary))
        }
        binding.channelBeta.apply {
            setBackgroundResource(if (stable) R.drawable.bg_chip_outline_off else R.drawable.bg_chip_outline_on)
            setTextColor(ContextCompat.getColor(context, if (stable) R.color.text_primary else R.color.accent))
        }
    }

    private fun checkForUpdate() {
        val generation = ++checkGeneration
        showChecking()
        val requestChannel = channel
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                // 正式通道只查正式版；测试通道只查 beta / rc，两者严格隔离
                runCatching {
                    RemoteUpdate.checkLatest(requestChannel)
                }.getOrElse { RemoteUpdate.CheckResult.Failed(it.message.orEmpty()) }
            }
            if (isFinishing || generation != checkGeneration) return@launch
            when (result) {
                is RemoteUpdate.CheckResult.Newer -> {
                    RemoteUpdate.clearPending(this@UpdateActivity)
                    showNewVersion(result.release)
                }
                is RemoteUpdate.CheckResult.UpToDate -> {
                    RemoteUpdate.clearPending(this@UpdateActivity)
                    val text = getString(
                        if (requestChannel == RemoteUpdate.Channel.BETA) {
                            R.string.update_latest_beta_card
                        } else {
                            R.string.update_latest_stable_card
                        },
                        BuildConfig.VERSION_NAME,
                    )
                    showMessage(text, success = true)
                }
                is RemoteUpdate.CheckResult.Failed -> {
                    showOffline()
                }
            }
        }
    }

    private fun showNewVersion(release: RemoteUpdate.Release) {
        val notes = release.notes.ifEmpty {
            AppReleases.ALL.firstOrNull { it.versionName == release.versionName }?.notes.orEmpty()
        }
        binding.versionTitle.text = if (release.prerelease) {
            getString(R.string.update_available_beta_title, release.versionName)
        } else {
            getString(R.string.update_available_title, release.versionName)
        }
        binding.versionMeta.text = getString(
            R.string.update_available_meta,
            BuildConfig.VERSION_NAME,
            release.versionName,
        )
        if (release.assetSize > 0L) {
            binding.versionSize.text = getString(
                R.string.update_apk_size,
                formatMb(release.assetSize),
            )
            binding.versionSize.visibility = View.VISIBLE
        } else {
            binding.versionSize.visibility = View.GONE
        }
        binding.versionNotes.text = buildList {
            if (release.prerelease) add(getString(R.string.update_beta_hint))
            addAll(notes)
        }.let { lines ->
            if (lines.isEmpty()) {
                getString(R.string.local_update_no_notes)
            } else {
                lines.joinToString("\n") { "• $it" }
            }
        }
        only(binding.infoState)

        primary(
            label = getString(R.string.remote_update_download_action),
            onClick = { startDownload(release) },
        )
        secondary(
            label = getString(R.string.remote_update_open_page),
            onClick = { openReleasePage(release) },
        )
    }

    // ---------- 下载 ----------

    private fun startDownload(release: RemoteUpdate.Release) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            runCatching { requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
        UpdateDownloadManager.start(this, release)
        UpdateDownloadService.start(this)
        showProgress()
    }

    private fun observeDownloadState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                UpdateDownloadManager.state.collect { state ->
                    when (state.status) {
                        UpdateDownloadManager.Status.DOWNLOADING -> {
                            if (binding.progressState.visibility != View.VISIBLE) showProgress()
                            renderProgress(state)
                        }
                        UpdateDownloadManager.Status.SUCCEEDED -> {
                            if (state.eventId != handledEvent) {
                                handledEvent = state.eventId
                                consumeAndInstall()
                            }
                        }
                        UpdateDownloadManager.Status.FAILED -> {
                            if (state.eventId != handledEvent) {
                                handledEvent = state.eventId
                                showMessage(
                                    getString(
                                        R.string.remote_update_download_failed_body,
                                        state.message ?: getString(R.string.error_generic),
                                    ),
                                )
                            }
                        }
                        UpdateDownloadManager.Status.CANCELLED -> {
                            showMessage(getString(R.string.remote_update_bg_cancelled_body))
                        }
                        UpdateDownloadManager.Status.IDLE,
                        UpdateDownloadManager.Status.INSTALLING,
                        -> Unit
                    }
                }
            }
        }
    }

    private fun renderProgress(state: UpdateDownloadManager.State) {
        val completed = state.status == UpdateDownloadManager.Status.SUCCEEDED
        val percent = DownloadProgressRules.displayPercent(state.percent, completed)
        binding.progressPercent.text = getString(R.string.update_percent_big, percent)
        binding.progressBar.progress = percent
        val waiting = state.speedBytesPerSec <= 0L
        binding.progressSpeed.text = if (!waiting) {
            getString(
                R.string.update_download_speed,
                UpdateApkInstaller.formatSpeed(state.speedBytesPerSec),
            )
        } else {
            getString(R.string.update_download_speed_waiting)
        }
        // 只有「速度为 0」即真正在连接 / 刚换线路时才提示线路号；
        // 一旦在下（速度 >0）就显示真实字节进度，避免"100% 却仍在连接线路"的自相矛盾。
        binding.progressDetail.text = when {
            waiting && state.attemptTotal > 1 && state.attempt in 1..state.attemptTotal ->
                getString(R.string.remote_update_download_connecting, state.attempt, state.attemptTotal)
            state.totalBytes > 0L ->
                getString(
                    R.string.remote_update_download_bytes,
                    formatMb(state.totalBytes * percent / 100L),
                    formatMb(state.totalBytes),
                )
            else -> ""
        }
    }

    private fun cancelDownload() {
        UpdateDownloadManager.cancel()
        UpdateDownloadService.cancel(this)
        UpdateDownloadManager.reset()
        checkForUpdate()
    }

    private fun consumeAndInstall() {
        val path = UpdateDownloadManager.consumeSuccess() ?: return
        val file = java.io.File(path)
        if (!file.exists() || file.length() <= 0L) {
            showMessage(getString(R.string.update_install_failed, getString(R.string.error_generic)))
            return
        }
        try {
            UpdateApkInstaller.install(this, file, cleanupAfter = false)
        } catch (e: SecurityException) {
            showMessage(getString(R.string.update_install_permission))
        } catch (e: Exception) {
            showMessage(
                getString(
                    R.string.update_install_failed,
                    e.message ?: getString(R.string.error_generic),
                ),
            )
        }
    }

    // ---------- 离线回退：本地安装包 ----------

    private fun showOffline() {
        showMessage(getString(R.string.remote_update_offline_body))
        primary(
            label = getString(R.string.local_update_choose),
            onClick = { pickLocalApk() },
        )
        secondary(
            label = getString(R.string.remote_update_open_page),
            onClick = { openReleasePage(null) },
        )
    }

    private fun pickLocalApk() {
        runCatching { pickApkLauncher.launch(arrayOf("*/*")) }
            .onFailure { showMessage(getString(R.string.local_update_no_picker)) }
    }

    private fun inspectPickedApk(uri: Uri) {
        lifecycleScope.launch {
            val pkg = withContext(Dispatchers.IO) {
                runCatching { LocalUpdate.importFromUri(this@UpdateActivity, uri) }.getOrNull()
            }
            if (isFinishing) return@launch
            when {
                pkg == null -> showMessage(getString(R.string.local_update_invalid))
                pkg.versionCode <= BuildConfig.VERSION_CODE.toLong() ->
                    showMessage(getString(R.string.local_update_older, pkg.versionName))
                else -> installLocal(pkg)
            }
        }
    }

    private fun installLocal(pkg: LocalUpdate.Package) {
        lifecycleScope.launch {
            val staged = withContext(Dispatchers.IO) {
                runCatching { LocalUpdate.stage(this@UpdateActivity, pkg) }.getOrNull()
            }
            if (isFinishing) return@launch
            if (staged == null) {
                showMessage(
                    getString(R.string.update_install_failed, getString(R.string.error_generic)),
                )
                return@launch
            }
            try {
                UpdateApkInstaller.install(this@UpdateActivity, staged, cleanupAfter = false)
            } catch (e: SecurityException) {
                showMessage(getString(R.string.update_install_permission))
            } catch (e: Exception) {
                showMessage(
                    getString(
                        R.string.update_install_failed,
                        e.message ?: getString(R.string.error_generic),
                    ),
                )
            }
        }
    }

    private fun openReleasePage(release: RemoteUpdate.Release?) {
        val url = release?.pageUrl ?: RemoteUpdate.PAGE_LATEST
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show() }
    }

    // ---------- 视图状态 ----------

    private fun only(vararg views: View) {
        val all = listOf(
            binding.checkingState,
            binding.infoState,
            binding.progressState,
            binding.messageState,
        )
        all.forEach { it.visibility = View.GONE }
        views.forEach {
            it.visibility = View.VISIBLE
            // 状态切换（检查中 → 版本信息 → 下载 → 结果）淡入，避免硬跳
            WatchMotion.enter(
                view = it,
                from = WatchMotion.Slide.UP,
                distanceDp = 6f,
                durationMs = 180L,
                startAlpha = 0.35f,
            )
        }
    }

    private fun showChecking() {
        only(binding.checkingState)
        hideActions()
    }

    private fun showProgress() {
        only(binding.progressState)
        primary(label = getString(R.string.remote_update_bg_cancel), onClick = { cancelDownload() })
        hideSecondary()
    }

    private fun showMessage(text: String, success: Boolean = false) {
        binding.messageState.apply {
            this.text = text
            setTextColor(
                ContextCompat.getColor(
                    this@UpdateActivity,
                    if (success) R.color.accent else R.color.text_primary,
                ),
            )
        }
        only(binding.messageState)
        primary(label = getString(R.string.update_retry), onClick = { checkForUpdate() })
        hideSecondary()
    }

    private fun primary(label: String, onClick: () -> Unit) {
        binding.primaryAction.apply {
            visibility = View.VISIBLE
            text = label
            setOnClickListener { onClick() }
        }
    }

    private fun secondary(label: String, onClick: () -> Unit) {
        binding.secondaryAction.apply {
            visibility = View.VISIBLE
            text = label
            setOnClickListener { onClick() }
        }
    }

    private fun hideActions() {
        binding.primaryAction.visibility = View.GONE
        hideSecondary()
    }

    private fun hideSecondary() {
        binding.secondaryAction.visibility = View.GONE
    }

    private fun formatMb(bytes: Long): String = if (bytes <= 0L) {
        "0 MB"
    } else {
        String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
    }

    companion object {
        private const val EXTRA_ROLLBACK_VERSION = "extra_rollback_version"

        fun start(context: Context) {
            context.startActivity(Intent(context, UpdateActivity::class.java))
        }

        /** 从历史版本列表进入，回退安装指定的历史版本。 */
        fun startForRollback(context: Context, release: AppRelease) {
            context.startActivity(
                Intent(context, UpdateActivity::class.java).apply {
                    putExtra(EXTRA_ROLLBACK_VERSION, release.versionName)
                },
            )
        }
    }
}
