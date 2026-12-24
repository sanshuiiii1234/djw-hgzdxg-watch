package com.duanjuwu.watch.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.text.buildSpannedString
import androidx.core.text.color
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import coil.imageLoader
import com.duanjuwu.watch.BuildConfig
import com.duanjuwu.watch.HongguoWatchApp
import com.duanjuwu.watch.R
import com.duanjuwu.watch.data.AppContact
import com.duanjuwu.watch.data.AppReleases
import com.duanjuwu.watch.data.DiagUploader
import com.duanjuwu.watch.data.DownloadProgressRules
import com.duanjuwu.watch.data.LocalUpdate
import com.duanjuwu.watch.data.PlaybackRoutePreference
import com.duanjuwu.watch.data.RemoteUpdate
import com.duanjuwu.watch.data.UpdateDownloadManager
import com.duanjuwu.watch.data.UpdateDownloadService
import com.duanjuwu.watch.data.SettingsPageSnapshot
import com.duanjuwu.watch.data.SettingsStore
import com.duanjuwu.watch.data.UpdateApkInstaller
import com.duanjuwu.watch.databinding.ActivitySettingsBinding
import com.duanjuwu.watch.player.DanmakuArea
import com.duanjuwu.watch.player.DecodePath
import com.duanjuwu.watch.player.PlayerDiagLog
import com.duanjuwu.watch.player.PlayerKernel
import com.duanjuwu.watch.player.WatchDecodePolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SettingsActivity : WatchDisplayActivity() {
    /**
     * 主设置页的控件（图标 / 文字 / 箭头 / 开关 / 返回按钮）本就长在一整块分组卡片玻璃上，
     * 不再让每个控件各自变成一小块玻璃——那样会显得碎（用户明确要求「控件在一整块玻璃上，
     * 而不是很多个玻璃控件凑在一块」）。保留整块玻璃布局，但前景色随全局风格灰化。
     */
    override val glassAccentBlocks: Boolean = false

    /**
     * 2.22.12-beta：主设置页只给 5 张带标记的分组卡片挂玻璃。
     * 用户反馈「分的玻璃太多了，取消单独的小块玻璃，只保留囊括所有控件的大块平滑玻璃」——
     * 历史上按背景色值推断会把分组里的每一行也挂上一块小玻璃，这里改成只认标记，
     * 并把行上已经挂过的玻璃还原回原生背景。
     */
    override val glassMarkedBlocksOnly: Boolean = true

    // 2.22.15-beta：移除 frostedForeground=false 覆写。用户要求设置页「所有滑块/图标/文字
    // 全部改灰半透明」，此前该覆写把 applyFrosted + applyAccentControls 整条灰化链关掉了，
    // 导致标题/图标/开关/滑块仍是金黄。现在恢复默认 true，前景随玻璃风格统一灰化。
    // glassAccentBlocks=false / glassMarkedBlocksOnly=true 保留，整块玻璃布局不变。

    /**
     * 2.22.22-beta：主设置页关掉了 glassAccentBlocks（避免控件碎成小块玻璃），
     * 但左上角返回键仍用原生 bg_control_button，按压态是 accent_soft 金黄；
     * 玻璃风格下补成半透明玻璃块，点击反馈随 GlassAccentDrawable 变成灰白。
     * 原生风格调用同一方法会按记录的原背景还原。
     */
    override fun onGlassApplied() {
        if (!::binding.isInitialized) return
        binding.backButton.applyGlassAccentBlock(10f)
    }

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var toolbarClock: WatchToolbarClock
    private val container get() = (application as HongguoWatchApp).container
    private var currentQuality = 480
    private var currentKernel = PlayerKernel.AUTO
    private var currentDecode = DecodePath.AUTO
    private var currentRoute = PlaybackRoutePreference.AUTO
    private var currentProxyUrl = ""
    private var currentProxyToken = ""
    private var currentMetasecExperimental = false
    private var currentByteVc2 = false
    private var currentDanmakuEnabled = true
    private var currentDanmakuArea = DanmakuArea.TOP
    private var currentDanmakuOpacity = 0.85f
    private var currentDanmakuTextScale = 0.85f
    private var currentDanmakuSpeed = "normal"
    private var currentDanmakuMerge = true
    private var updateChecking = false
    private var downloadDialog: AlertDialog? = null
    private var downloadProgressViews: DownloadProgressViews? = null
    /** 已处理过的终态 eventId，避免一次下载重复弹安装 / 失败提示。 */
    private var handledDownloadEvent = -1L
    /** 设置快照是否已落 UI；用于 onResume 二次进入时刷新可能被下级页面改过的状态。 */
    private var settingsLoaded = false

    private val pickApkLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) inspectPickedApk(uri)
        }

    private val requestStorage =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            // 不管给不给，都继续扫一遍：应用专属目录本身不需要权限
            startLocalScan()
        }

    private val requestNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 先等快照把右侧数值/开关填好再播进入转场，避免滑入时页面缺字、落定后才弹出。
        deferEnterAnimation()
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        if (WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
        WatchUi.applySafePadding(binding.settingsRoot, topChrome = binding.settingsToolbar)
        toolbarClock = WatchToolbarClock(this, binding.toolbarClock)

        // 系统返回键 / 手势与左上角返回键保持一致
        onBackPressedDispatcher.addCallback(this) { finish() }
        binding.backButton.setOnClickListener { finish() }
        binding.deviceShapeButton.attachPressFeedback()
        binding.deviceShapeButton.setOnClickListener {
            startActivity(Intent(this, DeviceActivity::class.java))
        }
        binding.displaySettingsButton.setOnClickListener {
            startActivity(Intent(this, DisplaySettingsActivity::class.java))
        }
        // 过渡效果开关：从「字体与亮度」页挪到「显示与交互」分组直接可控。
        // 读写同一份 WatchDisplaySettings，并同步全局 PageAnim 总开关，立即生效。
        binding.transitionsSwitch.isChecked = WatchDisplaySettings.load(this).transitions
        binding.transitionsSwitch.setOnCheckedChangeListener { _, checked ->
            val updated = WatchDisplaySettings.load(this).copy(transitions = checked)
            updated.save(this)
            PageAnim.transitionsEnabled = checked
        }
        // 退出保留后台开关：从「字体与亮度」页挪到「存储与缓存」分组直接可控。
        // MainActivity 每次退出时实时读取 WatchDisplaySettings.keepAlive，保存即生效。
        binding.keepAliveSwitch.isChecked = WatchDisplaySettings.load(this).keepAlive
        binding.keepAliveSwitch.setOnCheckedChangeListener { _, checked ->
            WatchDisplaySettings.load(this).copy(keepAlive = checked).save(this)
        }
        binding.personalizationButton.attachPressFeedback()
        binding.personalizationButton.setOnClickListener {
            startActivity(Intent(this, PersonalizationActivity::class.java))
        }
        refreshPersonalizationStatus()
        binding.timeLockButton.setOnClickListener {
            startActivity(Intent(this, TimeLockActivity::class.java))
        }
        binding.agentRecommendButton.attachPressFeedback()
        binding.agentRecommendButton.setOnClickListener {
            startActivity(Intent(this, AgentRecommendActivity::class.java))
        }
        refreshAgentRecommendStatus()
        binding.swipeHiddenSeriesButton.attachPressFeedback()
        binding.swipeHiddenSeriesButton.setOnClickListener { showHiddenSeriesDialog() }
        refreshHiddenSeriesStatus()
        binding.versionLabel.text =
            getString(R.string.setting_version_status, BuildConfig.VERSION_NAME)

        lifecycleScope.launch {
            try {
                val snap = runCatching {
                    withContext(Dispatchers.IO) { container.settings.settingsPageSnapshot() }
                }.getOrNull()
                // 快照落 UI 也兜底：个别控件状态异常不能让设置页协程崩溃，更不能卡住进入转场。
                if (snap != null) runCatching { applySettingsSnapshot(snap) }
            } finally {
                settingsLoaded = true
                releaseEnterAnimation()
            }
        }

        binding.manageOfflineButton.setOnClickListener {
            startActivity(
                Intent(this, MainActivity::class.java).apply {
                    putExtra(MainActivity.EXTRA_OPEN_LIBRARY_OFFLINE, true)
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                },
            )
        }

        binding.aboutButton.setOnClickListener {
            startActivity(Intent(this, AboutActivity::class.java))
        }
        // 检查 / 下载 / 安装统一走独立页面，避免误触弹窗空白导致关闭。
        binding.checkUpdateButton.setOnClickListener { UpdateActivity.start(this) }
        // 站内消息：拉取仓库 notice.json，列表展示历史公告（含未读）。
        binding.inboxButton.setOnClickListener {
            lifecycleScope.launch { NoticePresenter.showInbox(this@SettingsActivity) }
        }
        if (intent?.getBooleanExtra(EXTRA_CHECK_UPDATE, false) == true ||
            intent?.getBooleanExtra(EXTRA_RESUME_UPDATE, false) == true
        ) {
            // 兼容旧入口（主页卡片 / 前台服务通知）：统一转到更新页处理检查与恢复。
            binding.checkUpdateButton.post { UpdateActivity.start(this) }
        }
        binding.uploadDiagButton.setOnClickListener { confirmUploadDiagnostics() }
        binding.exportDiagButton.setOnClickListener { exportDiagnostics() }

        binding.clearHistoryButton.setOnClickListener {
            val dialog = watchDialogBuilder()
                .setTitle(R.string.settings_clear_watch_history_confirm)
                .setNegativeButton(R.string.update_cancel, null)
                .setPositiveButton(R.string.clear_history) { _, _ ->
                    lifecycleScope.launch {
                        container.repository.clearHistory()
                        Toast.makeText(this@SettingsActivity, R.string.history_cleared, Toast.LENGTH_SHORT).show()
                    }
                }
                .create()
            showWatchDialog(dialog)
        }
        binding.clearCacheButton.setOnClickListener {
            imageLoader.memoryCache?.clear()
            lifecycleScope.launch {
                @Suppress("OPT_IN_USAGE")
                imageLoader.diskCache?.clear()
                // 仅清应用 cacheDir（封面等）；视频缓存在 filesDir/video_cache，由上方单独清除
                cacheDir.listFiles()?.forEach { child ->
                    if (child.name != "hongguo_watch.db" && !child.name.startsWith("hongguo_watch.db")) {
                        child.deleteRecursively()
                    }
                }
                Toast.makeText(this@SettingsActivity, R.string.cache_cleared, Toast.LENGTH_SHORT).show()
            }
        }

        // 底部 QQ 群：轻量展示；点按/长按复制群号
        binding.qqGroupLabel.text = getString(R.string.qq_group, AppContact.QQ_GROUP)
        val copyQq = View.OnClickListener { copyGroupNumber() }
        binding.qqGroupLabel.setOnClickListener(copyQq)
        binding.qqGroupLabel.setOnLongClickListener {
            copyQq.onClick(it)
            true
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
    }

    /** 单次快照落到设置页：数值、开关与监听全部在主线程一次完成，首帧即完整。 */
    private fun applySettingsSnapshot(snap: SettingsPageSnapshot) {
        binding.wifiOnlySwitch.isChecked = snap.wifiOnly
        binding.wifiOnlySwitch.setOnCheckedChangeListener { _, checked ->
            lifecycleScope.launch { container.settings.setWifiOnly(checked) }
        }
        binding.wifiOnlySwitch.isEnabled = true
        // 刷剧个性化推荐：默认开；登录账号也默认开，只有用户手动关过才为 false
        binding.swipePersonalizeSwitch.isChecked = snap.swipePersonalize
        binding.swipePersonalizeSwitch.setOnCheckedChangeListener { _, checked ->
            lifecycleScope.launch { container.settings.setSwipePersonalize(checked) }
        }
        currentQuality = snap.maxQuality
        currentKernel = snap.playerKernel
        currentDecode = snap.decodePath
        currentRoute = snap.playbackRoute
        currentProxyUrl = snap.playbackProxyUrl
        currentProxyToken = snap.playbackProxyToken
        currentMetasecExperimental = snap.metasecExperimental
        currentByteVc2 = snap.byteVc2Enabled
        currentDanmakuEnabled = snap.danmakuEnabled
        currentDanmakuArea = snap.danmakuArea
        currentDanmakuOpacity = snap.danmakuOpacity
        currentDanmakuTextScale = snap.danmakuTextScale
        currentDanmakuSpeed = snap.danmakuSpeed
        currentDanmakuMerge = snap.danmakuMerge
        binding.personalizationStatus.text = getString(
            if (snap.personalBgPath.isNotBlank()) {
                R.string.settings_personalization_on
            } else {
                R.string.settings_personalization_none
            },
        )
        binding.danmakuSettingsStatus.setText(
            if (snap.danmakuEnabled) R.string.danmaku_summary_on else R.string.danmaku_summary_off,
        )
        refreshPlaybackLabels()
        refreshPlaybackRouteLabel()
        refreshPlaybackProxyLabel()
        refreshDanmakuLabels()
        binding.qualityButton.setOnClickListener { showQualityDialog() }
        binding.kernelButton.setOnClickListener { showKernelDialog() }
        binding.decodeButton.setOnClickListener { showDecodeDialog() }
        binding.playbackRouteButton.setOnClickListener { showPlaybackRouteDialog() }
        binding.playbackProxyButton.setOnClickListener { showPlaybackProxyDialog() }
        binding.metasecExperimentalSwitch.isChecked = currentMetasecExperimental
        binding.metasecExperimentalSwitch.setOnCheckedChangeListener { _, checked ->
            lifecycleScope.launch {
                currentMetasecExperimental = checked
                container.settings.setMetasecExperimental(checked)
                com.duanjuwu.watch.upstream.MetaSecPlayback.setExperimentalEnabled(checked)
            }
        }
        binding.byteVc2Switch.isChecked = currentByteVc2
        binding.byteVc2Switch.setOnCheckedChangeListener { _, checked ->
            currentByteVc2 = checked
            lifecycleScope.launch {
                container.settings.setByteVc2Enabled(checked)
                com.duanjuwu.watch.upstream.ByteVc2Support.setUserEnabled(checked)
            }
            if (checked) {
                val hasDecoder = com.duanjuwu.watch.upstream.ByteVc2Support.hasDecoder()
                Toast.makeText(
                    this@SettingsActivity,
                    if (hasDecoder) R.string.bytevc2_on_hint else R.string.bytevc2_no_decoder,
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
        binding.danmakuMergeSwitch.isChecked = currentDanmakuMerge
        binding.danmakuSettingsButton.setOnClickListener {
            startActivity(Intent(this@SettingsActivity, DanmakuSettingsActivity::class.java))
        }
        binding.danmakuMergeSwitch.setOnCheckedChangeListener { _, checked ->
            lifecycleScope.launch {
                currentDanmakuMerge = checked
                container.settings.setDanmakuMerge(checked)
            }
        }
        binding.danmakuAreaButton.setOnClickListener { showDanmakuAreaDialog() }
        binding.danmakuOpacityButton.setOnClickListener { showDanmakuOpacityDialog() }
        binding.danmakuTextScaleButton.setOnClickListener { showDanmakuTextScaleDialog() }
        binding.danmakuSpeedButton.setOnClickListener { showDanmakuSpeedDialog() }
        binding.qualityButton.isEnabled = true
        binding.kernelButton.isEnabled = true
        binding.decodeButton.isEnabled = true
        binding.playbackRouteButton.isEnabled = true
        binding.playbackProxyButton.isEnabled = true
        binding.metasecExperimentalSwitch.isEnabled = true
        binding.byteVc2Switch.isEnabled = true
        binding.danmakuMergeSwitch.isEnabled = true
        binding.danmakuAreaButton.isEnabled = true
        binding.danmakuOpacityButton.isEnabled = true
        binding.danmakuTextScaleButton.isEnabled = true
        binding.danmakuSpeedButton.isEnabled = true
        refreshDanmakuDetailEnabled()
    }

    override fun onResume() {
        super.onResume()
        if (::binding.isInitialized) runCatching { refreshAgentRecommendStatus() }
        if (recreateForDisplaySizeChange()) return
        if (WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
        WatchUi.applySafePadding(binding.settingsRoot, topChrome = binding.settingsToolbar)
        val display = WatchDisplaySettings.load(this)
        val isDefault = display.scalePercent == 100 &&
            display.textPercent == 100 &&
            display.horizontalPercent == WatchDisplaySettings.AUTO_MARGIN &&
            display.verticalPercent == WatchDisplaySettings.AUTO_MARGIN
        binding.displaySettingsStatus.setText(
            if (isDefault) R.string.display_shape_auto else R.string.settings_display_custom,
        )
        refreshPersonalizationStatus()
        // 设备与屏幕形状入口：显示自动识别的设备/系统结论
        val report = DeviceInfo.collect(this)
        binding.deviceShapeStatus.text = getString(
            R.string.device_summary_format,
            deviceCategoryLabel(report.deviceCategory),
            osCategoryLabel(report.osCategory),
        )
        refreshVideoCacheUi()
        refreshTimeLockStatus()
        if (settingsLoaded) {
            lifecycleScope.launch {
                val danmakuOn = container.settings.danmakuEnabledNow()
                currentDanmakuEnabled = danmakuOn
                binding.danmakuSettingsStatus.setText(
                    if (danmakuOn) R.string.danmaku_summary_on else R.string.danmaku_summary_off,
                )
            }
        }
    }

    private fun deviceCategoryLabel(category: DeviceCategory): String = getString(
        when (category) {
            DeviceCategory.PHONE -> R.string.device_kind_phone
            DeviceCategory.WATCH -> R.string.device_kind_watch
            DeviceCategory.OTHER -> R.string.device_kind_other
        }
    )

    private fun osCategoryLabel(os: OsCategory): String = getString(
        when (os) {
            OsCategory.ANDROID -> R.string.device_os_android
            OsCategory.WEAR_OS -> R.string.device_os_wearos
            OsCategory.OTHER -> R.string.device_os_other
        }
    )

    private fun refreshTimeLockStatus() {
        lifecycleScope.launch {
            val lock = container.timeLock
            if (lock.enabledNow()) {
                binding.timeLockStatus.text = getString(
                    R.string.time_lock_status_on,
                    com.duanjuwu.watch.data.TimeLockStore.formatLimitLabel(lock.dailyLimitMinutesNow()),
                )
            } else {
                binding.timeLockStatus.setText(R.string.time_lock_status_off)
            }
        }
    }

    private fun watchDialogBuilder(): AlertDialog.Builder = WatchAlertDialogs.builder(this)

    /** 弹窗近全宽（减圆角安全边），避免两侧黑边过大、底栏被裁；列表项强制浅色字。 */
    private fun showWatchDialog(dialog: AlertDialog): AlertDialog =
        WatchAlertDialogs.show(this, dialog)

    /** 刷剧「已屏蔽的剧」入口状态：本机一共拉黑了多少部。 */
    private fun refreshAgentRecommendStatus() {
        val s = container.agentTasteStore.settings()
        binding.agentRecommendStatus.text = when {
            !s.enabled -> getString(R.string.agent_recommend_off)
            s.isBuiltInChannel && s.relayUrl.isBlank() -> getString(R.string.agent_recommend_no_key)
            !s.isBuiltInChannel && s.apiKey.isBlank() -> getString(R.string.agent_recommend_no_key)
            !container.agentTasteStore.profile().confirmed -> getString(R.string.agent_recommend_pending)
            else -> getString(R.string.agent_recommend_on)
        }
    }

    private fun refreshHiddenSeriesStatus() {
        val count = container.swipeTaste.hiddenEntries().size
        binding.swipeHiddenSeriesStatus.text = if (count == 0) {
            getString(R.string.settings_hidden_series_none)
        } else {
            getString(R.string.settings_hidden_series_count, count)
        }
    }

    /** 个性化背景状态：优先同步读已预热的个人外观缓存，避免进入/返回时状态文字延迟弹出。 */
    private fun refreshPersonalizationStatus() {
        val cachedPath = PersonalLookCache.snapshot()?.path
        if (cachedPath != null) {
            binding.personalizationStatus.text = getString(
                if (cachedPath.isNotBlank()) R.string.settings_personalization_on
                else R.string.settings_personalization_none,
            )
            return
        }
        lifecycleScope.launch {
            val path = container.settings.personalBgPath.first()
            binding.personalizationStatus.text = getString(
                if (path.isNotBlank()) R.string.settings_personalization_on
                else R.string.settings_personalization_none,
            )
        }
    }

    /**
     * 已屏蔽的剧：按标题列出来，点一部立刻恢复——解除拉黑，并把屏蔽时扣掉的题材分加回。
     * 还有剩下就接着弹一轮，方便连着清几部；点取消退出。
     */
    private fun showHiddenSeriesDialog() {
        val store = container.swipeTaste
        val items = store.hiddenEntries()
        if (items.isEmpty()) {
            Toast.makeText(this, R.string.hidden_series_empty, Toast.LENGTH_SHORT).show()
            return
        }
        val labels = items
            .map { it.title.ifBlank { getString(R.string.hidden_series_untitled) } }
            .toTypedArray()
        val dialog = watchDialogBuilder()
            .setTitle(R.string.settings_hidden_series)
            .setItems(labels) { _, which ->
                val item = items[which]
                val name = item.title.ifBlank { getString(R.string.hidden_series_untitled) }
                store.unhide(item.id)
                refreshHiddenSeriesStatus()
                Toast.makeText(
                    this,
                    getString(R.string.hidden_series_restored, name),
                    Toast.LENGTH_SHORT,
                ).show()
                if (store.hiddenEntries().isNotEmpty()) {
                    binding.root.postDelayed({ if (!isFinishing) showHiddenSeriesDialog() }, 260L)
                }
            }
            .setNegativeButton(R.string.update_cancel, null)
            .create()
        showWatchDialog(dialog)
    }

    private fun checkForUpdate() {
        if (updateChecking) return
        updateChecking = true
        binding.checkUpdateButton.isEnabled = false
        Toast.makeText(this, R.string.checking_update, Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val channel = RemoteUpdate.channel(this@SettingsActivity)
            val result = withContext(Dispatchers.IO) {
                // 按更新通道检查：正式版通道只查正式版，测试版通道只查 beta，互不混入
                runCatching {
                    RemoteUpdate.checkLatest(channel)
                }.getOrElse { RemoteUpdate.CheckResult.Failed(it.message.orEmpty()) }
            }
            updateChecking = false
            if (isFinishing) return@launch
            binding.checkUpdateButton.isEnabled = true
            when (result) {
                is RemoteUpdate.CheckResult.Newer -> {
                    RemoteUpdate.clearPending(this@SettingsActivity)
                    showRemoteUpdate(result.release)
                }
                is RemoteUpdate.CheckResult.UpToDate -> {
                    RemoteUpdate.clearPending(this@SettingsActivity)
                    toast(
                        getString(
                            if (channel == RemoteUpdate.Channel.BETA) {
                                R.string.update_latest_beta_card
                            } else {
                                R.string.update_latest_stable_card
                            },
                            BuildConfig.VERSION_NAME,
                        ),
                    )
                }
                is RemoteUpdate.CheckResult.Failed -> {
                    toast(getString(R.string.remote_update_offline))
                    scanLocalWithPermission()
                }
            }
        }
    }

    /** 在线检查不可用时退回本地安装包扫描；读公共目录才需要存储权限。 */
    private fun scanLocalWithPermission() {
        if (Build.VERSION.SDK_INT in Build.VERSION_CODES.M..Build.VERSION_CODES.S_V2 &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.READ_EXTERNAL_STORAGE,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            requestStorage.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
            return
        }
        startLocalScan()
    }

    private fun showRemoteUpdate(release: RemoteUpdate.Release) {
        val notes = release.notes.ifEmpty {
            AppReleases.ALL.firstOrNull { it.versionName == release.versionName }?.notes.orEmpty()
        }
        val body = buildString {
            append(
                getString(
                    R.string.update_available_meta,
                    BuildConfig.VERSION_NAME,
                    release.versionName,
                ),
            )
            append("\n\n")
            if (release.prerelease) {
                append(getString(R.string.update_beta_hint)).append("\n\n")
            }
            if (notes.isEmpty()) {
                append(getString(R.string.local_update_no_notes))
            } else {
                notes.forEach { append("· ").append(it).append('\n') }
            }
        }.trim()
        val dialog = WatchAlertDialogs.builder(this)
            .setTitle(
                getString(
                    if (release.prerelease) {
                        R.string.update_available_beta_title
                    } else {
                        R.string.update_available_title
                    },
                    release.versionName,
                ),
            )
            .setMessage(body)
            .setPositiveButton(R.string.remote_update_download_action) { _, _ ->
                downloadRemote(release)
            }
            .setNeutralButton(R.string.remote_update_open_page) { _, _ -> openReleasePage() }
            .setNegativeButton(R.string.update_cancel, null)
            .create()
        showWatchDialog(dialog)
    }

    /**
     * 后台下载：任务由应用级 [UpdateDownloadManager] 执行，前台服务保活并显示进度。
     * 这里只负责展示进度弹窗与消费终态；关闭弹窗 / 离开页面都不会中断下载。
     */
    private fun downloadRemote(release: RemoteUpdate.Release) {
        // Android 13+ 通知权限：不阻塞下载，只影响进度通知能否显示在通知栏
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            runCatching { requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
        UpdateDownloadManager.start(this, release)
        UpdateDownloadService.start(this)
        showDownloadProgressDialog()
    }

    /** 进度弹窗只展示当前状态；按返回 / 点外部关闭都不会取消下载。 */
    private fun showDownloadProgressDialog() {
        if (downloadDialog?.isShowing == true) return
        val pad = (16 * resources.displayMetrics.density).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
        }
        val label = TextView(this).apply {
            text = getString(R.string.remote_update_downloading)
            setPadding(0, pad / 2, 0, 0)
        }
        val detail = TextView(this).apply {
            textSize = 12f
            setPadding(0, pad / 4, 0, 0)
        }
        val bgHint = TextView(this).apply {
            text = getString(R.string.remote_update_bg_hint)
            textSize = 12f
            setPadding(0, pad / 2, 0, 0)
        }
        container.addView(bar)
        container.addView(label)
        container.addView(detail)
        container.addView(bgHint)
        val dialog = AlertDialog.Builder(this)
            .setTitle(getString(R.string.remote_update_bg_title, UpdateDownloadManager.state.value.versionName))
            .setView(container)
            .setNegativeButton(R.string.update_cancel) { _, _ -> cancelDownload() }
            .create()
        // 关键：dismiss 不再等同于取消。按返回 / 点外部关掉弹窗后，下载在后台继续。
        dialog.setOnDismissListener { downloadDialog = null }
        downloadDialog = dialog
        downloadProgressViews = DownloadProgressViews(bar, label, detail)
        WatchAlertDialogs.show(this, dialog)
        renderDownloadState(UpdateDownloadManager.state.value)
    }

    private data class DownloadProgressViews(
        val bar: ProgressBar,
        val label: TextView,
        val detail: TextView,
    )

    private fun cancelDownload() {
        UpdateDownloadManager.cancel()
        UpdateDownloadService.cancel(this)
        runCatching { downloadDialog?.dismiss() }
        downloadDialog = null
    }

    private fun formatMb(bytes: Long): String = if (bytes <= 0L) {
        "0 MB"
    } else {
        String.format(java.util.Locale.US, "%.1f MB", bytes / (1024f * 1024f))
    }

    /** 从下载通知回到页面：按当前全局状态恢复下载进度 / 安装 / 失败提示。 */
    private fun resumeUpdateFromNotification() {
        if (isFinishing) return
        when (UpdateDownloadManager.state.value.status) {
            UpdateDownloadManager.Status.DOWNLOADING -> showDownloadProgressDialog()
            UpdateDownloadManager.Status.SUCCEEDED -> {
                if (handledDownloadEvent != UpdateDownloadManager.state.value.eventId) {
                    handledDownloadEvent = UpdateDownloadManager.state.value.eventId
                    consumeAndInstall()
                }
            }
            UpdateDownloadManager.Status.FAILED -> {
                if (handledDownloadEvent != UpdateDownloadManager.state.value.eventId) {
                    handledDownloadEvent = UpdateDownloadManager.state.value.eventId
                    showDownloadFailed(UpdateDownloadManager.state.value.message)
                }
            }
            else -> checkForUpdate()
        }
    }

    /** 订阅应用级下载状态：进度实时刷新，终态弹安装 / 失败提示；每个终态只处理一次。 */
    private fun observeDownloadState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                UpdateDownloadManager.state.collect { state ->
                    when (state.status) {
                        UpdateDownloadManager.Status.DOWNLOADING -> {
                            if (downloadDialog?.isShowing != true) showDownloadProgressDialog()
                            renderDownloadState(state)
                        }
                        UpdateDownloadManager.Status.SUCCEEDED -> {
                            dismissProgressDialog()
                            if (state.eventId != handledDownloadEvent) {
                                handledDownloadEvent = state.eventId
                                consumeAndInstall()
                            }
                        }
                        UpdateDownloadManager.Status.FAILED -> {
                            dismissProgressDialog()
                            if (state.eventId != handledDownloadEvent) {
                                handledDownloadEvent = state.eventId
                                showDownloadFailed(state.message)
                            }
                        }
                        UpdateDownloadManager.Status.CANCELLED,
                        UpdateDownloadManager.Status.IDLE,
                        UpdateDownloadManager.Status.INSTALLING,
                        -> dismissProgressDialog()
                    }
                }
            }
        }
    }

    private fun renderDownloadState(state: UpdateDownloadManager.State) {
        val views = downloadProgressViews ?: return
        val activity = this
        if (activity.isFinishing) return
        val waiting = state.speedBytesPerSec <= 0L
        val percent = DownloadProgressRules.displayPercent(
            state.percent,
            state.status == UpdateDownloadManager.Status.SUCCEEDED,
        )
        views.bar.progress = percent
        // 速度为 0（真正在连接 / 刚换线路）才提示线路号；在下时显示真实百分比。
        views.label.text = if (waiting && state.attemptTotal > 1 && state.attempt in 1..state.attemptTotal) {
            getString(R.string.remote_update_download_connecting, state.attempt, state.attemptTotal)
        } else {
            getString(R.string.remote_update_download_percent, percent)
        }
        views.detail.text = buildString {
            if (state.totalBytes > 0L) {
                append(
                    getString(
                        R.string.remote_update_download_bytes,
                        formatMb(state.totalBytes * percent / 100L),
                        formatMb(state.totalBytes),
                    ),
                )
            }
            if (!waiting) {
                if (isNotEmpty()) append(" · ")
                append(UpdateApkInstaller.formatSpeed(state.speedBytesPerSec))
            }
        }
    }

    private fun dismissProgressDialog() {
        runCatching { downloadDialog?.dismiss() }
        downloadDialog = null
        downloadProgressViews = null
    }

    private fun consumeAndInstall() {
        val path = UpdateDownloadManager.consumeSuccess() ?: return
        val file = java.io.File(path)
        if (!file.exists() || file.length() <= 0L) {
            toast(getString(R.string.update_install_failed, getString(R.string.error_generic)))
            return
        }
        try {
            UpdateApkInstaller.install(this, file, cleanupAfter = false)
        } catch (e: SecurityException) {
            toast(getString(R.string.update_install_permission))
        } catch (e: Exception) {
            toast(getString(R.string.update_install_failed, e.message ?: getString(R.string.error_generic)))
        }
    }

    private fun showDownloadFailed(message: String?) {
        val dialog = WatchAlertDialogs.builder(this)
            .setTitle(R.string.remote_update_download_failed_title)
            .setMessage(
                getString(
                    R.string.remote_update_download_failed_body,
                    message ?: getString(R.string.error_generic),
                ),
            )
            .setPositiveButton(R.string.remote_update_open_page) { _, _ -> openReleasePage() }
            .setNegativeButton(R.string.update_cancel, null)
            .create()
        showWatchDialog(dialog)
    }

    private fun openReleasePage() {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(RemoteUpdate.PAGE_LATEST)))
        }.onFailure { toast(getString(R.string.error_generic)) }
    }

    private fun startLocalScan() {
        if (updateChecking) return
        updateChecking = true
        binding.checkUpdateButton.isEnabled = false
        Toast.makeText(this, R.string.local_update_scanning, Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val found = withContext(Dispatchers.IO) {
                LocalUpdate.findNewer(this@SettingsActivity)
            }
            updateChecking = false
            if (isFinishing) return@launch
            binding.checkUpdateButton.isEnabled = true
            if (found != null) showLocalUpdate(found) else showLocalUpdateNotFound()
        }
    }

    private fun showLocalUpdate(pkg: LocalUpdate.Package) {
        val notes = AppReleases.ALL
            .firstOrNull { it.versionName == pkg.versionName }
            ?.notes
            .orEmpty()
        val body = buildString {
            append(
                getString(
                    R.string.update_available_meta,
                    BuildConfig.VERSION_NAME,
                    pkg.versionName,
                ),
            )
            append("\n\n")
            if (notes.isEmpty()) {
                append(getString(R.string.local_update_no_notes))
            } else {
                notes.forEach { append("· ").append(it).append('\n') }
            }
        }.trim()
        val dialog = WatchAlertDialogs.builder(this)
            .setTitle(getString(R.string.update_available_title, pkg.versionName))
            .setMessage(body)
            .setPositiveButton(R.string.update_install_apk) { _, _ -> installLocal(pkg) }
            .setNegativeButton(R.string.update_cancel, null)
            .create()
        showWatchDialog(dialog)
    }

    private fun showLocalUpdateNotFound() {
        val dialog = WatchAlertDialogs.builder(this)
            .setTitle(R.string.local_update_not_found_title)
            .setMessage(getString(R.string.local_update_not_found_body, AppContact.QQ_GROUP))
            .setPositiveButton(R.string.local_update_copy_group) { _, _ ->
                copyGroupNumber()
            }
            .setNeutralButton(R.string.local_update_choose) { _, _ ->
                runCatching { pickApkLauncher.launch(arrayOf("*/*")) }
                    .onFailure { toast(getString(R.string.local_update_no_picker)) }
            }
            .setNegativeButton(R.string.update_cancel, null)
            .create()
        showWatchDialog(dialog)
    }

    /** 群号抽到 AppContact 统一维护，复制文案也就地提示一次「已复制 + 群号」。 */
    private fun copyGroupNumber() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("qq", AppContact.QQ_GROUP))
        Toast.makeText(
            this,
            getString(R.string.qq_group_copied_with_number, AppContact.QQ_GROUP),
            Toast.LENGTH_SHORT,
        ).show()
    }

    private fun inspectPickedApk(uri: Uri) {
        lifecycleScope.launch {
            val pkg = withContext(Dispatchers.IO) {
                LocalUpdate.importFromUri(this@SettingsActivity, uri)
            }
            if (isFinishing) return@launch
            when {
                pkg == null -> toast(getString(R.string.local_update_invalid))
                pkg.versionCode <= BuildConfig.VERSION_CODE.toLong() ->
                    toast(getString(R.string.local_update_older, pkg.versionName))
                else -> showLocalUpdate(pkg)
            }
        }
    }

    private fun installLocal(pkg: LocalUpdate.Package) {
        lifecycleScope.launch {
            val staged = withContext(Dispatchers.IO) {
                runCatching { LocalUpdate.stage(this@SettingsActivity, pkg) }.getOrNull()
            }
            if (isFinishing) return@launch
            if (staged == null) {
                toast(
                    getString(
                        R.string.update_install_failed,
                        getString(R.string.error_generic),
                    ),
                )
                return@launch
            }
            try {
                UpdateApkInstaller.install(this@SettingsActivity, staged, cleanupAfter = false)
            } catch (e: SecurityException) {
                toast(getString(R.string.update_install_permission))
            } catch (e: Exception) {
                toast(
                    getString(
                        R.string.update_install_failed,
                        e.message ?: getString(R.string.error_generic),
                    ),
                )
            }
        }
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun confirmUploadDiagnostics() {
        showWatchDialog(
            watchDialogBuilder()
                .setTitle(R.string.diag_upload_confirm_title)
                .setMessage(R.string.diag_upload_confirm_body)
                .setNegativeButton(R.string.update_cancel, null)
                .setPositiveButton(R.string.diag_upload_confirm_action) { _, _ ->
                    uploadDiagnostics()
                }
                .create(),
        )
    }

    private fun uploadDiagnostics() {
        Toast.makeText(this, R.string.diag_uploading, Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            // 上传后本机仍保留日志副本，但先构建一份报告用于「复制日志」，避免被后续事件挤掉。
            val report = runCatching { buildDiagnosticsReport("manual_upload") }.getOrNull()
            val outcome = runCatching {
                withContext(Dispatchers.IO) {
                    if (DiagUploader.hasTerminalEndpoint()) {
                        PlayerDiagLog.uploadToTerminal(
                            this@SettingsActivity,
                            reason = "manual_settings",
                        )
                    } else {
                        val text = report
                            ?: PlayerDiagLog.buildReport(this@SettingsActivity, reason = "manual_settings")
                        DiagUploader.uploadPaste(text)
                    }
                }
            }
            outcome.onSuccess { result ->
                if (result.channel == "terminal" || result.url.isBlank()) {
                    val body = if (result.uploadedEventCount == 0) {
                        getString(R.string.diag_uploaded_empty)
                    } else {
                        getString(R.string.diag_uploaded_submitted)
                    }
                    val dialogBuilder = watchDialogBuilder()
                        .setTitle(R.string.diag_uploaded_title)
                        .setMessage(body)
                    if (result.uploadedEventCount > 0 && !report.isNullOrBlank()) {
                        dialogBuilder
                            .setNegativeButton(R.string.update_cancel, null)
                            .setPositiveButton(R.string.diag_export_copy) { _, _ ->
                                copyDiagText(report, R.string.diag_export_copied)
                            }
                    } else {
                        dialogBuilder.setPositiveButton(R.string.update_ok, null)
                    }
                    showWatchDialog(dialogBuilder.create())
                } else {
                    showWatchDialog(
                        watchDialogBuilder()
                            .setTitle(R.string.diag_uploaded_title)
                            .setMessage(getString(R.string.diag_uploaded_body, result.url))
                            .setNegativeButton(R.string.update_ok, null)
                            .setPositiveButton(R.string.diag_copy_link) { _, _ ->
                                copyDiagText(result.url, R.string.diag_export_copied)
                            }
                            .create(),
                    )
                }
            }.onFailure { err ->
                // 仅展示中文提示，不把英文服务端正文 / 通道细节甩给用户
                val message = when (err) {
                    is DiagUploader.UploadFailedException -> err.message
                        ?: getString(R.string.diag_upload_failed)
                    else -> getString(R.string.diag_upload_failed)
                }
                Toast.makeText(this@SettingsActivity, message, Toast.LENGTH_LONG).show()
            }
        }
    }

    /** 服务端日志用户无法取回，提供本地取回途径：复制文本 / 生成链接 / 分享文件。 */
    private fun exportDiagnostics() {
        val options = listOf(
            getString(R.string.diag_export_copy),
            getString(R.string.diag_export_link),
            getString(R.string.diag_export_share),
        )
        showChoiceDialog(R.string.export_diagnostics, options, 0) { index ->
            when (index) {
                0 -> exportDiagnosticsCopy()
                1 -> exportDiagnosticsLink()
                2 -> exportDiagnosticsShareFile()
            }
        }
    }

    private suspend fun buildDiagnosticsReport(reason: String): String =
        withContext(Dispatchers.IO) {
            PlayerDiagLog.buildReport(this@SettingsActivity, reason)
        }

    private fun copyDiagText(text: String, toastRes: Int) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("diagnostics", text))
        Toast.makeText(this, toastRes, Toast.LENGTH_LONG).show()
    }

    private fun exportDiagnosticsCopy() {
        lifecycleScope.launch {
            val report = runCatching { buildDiagnosticsReport("manual_export") }.getOrNull()
            if (report.isNullOrBlank()) {
                toast(getString(R.string.diag_export_failed))
                return@launch
            }
            copyDiagText(report, R.string.diag_export_copied)
        }
    }

    private fun exportDiagnosticsLink() {
        Toast.makeText(this, R.string.diag_uploading, Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val report = runCatching { buildDiagnosticsReport("manual_export") }.getOrNull()
            if (report.isNullOrBlank()) {
                toast(getString(R.string.diag_export_failed))
                return@launch
            }
            val outcome = runCatching {
                withContext(Dispatchers.IO) { DiagUploader.uploadPaste(report) }
            }
            outcome.onSuccess { result ->
                showWatchDialog(
                    watchDialogBuilder()
                        .setTitle(R.string.diag_uploaded_title)
                        .setMessage(getString(R.string.diag_uploaded_body, result.url))
                        .setNegativeButton(R.string.update_ok, null)
                        .setPositiveButton(R.string.diag_copy_link) { _, _ ->
                            copyDiagText(result.url, R.string.diag_export_copied)
                        }
                        .create(),
                )
            }.onFailure {
                toast(getString(R.string.diag_export_link_failed))
            }
        }
    }

    private fun exportDiagnosticsShareFile() {
        lifecycleScope.launch {
            val report = runCatching { buildDiagnosticsReport("manual_export") }.getOrNull()
            if (report.isNullOrBlank()) {
                toast(getString(R.string.diag_export_failed))
                return@launch
            }
            val saved = runCatching {
                withContext(Dispatchers.IO) {
                    val dir = File(cacheDir, "diag-export").apply { mkdirs() }
                    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                    val file = File(dir, "短剧屋诊断日志-$stamp.txt")
                    file.writeText(report)
                    file
                }
            }.getOrNull()
            if (saved == null) {
                toast(getString(R.string.diag_export_failed))
                return@launch
            }
            runCatching {
                val uri = FileProvider.getUriForFile(
                    this@SettingsActivity,
                    "$packageName.fileprovider",
                    saved,
                )
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, getString(R.string.export_diagnostics))
                    putExtra(Intent.EXTRA_TEXT, report)
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(send, getString(R.string.diag_export_chooser)))
            }.onFailure {
                // 手表上可能没有可接收分享的 App，退回复制文本
                copyDiagText(report, R.string.diag_export_copied)
            }
        }
    }

    private fun showQualityDialog() {
        val options = SettingsStore.QUALITY_OPTIONS
        showChoiceDialog(R.string.max_quality, options.map(::qualityLabel), options.indexOf(currentQuality)) { index ->
            val chosen = options[index]
            if (chosen != currentQuality &&
                WatchDecodePolicy.needsAboveCapConfirm(this, chosen)
            ) {
                showWatchDialog(
                    watchDialogBuilder()
                        .setTitle(R.string.quality_above_cap_title)
                        .setMessage(
                            getString(
                                R.string.quality_above_cap_message,
                                WatchDecodePolicy.FRAGILE_DEFAULT_MAX_QUALITY,
                                chosen,
                            ),
                        )
                        .setPositiveButton(R.string.quality_above_cap_continue) { _, _ ->
                            PlayerDiagLog.i(
                                "settings quality above-cap confirmed user=${chosen}p " +
                                    "defaultCap=${WatchDecodePolicy.FRAGILE_DEFAULT_MAX_QUALITY}p",
                            )
                            commitMaxQuality(chosen)
                        }
                        .setNegativeButton(R.string.quality_above_cap_cancel, null)
                        .create(),
                )
            } else {
                commitMaxQuality(chosen)
            }
        }
    }

    private fun commitMaxQuality(height: Int) {
        lifecycleScope.launch {
            currentQuality = SettingsStore.normalizeQuality(height)
            container.settings.setMaxQuality(currentQuality)
            refreshPlaybackLabels()
        }
    }

    private fun showKernelDialog() {
        val options = PlayerKernel.entries
        val labels = options.map { getText(kernelLabel(it)) }
        showChoiceDialog(R.string.player_kernel_label, labels, options.indexOf(currentKernel)) { index ->
            lifecycleScope.launch {
                currentKernel = options[index]
                container.settings.setPlayerKernel(currentKernel)
                refreshPlaybackLabels()
            }
        }
    }

    private fun showDecodeDialog() {
        val options = DecodePath.entries
        val labels = options.map { getText(decodeLabel(it)) }
        showChoiceDialog(R.string.decode_path_label, labels, options.indexOf(currentDecode)) { index ->
            lifecycleScope.launch {
                currentDecode = options[index]
                container.settings.setDecodePath(currentDecode)
                refreshPlaybackLabels()
            }
        }
    }

    private fun showPlaybackRouteDialog() {
        val options = PlaybackRoutePreference.entries
        val labels = options.map { getText(playbackRouteLabel(it)) }
        showChoiceDialog(R.string.playback_route_label, labels, options.indexOf(currentRoute)) { index ->
            lifecycleScope.launch {
                currentRoute = options[index]
                container.settings.setPlaybackRoute(currentRoute)
                refreshPlaybackRouteLabel()
            }
        }
    }

    private fun showPlaybackProxyDialog() {
        val pad = (12 * resources.displayMetrics.density).toInt()
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
        }
        val urlInput = EditText(this).apply {
            hint = getString(R.string.playback_proxy_url_hint)
            setText(currentProxyUrl)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setTextColor(getColor(R.color.text_primary))
            setHintTextColor(getColor(R.color.text_secondary))
        }
        val tokenInput = EditText(this).apply {
            hint = getString(R.string.playback_proxy_token_hint)
            setText(currentProxyToken)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setTextColor(getColor(R.color.text_primary))
            setHintTextColor(getColor(R.color.text_secondary))
        }
        column.addView(urlInput)
        column.addView(tokenInput)
        val dialog = watchDialogBuilder()
            .setTitle(R.string.playback_proxy_label)
            .setView(column)
            .setNegativeButton(R.string.update_cancel, null)
            .setNeutralButton(R.string.playback_proxy_clear) { _, _ ->
                lifecycleScope.launch {
                    currentProxyUrl = ""
                    currentProxyToken = ""
                    container.settings.setPlaybackProxyUrl("")
                    container.settings.setPlaybackProxyToken("")
                    refreshPlaybackProxyLabel()
                    Toast.makeText(this@SettingsActivity, R.string.playback_proxy_saved, Toast.LENGTH_SHORT).show()
                }
            }
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val rawUrl = urlInput.text?.toString().orEmpty()
                val token = tokenInput.text?.toString().orEmpty()
                val normalized = SettingsStore.normalizeProxyUrl(rawUrl)
                if (rawUrl.isNotBlank() && normalized.isEmpty()) {
                    Toast.makeText(this, R.string.playback_proxy_invalid, Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                lifecycleScope.launch {
                    currentProxyUrl = normalized
                    currentProxyToken = token.trim()
                    container.settings.setPlaybackProxyUrl(normalized)
                    container.settings.setPlaybackProxyToken(currentProxyToken)
                    refreshPlaybackProxyLabel()
                    Toast.makeText(this@SettingsActivity, R.string.playback_proxy_saved, Toast.LENGTH_SHORT).show()
                }
            }
            .create()
        showWatchDialog(dialog)
    }

    private fun showChoiceDialog(
        title: Int,
        options: List<CharSequence>,
        checked: Int,
        onSelect: (Int) -> Unit,
    ) {
        val textColor = getColor(R.color.text_primary)
        // The default single-choice row may use a light theme even on our dark dialog.
        fun lightLabel(label: CharSequence): CharSequence = buildSpannedString {
            color(textColor) { append(label) }
        }
        val dialog = watchDialogBuilder()
            .setTitle(lightLabel(getText(title)))
            .setSingleChoiceItems(options.map(::lightLabel).toTypedArray(), checked) { chooser, index ->
                chooser.dismiss()
                onSelect(index)
            }
            .setNegativeButton(R.string.update_cancel, null)
            .create()
        showWatchDialog(dialog)
    }

    private fun refreshPlaybackRouteLabel() {
        binding.playbackRouteStatus.setText(playbackRouteLabel(currentRoute))
    }

    private fun refreshPlaybackProxyLabel() {
        binding.playbackProxyStatus.text = if (currentProxyUrl.isEmpty()) {
            getString(R.string.playback_proxy_off)
        } else {
            runCatching { URI(currentProxyUrl).host }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: currentProxyUrl.take(18)
        }
    }

    private fun playbackRouteLabel(route: PlaybackRoutePreference): Int = when (route) {
        PlaybackRoutePreference.AUTO -> R.string.playback_route_auto
        PlaybackRoutePreference.PRIMARY -> R.string.playback_route_primary
        PlaybackRoutePreference.PRIMARY_A -> R.string.playback_route_primary_a
        PlaybackRoutePreference.PRIMARY_HL -> R.string.playback_route_primary_hl
        PlaybackRoutePreference.PRIMARY_LF -> R.string.playback_route_primary_lf
        PlaybackRoutePreference.VIDEO_MODEL -> R.string.playback_route_video_model
        PlaybackRoutePreference.VIDEO_TAB -> R.string.playback_route_video_tab
        PlaybackRoutePreference.PRELOAD -> R.string.playback_route_preload
    }

    private fun refreshVideoCacheUi() {
        val summary = container.videoCache.spaceSummary()
        binding.videoCacheUsage.text = getString(
            R.string.video_cache_usage,
            summary.usedLabel.replace(' ', '\u00A0'),
            summary.budgetLabel.replace(' ', '\u00A0'),
        )
    }

    private fun refreshPlaybackLabels() {
        binding.qualityStatus.text = qualityLabel(currentQuality)
        binding.kernelStatus.setText(kernelLabel(currentKernel))
        binding.decodeStatus.setText(decodeLabel(currentDecode))
    }

    private fun refreshDanmakuLabels() {
        binding.danmakuAreaStatus.setText(danmakuAreaLabel(currentDanmakuArea))
        binding.danmakuOpacityStatus.text = SettingsStore.formatDanmakuOpacity(currentDanmakuOpacity)
        binding.danmakuTextScaleStatus.text = SettingsStore.formatDanmakuTextScale(currentDanmakuTextScale)
        binding.danmakuSpeedStatus.text = SettingsStore.formatDanmakuSpeed(currentDanmakuSpeed)
        refreshDanmakuDetailEnabled()
    }

    private fun refreshDanmakuDetailEnabled() {
        val on = currentDanmakuEnabled
        binding.danmakuAreaButton.isEnabled = on
        binding.danmakuOpacityButton.isEnabled = on
        binding.danmakuTextScaleButton.isEnabled = on
        binding.danmakuSpeedButton.isEnabled = on
        binding.danmakuMergeSwitch.isEnabled = on
        binding.danmakuAreaButton.alpha = if (on) 1f else 0.45f
        binding.danmakuOpacityButton.alpha = if (on) 1f else 0.45f
        binding.danmakuTextScaleButton.alpha = if (on) 1f else 0.45f
        binding.danmakuSpeedButton.alpha = if (on) 1f else 0.45f
    }

    private fun showDanmakuAreaDialog() {
        val options = listOf(DanmakuArea.SINGLE, DanmakuArea.TOP, DanmakuArea.FULL)
        val labels = options.map { getString(danmakuAreaLabel(it)) }
        showChoiceDialog(R.string.danmaku_area, labels, options.indexOf(currentDanmakuArea).coerceAtLeast(0)) { index ->
            lifecycleScope.launch {
                currentDanmakuArea = options[index]
                container.settings.setDanmakuArea(currentDanmakuArea)
                refreshDanmakuLabels()
            }
        }
    }

    private fun showDanmakuOpacityDialog() {
        val options = SettingsStore.DANMAKU_OPACITY_OPTIONS
        val labels = options.map { SettingsStore.formatDanmakuOpacity(it) }
        val checked = options.indexOf(SettingsStore.normalizeDanmakuOpacity(currentDanmakuOpacity)).coerceAtLeast(0)
        showChoiceDialog(R.string.danmaku_opacity, labels, checked) { index ->
            lifecycleScope.launch {
                currentDanmakuOpacity = options[index]
                container.settings.setDanmakuOpacity(currentDanmakuOpacity)
                refreshDanmakuLabels()
            }
        }
    }

    private fun showDanmakuTextScaleDialog() {
        val options = SettingsStore.DANMAKU_TEXT_SCALE_OPTIONS
        val labels = options.map { SettingsStore.formatDanmakuTextScale(it) }
        val checked = options.indexOf(SettingsStore.normalizeDanmakuTextScale(currentDanmakuTextScale)).coerceAtLeast(0)
        showChoiceDialog(R.string.danmaku_text_scale, labels, checked) { index ->
            lifecycleScope.launch {
                currentDanmakuTextScale = options[index]
                container.settings.setDanmakuTextScale(currentDanmakuTextScale)
                refreshDanmakuLabels()
            }
        }
    }

    private fun showDanmakuSpeedDialog() {
        val options = SettingsStore.DANMAKU_SPEED_OPTIONS
        val labels = options.map { SettingsStore.formatDanmakuSpeed(it) }
        val checked = options.indexOf(SettingsStore.normalizeDanmakuSpeed(currentDanmakuSpeed)).coerceAtLeast(0)
        showChoiceDialog(R.string.danmaku_speed, labels, checked) { index ->
            lifecycleScope.launch {
                currentDanmakuSpeed = options[index]
                container.settings.setDanmakuSpeed(currentDanmakuSpeed)
                refreshDanmakuLabels()
            }
        }
    }

    private fun danmakuAreaLabel(area: DanmakuArea): Int = when (area) {
        DanmakuArea.SINGLE -> R.string.danmaku_area_single
        DanmakuArea.TOP -> R.string.danmaku_area_top
        DanmakuArea.FULL -> R.string.danmaku_area_full
        DanmakuArea.OFF -> R.string.danmaku_off
    }

    private fun qualityLabel(height: Int): String = getString(R.string.setting_quality_status, height)

    private fun kernelLabel(kernel: PlayerKernel): Int = when (kernel) {
        PlayerKernel.AUTO -> R.string.setting_kernel_status_auto
        PlayerKernel.MEDIA3 -> R.string.setting_kernel_status_media3
        PlayerKernel.IJK -> R.string.setting_kernel_status_ijk
    }

    private fun decodeLabel(path: DecodePath): Int = when (path) {
        DecodePath.AUTO -> R.string.setting_decode_status_auto
        DecodePath.HARDWARE -> R.string.setting_decode_status_hw
        DecodePath.SOFTWARE -> R.string.setting_decode_status_sw
    }

    companion object {
        /** 从「我的」页更新卡片进来时自动触发一次检查。 */
        const val EXTRA_CHECK_UPDATE = "check_update"
        /** 从下载通知点击回来时，恢复展示下载进度 / 安装提示。 */
        const val EXTRA_RESUME_UPDATE = "resume_update"
    }

}
