package com.duanjuwu.watch.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** 下载速度文案的分档与边界；纯 JVM 逻辑，不需要 Android 环境。 */
class DownloadSpeedFormatTest {
    @Test
    fun formatSpeed_picksRightUnit() {
        assertEquals("0 KB/s", UpdateApkInstaller.formatSpeed(0L))
        assertEquals("0 KB/s", UpdateApkInstaller.formatSpeed(-1L))
        assertEquals("512 B/s", UpdateApkInstaller.formatSpeed(512L))
        assertEquals("1023 B/s", UpdateApkInstaller.formatSpeed(1023L))
        assertEquals("1 KB/s", UpdateApkInstaller.formatSpeed(1024L))
        assertEquals("512 KB/s", UpdateApkInstaller.formatSpeed(512L * 1024L))
        assertEquals("1.0 MB/s", UpdateApkInstaller.formatSpeed(1024L * 1024L))
        assertEquals("1.5 MB/s", UpdateApkInstaller.formatSpeed(1536L * 1024L))
        assertEquals("10.0 MB/s", UpdateApkInstaller.formatSpeed(10L * 1024L * 1024L))
    }
}
