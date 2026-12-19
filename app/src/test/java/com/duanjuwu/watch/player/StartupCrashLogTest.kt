// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupCrashLogTest {
    @Test
    fun format_includesDeviceVersionExceptionAndStack() {
        val err = IllegalStateException("boom")
        val report = StartupCrashLog.format(
            threadName = "main",
            throwable = err,
            stackTrace = "java.lang.IllegalStateException: boom\n  at com.x.A.onCreate(A.kt:10)\n  at com.x.B.main(B.kt:2)",
            versionName = "2.29.2-beta",
            versionCode = 155,
            sdk = 28,
            model = "oem watch1",
        )
        assertTrue(report.contains("v=2.29.2-beta(155)"))
        assertTrue(report.contains("sdk=28"))
        assertTrue(report.contains("device=oem watch1"))
        assertTrue(report.contains("thread=main"))
        assertTrue(report.contains("exception=java.lang.IllegalStateException"))
        assertTrue(report.contains("message=boom"))
        assertTrue(report.contains("at com.x.A.onCreate(A.kt:10)"))
        assertTrue(report.startsWith(StartupCrashLog.marker()))
    }

    @Test
    fun format_capsStackTraceLines() {
        val stack = (1..40).joinToString("\n") { "  at frame$it" }
        val report = StartupCrashLog.format(
            threadName = "main",
            throwable = RuntimeException("x"),
            stackTrace = stack,
            versionName = "v",
            versionCode = 1,
            sdk = 30,
            model = "m",
        )
        assertTrue(report.contains("at frame1"))
        assertTrue(report.contains("at frame16"))
        assertFalse("堆栈超过 16 行应被截断", report.contains("at frame17"))
    }

    @Test
    fun format_includesCauseWhenPresent() {
        val err = RuntimeException("outer", IllegalArgumentException("inner"))
        val report = StartupCrashLog.format(
            threadName = "main",
            throwable = err,
            stackTrace = "stack",
            versionName = "v",
            versionCode = 1,
            sdk = 30,
            model = "m",
        )
        assertTrue(report.contains("cause=java.lang.IllegalArgumentException"))
        assertTrue(report.contains("message=inner"))
    }
}
