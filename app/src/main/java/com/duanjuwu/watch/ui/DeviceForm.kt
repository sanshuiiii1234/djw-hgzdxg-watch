package com.duanjuwu.watch.ui

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import kotlin.math.min

/**
 * 设备形态。单 APK 同时覆盖手机、方屏/圆屏手表与 WearOS。
 *
 * 不能只看短边 dp：360dp 宽的普通手机以前会被 [WatchUi.isCompactWatch] 当成手表，
 * 于是忽略系统栏 inset、边距按手表收紧、横竖屏也锁死。这里先按系统特征分流，
 * 再按屏幕几何区分方屏与长条屏。
 */
internal enum class DeviceForm {
    PHONE,
    SQUARE_WATCH,
    ROUND_WATCH,
    WEAR_OS,
    ;

    val isWatch: Boolean get() = this != PHONE
}

internal object DeviceFormDetector {
    private const val WEAR_FEATURE = "android.hardware.type.watch"
    private const val SQUARE_MAX_SHORT_DP = 480f

    fun of(context: Context): DeviceForm {
        // 用平台资源，避免应用内 density 缩放改变判定结果。
        val platform = context.applicationContext
        val config = platform.resources.configuration
        val wearFeature = runCatching { platform.packageManager.hasSystemFeature(WEAR_FEATURE) }
            .getOrDefault(false)
        val wearMode = (config.uiMode and Configuration.UI_MODE_TYPE_MASK) ==
            Configuration.UI_MODE_TYPE_WATCH
        if (wearFeature || wearMode) return DeviceForm.WEAR_OS

        val round = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && config.isScreenRound
        if (round) return DeviceForm.ROUND_WATCH

        return fromGeometry(
            widthPx = context.resources.displayMetrics.widthPixels,
            heightPx = context.resources.displayMetrics.heightPixels,
            density = context.resources.displayMetrics.density,
            isRound = round,
            isWear = false,
        )
    }

    fun isWatch(context: Context): Boolean = of(context).isWatch

    fun isWearOs(context: Context): Boolean = of(context) == DeviceForm.WEAR_OS

    /** 纯函数版本，供 JVM 单测覆盖判定边界。 */
    fun fromGeometry(
        widthPx: Int,
        heightPx: Int,
        density: Float,
        isRound: Boolean,
        isWear: Boolean,
    ): DeviceForm = when {
        isWear -> DeviceForm.WEAR_OS
        isRound -> DeviceForm.ROUND_WATCH
        min(widthPx, heightPx) / density.coerceAtLeast(0.01f) <= SQUARE_MAX_SHORT_DP &&
            WatchDisplayGeometry.isNearlySquare(widthPx, heightPx) -> DeviceForm.SQUARE_WATCH
        else -> DeviceForm.PHONE
    }

    /** 供日志/诊断使用。 */
    fun label(form: DeviceForm): String = when (form) {
        DeviceForm.PHONE -> "phone"
        DeviceForm.SQUARE_WATCH -> "square-watch"
        DeviceForm.ROUND_WATCH -> "round-watch"
        DeviceForm.WEAR_OS -> "wear-os"
    }
}
