package com.duanjuwu.watch.ui

import android.app.Activity
import android.graphics.Color
import android.view.Choreographer
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import com.duanjuwu.watch.R
import java.lang.ref.WeakReference

/**
 * 应用内自绘页面转场。
 *
 * 为什么不用 overridePendingTransition / windowAnimationStyle：
 * 手表 ROM 普遍把动画时长缩放关到 0，系统窗口转场会直接变成"硬切"，
 * 代码里也拿不到中间帧。这里改为直接对 Activity 的 content 视图做属性动画，
 * 并用 Choreographer 自己计时，完全绕开系统动画开关。
 *
 * 效果：
 *  - 设置系：整页不透明地横向推入 / 推出，旧页压暗；
 *  - 账号与同步：由小放大淡入；
 *  - 退出为反向动作。
 *
 * 注意：横向转场全程保持 alpha = 1。
 * 一旦让页面半透明，两层页面的文字会叠在一起形成残影，
 * 收尾时最后一跳也更像"顿一下"。
 */
object PageAnim {

    private const val SCALE_TARGET = "com.duanjuwu.watch.ui.AccountSyncActivity"
    private const val DIM_TAG = "page_anim_dim"

    /**
     * 页面转场时长。
     *
     * 300ms 在手表上通常是 9 帧（30fps），一整屏横向位移摊到 9 帧、每帧 40dp+，
     * 会出现明显"跳格"；而且长时长会放大曲线尾段的迟滞。收到 230/190ms 后，
     * 帧数更集中、位移更连贯，退出也更快让位给下层页面。
     */
    private const val ENTER_MS = 230L
    private const val EXIT_MS = 190L
    private const val DIM_IN_MS = 200L
    private const val DIM_OUT_MS = 220L
    private const val DIM_ALPHA = 0.34f

    enum class Kind { SLIDE, SCALE }

    private var pending: Kind? = null
    private var dimmed: WeakReference<Activity>? = null
    /** 正在播放的转场数量；供背景/前景注入等重任务避让动画帧。 */
    private var animating = 0

    fun isAnimating(): Boolean = animating > 0

    /** 「显示与交互 → 过渡效果」的总开关，由各页面的 attachBaseContext 同步。 */
    var transitionsEnabled: Boolean = true

    fun kindOf(className: String?): Kind =
        if (className == SCALE_TARGET) Kind.SCALE else Kind.SLIDE

    fun markOpen(targetClassName: String?) {
        pending = targetClassName?.let { kindOf(it) }
    }

    /** 只读取，不消费：等真正准备好初始状态后再 [clearPending]。 */
    fun peekPending(): Kind? = pending

    fun clearPending() {
        pending = null
    }

    /** 启动页与首页由系统拉起，不做进入动画，避免冷启动闪一下。 */
    fun canAnimate(activity: Activity): Boolean = canAnimateTarget(activity.javaClass.name)

    fun canAnimateTarget(className: String?): Boolean =
        className != "com.duanjuwu.watch.ui.SplashActivity" &&
            className != "com.duanjuwu.watch.ui.MainActivity"

    /**
     * 半透明主题下内容区必须有底色，否则会直接看见下层页面。
     * 每个页面进来先兜一层，避免被非动画路径启动时出现"透明页"。
     */
    fun ensureOpaque(activity: Activity) {
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        if (content.background == null) {
            content.setBackgroundColor(ContextCompat.getColor(activity, R.color.bg))
        }
    }

    fun prepareEnter(activity: Activity, kind: Kind): Boolean {
        if (!transitionsEnabled) return false
        val content = contentOf(activity) ?: return false
        val width = screenWidth(activity)
        when (kind) {
            Kind.SLIDE -> {
                // 从屏幕右侧整页待命，第一帧就能看见"在屏幕外"
                content.translationX = width
                content.alpha = 1f
                content.scaleX = 1f
                content.scaleY = 1f
            }
            Kind.SCALE -> {
                content.translationX = 0f
                content.alpha = 0.15f
                content.scaleX = 0.86f
                content.scaleY = 0.86f
            }
        }
        return true
    }

    fun playEnter(activity: Activity, kind: Kind) {
        val content = contentOf(activity) ?: return
        if (!transitionsEnabled) {
            resetContent(content)
            return
        }
        val width = screenWidth(activity)
        // 整页位移/缩放期间把内容层缓存成 GPU 纹理：
        // 平板分辨率高，若每帧重新回放整页显示列表（整屏照片背景 + 多张玻璃卡片），
        // 230ms 里只能出几帧、看起来直接跳到终点；缓存后每帧只移动一张贴图。
        enableLayer(content)
        when (kind) {
            Kind.SLIDE -> animate(ENTER_MS, ::easeOut, { e ->
                content.translationX = width * (1f - e)
            }) { resetContent(content); clearLayer(content) }

            Kind.SCALE -> animate(ENTER_MS, ::easeOut, { e ->
                content.alpha = 0.15f + 0.85f * e
                val s = 0.86f + 0.14f * e
                content.scaleX = s
                content.scaleY = s
            }) { resetContent(content); clearLayer(content) }
        }
    }

    fun playExit(activity: Activity, onEnd: () -> Unit) {
        // 退出与下层页面的"回亮"同步开始，避免先滑出再变亮的割裂感
        dimmed?.get()?.let { popIn(it) }
        dimmed = null
        if (!transitionsEnabled) {
            onEnd()
            return
        }
        val content = contentOf(activity) ?: run { onEnd(); return }
        val width = screenWidth(activity)
        val kind = kindOf(activity.javaClass.name)
        enableLayer(content)
        when (kind) {
            Kind.SLIDE -> animate(EXIT_MS, ::easeIn, { e ->
                // 整页推到屏幕外：结束时已经看不见，窗口移除时不会"啪"一下消失
                content.translationX = width * e
            }) { clearLayer(content); onEnd() }

            Kind.SCALE -> animate(EXIT_MS, ::easeIn, { e ->
                content.alpha = 1f - e
                val s = 1f + 0.12f * e
                content.scaleX = s
                content.scaleY = s
            }) { clearLayer(content); onEnd() }
        }
    }

    /** 旧页在启动新页时轻微压暗，形成层次；返回时由 [popIn] 恢复。 */
    fun pushOut(activity: Activity) {
        if (!transitionsEnabled) return
        if (!canAnimate(activity)) return
        val dim = dimOf(activity) ?: return
        dimmed = WeakReference(activity)
        animate(DIM_IN_MS, ::easeOut, { e -> dim.alpha = DIM_ALPHA * e }) { }
    }

    fun popIn(activity: Activity) {
        val dim = findDim(activity) ?: return
        if (dim.alpha <= 0.01f) return
        val from = dim.alpha
        animate(DIM_OUT_MS, ::easeOut, { e -> dim.alpha = from * (1f - e) }) { dim.alpha = 0f }
    }

    private fun resetContent(content: View) {
        content.translationX = 0f
        content.alpha = 1f
        content.scaleX = 1f
        content.scaleY = 1f
    }

    private fun enableLayer(content: View) {
        if (content.isHardwareAccelerated && content.layerType != View.LAYER_TYPE_HARDWARE) {
            content.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        }
    }

    private fun clearLayer(content: View) {
        if (content.layerType == View.LAYER_TYPE_HARDWARE) {
            content.setLayerType(View.LAYER_TYPE_NONE, null)
        }
    }

    private fun contentOf(activity: Activity): ViewGroup? {
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return null
        // 窗口是半透明的，内容区必须自带不透明底色，否则会漏出下层页面。
        if (content.background == null) {
            content.setBackgroundColor(
                ContextCompat.getColor(activity, R.color.bg),
            )
        }
        return content
    }

    private fun dimOf(activity: Activity): View? {
        val content = contentOf(activity) ?: return null
        findDim(activity)?.let { return it }
        val dim = View(activity).apply {
            tag = DIM_TAG
            setBackgroundColor(Color.BLACK)
            alpha = 0f
            isClickable = false
            isFocusable = false
        }
        content.addView(
            dim,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        return dim
    }

    private fun findDim(activity: Activity): View? =
        activity.findViewById<ViewGroup>(android.R.id.content)?.findViewWithTag(DIM_TAG)

    private fun screenWidth(activity: Activity): Float =
        activity.resources.displayMetrics.widthPixels.toFloat()

    /**
     * 自驱帧动画：按真实时间推进，不受系统 animator_duration_scale 影响。
     *
     * 动画期间用 [GlassTicker.hold] 把玻璃流光暂停：转场本身要整页重绘，
     * 再叠上同屏玻璃卡片的逐帧重画会让手表掉帧（2.22.2-beta）。成对 release，
     * 任何结束路径（正常收尾 / 提前 return）都不会漏掉。
     */
    private fun animate(
        durationMs: Long,
        easing: (Float) -> Float,
        onUpdate: (Float) -> Unit,
        onEnd: () -> Unit,
    ) {
        // 起点取第一次真正回调的 vsync 时间，而不是注册时刻：
        // 窗口从 onResume 到上屏可能有几十毫秒，用注册时刻会让动画"从中间开始"，
        // 看起来就是很短的一段之后忽然停住。
        val durationNs = durationMs * 1_000_000f
        var startNs = -1L
        var ended = false
        var held = false
        animating++
        val callback = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (ended) return
                if (startNs < 0L) {
                    startNs = frameTimeNanos
                    GlassTicker.hold()
                    held = true
                }
                val raw = ((frameTimeNanos - startNs) / durationNs).coerceIn(0f, 1f)
                onUpdate(easing(raw))
                if (raw < 1f) {
                    Choreographer.getInstance().postFrameCallback(this)
                } else {
                    ended = true
                    if (held) {
                        held = false
                        GlassTicker.release()
                    }
                    if (animating > 0) animating--
                    onEnd()
                }
            }
        }
        Choreographer.getInstance().postFrameCallback(callback)
    }

    /**
     * 进入：起步快、收尾均匀。
     *
     * 早先用 `1-(1-p)^1.8`，最后 20% 时间只挪 3% 距离，观感是"滑到位后又蹭一下"；
     * 换成二次缓出后尾段仍然在匀速推进，落位更利索。
     */
    private fun easeOut(p: Float): Float {
        val q = 1f - p
        return 1f - q * q
    }

    /**
     * 退出：起步带一点速度、后段加速离场，
     * 比线性自然，也不会在最后一帧"刹住"。
     */
    private fun easeIn(p: Float): Float = p * (0.35f + 0.65f * p)
}
