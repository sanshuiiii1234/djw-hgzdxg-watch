package com.duanjuwu.watch.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** 设备 / 系统分类与 SDK 代号映射：纯函数，JVM 上覆盖检测边界。 */
class DeviceInfoTest {

    @Test
    fun deviceCategoryFromForm() {
        assertEquals(DeviceCategory.PHONE, DeviceInfo.classifyDevice(DeviceForm.PHONE))
        assertEquals(DeviceCategory.WATCH, DeviceInfo.classifyDevice(DeviceForm.SQUARE_WATCH))
        assertEquals(DeviceCategory.WATCH, DeviceInfo.classifyDevice(DeviceForm.ROUND_WATCH))
        assertEquals(DeviceCategory.WATCH, DeviceInfo.classifyDevice(DeviceForm.WEAR_OS))
    }

    @Test
    fun osCategoryFromFeatures() {
        // watch feature 或 uiMode=watch 都判为 WearOS
        assertEquals(OsCategory.WEAR_OS, DeviceInfo.classifyOs(true, false, "13"))
        assertEquals(OsCategory.WEAR_OS, DeviceInfo.classifyOs(false, true, "13"))
        // 普通 Android
        assertEquals(OsCategory.ANDROID, DeviceInfo.classifyOs(false, false, "13"))
        // 版本缺失 → 其他
        assertEquals(OsCategory.OTHER, DeviceInfo.classifyOs(false, false, null))
        assertEquals(OsCategory.OTHER, DeviceInfo.classifyOs(false, false, ""))
    }

    @Test
    fun sdkCodenameMapping() {
        assertEquals("Android 16", DeviceInfo.sdkCodename(36))
        assertEquals("Android 15", DeviceInfo.sdkCodename(35))
        assertEquals("Android 14", DeviceInfo.sdkCodename(34))
        assertEquals("Android 13", DeviceInfo.sdkCodename(33))
        assertEquals("Android 12L", DeviceInfo.sdkCodename(32))
        assertEquals("Android 12", DeviceInfo.sdkCodename(31))
        assertEquals("Android 10", DeviceInfo.sdkCodename(29))
        assertEquals("Android 9 (Pie)", DeviceInfo.sdkCodename(28))
        assertEquals("Android 8.0 (Oreo)", DeviceInfo.sdkCodename(26))
        assertEquals("Android 6.0 (Marshmallow)", DeviceInfo.sdkCodename(23))
        assertEquals("未知（API 99）", DeviceInfo.sdkCodename(99))
    }

    @Test
    fun deviceSelectionRoundTrip() {
        // 仅验证 data class 承载，不依赖 Android SharedPreferences
        val selection = DeviceSelection(DeviceCategory.WATCH, OsCategory.WEAR_OS)
        assertEquals(DeviceCategory.WATCH, selection.device)
        assertEquals(OsCategory.WEAR_OS, selection.os)
    }
}
