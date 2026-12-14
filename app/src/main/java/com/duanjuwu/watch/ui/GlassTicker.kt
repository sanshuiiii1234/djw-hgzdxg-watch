// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import android.view.Choreographer
import java.util.WeakHashMap

/**
 * 全局玻璃动效节拍器：所有 [LiquidGlassDrawable] 共用**一个** Choreographer 回调。
 *
 * 为什么要抽出来（2.22.2-beta）：
 *  - 旧实现每个玻璃 Drawable 自己 postFrameCallback，设置页 6 张分组卡片同屏时一帧里有
 *    6 个回调、6 次 invalidate，整页文字/图标跟着重画 —— 手表上直接掉帧。
 *  - 这里统一成一个回调 + 一个共享相位，一帧只推进一次时间；并且限制**同时参与流光的
 *    卡片数量**（[MAX_ANIMATED]），超出部分保持静态玻璃（观感一致、只是不流动）。
 *
 * 仍然遵守三条闸门：
 *  1. 风格闸门 —— 只有玻璃风格且开了「实时渲染流光」才逐帧；
 *  2. 过渡闸门 —— 「显示与交互 → 过渡效果」关闭时整体停摆；
 *  3. 场景闸门 —— 页面转场、列表滚动、应用退后台期间 [hold] 计数 > 0，暂时不逐帧，
 *    把帧预算让给转场/滚动，结束后自动恢复。
 */
object GlassTicker : Choreographer.FrameCallback {

    /** 流光周期（ms）。 */
    private const val PERIOD_MS = 3600f
    /** 手表上限制到约 20fps：流光本身很慢，再高只是白烧帧。 */
    private const val FRAME_NS = 50_000_000L
    /** 同屏最多几张玻璃卡片参与流光；超出的保持静态。 */
    const val MAX_ANIMATED = 4
    /** 静态玻璃停在流光中段（最好看的一段）。 */
    private const val REST_PHASE = 0.34f

    private val registered = WeakHashMap<LiquidGlassDrawable, Boolean>()

    private var running = false
    private var startNs = 0L
    private var lastFrameNs = 0L
    private var holdCount = 0
    private var foreground = true

    /** 0..1 流光周期进度；所有玻璃卡片共享，保证同屏流光同步。 */
    var phase: Float = REST_PHASE
        private set

    /** 是否处于「场景闸门」暂停中（转场 / 滚动 / 退后台）。 */
    val holding: Boolean get() = holdCount > 0 || !foreground

    fun animationsEnabled(): Boolean =
        PersonalGlassMode.glassEnabled &&
            PersonalGlassMode.liveEnabled &&
            PageAnim.transitionsEnabled

    /** Drawable 首次绘制时登记；只登记可见且挂载中的。 */
    fun register(drawable: LiquidGlassDrawable) {
        if (registered.put(drawable, true) != null) return
        ensureRunning()
    }

    fun unregister(drawable: LiquidGlassDrawable) {
        registered.remove(drawable)
    }

    fun registeredCount(): Int = registered.size

    /** 场景闸门：转场 / 滚动期间暂停逐帧重绘。成对调用。 */
    fun hold() {
        holdCount++
    }

    fun release() {
        if (holdCount > 0) holdCount--
        ensureRunning()
    }

    /** 应用退后台 / 回前台。 */
    fun setForeground(active: Boolean) {
        foreground = active
        if (active) ensureRunning()
    }

    private fun ensureRunning() {
        if (running) return
        if (!animationsEnabled() || holding) return
        if (registered.isEmpty()) return
        running = true
        startNs = 0L
        lastFrameNs = 0L
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        if (!animationsEnabled() || holding) {
            running = false
            return
        }
        // 逐帧清掉已不可用的（View 卸载 / 不可见），避免白跑回调。
        val iterator = registered.keys.iterator()
        var animated = 0
        while (iterator.hasNext()) {
            val drawable = iterator.next()
            if (!drawable.isGlassActive()) {
                iterator.remove()
                continue
            }
            if (animated >= MAX_ANIMATED) continue
            animated++
        }
        if (animated == 0) {
            running = false
            return
        }
        if (startNs == 0L) startNs = frameTimeNanos
        phase = ((frameTimeNanos - startNs) / 1_000_000f % PERIOD_MS) / PERIOD_MS
        if (lastFrameNs == 0L || frameTimeNanos - lastFrameNs >= FRAME_NS) {
            lastFrameNs = frameTimeNanos
            // 迭代副本：invalidateSelf 可能间接触发 register/unregister。
            var budget = MAX_ANIMATED
            for (drawable in registered.keys.toList()) {
                if (budget <= 0) break
                if (!drawable.isGlassActive()) continue
                budget--
                drawable.invalidateSelf()
            }
        }
        Choreographer.getInstance().postFrameCallback(this)
    }

    /** 动效停摆时回到静止相位，避免各卡片停在不同进度上。 */
    fun restPhase(): Float = REST_PHASE
}
