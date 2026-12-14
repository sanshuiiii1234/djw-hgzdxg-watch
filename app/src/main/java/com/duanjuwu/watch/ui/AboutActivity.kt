// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.core.content.ContextCompat
import com.duanjuwu.watch.BuildConfig
import com.duanjuwu.watch.R
import com.duanjuwu.watch.data.AppContact
import com.duanjuwu.watch.databinding.ActivityAboutBinding

/**
 * 微信式「功能介绍」：应用内滚动展示版本与功能要点；
 * 更新说明 / 历史版本均在应用内打开，不跳系统浏览器。
 */
class AboutActivity : WatchDisplayActivity() {
    private lateinit var binding: ActivityAboutBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAboutBinding.inflate(layoutInflater)
        setContentView(binding.root)
        if (WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
        WatchUi.applySafePadding(binding.aboutRoot, topChrome = binding.aboutToolbar)
        WatchToolbarClock(this, binding.toolbarClock)

        // 系统返回键 / 手势与左上角返回键保持一致
        onBackPressedDispatcher.addCallback(this) { finish() }
        binding.backButton.setOnClickListener { finish() }
        binding.aboutVersion.text = getString(
            R.string.about_version_line,
            BuildConfig.VERSION_NAME,
            BuildConfig.VERSION_CODE,
        )
        // 开源许可与致谢：默认收起，点开才展示完整上游与依赖声明（GPL-3.0 合规入口）
        binding.aboutLicensesButton.setOnClickListener {
            val section = binding.aboutOpenSourceSection
            section.visibility =
                if (section.visibility == android.view.View.VISIBLE) {
                    android.view.View.GONE
                } else {
                    android.view.View.VISIBLE
                }
        }
        binding.releaseNotesButton.setOnClickListener {
            startActivity(Intent(this, ReleaseNotesActivity::class.java))
        }
        binding.releaseHistoryButton.setOnClickListener {
            startActivity(Intent(this, ReleaseHistoryActivity::class.java))
        }
        // 更新只走 QQ 群：这里给一个直达入口，没装 QQ 就退回复制群号
        binding.joinQqGroupTitle.text =
            getString(R.string.about_join_group_with_number, AppContact.QQ_GROUP)
        binding.joinQqGroupButton.setOnClickListener { openOrCopyGroup() }
        binding.aboutSourceOffer.text = AppContact.SOURCE_OFFER
        renderOpenSourceList()
    }

    /** 优先唤起 QQ 加群卡片；失败则复制群号，保证在小屏设备上总有可用路径。 */
    private fun openOrCopyGroup() {
        val opened = runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(AppContact.qqGroupIntentUri)))
        }.isSuccess
        if (opened) return
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("qq", AppContact.QQ_GROUP))
        Toast.makeText(
            this,
            getString(R.string.qq_group_copied_with_number, AppContact.QQ_GROUP),
            Toast.LENGTH_SHORT,
        ).show()
    }

    /** 从字符串数组渲染「项目名|链接」列表，样式对齐截图：金色可点标题 + 灰色链接。 */
    private fun renderOpenSourceList() {
        val container = binding.aboutOpenSourceList
        container.removeAllViews()
        val projects = resources.getStringArray(R.array.about_opensource_projects)
        val bodySize = resources.getDimension(R.dimen.watch_body)
        val metaSize = resources.getDimension(R.dimen.watch_meta)
        val accent = ContextCompat.getColor(this, R.color.accent)
        val linkColor = ContextCompat.getColor(this, R.color.accent_dim)
        projects.forEachIndexed { index, entry ->
            val separator = entry.indexOf('|')
            if (separator <= 0) return@forEachIndexed
            val name = entry.substring(0, separator).trim()
            val url = entry.substring(separator + 1).trim()
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                isClickable = true
                isFocusable = true
                setOnClickListener { openUrl(url) }
                if (index > 0) {
                    val lp = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    )
                    lp.topMargin = dpToPx(10)
                    layoutParams = lp
                }
            }
            val nameView = TextView(this).apply {
                text = name
                setTextColor(accent)
                setTextSize(TypedValue.COMPLEX_UNIT_PX, bodySize)
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                gravity = Gravity.START
            }
            val urlView = TextView(this).apply {
                text = url
                setTextColor(linkColor)
                setTextSize(TypedValue.COMPLEX_UNIT_PX, metaSize)
                gravity = Gravity.START
            }
            item.addView(nameView)
            item.addView(urlView)
            container.addView(item)
        }
        // 兜底副标题如需变色可在此扩展；当前用布局里的静态灰字。
    }

    private fun dpToPx(dp: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp.toFloat(),
            resources.displayMetrics,
        ).toInt()

    private fun openUrl(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }.onFailure {
            Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
    }

    override fun onResume() {
        super.onResume()
        if (recreateForDisplaySizeChange()) return
        if (WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
        WatchUi.applySafePadding(binding.aboutRoot, topChrome = binding.aboutToolbar)
    }

}
