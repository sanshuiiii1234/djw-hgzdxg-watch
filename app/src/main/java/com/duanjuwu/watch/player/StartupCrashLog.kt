// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.player

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.duanjuwu.watch.BuildConfig
import com.duanjuwu.watch.ui.CrashReportActivity
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * 启动崩溃自诊断。
 *
 * 背景：v2.28 起有个别设备反馈「能安装、点图标闪一下退回桌面」，无日志、仅个别机型，
 * 静态无法定位。这里在 Application 最早期挂一个全局未捕获异常处理器，把崩溃堆栈同步
 * 落盘到 [crashFile]；下次能进设置页时由 PlayerDiagLog 读出并并入诊断报告，用户导出即可。
 *
 * 仅保留**最后一次**崩溃，文件上限 [MAX_CHARS]，避免反复崩溃撑爆存储。捕获后仍把异常
 * 转交原 handler，保持系统默认崩溃/上报行为不变。
 */
object StartupCrashLog {
    private const val TAG = "StartupCrash"
    private const val FILE_NAME = "startup_crash.txt"
    private const val MAX_CHARS = 8_000
    private const val MAX_STACK_LINES = 16
    private const val CRASH_MARKER = "startup_crash"
    /** 留给 :crash 进程启动并完成首帧的时间。 */
    private const val CRASH_SCREEN_GRACE_MS = 1_400L

    @Volatile
    private var installed = false

    /** 必须在 Application.onCreate 最早期调用（早于任何可能抛异常的初始化）。 */
    fun install(context: Context) {
        if (installed) return
        installed = true
        val app = context.applicationContext
        val file = crashFile(app)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { writeCrash(file, thread.name, throwable) }
            // 在独立 :crash 进程里弹出可截图/可复制的错误页，再交回系统结束进程。
            // 必须先让错误页进程拿到启动请求并完成绘制，否则主进程立刻被杀就什么都看不到。
            runCatching { CrashReportActivity.start(app) }
            runCatching { Thread.sleep(CRASH_SCREEN_GRACE_MS) }
            if (previous != null) {
                previous.uncaughtException(thread, throwable)
            } else {
                android.os.Process.killProcess(android.os.Process.myPid())
                kotlin.system.exitProcess(10)
            }
        }
    }

    /** 主动记录一次启动异常（例如 Application 内同步初始化失败但未抛出时）。 */
    fun record(context: Context, threadName: String, throwable: Throwable) {
        runCatching { writeCrash(crashFile(context.applicationContext), threadName, throwable) }
    }

    fun crashFile(context: Context): File = File(context.applicationContext.filesDir, FILE_NAME)

    fun crashFileName(): String = FILE_NAME

    /**
     * 读取上次崩溃报告（只读不删）。返回 null 表示没有。
     * 不删是为了让「并入诊断事件」与「导出完整报告」两条路径都能取到；新崩溃会覆盖本文件。
     */
    fun readCrashReport(context: Context): String? {
        val file = crashFile(context)
        val text = try {
            if (file.isFile) file.readText(Charsets.UTF_8) else null
        } catch (_: Exception) {
            null
        }
        return text?.takeIf { it.isNotBlank() }
    }

    /** 仅供诊断日志使用的事件名前缀，便于在报告里检索。 */
    fun marker(): String = CRASH_MARKER

    private fun writeCrash(file: File, threadName: String, throwable: Throwable) {
        val sw = StringWriter()
        PrintWriter(sw).use { throwable.printStackTrace(it) }
        val report = format(
            threadName = threadName,
            throwable = throwable,
            stackTrace = sw.toString(),
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            sdk = Build.VERSION.SDK_INT,
            model = "${Build.MANUFACTURER} ${Build.MODEL}",
        )
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(report.take(MAX_CHARS), Charsets.UTF_8)
        }.onFailure { Log.w(TAG, "write crash failed: ${it.message}") }
        Log.e(TAG, "uncaught on $threadName", throwable)
    }

    /**
     * 纯函数：组装崩溃报告文本，便于单测。堆栈只取前 [MAX_STACK_LINES] 行。
     */
    internal fun format(
        threadName: String,
        throwable: Throwable,
        stackTrace: String,
        versionName: String,
        versionCode: Int,
        sdk: Int,
        model: String,
    ): String = buildString {
        append("$CRASH_MARKER v=$versionName($versionCode) sdk=$sdk device=$model thread=$threadName\n")
        append("exception=${throwable.javaClass.name} message=${throwable.message.orEmpty()}\n")
        val cause = throwable.cause
        if (cause != null && cause !== throwable) {
            append("cause=${cause.javaClass.name} message=${cause.message.orEmpty()}\n")
        }
        append("stack:\n")
        stackTrace.lineSequence().take(MAX_STACK_LINES).forEach { append(it).append('\n') }
    }
}
