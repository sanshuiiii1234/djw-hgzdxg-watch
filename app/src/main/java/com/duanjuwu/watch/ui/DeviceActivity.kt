package com.duanjuwu.watch.ui

import android.content.Context
import com.duanjuwu.watch.data.safeSharedPreferences
import android.os.Bundle
import androidx.activity.addCallback
import androidx.core.content.ContextCompat
import com.duanjuwu.watch.R
import com.duanjuwu.watch.databinding.ActivityDeviceBinding

/**
 * 设备页：自动检测「手机 / 手表 / 其他」与「Android / WearOS / 其他」，
 * 两层胶囊默认落在检测结果上，用户可手动切换（会记住选择），
 * 胶囊下方展示设备与系统的详细信息。
 */
class DeviceActivity : WatchDisplayActivity() {

    private lateinit var binding: ActivityDeviceBinding
    private lateinit var report: DeviceReport
    private lateinit var display: WatchDisplaySettings
    private var selectedDevice: DeviceCategory = DeviceCategory.WATCH
    private var selectedOs: OsCategory = OsCategory.WEAR_OS

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        report = DeviceInfo.collect(this)
        display = WatchDisplaySettings.load(this)
        val saved = DeviceSelection.load(this)
        selectedDevice = saved?.device ?: report.deviceCategory
        selectedOs = saved?.os ?: report.osCategory

        binding = ActivityDeviceBinding.inflate(layoutInflater)
        setContentView(binding.root)
        if (WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
        WatchUi.applySafePadding(binding.deviceRoot, topChrome = binding.deviceToolbar)
        WatchToolbarClock(this, binding.toolbarClock)

        onBackPressedDispatcher.addCallback(this) { finish() }
        binding.backButton.setOnClickListener { finish() }

        val kindChips = listOf(
            binding.kindPhone to DeviceCategory.PHONE,
            binding.kindWatch to DeviceCategory.WATCH,
            binding.kindOther to DeviceCategory.OTHER,
        )
        val osChips = listOf(
            binding.osAndroid to OsCategory.ANDROID,
            binding.osWear to OsCategory.WEAR_OS,
            binding.osOther to OsCategory.OTHER,
        )
        kindChips.forEach { (view, category) ->
            view.attachPressFeedback()
            view.setOnClickListener {
                selectedDevice = category
                DeviceSelection.save(this, selectedDevice, selectedOs)
                refresh()
            }
        }
        osChips.forEach { (view, category) ->
            view.attachPressFeedback()
            view.setOnClickListener {
                selectedOs = category
                DeviceSelection.save(this, selectedDevice, selectedOs)
                refresh()
            }
        }
        val shapeChips = listOf(
            binding.shapeAuto to WatchDisplaySettings.Shape.AUTO,
            binding.shapeRound to WatchDisplaySettings.Shape.ROUND,
            binding.shapeRectangle to WatchDisplaySettings.Shape.RECTANGLE,
        )
        shapeChips.forEach { (view, shape) ->
            view.attachPressFeedback()
            view.setOnClickListener {
                display = display.copy(shape = shape)
                display.save(this)
                refresh()
            }
        }
        refresh()
    }

    private fun refresh() {
        // 顶部自动检测结论（始终展示真实检测结果，不随手动选择变化）
        binding.deviceSummary.text = getString(
            R.string.device_summary_format,
            categoryLabel(report.deviceCategory),
            osLabel(report.osCategory),
        )

        // 胶囊选中态
        listOf(
            binding.kindPhone to DeviceCategory.PHONE,
            binding.kindWatch to DeviceCategory.WATCH,
            binding.kindOther to DeviceCategory.OTHER,
        ).forEach { (view, category) -> tintChip(view, selectedDevice == category) }
        listOf(
            binding.osAndroid to OsCategory.ANDROID,
            binding.osWear to OsCategory.WEAR_OS,
            binding.osOther to OsCategory.OTHER,
        ).forEach { (view, category) -> tintChip(view, selectedOs == category) }
        listOf(
            binding.shapeAuto to WatchDisplaySettings.Shape.AUTO,
            binding.shapeRound to WatchDisplaySettings.Shape.ROUND,
            binding.shapeRectangle to WatchDisplaySettings.Shape.RECTANGLE,
        ).forEach { (view, shape) -> tintChip(view, display.shape == shape) }

        binding.deviceInfoText.text = buildDeviceInfo()
        binding.systemInfoText.text = buildSystemInfo()
        binding.deviceHint.text = if (selectedDevice == report.deviceCategory && selectedOs == report.osCategory) {
            getString(R.string.device_hint)
        } else {
            getString(R.string.device_hint_manual)
        }
    }

    private fun tintChip(view: android.widget.TextView, selected: Boolean) {
        view.isSelected = selected
        view.setTextColor(
            ContextCompat.getColor(this, if (selected) R.color.bg else R.color.text_primary)
        )
    }

    private fun categoryLabel(category: DeviceCategory): String = getString(
        when (category) {
            DeviceCategory.PHONE -> R.string.device_kind_phone
            DeviceCategory.WATCH -> R.string.device_kind_watch
            DeviceCategory.OTHER -> R.string.device_kind_other
        }
    )

    private fun osLabel(os: OsCategory): String = getString(
        when (os) {
            OsCategory.ANDROID -> R.string.device_os_android
            OsCategory.WEAR_OS -> R.string.device_os_wearos
            OsCategory.OTHER -> R.string.device_os_other
        }
    )

    private fun buildDeviceInfo(): String = buildString {
        appendLine(getString(R.string.device_field_brand, report.brand))
        appendLine(getString(R.string.device_field_model, report.model))
        appendLine(getString(R.string.device_field_device, report.device))
        appendLine(getString(R.string.device_field_product, report.product))
        appendLine(getString(R.string.device_field_hardware, report.hardware))
        appendLine(getString(R.string.device_field_board, report.board))
        appendLine(getString(R.string.device_field_abi, report.abi))
        appendLine(getString(R.string.device_field_screen, report.widthPx, report.heightPx))
        appendLine(getString(R.string.device_field_density, report.densityDpi, report.shortSideDp))
        append(getString(R.string.device_field_round, yesNo(report.round)))
    }

    private fun buildSystemInfo(): String = buildString {
        appendLine(getString(R.string.device_field_selected, categoryLabel(selectedDevice), osLabel(selectedOs)))
        appendLine(getString(R.string.device_field_form, DeviceFormDetector.label(report.form)))
        appendLine(getString(R.string.device_field_release, report.androidVersion))
        appendLine(getString(R.string.device_field_codename, report.codename))
        appendLine(getString(R.string.device_field_sdk, report.sdkInt))
        appendLine(getString(R.string.device_field_patch, report.securityPatch))
        append(getString(R.string.device_field_buildid, report.buildId))
    }

    private fun yesNo(value: Boolean): String = getString(if (value) R.string.device_yes else R.string.device_no)

    override fun onResume() {
        super.onResume()
        if (recreateForDisplaySizeChange()) return
        if (WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
        WatchUi.applySafePadding(binding.deviceRoot, topChrome = binding.deviceToolbar)
    }
}

/** 用户手动选择的设备/系统分类，持久化到 SharedPreferences。 */
internal data class DeviceSelection(val device: DeviceCategory, val os: OsCategory) {
    companion object {
        private const val PREF = "device_selection"
        private const val KEY_DEVICE = "device"
        private const val KEY_OS = "os"

        fun load(context: Context): DeviceSelection? {
            val prefs = context.safeSharedPreferences(PREF)
            val deviceName = prefs.getString(KEY_DEVICE, null) ?: return null
            val osName = prefs.getString(KEY_OS, null) ?: return null
            val device = runCatching { DeviceCategory.valueOf(deviceName) }.getOrNull() ?: return null
            val os = runCatching { OsCategory.valueOf(osName) }.getOrNull() ?: return null
            return DeviceSelection(device, os)
        }

        fun save(context: Context, device: DeviceCategory, os: OsCategory) {
            context.safeSharedPreferences(PREF).edit()
                .putString(KEY_DEVICE, device.name)
                .putString(KEY_OS, os.name)
                .apply()
        }
    }
}
