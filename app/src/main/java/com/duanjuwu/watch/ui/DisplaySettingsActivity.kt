package com.duanjuwu.watch.ui

import android.os.Bundle
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.widget.SeekBar
import androidx.activity.addCallback
import androidx.core.content.ContextCompat
import com.duanjuwu.watch.R
import com.duanjuwu.watch.databinding.ActivityDisplaySettingsBinding
import kotlin.math.roundToInt

class DisplaySettingsActivity : WatchDisplayActivity() {
    override val useCustomDisplaySize: Boolean = false

    /**
     * 2.22.17-beta：界面预览块只有 72dp，但它是本页的主要预览面板，
     * 不算「相连的小玻璃块」，按统一规则删除小块玻璃时豁免。
     */
    override val smallGlassKeepIds: Set<Int> = setOf(R.id.previewArea)
    private lateinit var binding: ActivityDisplaySettingsBinding
    private lateinit var current: WatchDisplaySettings
    private lateinit var initial: WatchDisplaySettings
    private var maximumScale = WatchDisplaySettings.MAX_SCALE

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        initial = WatchDisplaySettings.load(this)
        val metrics = applicationContext.resources.displayMetrics
        maximumScale = WatchDisplaySettings.maximumScalePercent(
            metrics.densityDpi,
            minOf(metrics.widthPixels, metrics.heightPixels),
        )
        current = WatchDisplaySettings(
            scalePercent = (savedInstanceState?.getInt("scale") ?: initial.scalePercent)
                .coerceIn(WatchDisplaySettings.MIN_SCALE, maximumScale),
            textPercent = savedInstanceState?.getInt("text") ?: initial.textPercent,
            horizontalPercent = savedInstanceState?.getInt("horizontal") ?: initial.horizontalPercent,
            verticalPercent = savedInstanceState?.getInt("vertical") ?: initial.verticalPercent,
            shape = initial.shape,
            transitions = savedInstanceState?.getBoolean("transitions") ?: initial.transitions,
            keepAlive = savedInstanceState?.getBoolean("keepAlive") ?: initial.keepAlive,
        )
        binding = ActivityDisplaySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        if (WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
        WatchUi.applySafePadding(binding.displayRoot, topChrome = binding.displayToolbar, bottomChrome = binding.saveButton)
        WatchToolbarClock(this, binding.toolbarClock)
        // 系统返回键 / 手势与左上角返回键保持一致
        onBackPressedDispatcher.addCallback(this) { finish() }
        binding.backButton.setOnClickListener { finish() }
        val step = WatchDisplaySettings.SIZE_STEP
        setupSlider(binding.scaleSlider, (maximumScale - WatchDisplaySettings.MIN_SCALE) / step) {
            current = current.copy(scalePercent = WatchDisplaySettings.MIN_SCALE + it * step)
        }
        setupSlider(binding.textSlider, (WatchDisplaySettings.MAX_TEXT - WatchDisplaySettings.MIN_TEXT) / step) {
            current = current.copy(textPercent = WatchDisplaySettings.MIN_TEXT + it * step)
        }
        setupSlider(binding.horizontalSlider, WatchDisplaySettings.MAX_MARGIN + 1) {
            current = current.copy(horizontalPercent = it - 1)
        }
        setupSlider(binding.verticalSlider, WatchDisplaySettings.MAX_MARGIN + 1) {
            current = current.copy(verticalPercent = it - 1)
        }
        binding.resetButton.setOnClickListener {
            // 屏幕形状已归「设备与屏幕形状」板块管理，恢复默认时不动它
            current = WatchDisplaySettings().copy(shape = current.shape)
            refreshControls()
        }
        binding.transitionsSwitch.setOnCheckedChangeListener { _, checked ->
            current = current.copy(transitions = checked)
        }
        binding.keepAliveSwitch.setOnCheckedChangeListener { _, checked ->
            current = current.copy(keepAlive = checked)
        }
        binding.saveButton.setOnClickListener {
            // 先落到运行时开关，保存后这次退出就能立刻看到效果
            PageAnim.transitionsEnabled = current.transitions
            current.save(this)
            finish()
        }
        binding.previewArea.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) refreshPreview()
        }
        refreshControls()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("scale", current.scalePercent)
        outState.putInt("text", current.textPercent)
        outState.putInt("horizontal", current.horizontalPercent)
        outState.putInt("vertical", current.verticalPercent)
        outState.putBoolean("transitions", current.transitions)
        outState.putBoolean("keepAlive", current.keepAlive)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
    }

    private fun setupSlider(slider: SeekBar, maximum: Int, update: (Int) -> Unit) {
        slider.max = maximum
        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                update(progress)
                refreshControls()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
    }

    private fun refreshControls() {
        binding.scaleSlider.progress = (current.scalePercent - WatchDisplaySettings.MIN_SCALE) / WatchDisplaySettings.SIZE_STEP
        binding.textSlider.progress = (current.textPercent - WatchDisplaySettings.MIN_TEXT) / WatchDisplaySettings.SIZE_STEP
        binding.horizontalSlider.progress = current.horizontalPercent + 1
        binding.verticalSlider.progress = current.verticalPercent + 1
        binding.transitionsSwitch.isChecked = current.transitions
        binding.keepAliveSwitch.isChecked = current.keepAlive
        binding.scaleValue.text = getString(R.string.display_scale_value, current.scalePercent)
        binding.textValue.text = getString(R.string.display_text_value, current.textPercent)
        binding.horizontalValue.text = getString(R.string.display_horizontal_value, marginLabel(current.horizontalPercent))
        binding.verticalValue.text = getString(R.string.display_vertical_value, marginLabel(current.verticalPercent))
        refreshPreview()
    }

    private fun marginLabel(value: Int): String = if (value < 0) {
        getString(R.string.display_auto_margin)
    } else {
        getString(R.string.display_margin_percent, value)
    }

    private fun refreshPreview() {
        val area = binding.previewArea
        if (area.width <= 0 || area.height <= 0) return
        val system = applicationContext.resources.displayMetrics
        val density = current.effectiveDensity(system.densityDpi, minOf(system.widthPixels, system.heightPixels))
        val layoutDensity = density / 160f
        val round = current.useRoundLayout(WatchUi.isRoundScreen(this))
        val inset = WatchDisplayGeometry.preferredInsets(
            system.widthPixels, system.heightPixels, system.density, layoutDensity,
            round, WatchUi.isCompactWatch(this), current.horizontalPercent, current.verticalPercent,
        )
        val horizontal = (area.width * inset.horizontal.toFloat() / system.widthPixels.coerceAtLeast(1)).roundToInt()
        val top = (area.height * inset.top.toFloat() / system.heightPixels.coerceAtLeast(1)).roundToInt()
        val bottom = (area.height * inset.vertical.toFloat() / system.heightPixels.coerceAtLeast(1)).roundToInt()
        if (area.paddingLeft != horizontal || area.paddingTop != top || area.paddingBottom != bottom) {
            area.setPadding(horizontal, top, horizontal, bottom)
        }
        val outline = area.background as? GradientDrawable
        if (outline != null) {
            outline.cornerRadius = if (round) area.height / 2f else WatchUi.dp(this, 12f).toFloat()
            area.clipToOutline = true
        } else if (!PersonalGlassMode.glassEnabled) {
            // 原生风格且背景不是 GradientDrawable（理论上不会发生）：补一块实心圆角面板。
            GradientDrawable().apply {
                setColor(ContextCompat.getColor(this@DisplaySettingsActivity, R.color.bg_elevated))
                cornerRadius = if (round) area.height / 2f else WatchUi.dp(this@DisplaySettingsActivity, 12f).toFloat()
                area.background = this
                area.clipToOutline = true
            }
        } else {
            // 2.22.13-beta：玻璃风格下背景已是液态玻璃（applyGlassToBlocks 挂的），
            // 绝不能再换成实心 GradientDrawable——那正是用户反馈「p3 界面预览还是黑色」
            // 的根因：旧代码无条件 `?: GradientDrawable().apply { area.background = this }`，
            // 每次 refreshPreview 都把玻璃覆盖成实心 bg_elevated。玻璃自带圆角描边，
            // 这里只需关掉 clipToOutline（否则会按旧 outline 裁掉玻璃圆角）。
            area.clipToOutline = false
        }
        val sizeFactor = density / system.densityDpi.toFloat() * current.textPercent / 100f
        binding.previewTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.getDimension(R.dimen.watch_title) * sizeFactor)
        binding.previewBody.setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.getDimension(R.dimen.watch_meta) * sizeFactor)
    }

}
