package com.duanjuwu.watch.player

import android.content.Context
import android.graphics.SurfaceTexture
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.TextureView
import com.duanjuwu.watch.BuildConfig
import com.duanjuwu.watch.data.model.StreamInfo
import com.duanjuwu.watch.upstream.RemoteVideo
import tv.danmaku.ijk.media.player.IMediaPlayer
import tv.danmaku.ijk.media.player.IjkMediaPlayer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 轻量 IJK 会话：TextureView 出画、软/硬解开关、速度、seek。
 * 画面用 [VideoAspectHelper] 按 [VideoResizeMode] + 用户缩放变换。
 * 不重写主播放器架构；由 PlayerActivity 在手表路径选用。
 */
class IjkPlayerEngine(
    private val context: Context,
    private val textureView: TextureView,
    private val softDecode: Boolean,
    private val listener: Listener,
    /** 脆弱 SoC 软解：更强丢帧 + 更小缓冲，降低久播发热/PPT。 */
    private val lightSoftLoad: Boolean = false,
) {
    interface Listener {
        fun onPrepared()
        fun onFirstFrame()
        fun onBuffering(buffering: Boolean)
        fun onCompletion()
        fun onError(what: Int, extra: Int, message: String?)
        fun onVideoSize(width: Int, height: Int, sarNum: Int, sarDen: Int)
    }

    private var player: IjkMediaPlayer? = null
    private var surface: Surface? = null
    private var remote: RemoteVideo? = null
    private val released = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var prepared = false
    private var prepareTimeoutMs = PREPARE_TIMEOUT_MS
    private val prepareTimeout = Runnable {
        if (released.get() || prepared) return@Runnable
        PlayerDiagLog.w("ijk prepare timeout ${prepareTimeoutMs}ms, dump native log")
        Thread({ NativeLogDump.dumpIjk("prepare_timeout") }, "hg-nativelog").start()
        listener.onError(-10001, 0, "ijk prepare timeout ${prepareTimeoutMs}ms")
    }
    private var firstFrameNotified = false
    private var videoWidth = 0
    private var videoHeight = 0
    private var sarNum = 1
    private var sarDen = 1
    private var resizeMode: VideoResizeMode = VideoResizeMode.FIT
    private var transform = VideoAspectHelper.Transform()

    fun start(
        stream: StreamInfo,
        remoteVideo: RemoteVideo?,
        positionMs: Long,
        speed: Float,
    ) {
        release()
        released.set(false)
        prepared = false
        firstFrameNotified = false
        videoWidth = 0
        videoHeight = 0
        sarNum = 1
        sarDen = 1
        remote = remoteVideo
        ensureLibs()
        val ijk = IjkMediaPlayer()
        player = ijk
        applyOptions(ijk, softDecode, lightSoftLoad)
        ijk.setOnPreparedListener {
            prepared = true
            everPrepared = true
            mainHandler.removeCallbacks(prepareTimeout)
            if (released.get()) return@setOnPreparedListener
            if (positionMs > 0) ijk.seekTo(positionMs)
            ijk.setSpeed(speed.coerceIn(0.5f, 2.5f))
            // 先 start 再回调：否则 Activity 读 isPlaying 仍为 false，播放键会卡在「播放」态
            ijk.start()
            listener.onPrepared()
        }
        ijk.setOnInfoListener { _, what, _ ->
            when (what) {
                IMediaPlayer.MEDIA_INFO_BUFFERING_START -> listener.onBuffering(true)
                IMediaPlayer.MEDIA_INFO_BUFFERING_END -> listener.onBuffering(false)
                IMediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START -> {
                    if (!firstFrameNotified) {
                        firstFrameNotified = true
                        listener.onFirstFrame()
                    }
                }
            }
            false
        }
        ijk.setOnCompletionListener { listener.onCompletion() }
        ijk.setOnErrorListener { _, what, extra ->
            // 先异步抓本进程 logcat 的原生错误行写入诊断日志，便于定位 FFmpeg 层原因
            Thread({ NativeLogDump.dumpIjk("what=$what extra=$extra") }, "hg-nativelog")
                .start()
            listener.onError(what, extra, "ijk error what=$what extra=$extra")
            true
        }
        ijk.setOnVideoSizeChangedListener { _, width, height, num, den ->
            if (width <= 0 || height <= 0) return@setOnVideoSizeChangedListener
            videoWidth = width
            videoHeight = height
            sarNum = if (num > 0) num else 1
            sarDen = if (den > 0) den else 1
            applyAspect()
            listener.onVideoSize(width, height, sarNum, sarDen)
        }
        bindSurface(ijk)
        if (remoteVideo != null) {
            ijk.setDataSource(IjkRemoteDataSource(remoteVideo))
        } else {
            val headers = HashMap<String, String>()
            stream.userAgent?.takeIf { it.isNotBlank() }?.let { headers["User-Agent"] = it }
            stream.referer?.takeIf { it.isNotBlank() }?.let { headers["Referer"] = it }
            ijk.setDataSource(context, Uri.parse(stream.url), headers)
        }
        PlayerDiagLog.i(
            "ijk prepare soft=$softDecode light=$lightSoftLoad " +
                "codec=${stream.codec.ifBlank { "?" }} q=${stream.quality}",
        )
        ijk.prepareAsync()
        // onPrepared 迟迟不来（native 卡在探测/解码器初始化）时不能无限转圈：
        // 抓原生日志并按错误走回退，避免静默卡死。
        // 冷启动首个会话要首次加载 so / 解密头 / 初始化解码器，实测可超过 10 秒；
        // 首个窗口放宽，避免误杀正在正常初始化的会话（重试反而更慢）。
        prepareTimeoutMs = if (everPrepared) PREPARE_TIMEOUT_MS else FIRST_PREPARE_TIMEOUT_MS
        mainHandler.postDelayed(prepareTimeout, prepareTimeoutMs)
    }

    fun setAspect(mode: VideoResizeMode, transform: VideoAspectHelper.Transform) {
        resizeMode = mode
        this.transform = transform
        applyAspect()
    }

    fun videoViewport(mode: VideoResizeMode): VideoAspectHelper.Viewport? {
        val width = textureView.width.toFloat()
        val height = textureView.height.toFloat()
        val (scaleX, scaleY) = VideoAspectHelper.scaleFor(
            mode, width, height, videoWidth, videoHeight, sarNum, sarDen,
        ) ?: return null
        return VideoAspectHelper.Viewport(width, height, width * scaleX, height * scaleY)
    }

    /** 旋转 / 布局 / 模式 / 缩放变化后由 Activity 再调。 */
    fun applyAspect() {
        if (released.get()) return
        if (videoWidth <= 0 || videoHeight <= 0) return
        val apply = {
            VideoAspectHelper.applyTransform(
                textureView,
                resizeMode,
                videoWidth,
                videoHeight,
                sarNum,
                sarDen,
                transform,
            )
        }
        if (textureView.width > 0 && textureView.height > 0) {
            apply()
        } else {
            textureView.post(apply)
        }
    }

    /** @deprecated 使用 [applyAspect] */
    fun applyAspectFit() = applyAspect()

    fun play() {
        player?.start()
    }

    fun pause() {
        player?.pause()
    }

    fun isPlaying(): Boolean = player?.isPlaying == true

    fun currentPosition(): Long = player?.currentPosition?.coerceAtLeast(0L) ?: 0L

    fun duration(): Long = player?.duration?.coerceAtLeast(0L) ?: 0L

    fun seekTo(positionMs: Long) {
        player?.seekTo(positionMs.coerceAtLeast(0L))
    }

    fun setSpeed(speed: Float) {
        player?.setSpeed(speed.coerceIn(0.5f, 2.5f))
    }

    /** 播放器侧增益（配合系统 STREAM 档做 1% 级细调）；左右声道同增益。 */
    fun setVolume(gain: Float) {
        val v = gain.coerceIn(0f, 1f)
        player?.setVolume(v, v)
    }

    fun release() {
        released.set(true)
        mainHandler.removeCallbacks(prepareTimeout)
        // Cancel outstanding HTTP reads before native player teardown waits for the reader.
        remote?.close()
        remote = null
        runCatching { player?.stop() }
        runCatching { player?.reset() }
        runCatching { player?.release() }
        player = null
        surface?.release()
        surface = null
    }

    private fun bindSurface(ijk: IjkMediaPlayer) {
        val st = textureView.surfaceTexture
        if (st != null) {
            surface = Surface(st)
            ijk.setSurface(surface)
            applyAspect()
            return
        }
        textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surfaceTexture: SurfaceTexture, w: Int, h: Int) {
                if (released.get()) return
                surface?.release()
                surface = Surface(surfaceTexture)
                player?.setSurface(surface)
                applyAspect()
            }

            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, w: Int, h: Int) {
                applyAspect()
            }

            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                player?.setSurface(null)
                return true
            }

            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
        }
    }

    companion object {
        private const val PREPARE_TIMEOUT_MS = 12_000L
        private const val FIRST_PREPARE_TIMEOUT_MS = 25_000L
        @Volatile
        private var everPrepared = false
        private val libsLoaded = AtomicBoolean(false)

        fun ensureLibs() {
            if (libsLoaded.get()) return
            synchronized(libsLoaded) {
                if (libsLoaded.get()) return
                IjkMediaPlayer.loadLibrariesOnce(null)
                IjkMediaPlayer.native_setLogLevel(IjkMediaPlayer.IJK_LOG_WARN)
                libsLoaded.set(true)
            }
        }

        fun applyOptions(
            player: IjkMediaPlayer,
            softDecode: Boolean,
            lightSoftLoad: Boolean = false,
        ) {
            // 手表路径默认软解：mediacodec=0 → FFmpeg 软解（含标准 HEVC / bytevc1）
            player.setOption(
                IjkMediaPlayer.OPT_CATEGORY_PLAYER,
                "mediacodec",
                if (softDecode) 0L else 1L,
            )
            player.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "mediacodec-auto-rotate", 0)
            player.setOption(
                IjkMediaPlayer.OPT_CATEGORY_PLAYER,
                "mediacodec-handle-resolution-change",
                0,
            )
            player.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "opensles", 0)
            player.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "start-on-prepared", 0)
            player.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "soundtouch", 1)
            player.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "packet-buffering", 1)
            // 缓冲保持与默认同级（或略大），避免中途缓冲退化；软解减负靠丢帧/skip，不靠砍缓冲
            player.setOption(
                IjkMediaPlayer.OPT_CATEGORY_PLAYER,
                "max-buffer-size",
                if (softDecode && lightSoftLoad) 8 * 1024 * 1024 else 6 * 1024 * 1024,
            )
            player.setOption(
                IjkMediaPlayer.OPT_CATEGORY_PLAYER,
                "max_cached_duration",
                if (softDecode && lightSoftLoad) 8_000L else 6_000L,
            )
            player.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "min-frames", 5)
            if (softDecode && lightSoftLoad) {
                // 软解久播：更敢丢帧，CPU 跟不上时别拖成 PPT
                player.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "framedrop", 8)
                // skip_frame: 8 = AVDISCARD_NONREF
                player.setOption(IjkMediaPlayer.OPT_CATEGORY_CODEC, "skip_frame", 8)
                player.setOption(IjkMediaPlayer.OPT_CATEGORY_CODEC, "skip_loop_filter", 48)
            } else {
                player.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "framedrop", 4)
                player.setOption(IjkMediaPlayer.OPT_CATEGORY_CODEC, "skip_loop_filter", 48)
            }
            // MP4 的 moov 已带完整流参数，无需再靠读包探测：find_stream_info 会对
            // 加密流逐块 Java 解密 + 解析，在手表上要 3~10 秒才回调 onPrepared。
            // 关掉后 prepare 只读索引即完成，首帧由解码线程直接出。
            player.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "find_stream_info", 0)
            player.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "analyzeduration", 100)
            player.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "dns_cache_clear", 1)
            player.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "fflags", "flush_packets")
            player.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "reconnect", 1)
            player.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "timeout", 8_000_000L)
            player.setOption(
                IjkMediaPlayer.OPT_CATEGORY_FORMAT,
                "user_agent",
                "HongguoWatch/${BuildConfig.VERSION_NAME}",
            )
        }

        fun isAbiSupported(): Boolean {
            val abis = android.os.Build.SUPPORTED_ABIS
            return abis.any {
                it.equals("armeabi-v7a", true) || it.equals("arm64-v8a", true)
            }
        }
    }
}
