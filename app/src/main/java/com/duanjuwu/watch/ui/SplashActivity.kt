// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import android.os.Bundle
import android.os.SystemClock
import android.util.TypedValue
import android.widget.LinearLayout
import androidx.core.view.doOnPreDraw
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import com.duanjuwu.watch.R
import com.duanjuwu.watch.databinding.ActivitySplashBinding
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** 由首页在进程冷启动时展示，结束后直接返回已经打开的首页。 */
class SplashActivity : WatchDisplayActivity() {
    override val useCustomDisplaySize: Boolean = false

    private lateinit var binding: ActivitySplashBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        val startedAt = SystemClock.uptimeMillis()
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            dismissSplash()
            return
        }

        binding = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(binding.root)
        if (WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
        sizeComposition()

        binding.root.doOnPreDraw {
            val visibleMs = SplashTimingPolicy.visibleDurationMs(SystemClock.uptimeMillis() - startedAt)
            if (visibleMs >= SplashTimingPolicy.ENTER_MS) animateEntrance()
            lifecycleScope.launch {
                delay(visibleMs)
                lifecycle.withResumed {
                    if (!isFinishing) dismissSplash()
                }
            }
        }
    }

    override fun onDestroy() {
        if (::binding.isInitialized) WatchMotion.cancel(binding.splashBrandGroup)
        super.onDestroy()
    }

    private fun sizeComposition() {
        val metrics = resources.displayMetrics
        val shortest = minOf(metrics.widthPixels, metrics.heightPixels)

        // 按屏幕短边统一缩放红印、字标和行间距。
        val markSize = (shortest * 0.53f).roundToInt()
            .coerceAtMost(resources.getDimensionPixelSize(R.dimen.splash_mark_max_size))
        binding.splashMark.updateLayoutParams<LinearLayout.LayoutParams> {
            width = markSize
            height = markSize
        }
        binding.splashTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, markSize * 0.175f)
        binding.splashTitle.paint.textSkewX = -0.19f
        binding.splashTitle.updateLayoutParams<LinearLayout.LayoutParams> {
            topMargin = (markSize * 0.025f).roundToInt()
        }
        binding.splashSubtitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, markSize * 0.078f)
        binding.splashSubtitle.updateLayoutParams<LinearLayout.LayoutParams> {
            topMargin = (markSize * 0.065f).roundToInt()
        }
        binding.splashBrandGroup.translationY = -markSize * 0.035f
    }

    private fun animateEntrance() {
        val brand = binding.splashBrandGroup
        // 走 WatchMotion 的自驱帧动画，而不是 View.animate()：
        // 手表 ROM 常把 animator_duration_scale 置 0，系统动画会直接跳到终态，
        // logo 就是"啪"一下硬闪出来；这也和 App 内其它动效的策略不一致。
        WatchMotion.bump(
            brand,
            fromScale = SplashTimingPolicy.ENTER_SCALE_FROM,
            durationMs = SplashTimingPolicy.ENTER_MS,
        )
    }

    private fun dismissSplash() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
