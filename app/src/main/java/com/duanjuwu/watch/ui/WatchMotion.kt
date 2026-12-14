package com.duanjuwu.watch.ui

import android.view.Choreographer
import android.view.View
import java.util.WeakHashMap
import kotlin.math.pow

/**
 * 页内与弹层的缓动动画。
 *
 * 和 [PageAnim] 用同一套 Choreographer 自驱计时：
 * 手表 ROM 常把 animator_duration_scale 置 0，`View.animate()` / `ValueAnimator`
 * 会直接跳到终态（看起来就是硬切）。这里按真实帧时间推进，绕开系统缩放。
 *
 * 只做轻量属性（alpha / translation / scale），不触发布局，列表滚动时也安全。
 * 统一受「显示与交互 → 过渡效果」开关控制。
 */
object WatchMotion {

    /** 位移方向；[NONE] 表示原地淡入 / 淡出。 */
    enum class Slide { NONE, UP, DOWN, LEFT, RIGHT }

    private const val CONTENT_MS = 210L
    private const val SHEET_MS = 220L
    private const val SHEET_OUT_MS = 160L

    /**
     * 按压反馈手感参数，集中在这里调。
     *
     * 早期版本是「70ms 缩到 0.95 / 190ms 回弹」，两个问题叠在一起：
     *  - 手表多为 30fps，70ms 只有 2 帧，按下几乎是硬切；
     *  - 回弹用的 easeOutBack 前 40% 时间就走完 96% 行程，剩下 110ms 几乎不动，
     *    但曲线又把过冲摊平到 0.5% 肉眼看不出——观感就是「弹完了还黏着一截」，
     *    也就是用户说的「回弹卡卡的」。
     *
     * 现在收敛为「按下略慢一点、幅度更克制；抬起更快、曲线匀速收尾」：
     * 总时长从 260ms 降到 210ms，且没有任何一段是「动完还挂着」。
     */
    private const val PRESS_MS = 90L
    private const val PRESS_SCALE = 0.96f
    private const val RELEASE_MS = 120L
    /** 列表滚动 / 手势取消：只求尽快收回，不做任何弹性。 */
    private const val RELEASE_QUICK_MS = 80L
    private const val BUMP_MS = 150L

    /** 同一视图上只保留一个动画，新动画接手时先把旧动画落到终态。 */
    private class Runner {
        var finished = false
        var finish: () -> Unit = {}
    }

    private val runners = WeakHashMap<View, Runner>()

    fun enabled(): Boolean = PageAnim.transitionsEnabled

    /** 内容入场：按 [from] 方向位移 + 淡入。返回是否真的播放了动画。 */
    fun enter(
        view: View,
        from: Slide = Slide.UP,
        distanceDp: Float = 10f,
        durationMs: Long = CONTENT_MS,
        startAlpha: Float = 0f,
        delayMs: Long = 0L,
        onEnd: () -> Unit = {},
    ): Boolean {
        if (!enabled()) {
            settle(view)
            return false
        }
        val distance = distanceDp * view.resources.displayMetrics.density
        val (dx, dy) = offsetOf(from, distance)
        view.alpha = startAlpha
        view.translationX = dx
        view.translationY = dy
        start(view, durationMs, ::easeOut, { e ->
            view.alpha = startAlpha + (1f - startAlpha) * e
            view.translationX = dx * (1f - e)
            view.translationY = dy * (1f - e)
        }, delayMs = delayMs) {
            settle(view)
            onEnd()
        }
        return true
    }

    /** 内容退场；动画结束后再执行 [onEnd]（通常是置 GONE）。 */
    fun exit(
        view: View,
        to: Slide = Slide.DOWN,
        distanceDp: Float = 12f,
        durationMs: Long = SHEET_OUT_MS,
        endAlpha: Float = 0f,
        onEnd: () -> Unit = {},
    ) {
        if (!enabled()) {
            settle(view)
            onEnd()
            return
        }
        val distance = distanceDp * view.resources.displayMetrics.density
        val (dx, dy) = offsetOf(to, distance)
        val fromAlpha = if (view.alpha <= 0.01f) 1f else view.alpha
        start(view, durationMs, ::easeIn, { e ->
            view.alpha = fromAlpha + (endAlpha - fromAlpha) * e
            view.translationX = dx * e
            view.translationY = dy * e
        }) {
            settle(view)
            onEnd()
        }
    }

    /** 轻量淡入，用于遮罩、状态区这类不需要位移的层。 */
    fun fadeIn(
        view: View,
        durationMs: Long = 180L,
        startAlpha: Float = 0f,
        onEnd: () -> Unit = {},
    ) {
        if (!enabled()) {
            view.alpha = 1f
            onEnd()
            return
        }
        val from = startAlpha.coerceIn(0f, 1f)
        view.alpha = from
        start(view, durationMs, ::easeOut, { e ->
            view.alpha = from + (1f - from) * e
        }) {
            view.alpha = 1f
            onEnd()
        }
    }

    fun fadeOut(
        view: View,
        durationMs: Long = 150L,
        onEnd: () -> Unit = {},
    ) {
        if (!enabled()) {
            onEnd()
            return
        }
        val from = if (view.alpha <= 0.01f) 1f else view.alpha
        start(view, durationMs, ::easeIn, { e ->
            view.alpha = from * (1f - e)
        }) {
            view.alpha = 1f
            onEnd()
        }
    }

    /** 弹窗 / 卡片：从略小放大并淡入，收尾不做过冲。 */
    fun popIn(
        view: View,
        fromScale: Float = 0.94f,
        durationMs: Long = 190L,
        onEnd: () -> Unit = {},
    ) {
        if (!enabled()) {
            settle(view)
            onEnd()
            return
        }
        view.alpha = 0f
        view.scaleX = fromScale
        view.scaleY = fromScale
        start(view, durationMs, ::easeOut, { e ->
            view.alpha = e
            val s = fromScale + (1f - fromScale) * e
            view.scaleX = s
            view.scaleY = s
        }) {
            settle(view)
            onEnd()
        }
    }

    /** 选中态反馈：只做缩放弹一下，不动透明度（用于底部 Tab、分段控件）。 */
    fun bump(view: View, fromScale: Float = 0.9f, durationMs: Long = BUMP_MS) {
        if (!enabled()) return
        val s0 = fromScale.coerceAtMost(1f)
        view.scaleX = s0
        view.scaleY = s0
        // 过冲曲线：弹到略大于 1 再收回，比单调收敛更有"选中"的干脆手感
        start(view, durationMs, ::easeOutBack, { e ->
            val s = s0 + (1f - s0) * e
            view.scaleX = s
            view.scaleY = s
        }, end = { view.scaleX = 1f; view.scaleY = 1f })
    }

    /**
     * 按下：轻微缩一下；配合 [release] 使用，不改透明度。
     *
     * 起点直接取视图当前的真实缩放，**不做硬归位**：
     * 上一次回弹还没跑完就又按下时，若先把 scale 强设成 1f，会在同一帧里
     * 从 0.97 跳到 1.0 再缩回、肉眼就是「抖一下」。只有明显异常的残留
     * （列表复用、被外力打断后卡在很奇怪的尺寸）才强制归位兜底。
     */
    fun press(
        view: View,
        toScale: Float = PRESS_SCALE,
        durationMs: Long = PRESS_MS,
    ) {
        if (!enabled()) return
        var s0 = view.scaleX
        if (s0 < 0.9f || s0 > 1.05f) {
            s0 = 1f
            view.scaleX = 1f
            view.scaleY = 1f
        }
        start(view, durationMs, ::easeOutQuad, { e ->
            val s = s0 + (toScale - s0) * e
            view.scaleX = s
            view.scaleY = s
        }, end = {})
    }

    /**
     * 松开 / 取消：弹回原尺寸。
     *
     * 注意：手指快速划过时，DOWN 与 CANCEL/UP 可能间隔不到一帧，
     * 此时 [press] 的缩放动画还没跑第一帧，scaleX 仍是 1f。
     * 若直接读 scaleX 并 early-return，press 会在随后把 view 停在 0.96 且再无人回弹
     * ——这就是「手指划过卡片后一直缩着不回弹」的根因。
     * 因此必须先接手并收尾该视图上未完成的动画，让 scale 落到 press 的终态，
     * 再从真实终态启动回弹。
     *
     * [durationMs] 默认 [RELEASE_MS]（抬手）；列表滚动这类「取消」场景传
     * [RELEASE_QUICK_MS]，短促收回，避免滚动时卡片还在慢慢缩放。
     */
    fun release(view: View, durationMs: Long = RELEASE_MS) {
        if (!enabled()) {
            view.scaleX = 1f
            view.scaleY = 1f
            return
        }
        // 先收尾 press（或其他）尚未跑完的动画：finish() 会把属性推到该动画终态。
        runners.remove(view)?.let { old ->
            if (!old.finished) {
                old.finished = true
                old.finish()
            }
        }
        val s0 = view.scaleX.coerceIn(0.85f, 1.02f)
        // 已经在 1f 附近就没有回弹可做，省掉一次空转的帧回调
        if (s0 >= 0.999f) {
            view.scaleX = 1f
            view.scaleY = 1f
            return
        }
        // 匀速收尾（easeOutQuad）：没有"先冲到位再慢慢蹭"的尾滞，
        // 120ms 内一鼓作气回到 1，抬手就有"咔"落定的感觉。
        start(view, durationMs, ::easeOutQuad, { e ->
            val s = s0 + (1f - s0) * e
            view.scaleX = s
            view.scaleY = s
        }, end = { view.scaleX = 1f; view.scaleY = 1f })
    }

    /** 手势取消（滚动列表等）：最短时长收回，不留缩放尾巴。 */
    fun releaseQuick(view: View) = release(view, RELEASE_QUICK_MS)

    /**
     * 一组视图依次浮现（列表首屏 / 设置项 / 卡片网格）。
     * 限制最多 [max] 个、间隔 [stepMs]，避免长列表下面几百项一起排帧。
     */
    fun staggerEnter(
        views: List<View>,
        from: Slide = Slide.UP,
        distanceDp: Float = 8f,
        durationMs: Long = 210L,
        startAlpha: Float = 0.3f,
        stepMs: Long = 26L,
        max: Int = 8,
    ) {
        if (!enabled()) {
            views.forEach(::settle)
            return
        }
        views.take(max).forEachIndexed { i, v ->
            enter(v, from = from, distanceDp = distanceDp,
                durationMs = durationMs, startAlpha = startAlpha, delayMs = i * stepMs)
        }
    }

    /** 立即落到"完全显示"的静止状态。 */
    fun settle(view: View) {
        runners.remove(view)?.let { it.finished = true }
        view.alpha = 1f
        view.translationX = 0f
        view.translationY = 0f
        view.scaleX = 1f
        view.scaleY = 1f
    }

    /** 取消该视图上尚未结束的动画，不再回调收尾。 */
    fun cancel(view: View) {
        runners.remove(view)?.let { it.finished = true }
    }

    fun sheetEnterDuration(): Long = SHEET_MS

    private fun offsetOf(slide: Slide, distance: Float): Pair<Float, Float> = when (slide) {
        Slide.NONE -> 0f to 0f
        Slide.UP -> 0f to distance
        Slide.DOWN -> 0f to -distance
        Slide.LEFT -> distance to 0f
        Slide.RIGHT -> -distance to 0f
    }

    private fun start(
        view: View,
        durationMs: Long,
        easing: (Float) -> Float,
        update: (Float) -> Unit,
        delayMs: Long = 0L,
        end: () -> Unit,
    ) {
        // 接手同一视图上的旧动画：先让它收尾，避免两个回调抢同一组属性
        runners.remove(view)?.let { old ->
            if (!old.finished) {
                old.finished = true
                old.finish()
            }
        }
        val runner = Runner()
        runner.finish = {
            update(1f)
            end()
        }
        runners[view] = runner

        val durationNs = (durationMs.coerceAtLeast(1L)) * 1_000_000f
        val delayNs = delayMs.coerceAtLeast(0L) * 1_000_000L
        var startNs = -1L
        var fromNs = -1L
        val callback = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (runner.finished) return
                // 页面 / 弹窗已经关掉：直接落终态，别对脱离窗口的视图继续写属性
                if (!view.isAttachedToWindow) {
                    runners.remove(view)
                    runner.finished = true
                    runner.finish()
                    return
                }
                // 逐项浮现：延迟期间保持初始状态，只挂着等下一帧
                if (fromNs < 0L) fromNs = frameTimeNanos
                if (frameTimeNanos - fromNs < delayNs) {
                    Choreographer.getInstance().postFrameCallback(this)
                    return
                }
                if (startNs < 0L) startNs = frameTimeNanos
                val raw = ((frameTimeNanos - startNs) / durationNs).coerceIn(0f, 1f)
                update(easing(raw))
                if (raw < 1f) {
                    Choreographer.getInstance().postFrameCallback(this)
                } else {
                    // 结束即摘除：WeakHashMap 的 value 闭包持有 view，
                    // 留着会让 key 永远强可达，等于没弱引用。
                    runners.remove(view)
                    runner.finished = true
                    end()
                }
            }
        }
        Choreographer.getInstance().postFrameCallback(callback)
    }

    private fun easeOut(p: Float): Float = 1f - (1f - p).pow(1.8f)

    /**
     * 二次缓出：起步快、尾段均匀，没有高次幂那种「最后几十毫秒几乎不动」的尾滞。
     * 按压 / 回弹这类要"立刻跟手"的短动效用它。
     */
    private fun easeOutQuad(p: Float): Float {
        val q = 1f - p
        return 1f - q * q
    }

    private fun easeIn(p: Float): Float = p * (0.35f + 0.65f * p)

    /**
     * 轻微过冲的缓出：末尾越过终态约 8% 再回落。
     * 只用于 bump / release 这类"弹一下"的反馈，位移入场仍需单调收敛以免晃。
     */
    private fun easeOutBack(p: Float): Float {
        val c1 = 1.2f
        val c3 = c1 + 1f
        val t = p - 1f
        return 1f + c3 * t * t * t + c1 * t * t
    }
}

/**
 * 给可点击卡片挂"按下微缩、松手回弹"的触感反馈。
 *
 * - 返回 false 不拦截事件，原有点击 / 长按 / 滑动照常；横向或纵向拖动超过 touchSlop
 *   就当作滑动，先把缩放收回，避免列表滚动时卡片一直缩着。
 * - 幂等：同一视图重复挂载只会生效一次，避免列表复用 / 多次 bind 叠加 listener。
 * - 注意：调用方若随后再 setOnTouchListener（banner 横滑、播放器拖动），
 *   会覆盖本反馈；这类带自定义手势的控件不要调用本方法。
 * - 反馈只写缩放属性并返回 false，不消费事件、不改透明度，可与点击 / 长按共存。
 *
 * 时序细节（直接影响手感）：
 *  - DOWN 不做硬归位，交给 [WatchMotion.press] 从当前真实 scale 平滑过渡，
 *    连按时不会出现"先弹回 1 再缩下去"的抖动。
 *  - UP 是"点完了"，用正常时长回弹；CANCEL 与超 slop 的 MOVE 是"被滚动接管"，
 *    用最短时长收回，避免列表已经在滑了、卡片还在慢慢缩放。
 */
fun View.attachPressFeedback() {
    val tag = com.duanjuwu.watch.R.id.tag_press_feedback
    if (getTag(tag) != null) return
    setTag(tag, true)

    val slop = resources.displayMetrics.density * 10f
    var downX = 0f
    var downY = 0f
    var pressed = false
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                downX = e.rawX; downY = e.rawY
                pressed = true
                WatchMotion.press(v)
            }
            android.view.MotionEvent.ACTION_MOVE -> {
                if (pressed && (kotlin.math.abs(e.rawX - downX) > slop ||
                        kotlin.math.abs(e.rawY - downY) > slop)) {
                    pressed = false
                    WatchMotion.releaseQuick(v)
                }
            }
            android.view.MotionEvent.ACTION_UP -> {
                if (pressed) {
                    pressed = false
                    WatchMotion.release(v)
                }
            }
            android.view.MotionEvent.ACTION_CANCEL -> {
                if (pressed) {
                    pressed = false
                    WatchMotion.releaseQuick(v)
                }
            }
        }
        // 反馈只做属性动画，绝不消费事件
        false
    }
}
