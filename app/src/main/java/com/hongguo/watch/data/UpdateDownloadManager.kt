package com.hongguo.watch.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 应用级后台下载管理器。
 *
 * 生命周期绑定 Application 进程而非某个 Activity：切页面、锁屏、按返回都不会中断下载。
 * 状态用 [StateFlow] 暴露，设置页 / 前台服务各自订阅，重新进入页面能恢复进度。
 * 换线路时下载器会回传 0%，这里保证进度只增不减，避免进度条倒跳。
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
    private val cancelFlag = AtomicBoolean(false)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var eventSeq = 0L

    private fun emit(state: State) {
        _state.value = state.copy(eventId = ++eventSeq)
    }

    fun isActive(): Boolean = _state.value.status == Status.DOWNLOADING

    /** 启动下载（幂等）：已在下载同一版本时直接返回。 */
    fun start(context: Context, release: RemoteUpdate.Release) {
        if (_state.value.status == Status.DOWNLOADING) return
        cancelFlag.set(false)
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
                    cancel = cancelFlag,
                    urls = release.downloadUrls,
                    expectedSize = release.assetSize,
                    expectedSha256 = release.assetDigest,
                    onStage = { attempt, total ->
                        val cur = _state.value
                        if (cur.status == Status.DOWNLOADING) {
                            emit(cur.copy(attempt = attempt, attemptTotal = total))
                        }
                    },
                    onProgress = { raw ->
                        val cur = _state.value
                        if (cur.status == Status.DOWNLOADING) {
                            val shown = maxOf(raw, cur.percent).coerceIn(0, 100)
                            if (shown != cur.percent) emit(cur.copy(percent = shown))
                        }
                    },
                    onSpeed = { bps ->
                        val cur = _state.value
                        if (cur.status == Status.DOWNLOADING && cur.speedBytesPerSec != bps) {
                            emit(cur.copy(speedBytesPerSec = bps))
                        }
                    },
                )
            }
            val cur = _state.value
            if (cancelFlag.get() || cur.status != Status.DOWNLOADING) return@launch
            result.fold(
                onSuccess = { file ->
                    emit(cur.copy(status = Status.SUCCEEDED, percent = 100, apkPath = file.absolutePath))
                },
                onFailure = { error ->
                    emit(cur.copy(status = Status.FAILED, message = error.message))
                },
            )
        }
    }

    /** 取消当前下载；download() 会在下一个读字节处中止并删除半成品。 */
    fun cancel() {
        if (_state.value.status == Status.DOWNLOADING) {
            cancelFlag.set(true)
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

    fun reset() {
        cancelFlag.set(false)
        emit(State())
    }
}
