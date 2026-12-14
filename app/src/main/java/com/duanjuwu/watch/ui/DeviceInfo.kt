package com.duanjuwu.watch.ui

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.util.DisplayMetrics
import kotlin.math.min

/**
 * 设备 / 系统信息自动检测。
 *
 * 目标：单 APK 自动识别「手机 / 手表 / 其他」与「Android / WearOS / 其他」，
 * 供设备页展示，并驱动界面按检测到的形态自动适配。检测全部走平台 API，
 * 只读、不申请额外权限；任何一项拿不到都回落到 "未知"，绝不抛异常崩溃。
 */
internal enum class DeviceCategory { PHONE, WATCH, OTHER }
internal enum class OsCategory { ANDROID, WEAR_OS, OTHER }

internal data class DeviceReport(
    val deviceCategory: DeviceCategory,
    val osCategory: OsCategory,
    val form: DeviceForm,
    // 设备
    val manufacturer: String,
    val brand: String,
    val model: String,
    val device: String,
    val product: String,
    val hardware: String,
    val board: String,
    val abi: String,
    // 系统
    val androidVersion: String,
    val sdkInt: Int,
    val codename: String,
    val securityPatch: String,
    val buildId: String,
    // 屏幕
    val widthPx: Int,
    val heightPx: Int,
    val densityDpi: Int,
    val density: Float,
    val shortSideDp: Int,
    val round: Boolean,
    val watchFeature: Boolean,
    val uiModeWatch: Boolean,
)

internal object DeviceInfo {

    private const val WEAR_FEATURE = "android.hardware.type.watch"

    fun collect(context: Context): DeviceReport {
        val app = context.applicationContext
        val pm = app.packageManager
        val config = app.resources.configuration
        val metrics = app.resources.displayMetrics

        val watchFeature = safe { pm.hasSystemFeature(WEAR_FEATURE) } ?: false
        val uiModeWatch = (config.uiMode and Configuration.UI_MODE_TYPE_MASK) ==
            Configuration.UI_MODE_TYPE_WATCH
        val round = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && config.isScreenRound
        val form = DeviceFormDetector.of(app)

        val abi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            Build.SUPPORTED_ABIS.firstOrNull()
        } else {
            @Suppress("DEPRECATION")
            Build.CPU_ABI
        }

        return DeviceReport(
            deviceCategory = classifyDevice(form),
            osCategory = classifyOs(watchFeature, uiModeWatch, Build.VERSION.RELEASE),
            form = form,
            manufacturer = safe { Build.MANUFACTURER }.orEmpty().ifBlank { "未知" },
            brand = safe { Build.BRAND }.orEmpty().ifBlank { "未知" },
            model = safe { Build.MODEL }.orEmpty().ifBlank { "未知" },
            device = safe { Build.DEVICE }.orEmpty().ifBlank { "未知" },
            product = safe { Build.PRODUCT }.orEmpty().ifBlank { "未知" },
            hardware = safe { Build.HARDWARE }.orEmpty().ifBlank { "未知" },
            board = safe { Build.BOARD }.orEmpty().ifBlank { "未知" },
            abi = abi?.takeIf { it.isNotBlank() } ?: "未知",
            androidVersion = safe { Build.VERSION.RELEASE }.orEmpty().ifBlank { "未知" },
            sdkInt = Build.VERSION.SDK_INT,
            codename = sdkCodename(Build.VERSION.SDK_INT),
            securityPatch = safe { Build.VERSION.SECURITY_PATCH }.orEmpty().ifBlank { "未知" },
            buildId = safe { Build.ID }.orEmpty().ifBlank { "未知" },
            widthPx = metrics.widthPixels,
            heightPx = metrics.heightPixels,
            densityDpi = metrics.densityDpi,
            density = metrics.density,
            shortSideDp = shortSideDp(metrics),
            round = round,
            watchFeature = watchFeature,
            uiModeWatch = uiModeWatch,
        )
    }

    /** 设备形态 → 设备页第一层胶囊。 */
    fun classifyDevice(form: DeviceForm): DeviceCategory = when (form) {
        DeviceForm.PHONE -> DeviceCategory.PHONE
        DeviceForm.SQUARE_WATCH, DeviceForm.ROUND_WATCH, DeviceForm.WEAR_OS -> DeviceCategory.WATCH
    }

    /** 纯函数版本：给单测覆盖判定边界（feature / uiMode / 版本字符串）。 */
    fun classifyOs(
        watchFeature: Boolean,
        uiModeWatch: Boolean,
        release: String?,
    ): OsCategory = when {
        watchFeature || uiModeWatch -> OsCategory.WEAR_OS
        release.isNullOrBlank() -> OsCategory.OTHER
        else -> OsCategory.ANDROID
    }

    /** SDK 等级 → 大众能看懂的 Android 代号。 */
    fun sdkCodename(sdk: Int): String = when {
        sdk == 36 -> "Android 16"
        sdk in 37..39 -> "Android 16+"
        sdk == 35 -> "Android 15"
        sdk == 34 -> "Android 14"
        sdk == 33 -> "Android 13"
        sdk == 32 -> "Android 12L"
        sdk == 31 -> "Android 12"
        sdk == 30 -> "Android 11"
        sdk == 29 -> "Android 10"
        sdk == 28 -> "Android 9 (Pie)"
        sdk == 27 -> "Android 8.1 (Oreo)"
        sdk == 26 -> "Android 8.0 (Oreo)"
        sdk == 25 -> "Android 7.1 (Nougat)"
        sdk == 24 -> "Android 7.0 (Nougat)"
        sdk == 23 -> "Android 6.0 (Marshmallow)"
        sdk == 22 -> "Android 5.1 (Lollipop)"
        sdk == 21 -> "Android 5.0 (Lollipop)"
        sdk in 1..19 -> "Android 4.x 或更早"
        else -> "未知（API $sdk）"
    }

    /** 短边 dp，用于判断设备尺度。 */
    fun shortSideDp(metrics: DisplayMetrics): Int {
        val shortPx = min(metrics.widthPixels, metrics.heightPixels)
        val density = metrics.density.coerceAtLeast(0.01f)
        return (shortPx / density).toInt()
    }

    private inline fun <T> safe(block: () -> T): T? = try {
        block()
    } catch (t: Throwable) {
        null
    }
}
