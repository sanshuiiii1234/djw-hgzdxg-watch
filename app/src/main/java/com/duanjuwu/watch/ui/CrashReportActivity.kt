// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.TextView
import com.duanjuwu.watch.BuildConfig
import com.duanjuwu.watch.R
import com.duanjuwu.watch.player.StartupCrashLog
import java.io.File

/**
 * 启动失败诊断页。
 *
 * 运行在独立 `:crash` 进程：主进程崩溃后由 [StartupCrashLog] 触发，即使主进程稍后被系统结束，
 * 本页仍留在屏幕上，方便用户直接截图或复制完整堆栈发给开发者。
 * 不使用 WatchDisplayActivity / AppContainer，避免再次触发导致崩溃的初始化。
 */
class CrashReportActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_crash_report)
        val report = StartupCrashLog.readCrashReport(this) ?: buildString {
            appendLine("未找到崩溃记录")
            appendLine("version=${BuildConfig.VERSION_NAME}(${BuildConfig.VERSION_CODE})")
            appendLine("device=${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("android=${Build.VERSION.RELEASE} sdk=${Build.VERSION.SDK_INT}")
            appendLine("abis=${Build.SUPPORTED_ABIS.joinToString()}")
        }
        findViewById<TextView>(R.id.crashText).text = report
        findViewById<View>(R.id.copyCrashButton).setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            runCatching {
                clipboard?.setPrimaryClip(ClipData.newPlainText("crash", report))
            }
            findViewById<TextView>(R.id.crashHint).text = getString(R.string.crash_report_copied)
        }
        findViewById<View>(R.id.resetPrefsButton).setOnClickListener { resetPrefsAndRestart() }
        findViewById<View>(R.id.closeCrashButton).setOnClickListener { finish() }
    }

    /**
     * 清掉设置类本地文件（DataStore 偏好 + 显示缩放 SharedPreferences）后重启主进程。
     * 不动收藏/历史数据库与缓存视频；用于偏好文件损坏导致「所有版本都进不去」时自愈。
     */
    private fun resetPrefsAndRestart() {
        runCatching { File(filesDir, "datastore").deleteRecursively() }
        // 直接删文件：偏好 XML 已损坏时 getSharedPreferences 会抛异常，clear() 根本走不到。
        runCatching {
            val prefsDir = File(applicationContext.dataDir, "shared_prefs")
            File(prefsDir, "watch_display.xml").delete()
            File(prefsDir, "watch_display.xml.bak").delete()
        }
        runCatching {
            getSharedPreferences("watch_display", Context.MODE_PRIVATE).edit().clear().commit()
        }
        runCatching { File(filesDir, StartupCrashLog.crashFileName()).delete() }
        val intent = packageManager.getLaunchIntentForPackage(packageName)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            startActivity(intent)
        }
        finish()
    }

    companion object {
        /** 由崩溃处理器或 Application 初始化失败时调用，在独立进程里展示错误页。 */
        fun start(context: Context) {
            val intent = Intent(context.applicationContext, CrashReportActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TASK or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION,
                )
            }
            context.applicationContext.startActivity(intent)
        }
    }
}
