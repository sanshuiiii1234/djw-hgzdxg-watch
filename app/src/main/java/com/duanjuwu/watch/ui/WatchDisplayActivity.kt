package com.duanjuwu.watch.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.duanjuwu.watch.HongguoWatchApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

abstract class WatchDisplayActivity : AppCompatActivity() {
    private lateinit var appliedDisplay: WatchDisplaySettings
    protected open val useCustomDisplaySize: Boolean = true

    /** 是否在手机竖屏按手表版式居中限宽；播放页要整屏铺满，覆写为 false。 */
    protected open val limitContentWidth: Boolean = true

    private var enterKind: PageAnim.Kind? = null
    private var enterPrepared = false
    private var enterPlayed = false
    private var enterReleased = true
    private var enterResumed = false
    private var firstDrawDone = false
    private var exitStarted = false
    private var exitDone = false

    override fun attachBaseContext(newBase: Context) {
        // 显示偏好文件异常时退回默认值，不能让所有页面在 attach 阶段起不来。
        appliedDisplay = runCatching { WatchDisplaySettings.load(newBase) }.getOrDefault(WatchDisplaySettings())
        PageAnim.transitionsEnabled = appliedDisplay.transitions
        super.attachBaseContext(if (useCustomDisplaySize) appliedDisplay.withDisplayResources(newBase) else newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WatchUi.applyOrientation(this)
        if (DeviceFormDetector.isWearOs(this)) {
            WearAmbient.install(
                this,
                object : WearAmbient.Callback {
                    override fun onEnterAmbient() = onAmbientEntered()
                    override fun onExitAmbient() = onAmbientExited()
                },
            )
        }
    }

    /** 进入 AOD：子类隐藏动态内容；默认无操作。 */
    protected open fun onAmbientEntered() = Unit

    /** 退出 AOD：子类恢复内容；默认无操作。 */
    protected open fun onAmbientExited() = Unit

    override fun onContentChanged() {
        super.onContentChanged()
        PageAnim.ensureOpaque(this)
        // 手机竖屏限宽居中；手表保持全宽。必须在 setContentView 之后，故放这里。
        (findViewById<android.view.View>(android.R.id.content) as? android.view.ViewGroup)
            ?.getChildAt(0)?.let { root ->
            WatchUi.applyContentWidth(this, root, restrict = limitContentWidth)
        }
        applyPersonalLook()
        tryPrepareEnter()
    }

    /**
     * 全局注入个性化外观：照片背景 + 玻璃质感描边字。
     * 所有继承本基类的页面（15 个）都会走这里，一处覆盖全局。
     * 关闭背景时恢复默认主题背景并还原文字描边，做到可逆。
     *
     * 2.22.2-beta：改为**先同步应用缓存**（[PersonalLookCache]），首帧就带照片与玻璃；
     * 缓存未预热（进程刚起）时才退回异步读盘。这样页面转场期间不会「先黑几帧再出玻璃」。
     */
    protected fun applyPersonalLook() {
        val cached = PersonalLookCache.snapshot()
        if (cached != null) {
            applyLookSnapshot(cached)
            return
        }
        lifecycleScope.launch {
            val settings = (application as? HongguoWatchApp)?.container?.settings ?: return@launch
            // 外观缓存预热涉及读盘/解码/模糊，任何异常都只能退回原生外观，
            // 绝不能从页面启动协程里抛出把 App 整个打崩（否则本地文件一坏就进不去）。
            runCatching {
                PersonalLookCache.warm(this@WatchDisplayActivity, settings)
                PersonalLookCache.snapshot()?.let { applyLookSnapshot(it) }
            }
        }
    }

    /**
     * 已落地过的外观快照。onContentChanged 与 onResume 会各调一次 [applyPersonalLook]，
     * 首次进入时快照完全相同，重复执行会把整棵视图树的前景遍历与玻璃挂载做两遍，
     * 大屏上正好卡在进入转场开头；快照未变时直接跳过。
     */
    private var appliedLook: PersonalLookCache.Snapshot? = null

    /** 按快照落地外观：全局风格 → 照片背景 → 分组卡片玻璃 → 前景描边字 / 白色半透明前景。 */
    private fun applyLookSnapshot(snapshot: PersonalLookCache.Snapshot) {
        if (snapshot == appliedLook) return
        PersonalGlassMode.style = snapshot.style
        PersonalGlassMode.liveEnabled = snapshot.live
        PersonalGlassMode.blurStrength = snapshot.blurStrength.coerceIn(0f, 1f)
        // 兜底：快照声明有照片却没解码出 bitmap（任何缓存/时序不一致）时同步补解码，
        // 保证返回页面首帧就铺上照片，而不是纯黑（用户反馈「背景没改好」）。
        val bitmap = snapshot.bitmap ?: if (snapshot.wantsPhoto) PersonalLookCache.ensureBitmap(this) else null
        appliedLook = if (bitmap === snapshot.bitmap) snapshot else snapshot.copy(bitmap = bitmap)
        PersonalGlassMode.photoBackgroundActive = bitmap != null
        PersonalBackgroundLayer.install(this, bitmap)
        // 分组卡片（设置类页面统一用 bg_setting_block）跟随风格：玻璃风格挂通透玻璃，原生还原。
        // 放在 install 之后，避免被背景层覆盖。
        applyGlassBlocks()
        // 白色半透明前景：只要是玻璃风格就生效（不再要求必须选照片）。
        // 描边字仍由「玻璃描边字」开关 + 是否有照片决定。
        PersonalBackgroundLayer.applyForegroundWhenReady(
            this,
            enabled = bitmap != null && snapshot.glassForeground,
            strength = 1f,
            frosted = snapshot.glassEnabled && frostedForeground,
            whiteFeedback = snapshot.glassEnabled,
        )
    }

    /**
     * 页面里「控件类小背景」（金黄/深灰实心块）是否也跟着换成玻璃。
     *
     * 默认 true：播放大圆、选集格、清晰度档、搜索按钮等各自透出背景。
     * 主设置页覆写为 false —— 那里控件本来就长在一整块分组卡片玻璃上，
     * 再让每个控件各自变成一小块玻璃会显得碎（用户反馈「不要很多个玻璃控件凑在一块」）。
     */
    protected open val glassAccentBlocks: Boolean = true

    /**
     * 页面文字/图标是否统一成白色半透明。
     *
     * 默认 true。主设置页覆写为 false —— 保持原生纯白/纯灰层级与金黄开关，
     * 文字直接压在整块卡片玻璃上即可，不需要再降透明度。
     */
    protected open val frostedForeground: Boolean = true

    /**
     * 页面是否只给「标记过的分组卡片」挂玻璃。
     *
     * 默认 false：按背景色值推断（账号统计块、更新面板等都能覆盖到）。
     * 主设置页覆写为 true —— 用户反馈「分的玻璃太多了，取消单独的小块玻璃，
     * 只保留囊括所有控件的大块平滑玻璃」，分组内的行不再各自变成一小块玻璃。
     */
    protected open val glassMarkedBlocksOnly: Boolean = false

    /**
     * 这些 id 的 View（及其子树）**不**参与「金黄/深灰实心块 → 玻璃」的整体替换。
     *
     * 默认空集。首页覆写为底栏 4 个 Tab —— 它们长在已经是一整块玻璃的 tabBar 上，
     * 选中胶囊再单独变成一块玻璃会显得碎（用户反馈「最下方胶囊取消独立玻璃，
     * 保留一整块玻璃」）。
     */
    protected open val glassAccentExcludeIds: Set<Int> = emptySet()

    /**
     * 玻璃挂载完成后的钩子（每次 [applyGlassBlocks] 跑完都会调）。
     *
     * 默认无操作。子类用它给「需要真液态玻璃、而不是强调块玻璃」的控件单独挂玻璃
     * （如账号页「同步到本机」按钮）。
     */
    protected open fun onGlassApplied() = Unit

    /**
     * 2.22.14-beta：祖先已经是整块玻璃时，后代是否不再各自成块。
     *
     * 默认 true —— 用户反馈「取消所有的相连小玻璃块，换成大的一整块」。
     * 播放页覆写为 false：顶栏圆角按钮、选集网格、清晰度档位仍各自成块（用户明确
     * 要求「播放页不动」）。
     */
    protected open val mergeGlassBlocks: Boolean = true

    /**
     * 页面里所有「卡片/面板类」实心背景跟随当前风格挂玻璃。
     * 卡片背景多写在 style 里、没有 id，逐个绑定太碎，交给遍历按背景资源统一处理。
     *
     * 2.22.4-beta：从只覆盖 `bg_setting_block` 扩到全局常见面板背景——
     * 账号页统计块（bg_stat_tile）、更新页/评论区面板（bg_panel）、二维码面板（bg_qr_panel）等，
     * 解决用户反馈的「玻璃未能全覆盖」。控件类小背景（按钮/chip/角标）不改，保持可点击反馈。
     */
    protected fun applyGlassBlocks() {
        val root = (findViewById<android.view.View>(android.R.id.content) as? android.view.ViewGroup)
            ?.getChildAt(0) ?: return
        if (glassMarkedBlocksOnly) {
            // 只认显式标记的分组卡片，其余已挂的玻璃一律还原成原生背景。
            root.applyGlassToMarkedBlocks(
                listOf(
                    com.duanjuwu.watch.R.drawable.bg_setting_block,
                    com.duanjuwu.watch.R.drawable.bg_panel,
                    com.duanjuwu.watch.R.drawable.bg_stat_tile,
                    com.duanjuwu.watch.R.drawable.bg_qr_panel,
                ),
                10f,
            )
            onGlassApplied()
            return
        }
        root.applyGlassToBlocks(
            listOf(
                com.duanjuwu.watch.R.drawable.bg_setting_block,
                com.duanjuwu.watch.R.drawable.bg_panel,
                com.duanjuwu.watch.R.drawable.bg_stat_tile,
                com.duanjuwu.watch.R.drawable.bg_qr_panel,
            ),
            10f,
            mergeInside = mergeGlassBlocks,
        )
        // 2.22.9-beta：全局金黄/深灰「实心强调块」整体替换为半透明白玻璃。
        // 用户反馈两轮「黄色没变白、页面没玻璃」的根因就是这些块是实心 selector / Button tint，
        // 之前的 tint 叠加与文字染色都碰不到它们。这里在基类统一覆盖所有 15 个页面：
        // 播放大圆、立即播放、搜索按钮、选集格、清晰度/倍速档、筛选确认等全部透出背景。
        //
        // 2.22.11-beta：主设置页通过 [glassAccentBlocks] 关掉这一层——它的控件本就长在
        // 一整块分组卡片玻璃上，各自再变玻璃会显得碎。
        if (glassAccentBlocks) {
            root.applyGlassChips(
                GLASS_ACCENT_RESOURCES,
                10f,
                glassAccentExcludeIds,
                mergeInside = mergeGlassBlocks,
            )
        }
        // 2.22.14-beta：兜底合并——子类自己调 applyGlassStyle 挂的玻璃也一并收进祖先大块。
        if (mergeGlassBlocks) {
            root.mergeGlassIntoAncestors()
        }
        onGlassApplied()
    }

    companion object {
        /** 需要在玻璃风格下整体替换为半透明白玻璃的金黄/深灰实心块资源。 */
        private val GLASS_ACCENT_RESOURCES = listOf(
            com.duanjuwu.watch.R.drawable.bg_play_accent,
            com.duanjuwu.watch.R.drawable.bg_play_now,
            com.duanjuwu.watch.R.drawable.bg_quality_chip,
            com.duanjuwu.watch.R.drawable.bg_episode_cell,
            com.duanjuwu.watch.R.drawable.bg_episode_download_selected,
            com.duanjuwu.watch.R.drawable.bg_favorite_action,
            com.duanjuwu.watch.R.drawable.bg_episode_cached,
            com.duanjuwu.watch.R.drawable.bg_control_button,
            com.duanjuwu.watch.R.drawable.bg_lock_chip,
            com.duanjuwu.watch.R.drawable.bg_swipe_cta,
            com.duanjuwu.watch.R.drawable.bg_history_filter_confirm,
            com.duanjuwu.watch.R.drawable.bg_history_filter_chip,
            com.duanjuwu.watch.R.drawable.bg_detail_tag,
            com.duanjuwu.watch.R.drawable.bg_top_tab_active,
            com.duanjuwu.watch.R.drawable.bg_banner_dot,
            com.duanjuwu.watch.R.drawable.bg_hot_rank,
            com.duanjuwu.watch.R.drawable.bg_update_badge,
        )
    }

    override fun onResume() {
        super.onResume()
        GlassTicker.setForeground(true)
        enterResumed = true
        // 从个性化设置返回时即时刷新背景/描边（onContentChanged 只在首次 setContentView 走）。
        applyPersonalLook()
        tryPrepareEnter()
        if (enterPlayed) {
            // 从下级页面返回：撤销进入下级时施加的压暗
            PageAnim.popIn(this)
        } else if (enterKind == null) {
            // 未准备转场（关闭过渡效果 / 非动画页）
            if (enterReleased) enterPlayed = true
        } else if (enterReleased) {
            schedulePlayEnterWhenDrawn()
        }
    }

    override fun onPause() {
        // 退后台：玻璃流光整体停摆，省电也避免后台空跑帧回调。
        GlassTicker.setForeground(false)
        enterResumed = false
        super.onPause()
    }

    /**
     * 暂缓进入转场，等子类把首帧内容（数值/开关等）填完再调用 [releaseEnterAnimation]。
     * 避免「整页滑到位时右侧文字还是空白，落定后才突然弹出」。
     * 在 content 仍停在屏幕外期间，下层旧页保持可见，不会露白。
     */
    protected fun deferEnterAnimation() {
        enterReleased = false
    }

    protected fun releaseEnterAnimation() {
        enterReleased = true
        if (enterResumed) schedulePlayEnterWhenDrawn()
    }

    /**
     * 等第一帧真正完成布局/预绘后再启动进入动画。
     *
     * 之前直接在 onResume 里播：此时窗口尚未 addView/完成首次遍历，首帧布局、玻璃挂载、
     * 背景预渲染都在动画计时内完成，手表上常出现「只见一帧半页，随后直接跳到终点」。
     * 先让内容以初始偏移完整预绘一帧（仍是透明屏外），下一帧起再按真实 vsync 推进位移。
     */
    private fun schedulePlayEnterWhenDrawn() {
        if (enterPlayed || enterKind == null) return
        if (firstDrawDone) {
            maybePlayEnter()
            return
        }
        val content = findViewById<View>(android.R.id.content) ?: return
        val vto = content.viewTreeObserver
        if (!vto.isAlive) return
        val listener = object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val observer = content.viewTreeObserver
                if (observer.isAlive) observer.removeOnPreDrawListener(this)
                firstDrawDone = true
                content.post { if (enterResumed) maybePlayEnter() }
                return true
            }
        }
        vto.addOnPreDrawListener(listener)
        // 确保即使此刻视图已静止，也会在下一次遍历触发 preDraw（否则动画可能一直不启动）。
        content.invalidate()
    }

    private fun maybePlayEnter() {
        if (enterPlayed || !enterResumed || !enterReleased) return
        val kind = enterKind
        if (kind == null) {
            enterPlayed = true
            return
        }
        if (!firstDrawDone) {
            schedulePlayEnterWhenDrawn()
            return
        }
        enterPlayed = true
        PageAnim.playEnter(this, kind)
    }

    override fun startActivity(intent: Intent) {
        val target = intent.component
        val animatable = target != null &&
            target.packageName == packageName &&
            PageAnim.canAnimateTarget(target.className)
        PageAnim.markOpen(if (animatable) target?.className else null)
        super.startActivity(intent)
        if (animatable) {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
            PageAnim.pushOut(this)
        }
    }

    override fun finish() {
        if (exitDone) {
            super.finish()
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
            return
        }
        if (exitStarted) return
        if (!PageAnim.canAnimate(this)) {
            super.finish()
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
            return
        }
        exitStarted = true
        PageAnim.playExit(this) { finishNow() }
    }

    private fun finishNow() {
        if (exitDone || isDestroyed) return
        exitDone = true
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    private fun tryPrepareEnter() {
        if (enterPrepared || enterPlayed) return
        val kind = PageAnim.peekPending() ?: return
        if (!PageAnim.canAnimate(this) || !PageAnim.transitionsEnabled) {
            PageAnim.clearPending()
            return
        }
        if (PageAnim.prepareEnter(this, kind)) {
            PageAnim.clearPending()
            enterKind = kind
            enterPrepared = true
        }
    }

    protected fun recreateForDisplaySizeChange(): Boolean {
        val current = WatchDisplaySettings.load(this)
        if (current.scalePercent == appliedDisplay.scalePercent &&
            current.textPercent == appliedDisplay.textPercent
        ) return false
        recreate()
        return true
    }
}
