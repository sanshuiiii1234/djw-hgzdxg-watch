package com.duanjuwu.watch.ui

import android.os.Bundle
import androidx.activity.addCallback
import androidx.core.text.buildSpannedString
import androidx.core.text.color
import androidx.lifecycle.lifecycleScope
import com.duanjuwu.watch.HongguoWatchApp
import com.duanjuwu.watch.R
import com.duanjuwu.watch.data.SettingsStore
import com.duanjuwu.watch.databinding.ActivityDanmakuSettingsBinding
import com.duanjuwu.watch.player.DanmakuArea
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 弹幕二级设置：开关 / 透明度 / 显示区域 / 字号 / 合并重复。 */
class DanmakuSettingsActivity : WatchDisplayActivity() {

    /**
     * 2.22.13-beta：只给带 `tag_glass_block` 标记的分组卡片挂玻璃。
     *
     * 用户反馈「弹幕设置玻璃块太多，取消一下，保留一整块玻璃」——此前按背景色值
     * 推断会把分组里的每一行也挂上一块小玻璃，整页碎成五六块。改为只认分组卡片，
     * 其余 View 上已挂的玻璃一律还原回原生。
     */
    override val glassMarkedBlocksOnly: Boolean = true

    private lateinit var binding: ActivityDanmakuSettingsBinding
    private lateinit var toolbarClock: WatchToolbarClock
    private val container get() = (application as HongguoWatchApp).container

    private var enabled = false
    private var area = DanmakuArea.TOP
    private var opacity = 0.85f
    private var textScale = 0.85f
    private var merge = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDanmakuSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        if (WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
        WatchUi.applySafePadding(binding.danmakuRoot, topChrome = binding.danmakuToolbar)
        toolbarClock = WatchToolbarClock(this, binding.toolbarClock)

        // 系统返回键 / 手势与左上角返回键保持一致
        onBackPressedDispatcher.addCallback(this) { finish() }
        binding.backButton.setOnClickListener { finish() }

        lifecycleScope.launch {
            enabled = container.settings.danmakuEnabledNow()
            area = container.settings.danmakuAreaNow()
            opacity = container.settings.danmakuOpacityNow()
            textScale = container.settings.danmakuTextScaleNow()
            merge = container.settings.danmakuMergeNow()

            binding.danmakuEnabledSwitch.isChecked = enabled
            binding.danmakuMergeSwitch.isChecked = merge
            refreshLabels()

            binding.danmakuEnabledSwitch.setOnCheckedChangeListener { _, checked ->
                enabled = checked
                lifecycleScope.launch {
                    container.settings.setDanmakuEnabled(checked)
                    refreshDetailEnabled()
                }
            }
            binding.danmakuMergeSwitch.setOnCheckedChangeListener { _, checked ->
                merge = checked
                lifecycleScope.launch { container.settings.setDanmakuMerge(checked) }
            }
            binding.danmakuOpacityButton.setOnClickListener { showOpacityDialog() }
            binding.danmakuAreaButton.setOnClickListener { showAreaDialog() }
            binding.danmakuTextScaleButton.setOnClickListener { showTextScaleDialog() }

            binding.danmakuEnabledSwitch.isEnabled = true
            binding.danmakuMergeSwitch.isEnabled = true
            refreshDetailEnabled()
        }
    }

    override fun onResume() {
        super.onResume()
        if (WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
        WatchUi.applySafePadding(binding.danmakuRoot, topChrome = binding.danmakuToolbar)
        lifecycleScope.launch {
            val on = container.settings.danmakuEnabledNow()
            if (on != enabled) {
                enabled = on
                binding.danmakuEnabledSwitch.isChecked = on
                refreshDetailEnabled()
            }
        }
    }

    private fun refreshLabels() {
        binding.danmakuOpacityStatus.text = SettingsStore.formatDanmakuOpacity(opacity)
        binding.danmakuAreaStatus.setText(areaLabel(area))
        binding.danmakuTextScaleStatus.text = SettingsStore.formatDanmakuTextScale(textScale)
    }

    private fun refreshDetailEnabled() {
        val on = enabled
        binding.danmakuOpacityButton.isEnabled = on
        binding.danmakuAreaButton.isEnabled = on
        binding.danmakuTextScaleButton.isEnabled = on
        binding.danmakuMergeSwitch.isEnabled = on
        binding.danmakuOpacityButton.alpha = if (on) 1f else 0.45f
        binding.danmakuAreaButton.alpha = if (on) 1f else 0.45f
        binding.danmakuTextScaleButton.alpha = if (on) 1f else 0.45f
        binding.danmakuMergeSwitch.alpha = if (on) 1f else 0.45f
    }

    private fun showOpacityDialog() {
        val options = SettingsStore.DANMAKU_OPACITY_OPTIONS
        val labels = options.map { SettingsStore.formatDanmakuOpacity(it) }
        val checked = options.indexOf(SettingsStore.normalizeDanmakuOpacity(opacity)).coerceAtLeast(0)
        showChoiceDialog(R.string.danmaku_opacity, labels, checked) { index ->
            opacity = options[index]
            lifecycleScope.launch {
                container.settings.setDanmakuOpacity(opacity)
                refreshLabels()
            }
        }
    }

    private fun showAreaDialog() {
        val options = listOf(DanmakuArea.SINGLE, DanmakuArea.TOP, DanmakuArea.FULL)
        val labels = options.map { getString(areaLabel(it)) }
        val checked = options.indexOf(area).coerceAtLeast(0)
        showChoiceDialog(R.string.danmaku_area, labels, checked) { index ->
            area = options[index]
            lifecycleScope.launch {
                container.settings.setDanmakuArea(area)
                refreshLabels()
            }
        }
    }

    private fun showTextScaleDialog() {
        val options = SettingsStore.DANMAKU_TEXT_SCALE_OPTIONS
        val labels = options.map { SettingsStore.formatDanmakuTextScale(it) }
        val checked = options.indexOf(SettingsStore.normalizeDanmakuTextScale(textScale)).coerceAtLeast(0)
        showChoiceDialog(R.string.danmaku_text_scale, labels, checked) { index ->
            textScale = options[index]
            lifecycleScope.launch {
                container.settings.setDanmakuTextScale(textScale)
                refreshLabels()
            }
        }
    }

    private fun areaLabel(value: DanmakuArea): Int = when (value) {
        DanmakuArea.SINGLE -> R.string.danmaku_area_single
        DanmakuArea.TOP -> R.string.danmaku_area_top
        DanmakuArea.FULL -> R.string.danmaku_area_full
        DanmakuArea.OFF -> R.string.danmaku_off
    }

    private fun showChoiceDialog(
        title: Int,
        options: List<CharSequence>,
        checked: Int,
        onSelect: (Int) -> Unit,
    ) {
        val textColor = getColor(R.color.text_primary)
        fun lightLabel(label: CharSequence): CharSequence = buildSpannedString {
            color(textColor) { append(label) }
        }
        val dialog = WatchAlertDialogs.builder(this)
            .setTitle(lightLabel(getText(title)))
            .setSingleChoiceItems(options.map(::lightLabel).toTypedArray(), checked) { chooser, index ->
                chooser.dismiss()
                onSelect(index)
            }
            .setNegativeButton(R.string.update_cancel, null)
            .create()
        WatchAlertDialogs.show(this, dialog)
    }
}
