package com.duanjuwu.watch.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.appcompat.app.AlertDialog
import com.duanjuwu.watch.BuildConfig
import com.duanjuwu.watch.R
import com.duanjuwu.watch.data.AppNotice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 应用内公告的弹窗与列表展示，供首页（冷启动弹窗）与设置页（站内消息入口）复用。
 *
 * 数据来自仓库 notice.json，改文件即可下发，无需发 APK。
 * 本类只负责「展示 + 标记已读」，纯选择/解析逻辑在 [AppNotice]。
 */
object NoticePresenter {

    private const val TAG = "AppNotice"

    /**
     * 冷启动检查：拉取公告 → 选一条未读且符合版本门控的 → 弹窗。
     * 必须在主线程调用；网络在 IO 线程。返回是否真的弹了窗。
     *
     * @param markSeen 弹窗出现后是否立即标记已读并落盘；首页冷启动传 true。
     */
    suspend fun showNewNoticeIfAny(
        context: Context,
        seenIds: Set<String>,
        markSeen: suspend (String) -> Unit,
    ): Boolean {
        val notices = withContext(Dispatchers.IO) { AppNotice.fetch() }
        if (notices.isEmpty()) return false
        val current = AppNotice.pickCurrent(
            notices = notices,
            currentVersion = BuildConfig.VERSION_NAME,
            seenIds = seenIds,
        ) ?: return false
        showDetail(context, current, onShown = { Log.i(TAG, "show notice ${current.id}") })
        runCatching { markSeen(current.id) }
        return true
    }

    /**
     * 设置页「站内消息」入口：拉取全部公告，列表展示；点某条看详情。
     * 不走已读过滤（用户主动查看历史）。主线程调用。
     */
    suspend fun showInbox(context: Context) {
        val notices = withContext(Dispatchers.IO) { AppNotice.fetch() }
        if (notices.isEmpty()) {
            AlertDialog.Builder(context, R.style.Theme_HongguoWatch_AlertDialog)
                .setTitle(R.string.inbox_title)
                .setMessage(R.string.inbox_load_failed)
                .setPositiveButton(R.string.notice_ack, null)
                .show()
            return
        }
        val titles = notices.map { it.title.ifBlank { it.id } }.toTypedArray()
        AlertDialog.Builder(context, R.style.Theme_HongguoWatch_AlertDialog)
            .setTitle(R.string.inbox_title)
            .setItems(titles) { _, which ->
                showDetail(context, notices[which], onShown = {})
            }
            .setPositiveButton(R.string.notice_ack, null)
            .show()
    }

    /** 弹一条公告详情，按 action 附加主操作按钮。 */
    private fun showDetail(
        context: Context,
        notice: AppNotice.Notice,
        onShown: () -> Unit,
    ) {
        val builder = AlertDialog.Builder(context, R.style.Theme_HongguoWatch_AlertDialog)
            .setTitle(notice.title.ifBlank { context.getString(R.string.inbox_title) })
            .setMessage(notice.body)
            .setPositiveButton(R.string.notice_ack, null)

        when (notice.action) {
            AppNotice.Notice.ACTION_UPDATE -> {
                builder.setNeutralButton(R.string.notice_go_update) { _, _ ->
                    context.startActivity(Intent(context, UpdateActivity::class.java))
                }
            }
            AppNotice.Notice.ACTION_LINK -> {
                if (notice.actionUrl.isNotBlank()) {
                    builder.setNeutralButton(R.string.notice_open_link) { _, _ ->
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(notice.actionUrl))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    }
                }
            }
        }
        builder.show()
        onShown()
    }
}
