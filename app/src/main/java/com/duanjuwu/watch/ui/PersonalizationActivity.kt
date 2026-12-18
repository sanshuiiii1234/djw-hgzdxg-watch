// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Bundle
import android.widget.SeekBar
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.duanjuwu.watch.HongguoWatchApp
import com.duanjuwu.watch.data.LibraryLayoutStyle
import com.duanjuwu.watch.R
import com.duanjuwu.watch.databinding.ActivityPersonalizationBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * 个性化外观设置：选照片替代纯黑背景，前景文字转玻璃质感描边字。
 * 图片即时压缩进应用私有目录；开关与设置页共用同一套 DataStore。
 */
class PersonalizationActivity : WatchDisplayActivity() {
    override val useCustomDisplaySize: Boolean = false
    private lateinit var binding: ActivityPersonalizationBinding

    /**
     * 2.22.15-beta：个性化外观页此前三档风格 chip、选照片/恢复/完成按钮仍是实心
     * 金黄/深灰块——根因是这些块靠 selector（`bg_quality_chip` / `bg_play_now`）与
     * [renderStyleChips] 代码手动设金黄字，既不在分组卡片玻璃的自动遍历里，也没有单独挂。
     * 这里在基类玻璃挂载钩子中显式把它们换成灰白玻璃块。
     */
    override fun onGlassApplied() {
        if (!PersonalGlassMode.glassEnabled || !::binding.isInitialized) return
        listOf(
            binding.styleOriginalChip,
            binding.styleGlassChip,
            binding.styleBlurChip,
            binding.layoutWaterfallChip,
            binding.layoutGridChip,
            binding.layoutListChip,
            binding.pickButton,
            binding.clearButton,
            binding.saveButton,
        ).forEach { it.applyGlassAccentBlock(10f) }
    }
    private val settings get() = (application as HongguoWatchApp).container.settings

    private var libraryLayoutStyle = LibraryLayoutStyle.WATERFALL
    private var hasPhoto = false
    private var glassFg = true
    private var liveGlass = true
    private var visualStyle = PersonalGlassMode.STYLE_ORIGINAL
    /** 当前生效的背景模糊强度 0..1（通透默认 0，雾面默认 1，可被滑块覆盖）。 */
    private var blurStrength = 0f
    /** 原始存储值：<0 表示未自定义，随风格取默认。 */
    private var blurSavedRaw = PersonalGlassMode.BLUR_UNSET
    /** 当前已解码的照片，始终保留（含原生风格期间），切风格/返回时直接复用，避免重复解码。 */
    private var currentBitmap: Bitmap? = null
    private var currentPath: String = ""

    private val pickLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) importPhoto(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPersonalizationBinding.inflate(layoutInflater)
        setContentView(binding.root)
        if (WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
        WatchUi.applySafePadding(binding.personalRoot, topChrome = binding.personalToolbar, bottomChrome = binding.saveButton)
        WatchToolbarClock(this, binding.toolbarClock)

        onBackPressedDispatcher.addCallback(this) { saveAndFinish() }
        binding.backButton.setOnClickListener { saveAndFinish() }
        binding.saveButton.setOnClickListener { saveAndFinish() }
        binding.pickButton.setOnClickListener { pickLauncher.launch(arrayOf("image/*")) }
        binding.clearButton.setOnClickListener { clearPhoto() }

        binding.styleOriginalChip.setOnClickListener { chooseStyle(PersonalGlassMode.STYLE_ORIGINAL) }
        binding.styleGlassChip.setOnClickListener { chooseStyle(PersonalGlassMode.STYLE_GLASS) }
        binding.styleBlurChip.setOnClickListener { chooseStyle(PersonalGlassMode.STYLE_BLUR) }
        binding.layoutWaterfallChip.setOnClickListener { chooseLayout(LibraryLayoutStyle.WATERFALL) }
        binding.layoutGridChip.setOnClickListener { chooseLayout(LibraryLayoutStyle.GRID) }
        binding.layoutListChip.setOnClickListener { chooseLayout(LibraryLayoutStyle.LIST) }

        binding.glassFgSwitch.setOnCheckedChangeListener { _, checked ->
            glassFg = checked
            refreshPreview()
        }
        binding.liveGlassSwitch.setOnCheckedChangeListener { _, checked ->
            liveGlass = checked
        }
        binding.blurSlider.max = 100
        binding.blurSlider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                applyBlurProgress(progress)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                lifecycleScope.launch { settings.setPersonalBlurStrength(blurStrength) }
            }
        })

        lifecycleScope.launch {
            currentPath = settings.personalBgPath.first()
            hasPhoto = currentPath.isNotBlank()
            glassFg = settings.personalGlassForeground.first()
            liveGlass = settings.personalLiveGlass.first()
            visualStyle = settings.visualStyle.first()
            blurSavedRaw = settings.personalBlurStrength.first()
            blurStrength = PersonalGlassMode.resolveBlurStrength(blurSavedRaw, visualStyle)
            libraryLayoutStyle = settings.libraryLayoutStyleNow()
            // 有照片就解码一份并持有：原生风格下也保留在内存，切到玻璃时无需再读盘。
            currentBitmap = withContext(Dispatchers.IO) { PersonalBackground.decode(this@PersonalizationActivity) }
            binding.glassFgSwitch.isChecked = glassFg
            binding.liveGlassSwitch.isChecked = liveGlass
            PersonalGlassMode.style = visualStyle
            PersonalGlassMode.blurStrength = blurStrength
            binding.blurSlider.progress = (blurStrength * 100f).roundToInt()
            updateBlurValue()
            renderStyleChips()
            renderLayoutChips()
            applyCustomizationVisibility()
            refreshStatus()
            refreshPreview()
            // 回填缓存：带上真实解码的 bitmap（含原生风格下持有的），返回任意页面首帧就带背景。
            PersonalLookCache.update(
                style = visualStyle,
                path = currentPath,
                glassForeground = glassFg,
                live = liveGlass,
                bitmap = currentBitmap,
                blurStrength = blurStrength,
            )
        }
    }

    private fun refreshStatus() {
        binding.bgStatus.text = getString(
            if (hasPhoto) R.string.settings_personalization_on else R.string.settings_personalization_none,
        )
    }

    /** 三档风格切换：原生不显示照片；通透/雾面可自定义背景（雾面多一层磨砂材质）。 */
    private fun chooseStyle(style: Int) {
        visualStyle = style
        PersonalGlassMode.style = style
        // 未自定义模糊时跟随风格默认：通透 0%（保持原观感）、雾面 100%（强虚化）。
        if (blurSavedRaw < 0f) {
            blurStrength = PersonalGlassMode.resolveBlurStrength(PersonalGlassMode.BLUR_UNSET, style)
            binding.blurSlider.progress = (blurStrength * 100f).roundToInt()
            updateBlurValue()
        }
        PersonalGlassMode.blurStrength = blurStrength
        // 用户要求：选择「雾面」默认关闭实时流光（仍可手动再打开）。
        val turnOffLive = style == PersonalGlassMode.STYLE_BLUR
        if (turnOffLive) {
            liveGlass = false
            PersonalGlassMode.liveEnabled = false
            if (binding.liveGlassSwitch.isChecked) binding.liveGlassSwitch.isChecked = false
        }
        lifecycleScope.launch {
            settings.setVisualStyle(style)
            if (turnOffLive) settings.setPersonalLiveGlass(false)
        }
        // 同步写缓存：切风格立即生效，且带上已持有的照片，无需回读。
        PersonalLookCache.update(
            style = style,
            path = currentPath,
            glassForeground = glassFg,
            live = liveGlass,
            bitmap = currentBitmap,
            blurStrength = blurStrength,
        )
        // 2.22.21-beta：切换风格后必须重跑整页玻璃挂载/还原——此前只更新了预览区，
        // 玻璃块（含底部「完成」按钮的 GlassAccentDrawable）在切回原生时不再绘制、
        // 又没还原原生背景，导致「完成」按钮消失。
        applyPersonalLook()
        renderStyleChips()
        renderLayoutChips()
        applyCustomizationVisibility()
        refreshPreview()
    }

    /** 高亮当前风格芯片，并更新风格说明文案。 */
    private fun renderStyleChips() {
        markChip(binding.styleOriginalChip, visualStyle == PersonalGlassMode.STYLE_ORIGINAL)
        markChip(binding.styleGlassChip, visualStyle == PersonalGlassMode.STYLE_GLASS)
        markChip(binding.styleBlurChip, visualStyle == PersonalGlassMode.STYLE_BLUR)
        binding.styleHint.text = getString(
            when (visualStyle) {
                PersonalGlassMode.STYLE_GLASS -> R.string.visual_style_glass_hint
                PersonalGlassMode.STYLE_BLUR -> R.string.visual_style_blur_hint
                else -> R.string.visual_style_original_hint
            },
        )
    }

    /** 布局样式三选一：瀑布流（错落）/ 宫格（对齐）/ 列表。 */
    private fun chooseLayout(style: LibraryLayoutStyle) {
        libraryLayoutStyle = style
        lifecycleScope.launch { settings.setLibraryLayoutStyle(style) }
        renderLayoutChips()
    }

    private fun renderLayoutChips() {
        markChip(binding.layoutWaterfallChip, libraryLayoutStyle == LibraryLayoutStyle.WATERFALL)
        markChip(binding.layoutGridChip, libraryLayoutStyle == LibraryLayoutStyle.GRID)
        markChip(binding.layoutListChip, libraryLayoutStyle == LibraryLayoutStyle.LIST)
    }

    /** 芯片选中态：玻璃风格下靠灰白块 highlight + 亮白字，原生风格下用原金黄选中色。 */
    private fun markChip(chip: android.widget.TextView, on: Boolean) {
        chip.isSelected = on
        if (PersonalGlassMode.glassEnabled) {
            // 2.22.15-beta：玻璃风格下 chip 已换成灰白玻璃块，金黄字不再适配；
            // 选中用亮白、未选用灰白，靠块的 highlight + 加粗区分选中态。
            chip.setTextColor(
                GlassForeground.frostedColor(
                    if (on) 0xFFFFFFFF.toInt() else 0xFF9A9A9A.toInt(),
                ),
            )
        } else if (on) {
            chip.setTextColor(androidx.core.content.ContextCompat.getColor(this, R.color.bg))
        } else {
            chip.setTextColor(
                androidx.core.content.ContextCompat.getColorStateList(this, R.color.chip_text),
            )
        }
    }

    /** 原生风格隐藏「背景模糊 / 选照片 / 描边字 / 实时流光」区块；玻璃风格显示。 */
    private fun applyCustomizationVisibility() {
        val show = visualStyle != PersonalGlassMode.STYLE_ORIGINAL
        binding.blurBlock.visibility = if (show) android.view.View.VISIBLE else android.view.View.GONE
        binding.photoBlock.visibility = if (show) android.view.View.VISIBLE else android.view.View.GONE
        binding.glassBlock.visibility = if (show) android.view.View.VISIBLE else android.view.View.GONE
        binding.previewText.text = getString(
            if (show) R.string.personalization_preview_hint else R.string.visual_style_original_hint,
        )
    }

    /** 滑块进度（0..100）→ 全局强度，实时刷新本页背景与预览。 */
    private fun applyBlurProgress(progress: Int) {
        val value = progress.coerceIn(0, 100) / 100f
        blurSavedRaw = value
        blurStrength = value
        PersonalGlassMode.blurStrength = value
        updateBlurValue()
        PersonalBackgroundLayer.install(this, currentBitmap)
        PersonalLookCache.update(
            style = visualStyle,
            path = currentPath,
            glassForeground = glassFg,
            live = liveGlass,
            bitmap = currentBitmap,
            blurStrength = value,
        )
        refreshPreview()
    }

    private fun updateBlurValue() {
        binding.blurValue.text = getString(
            R.string.personalization_blur_value,
            (blurStrength * 100f).roundToInt(),
        )
    }

    private fun refreshPreview() {
        // 原生风格预览区还原成普通卡片，不铺照片。
        if (visualStyle == PersonalGlassMode.STYLE_ORIGINAL) {
            binding.previewArea.background = androidx.core.content.ContextCompat.getDrawable(
                this, R.drawable.bg_setting_block,
            )
            PersonalBackgroundLayer.applyForegroundWhenReady(this, enabled = false, strength = 1f)
            return
        }
        // 复用已解码的照片，避免每次切风格都重新解码 1600px 大图。
        // 原生风格切过来时 currentBitmap 可能还没解码（当前页首帧），这里补一次并持有。
        if (currentBitmap == null && hasPhoto) {
            currentBitmap = PersonalBackground.decode(this)
        }
        val bitmap = currentBitmap
        if (bitmap != null) {
            val wantsBlur = PersonalGlassMode.hasBlurFor(visualStyle, blurStrength)
            val w = binding.previewArea.width
            val h = binding.previewArea.height
            if (wantsBlur && (w <= 0 || h <= 0) && hasPhoto) {
                binding.previewArea.post { if (blurStrength > 0.001f) refreshPreview() }
            }
            val drawable = if (wantsBlur) {
                // 与全局背景同一套预模糊算法，强度跟随滑块；0% 时直接显示清晰原图。
                val soft = BackdropBlur.blurPhoto(
                    bitmap,
                    w.takeIf { it > 0 } ?: 240,
                    h.takeIf { it > 0 } ?: 160,
                    resources.displayMetrics.density,
                    blurStrength,
                )
                BitmapDrawable(resources, soft).apply { gravity = android.view.Gravity.FILL }
            } else {
                BitmapDrawable(resources, bitmap).apply { gravity = android.view.Gravity.CENTER }
            }
            binding.previewArea.background = drawable
        } else {
            binding.previewArea.background = androidx.core.content.ContextCompat.getDrawable(
                this, R.drawable.bg_setting_block,
            )
        }
        PersonalBackgroundLayer.applyForegroundWhenReady(
            this,
            enabled = bitmap != null && glassFg,
            strength = 1f,
            // 玻璃风格下即使没选照片，字体图标也要跟着转白色半透明。
            frosted = true,
        )
    }

    private fun importPhoto(uri: Uri) {
        lifecycleScope.launch {
            val file = withContext(Dispatchers.IO) { PersonalBackground.import(this@PersonalizationActivity, uri) }
            if (file == null) {
                Toast.makeText(this@PersonalizationActivity, R.string.personalization_pick_failed, Toast.LENGTH_SHORT).show()
                return@launch
            }
            settings.setPersonalBgPath(file.absolutePath)
            currentPath = file.absolutePath
            // 立即解码新照片并持有；不再 invalidate——否则 saveAndFinish 从空 snapshot
            // 读到的 bitmap 为 null，返回后背景不铺（「切过来不生效」的根因）。
            currentBitmap = withContext(Dispatchers.IO) { PersonalBackground.decode(this@PersonalizationActivity) }
            hasPhoto = true
            refreshStatus()
            refreshPreview()
            PersonalLookCache.update(
                style = visualStyle,
                path = currentPath,
                glassForeground = glassFg,
                live = liveGlass,
                bitmap = currentBitmap,
                blurStrength = blurStrength,
            )
            Toast.makeText(this@PersonalizationActivity, R.string.personalization_picked, Toast.LENGTH_SHORT).show()
        }
    }

    private fun clearPhoto() {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { PersonalBackground.clear(this@PersonalizationActivity) }
            settings.setPersonalBgPath("")
            currentPath = ""
            currentBitmap = null
            hasPhoto = false
            refreshStatus()
            binding.previewArea.background = androidx.core.content.ContextCompat.getDrawable(this@PersonalizationActivity, R.drawable.bg_setting_block)
            PersonalBackgroundLayer.install(this@PersonalizationActivity, null)
            PersonalBackgroundLayer.applyForegroundWhenReady(
                this@PersonalizationActivity,
                enabled = false,
                strength = 1f,
                // 清照片不等于退回原生风格：玻璃风格下字体图标仍要白色半透明。
                frosted = visualStyle != PersonalGlassMode.STYLE_ORIGINAL,
            )
            PersonalLookCache.update(
                style = visualStyle,
                path = "",
                glassForeground = glassFg,
                live = liveGlass,
                bitmap = null,
                blurStrength = blurStrength,
            )
            Toast.makeText(this@PersonalizationActivity, R.string.personalization_cleared, Toast.LENGTH_SHORT).show()
        }
    }

    private fun saveAndFinish() {
        lifecycleScope.launch {
            settings.setPersonalGlassForeground(glassFg)
            settings.setPersonalLiveGlass(liveGlass)
            settings.setPersonalBlurStrength(blurStrength)
            PersonalLookCache.update(
                style = visualStyle,
                path = currentPath,
                glassForeground = glassFg,
                live = liveGlass,
                bitmap = currentBitmap,
                blurStrength = blurStrength,
            )
            finish()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
    }
}
