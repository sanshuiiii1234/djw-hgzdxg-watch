// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import android.os.Bundle
import androidx.activity.addCallback
import androidx.core.content.ContextCompat
import com.duanjuwu.watch.R
import com.duanjuwu.watch.data.AppReleases
import com.duanjuwu.watch.databinding.ActivityReleaseNotesBinding

/**
 * 应用内展示单条更新说明（本地 [AppReleases] 文案，不外链浏览器）。
 * 可传入 [EXTRA_TITLE] / [EXTRA_BODY]；缺省展示当前最新版本。
 */
class ReleaseNotesActivity : WatchDisplayActivity() {
    private lateinit var binding: ActivityReleaseNotesBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityReleaseNotesBinding.inflate(layoutInflater)
        setContentView(binding.root)
        if (WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
        WatchUi.applySafePadding(binding.releaseNotesRoot, topChrome = binding.releaseNotesToolbar)
        WatchToolbarClock(this, binding.toolbarClock)

        // 系统返回键 / 手势与左上角返回键保持一致
        onBackPressedDispatcher.addCallback(this) { finish() }
        binding.backButton.setOnClickListener { finish() }

        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val body = intent.getStringExtra(EXTRA_BODY)
        val latest = AppReleases.latest
        binding.releaseNotesTitle.text = title.ifBlank { latest.displayTitle }
        binding.releaseNotesProgress.visibility = android.view.View.GONE
        showBody(body ?: latest.body)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
    }

    override fun onResume() {
        super.onResume()
        if (recreateForDisplaySizeChange()) return
        if (WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
        WatchUi.applySafePadding(binding.releaseNotesRoot, topChrome = binding.releaseNotesToolbar)
    }

    private fun showBody(raw: String) {
        val colors = ReleaseNotesFormatter.Colors(
            heading = ContextCompat.getColor(this, R.color.text_primary),
            body = ContextCompat.getColor(this, R.color.text_primary),
            muted = ContextCompat.getColor(this, R.color.text_secondary),
        )
        val formatted = ReleaseNotesFormatter.format(raw, colors)
        if (formatted.isBlank()) {
            binding.releaseNotesBody.setTextColor(
                ContextCompat.getColor(this, R.color.text_secondary),
            )
            binding.releaseNotesBody.text = getString(R.string.about_notes_empty)
        } else {
            binding.releaseNotesBody.setTextColor(
                ContextCompat.getColor(this, R.color.text_primary),
            )
            binding.releaseNotesBody.text = formatted
        }
    }

    companion object {
        const val EXTRA_TITLE = "release_notes_title"
        const val EXTRA_BODY = "release_notes_body"
    }

}
