package com.duanjuwu.watch.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.duanjuwu.watch.R
import com.duanjuwu.watch.data.UpdateApkInstaller
import com.duanjuwu.watch.ui.UpdateActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 前台服务：把更新下载挂到进程级前台服务，切页面 / 锁屏 / 按返回都不会中断。
 * 通知常驻显示进度；完成后点击可回到设置页安装；取消会中止下载。
 */
class UpdateDownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val stopped = AtomicBoolean(false)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                UpdateDownloadManager.cancel()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_OPEN -> {
                // 通知点击：回到独立更新页，页面依据当前全局状态恢复进度 / 安装 / 失败提示
                runCatching {
                    startActivity(
                        Intent(this, UpdateActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        },
                    )
                }
                return START_STICKY
            }
        }

        val notification = buildNotification(UpdateDownloadManager.state.value)
        try {
            startForeground(NOTIFICATION_ID, notification)
        } catch (t: Throwable) {
            // 极少数裁剪 ROM 不支持前台服务：降级为普通通知，下载仍在应用级协程继续
            notifyCompat(notification)
        }
        observeState()
        return START_STICKY
    }

    private fun observeState() {
        UpdateDownloadManager.state
            .onEach { notifyCompat(buildNotification(it)) }
            .filter { it.status in TERMINAL_STATUSES }
            .onEach { stopSelfSafely() }
            .launchIn(scope)
    }

    private fun stopSelfSafely() {
        if (stopped.compareAndSet(false, true)) stopSelf()
    }

    private fun notifyCompat(notification: android.app.Notification) {
        try {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification)
        } catch (_: Throwable) {
            // 忽略：通知权限被关时下载不受影响
        }
    }

    private fun buildNotification(state: UpdateDownloadManager.State): android.app.Notification {
        val openIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, UpdateDownloadService::class.java).setAction(ACTION_OPEN),
            pendingFlags(),
        )
        val cancelIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, UpdateDownloadService::class.java).setAction(ACTION_CANCEL),
            pendingFlags(),
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_settings_update)
            .setOngoing(state.status == UpdateDownloadManager.Status.DOWNLOADING)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)

        when (state.status) {
            UpdateDownloadManager.Status.DOWNLOADING -> {
                val waiting = state.speedBytesPerSec <= 0L
                val percent = DownloadProgressRules.displayPercent(state.percent, completed = false)
                val label = if (waiting && state.attemptTotal > 1 && state.attempt in 1..state.attemptTotal) {
                    getString(R.string.remote_update_download_connecting, state.attempt, state.attemptTotal)
                } else {
                    val percentText = getString(R.string.remote_update_download_percent, percent)
                    if (!waiting) {
                        getString(
                            R.string.remote_update_download_speed_inline,
                            percentText,
                            UpdateApkInstaller.formatSpeed(state.speedBytesPerSec),
                        )
                    } else {
                        percentText
                    }
                }
                builder.setContentTitle(getString(R.string.remote_update_bg_title, state.versionName))
                    .setContentText(label)
                    .setProgress(100, percent, false)
                    .addAction(0, getString(R.string.remote_update_bg_cancel), cancelIntent)
            }
            UpdateDownloadManager.Status.SUCCEEDED,
            UpdateDownloadManager.Status.INSTALLING,
            -> {
                builder.setContentTitle(getString(R.string.remote_update_bg_done_title))
                    .setContentText(getString(R.string.remote_update_bg_done_body, state.versionName))
                    .setAutoCancel(true)
            }
            UpdateDownloadManager.Status.FAILED -> {
                builder.setContentTitle(getString(R.string.remote_update_bg_failed_title))
                    .setContentText(state.message ?: getString(R.string.error_generic))
                    .setAutoCancel(true)
            }
            UpdateDownloadManager.Status.CANCELLED -> {
                builder.setContentTitle(getString(R.string.remote_update_bg_cancelled))
                    .setContentText(getString(R.string.remote_update_bg_cancelled_body))
                    .setAutoCancel(true)
            }
            UpdateDownloadManager.Status.IDLE -> {
                builder.setContentTitle(getString(R.string.remote_update_bg_title, ""))
                    .setContentText(getString(R.string.remote_update_downloading))
            }
        }
        return builder.build()
    }

    private fun pendingFlags(): Int =
        PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.remote_update_bg_channel),
            NotificationManager.IMPORTANCE_LOW,
        ).apply { description = getString(R.string.remote_update_bg_channel_desc) }
        manager.createNotificationChannel(channel)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "update_download"
        private const val NOTIFICATION_ID = 4107
        private const val ACTION_CANCEL = "com.duanjuwu.watch.action.UPDATE_CANCEL"
        private const val ACTION_OPEN = "com.duanjuwu.watch.action.UPDATE_OPEN"
        private val TERMINAL_STATUSES = setOf(
            UpdateDownloadManager.Status.SUCCEEDED,
            UpdateDownloadManager.Status.INSTALLING,
            UpdateDownloadManager.Status.FAILED,
            UpdateDownloadManager.Status.CANCELLED,
        )

        fun start(context: Context) {
            val intent = Intent(context.applicationContext, UpdateDownloadService::class.java)
            ContextCompat.startForegroundService(context.applicationContext, intent)
        }

        fun cancel(context: Context) {
            val intent = Intent(context.applicationContext, UpdateDownloadService::class.java)
                .setAction(ACTION_CANCEL)
            runCatching { context.applicationContext.startService(intent) }
        }
    }
}
