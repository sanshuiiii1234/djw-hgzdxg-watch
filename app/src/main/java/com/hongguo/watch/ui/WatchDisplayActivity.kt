package com.hongguo.watch.ui

import android.content.Context
import android.content.Intent
import androidx.appcompat.app.AppCompatActivity

abstract class WatchDisplayActivity : AppCompatActivity() {
    private lateinit var appliedDisplay: WatchDisplaySettings
    protected open val useCustomDisplaySize: Boolean = true

    private var enterKind: PageAnim.Kind? = null
    private var enterPrepared = false
    private var enterPlayed = false
    private var exitStarted = false
    private var exitDone = false

    override fun attachBaseContext(newBase: Context) {
        appliedDisplay = WatchDisplaySettings.load(newBase)
        PageAnim.transitionsEnabled = appliedDisplay.transitions
        super.attachBaseContext(if (useCustomDisplaySize) appliedDisplay.withDisplayResources(newBase) else newBase)
    }

    override fun onContentChanged() {
        super.onContentChanged()
        PageAnim.ensureOpaque(this)
        tryPrepareEnter()
    }

    override fun onResume() {
        super.onResume()
        tryPrepareEnter()
        if (!enterPlayed) {
            enterPlayed = true
            enterKind?.let { PageAnim.playEnter(this, it) }
        } else {
            // 从下级页面返回：撤销进入下级时施加的压暗
            PageAnim.popIn(this)
        }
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
