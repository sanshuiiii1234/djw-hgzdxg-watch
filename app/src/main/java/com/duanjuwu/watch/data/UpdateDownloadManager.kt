package com.duanjuwu.watch.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * 应用级后台下载管理器。
 *
 * 生命周期绑定 Application 进程而非某个 Activity：切页面、锁屏、按返回都不会中断下载。
 * 状态用 [StateFlow] 暴露，设置页 / 前台服务各自订阅，重新进入页面能恢复进度。
 *
 * 状态机要点（修复历史 bug）：
 * - **每轮下载持有独立取消标志**：旧轮不会被新一轮 `start()` 重置后又"复活"，
 *   取消后旧协程一定退出，不会出现两个协程抢写同一个 `.part`；
 * - **轮次隔离**：每轮分配自增 [runSeq]，旧轮的回调 / 结果一律丢弃，
 *   不会把新一轮状态误标成失败；
 * - **换线路诚实归零**：不再用 `maxOf` 做"只增不减"，换线路时进度与速度归零，
 *   杜绝"进度 100% 却仍在连接线路 3/4、速度还在变"的假象。
 */
object UpdateDownloadManager {
    enum class Status { IDLE, DOWNLOADING, SUCCEEDED, FAILED, CANCELLED, INSTALLING }

    data class State(
        val status: Status = Status.IDLE,
        val versionName: String = "",
        val percent: Int = 0,
        val totalBytes: Long = 0L,
        val attempt: Int = 0,
        val attemptTotal: Int = 0,
        val speedBytesPerSec: Long = 0L,
        val message: String? = null,
        val apkPath: String? = null,
        /** 每次状态推进递增，供 UI 去重终态提示（避免一次失败弹多次）。 */
        val eventId: Long = 0L,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** 轮次序号：每轮下载自增，旧轮回调凭此丢弃。 */
    private val runSeq = AtomicLong(0)

    /** 当前轮次的取消标志；旧轮持有自己的引用，不会被新一轮重置。 */
    @Volatile
    private var activeCancel: AtomicBoolean? = null

    private var eventSeq = 0L

    private fun emit(state: State) {
        _state.value = state.copy(eventId = ++eventSeq)
    }

    fun isActive(): Boolean = _state.value.status == Status.DOWNLOADING

    /** 启动下载（幂等）：已在下载同一版本时直接返回。 */
    fun start(context: Context, release: RemoteUpdate.Release) {
        if (_state.value.status == Status.DOWNLOADING) return
        // 终止上一轮残留协程：旧标志置位 + 关闭其连接（若仍在读）
        activeCancel?.set(true)
        UpdateApkInstaller.abortActiveDownload()

        val myRun = runSeq.incrementAndGet()
        val cancel = AtomicBoolean(false)
        activeCancel = cancel

        emit(
            State(
                status = Status.DOWNLOADING,
                versionName = release.versionName,
                totalBytes = release.assetSize,
                attempt = 0,
                attemptTotal = release.downloadUrls.size,
            ),
        )
        val app = context.applicationContext
        scope.launch {
            val result = runCatching {
                UpdateApkInstaller.download(
                    context = app,
                    url = release.downloadUrls.first(),
                    apkName = release.assetName,
                    versionName = release.versionName,
                    cancel = cancel,
                    urls = release.downloadUrls,
                    expectedSize = release.assetSize,
                    expectedSha256 = release.assetDigest,
                    onStage = { attempt, total ->
                        if (isCurrentRun(myRun) && _state.value.status == Status.DOWNLOADING) {
                            val cur = _state.value
                            // 换线路：诚实把进度与速度归零，避免"只增不减"假 100%
                            val reset = DownloadProgressRules.isNewLine(cur.attempt, attempt)
                            emit(
                                cur.copy(
                                    attempt = attempt,
                                    attemptTotal = total,
                                    percent = if (reset) 0 else cur.percent,
                                    speedBytesPerSec = if (reset) 0L else cur.speedBytesPerSec,
                                ),
                            )
                        }
                    },
                    onProgress = { raw ->
                        if (isCurrentRun(myRun) && _state.value.status == Status.DOWNLOADING) {
                            val cur = _state.value
                            val shown = DownloadProgressRules.clampPercent(raw)
                            if (shown != cur.percent) emit(cur.copy(percent = shown))
                        }
                    },
                    onSpeed = { bps ->
                        if (isCurrentRun(myRun) && _state.value.status == Status.DOWNLOADING) {
                            val cur = _state.value
                            if (cur.speedBytesPerSec != bps) emit(cur.copy(speedBytesPerSec = bps))
                        }
                    },
                )
            }
            // 旧轮 / 已取消 / 已不是下载态：一律丢弃，避免污染新一轮
            if (!isCurrentRun(myRun)) return@launch
            val cur = _state.value
            if (cur.status != Status.DOWNLOADING) return@launch
            result.fold(
                onSuccess = { file ->
                    emit(
                        cur.copy(
                            status = Status.SUCCEEDED,
                            percent = 100,
                            speedBytesPerSec = 0L,
                            apkPath = file.absolutePath,
                        ),
                    )
                },
                onFailure = { error ->
                    emit(cur.copy(status = Status.FAILED, speedBytesPerSec = 0L, message = error.message))
                },
            )
        }
    }

    private fun isCurrentRun(run: Long): Boolean = runSeq.get() == run

    /**
     * 取消当前下载：置取消标志 + 关闭底层连接，并立即落到 CANCELLED 终态。
     * 旧协程凭自己的标志退出，回调/结果被 [isCurrentRun] 丢弃。
     */
    fun cancel() {
        if (_state.value.status == Status.DOWNLOADING) {
            activeCancel?.set(true)
            UpdateApkInstaller.abortActiveDownload()
            emit(_state.value.copy(status = Status.CANCELLED, speedBytesPerSec = 0L))
        }
    }

    /**
     * 一次性取出下载完成的包路径；取出后状态转为 [Status.INSTALLING]，
     * 避免设置页与通知同时调起安装。没有可消费的成功态时返回 null。
     */
    fun consumeSuccess(): String? {
        val st = _state.value
        return if (st.status == Status.SUCCEEDED && st.apkPath != null) {
            emit(st.copy(status = Status.INSTALLING))
            st.apkPath
        } else {
            null
        }
    }

    /**
     * 完全回到初始态。仅在非下载中时生效；顺手置位旧轮标志并断开连接，
     * 确保任何残留协程快速退出，避免"取消后又续跑"。
     */
    fun reset() {
        if (_state.value.status == Status.DOWNLOADING) return
        activeCancel?.set(true)
        UpdateApkInstaller.abortActiveDownload()
        activeCancel = null
        emit(State())
    }
}
