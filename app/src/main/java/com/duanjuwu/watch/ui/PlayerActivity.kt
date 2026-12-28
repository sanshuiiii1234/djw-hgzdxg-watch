package com.duanjuwu.watch.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.Typeface
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.TouchDelegate
import android.view.TextureView
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.activity.OnBackPressedCallback
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import coil.transform.CircleCropTransformation
import com.duanjuwu.watch.BuildConfig
import com.duanjuwu.watch.HongguoWatchApp
import com.duanjuwu.watch.R
import com.duanjuwu.watch.data.ChaseUpdatePolicy
import com.duanjuwu.watch.data.CoverUrls
import com.duanjuwu.watch.data.NextEpisodePrefetch
import com.duanjuwu.watch.data.NoPlayableRenditionException
import com.duanjuwu.watch.data.PlaybackTimer
import com.duanjuwu.watch.data.RemoteVideoPrefetch
import com.duanjuwu.watch.data.SettingsStore
import com.duanjuwu.watch.data.StreamSelection
import com.duanjuwu.watch.data.SwipeDetailCache
import com.duanjuwu.watch.data.SwipeExposureStore
import com.duanjuwu.watch.data.SwipeCard
import com.duanjuwu.watch.data.SwipeFeed
import com.duanjuwu.watch.data.SwipeFeedLoader
import com.duanjuwu.watch.data.SwipeFeedTab
import com.duanjuwu.watch.data.SwipeInterest
import com.duanjuwu.watch.data.SwipePager
import com.duanjuwu.watch.data.SwipeQueue
import com.duanjuwu.watch.data.SwipeRecommender
import com.duanjuwu.watch.data.SwipeTaste
import com.duanjuwu.watch.data.SwipeTapGesture
import com.duanjuwu.watch.data.SwipeTasteStore
import com.duanjuwu.watch.data.cache.CacheQualityLabel
import com.duanjuwu.watch.data.model.Episode
import com.duanjuwu.watch.data.model.RelatedWork
import com.duanjuwu.watch.data.model.SeriesSource
import com.duanjuwu.watch.data.model.StreamInfo
import com.duanjuwu.watch.databinding.ActivityPlayerBinding
import com.duanjuwu.watch.player.Bvc2ExtractorsFactory
import com.duanjuwu.watch.player.ByteVc2RenderersFactory
import com.duanjuwu.watch.player.DanmakuArea
import com.duanjuwu.watch.player.DanmakuClock
import com.duanjuwu.watch.player.DanmakuLayout
import com.duanjuwu.watch.player.DanmakuSession
import com.duanjuwu.watch.player.DecodePath
import com.duanjuwu.watch.player.IjkPlayerEngine
import com.duanjuwu.watch.player.Mp4DurationProbe
import com.duanjuwu.watch.player.NativeLogDump
import com.duanjuwu.watch.player.PlaybackPowerController
import com.duanjuwu.watch.player.PlaybackQualityConsent
import com.duanjuwu.watch.player.PlayerChromeInsets
import com.duanjuwu.watch.player.PlayerDiagLog
import com.duanjuwu.watch.player.PlayerGestureArbiter
import com.duanjuwu.watch.player.PlayerGestureZones
import com.duanjuwu.watch.player.PlayerKernel
import com.duanjuwu.watch.player.PlayerStatusHud
import com.duanjuwu.watch.player.PlayerRoundControlsFit
import com.duanjuwu.watch.player.PlayerTopChromeFit
import com.duanjuwu.watch.player.PlayerVolumeControl
import com.duanjuwu.watch.player.ScreenOffPlaybackPolicy
import com.duanjuwu.watch.player.VideoAspectHelper
import com.duanjuwu.watch.player.VideoDataSource
import com.duanjuwu.watch.player.VideoResizeMode
import com.duanjuwu.watch.player.WatchDecodePolicy
import com.duanjuwu.watch.upstream.DanmakuItem
import com.duanjuwu.watch.upstream.ByteVc2Support
import com.duanjuwu.watch.upstream.CodecLabels
import com.duanjuwu.watch.upstream.EmptyPlaybackResponseException
import com.duanjuwu.watch.upstream.EpisodeCommentImage
import com.duanjuwu.watch.upstream.MediaRangeFormatException
import com.duanjuwu.watch.upstream.MediaRangeHttpException
import com.duanjuwu.watch.upstream.PlaybackSourceException
import com.duanjuwu.watch.upstream.RemoteVideo
import com.duanjuwu.watch.upstream.Rendition
import com.duanjuwu.watch.upstream.StreamFailover
import com.duanjuwu.watch.upstream.StreamInfo as UpstreamStreamInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import tv.danmaku.ijk.media.player.IMediaPlayer
import java.io.EOFException
import java.io.File
import java.io.InterruptedIOException
import java.net.SocketException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 手表全屏播放：锁定、左亮度/右音量、横滑进度、图标控件；
 * 末集结束按 hongguoTV 模式无缝跨季连播（预取元数据，不预取流）。
 */
class PlayerActivity : WatchDisplayActivity() {

    /** 播放页永远整屏铺满：不走手机竖屏的 520/400dp 居中限宽，否则平板上画面只剩中间一条。 */
    override val limitContentWidth: Boolean = false

    /**
     * 2.22.14-beta：播放页不合并相邻玻璃块。
     *
     * 用户明确要求「播放页不动」——顶栏圆角按钮、底栏胶囊、选集网格、清晰度档位
     * 仍各自成块（它们浮在视频上，不是长在某块卡片玻璃上）。
     */
    override val mergeGlassBlocks: Boolean = false

    private lateinit var binding: ActivityPlayerBinding
    private var player: ExoPlayer? = null
    private var ijkEngine: IjkPlayerEngine? = null
    private var activeKernel: PlayerKernel = PlayerKernel.MEDIA3
    private var kernelPreference: PlayerKernel = PlayerKernel.AUTO
    private var decodePathPreference: DecodePath = DecodePath.AUTO
    private var softDecodePreferred: Boolean = true
    private var progressJob: Job? = null
    private var loggedUnknownDuration = false
    private var danmakuDrawJob: Job? = null
    private var playJob: Job? = null
    private var hideControlsJob: Job? = null
    /** 锁定态：小解锁钮自动隐藏。 */
    private var hideUnlockJob: Job? = null
    private var hintJob: Job? = null
    private var seasonJob: Job? = null
    /** 下一集取流预取：播放中提前拉好下一集阶梯，切集时本地命中跳过联网。 */
    private val nextPrefetch = NextEpisodePrefetch()
    private var prefetchJob: Job? = null
    /** 视频头预取：加密流提前 prepare+warm，切集起播命中即跳过 HTTP Range 探测。 */
    private val remoteVideoPrefetch = RemoteVideoPrefetch()
    /** 普通连播切集过渡：上一帧截图盖住黑屏，首帧就绪淡出。 */
    private var frameCoverHideJob: Job? = null
    private var frameCoverActive = false
    /** 刷剧相邻剧的详情预取缓存：切剧时免联网拉详情。 */
    private val swipeDetailCache = SwipeDetailCache()
    private var swipePrefetchJob: Job? = null
    /** 递增以作废过期的刷剧预取结果。 */
    private var swipePrefetchGeneration = 0
    /** 已发起过相邻剧预取的剧单位置，避免每个 tick 重复。 */
    private var swipePrefetchedIndex = -1
    /** 播放中短暂缓冲：延迟显示指示器，避免闪烁。 */
    private var loadingShowJob: Job? = null
    /** 久卡后切换「即将切线」文案（非 Toast）。 */
    private var loadingProlongedJob: Job? = null
    private var loadingWanted = false
    /** 仅跨季等强制相位；其余由首帧 / 久卡推导。 */
    private var loadingPhaseOverride: PlayerLoadingPolicy.Phase? = null
    private var loadingProlonged = false
    private var remoteVideo: RemoteVideo? = null
    /** 独立于播放引擎的 MP4 moov 时长探测结果（ms），引擎 duration 为 0 时兜底。 */
    private var probedDurationMs = 0L
    private var durationProbeHintUs = C.TIME_UNSET
    private var durationProbeJob: Job? = null
    private var userSeeking = false
    private var controlsVisible = true
    private var locked = false
    /** 最近一次 PlayerChromeInsets 算出的安全边（只喂命中目标，不垫整栏）。 */
    private var chromeSafePad: PlayerChromeInsets.Padding? = null
    /** 锁定且解锁钮可见（可被点按；隐藏后点空白再唤出）。 */
    private var unlockChipVisible = false
    /** 锁定钮在画面里的矩形（相对 playerRoot）：解锁钮要出现在同一处，避免跳位。 */
    private val lockChipAnchor = android.graphics.Rect()
    private var lockChipAnchorValid = false
    /** 递增以作废过期的取流结果（快速切集 / 退后台）。 */
    private var playGeneration = 0
    private var playerForeground = false
    private var episodeWheelEnabled = false
    /** 选集轮盘引用与用户设置原值，供退出刷剧后恢复。 */
    private var episodeWheelRef: EpisodeWheel? = null
    private var episodeWheelPref = true
    /** 设置「息屏续听」；默认关。 */
    private var screenOffContinue = ScreenOffPlaybackPolicy.DEFAULT_CONTINUE_ENABLED
    private lateinit var powerController: PlaybackPowerController
    /** 播放器时间 + 电量；锁定时仍显示。 */
    private lateinit var statusHud: PlayerStatusHud

    private val appContainer get() = (application as HongguoWatchApp).container
    private val repo get() = appContainer.repository
    private val settings get() = appContainer.settings
    private val videoCache get() = appContainer.videoCache
    private val timeLock get() = appContainer.timeLock
    private val redfruitAccount get() = appContainer.redfruitAccount
    /** 当前是否走本地缓存文件（与网络流二选一）。 */
    private var playingFromCache = false

    private var seriesId = ""
    private var seriesTitle = ""
    private var cover = ""
    private var source = SeriesSource.APP
    private var offlineOnly = false

    // ===== 刷剧模式（沉浸式短剧流）=====
    /** 是否为刷剧模式：每部只播首集，上/下滑切整部剧，点「看全剧」进入普通连播。 */
    private var swipeMode = false
    /** 刷剧剧单（seriesId 列表）；普通模式为空。 */
    private var swipeSeriesIds: List<String> = emptyList()
    /** 剧单卡片：带剧名/封面/简介/收藏数，够画「下一部」封面页。 */
    private var swipeCards: List<SwipeCard> = emptyList()
    /** 当前在剧单中的位置。 */
    private var swipeIndex = 0
    /** 切剧防抖：一次上/下滑只切一部，避免惯性连切。 */
    private var swipeTransitioning = false
    /** 当前频道：推荐 / 热榜 / 漫剧。 */
    private var swipeFeedTab = SwipeFeedTab.RECOMMEND
    private var swipeFeedJob: Job? = null
    /** 跟手位移/回弹动画；落位动画期间不再接收新手势。 */
    private var swipeAnimator: ValueAnimator? = null
    private var swipeSettling = false
    private var swipeFavorited = false
    /** 当前剧是否已点赞（本机记录；收藏只由图标点，点赞可连击）。 */
    private var swipeLiked = false
    private var swipeDescExpanded = false
    private var swipeCoverHideJob: Job? = null
    /** 刷剧临时改成「竖屏铺满」，退出时还原用户原来的画面比例。 */
    private var swipeSavedResizeMode: VideoResizeMode? = null
    /** 续页游标：服务端 offset/sessionId + 是否还有下一页。 */
    private var swipeFeedPage = 1
    private var swipeFeedOffset = 0
    private var swipeFeedSession = ""
    private var swipeHasMore = false
    private var swipeLoadingMore = false
    private var swipeMoreJob: Job? = null
    /** 播放定时：时长到点暂停 / 播完 N 集后不续播，可同时启用，先到先停。 */
    private var playbackTimer: PlaybackTimer = PlaybackTimer.OFF
    private var timerTickJob: Job? = null
    private var timerEditMinutes = DEFAULT_TIMER_MINUTES
    private var timerEditEpisodes = 0
    /** 首屏之后的「加深」任务：续页 + 同题材频道，全在后台跑。 */
    private var swipeFillJob: Job? = null
    /** 从首页缓存起播：进播放器后先拉一次最新首页替换。 */
    private var swipeFeedFromCache = false
    /** 剧单来自登录账号的推荐流：服务端已个性化，续页不再按本机口味重排。 */
    private var swipePersonalized = false
    /** 设置里关掉了「个性化推荐」：不重排、不学习口味、推荐流也不带账号 Cookie。 */
    private var swipeTasteOff = false
    /** 本机的题材口味档案：越刷越准，不依赖账号。 */
    private lateinit var swipeTaste: SwipeTasteStore
    /** 最近曝光历史：推荐重排据此把刚推过的剧沉底，避免每次都是同一批。 */
    private lateinit var swipeExposure: SwipeExposureStore
    /** 最近一次「不感兴趣」的剧与它原来的位置，撤销条还在时可用。 */
    private var swipeUndoCard: SwipeCard? = null
    private var swipeUndoIndex = 0
    /** 当时实际记下的题材权重，撤销时原样反向抵消（个性化关掉时为 0）。 */
    private var swipeUndoWeight = 0f
    private var swipeUndoJob: Job? = null
    /** 当前这部剧进来时的时间，用来判断「看了多久就走」。 */
    private var swipeEnteredAt = 0L
    /** 点按链：第几次连击 + 上一次抬手时间 + 挂起的单击动作。 */
    private var swipeTapChain = 0
    private var swipeTapAt = 0L
    private var swipeTapPending: Runnable? = null
    private var swipeTapSuppressUntil = 0L

    private var episodeIds: List<String> = emptyList()
    private var episodeNumbers: List<Int> = emptyList()
    private var episodeIndex = 0
    private var startPositionMs = 0L
    private var currentQuality = 480
    private var currentSpeed = 1.0f
    private var danmakuEnabled = true
    private var danmakuArea: DanmakuArea = DanmakuArea.TOP
    private var danmakuOpacity = 0.85f
    private var danmakuTextScale = 0.85f
    private var danmakuSpeedKey = "normal"
    private var danmakuMerge = true
    private val danmakuClock = DanmakuClock()
    private var danmakuSession: DanmakuSession? = null
    private var danmakuScheduledRevision = 0
    /** 画面比例：适应 / 铺满 / 拉伸。 */
    private var resizeMode: VideoResizeMode = VideoResizeMode.FIT
    private var videoTransform = VideoAspectHelper.Transform()
    private lateinit var media3Content: View

    /** Media3 视频解码模式：默认 → 软解优先 → 仅软解。 */
    private var videoCodecMode = WatchDecodePolicy.VideoCodecMode.Default
    /** 黑屏回退：仅取 AVC 档（Media3 路径）；IJK 路径默认不永久禁 HEVC。 */
    private var forceAvcOnly = false
    private var videoFrameRendered = false
    private var firstFrameWatchJob: Job? = null
    private var bvc2PrepareWatch: Job? = null
    private var retryCachedBvc2WithIjk = false
    /** 0=未回退；1=切 IJK 软解；2=Media3 仅软解/AVC。 */
    private var blackScreenRecoveryStage = 0
    /** 当前集阶梯缓存（失败切流复用，避免每次重拉）。 */
    private var ladderRenditions: List<Rendition> = emptyList()
    /** 上游声明过的清晰度（含不可播 DROP 档），画质面板「有档才显示」。 */
    private var ladderOfferedQualities: List<Int> = emptyList()
    private var ladderEpisodeId: String? = null
    private val failedStreamKeys = linkedSetOf<String>()
    /** 切流 + 解码策略切换合计次数。 */
    private var playbackFailoverAttempts = 0
    private var cdnBackupAttempts = 0
    /** 401/403/429 明确拒绝后：重新取流换签名 URL 的已用次数。 */
    private var sourceRefreshRetries = 0
    private var activeStreamKey: String? = null
    private var activeStreamInfo: StreamInfo? = null
    private var stallWatchJob: Job? = null
    private var stallAnchorPositionMs = 0L
    /**
     * 会话内软解久卡降档上限（不写 DataStore）。
     * 起播仍用设备默认 ≤480p；久播卡顿后才可压到 360。
     */
    private var sessionSoftQualityCap: Int? = null
    /**
     * 本集知情越级上限（低清不可用时用户确认硬扛；不写 DataStore）。
     * 切集清除，下一集回用户设置上限。
     */
    private var episodeInformedMaxQuality: Int? = null
    private var decodedVideoQuality = 0
    private var softLagStepDownDone = false
    private var softPlayStartedAtElapsedMs = 0L

    private lateinit var episodeAdapter: EpisodeAdapter
    private lateinit var commentAdapter: EpisodeCommentAdapter
    private var commentsJob: Job? = null
    private var commentsEpisodeId: String? = null
    private var commentsNextCursor: String = ""
    private var commentsHasMore: Boolean = false
    private var commentsLoading: Boolean = false
    private var commentsLoadedOnce: Boolean = false
    private lateinit var audioManager: AudioManager
    /** 单击显隐 / 双击播停（内置长按已关；长按加速自管）。 */
    private lateinit var tapDetector: GestureDetector
    private val gestureHandler = Handler(Looper.getMainLooper())
    private var touchSlop = 0
    private var downX = 0f
    private var downY = 0f
    private var touchDownTime: Long? = null
    private var lastEpisodeWheelStepAtMs = 0L
    private var episodeWheelScrollBridge: EpisodeScrollBridge? = null
    private var tapCancelled = false
    private var downContentX = 0f
    private var scrubStartPos = 0L
    private var scrubTarget: Long? = null
    private var brightnessStart = 0f
    private var volumeStart = 0f
    /** 手势细调后的目标比例；null 表示尚未细调，跟系统档。 */
    private var volumeFraction: Float? = null
    private var playerVolumeGain = 1f
    private var lastAppliedStreamIndex: Int? = null
    private var previousTouchX = 0f
    private var previousTouchY = 0f
    private var pinchSpan = 0f
    /** 待决长按加速（手指基本不动）。 */
    private var longPressArmed = false
    private var nextSeasonWork: RelatedWork? = null
    private var seasonGeneration = 0
    private var seasonPrepared = false
    /** 手表默认竖屏；可切横屏（传感器横屏，允许倒装）。 */
    private var landscapePreferred = false
    /** 进入 AOD 前是否在播放，退出后据此恢复；避免手表息屏常亮烧屏。 */
    private var ambientPaused = false

    private enum class GestureMode { NONE, BOOST, PINCH, PAN, SEEK, BRIGHTNESS, VOLUME, SWIPE_DRAMA }

    private var gestureMode = GestureMode.NONE
    /** 刷剧竖滑过程中累计的 dy（手指相对按下点），抬手时判定切上一部/下一部。 */
    private var swipeDramaDy = 0f

    private val longPressRunnable = Runnable {
        if (!longPressArmed || locked || gestureMode != GestureMode.NONE) {
            longPressArmed = false
            return@Runnable
        }
        longPressArmed = false
        startSpeedBoost()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPlayerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        playerForeground = true
        landscapePreferred = savedInstanceState?.getBoolean(STATE_LANDSCAPE, false) == true
        applyRequestedOrientation(announce = false)
        WatchUi.applyImmersive(this)
        installPlayerChromeInsets()
        applyGlassLetterbox()

        powerController = PlaybackPowerController(
            activity = this,
            onAudioFocusLost = {
                // 其他应用抢焦点：暂停并落盘，避免无声耗电
                if (isActivelyPlaying()) {
                    pauseActive()
                    updatePlayPause()
                    saveProgress(force = true)
                }
            },
        )
        statusHud = PlayerStatusHud(
            activity = this,
            strip = binding.playerStatusStrip,
            timeView = binding.statusClock,
            batteryIcon = binding.statusBatteryIcon,
            batteryText = binding.statusBatteryText,
        )
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        seriesId = intent.getStringExtra(EXTRA_SERIES_ID).orEmpty()
        seriesTitle = intent.getStringExtra(EXTRA_SERIES_TITLE).orEmpty()
        cover = intent.getStringExtra(EXTRA_COVER).orEmpty()
        source = runCatching {
            SeriesSource.valueOf(intent.getStringExtra(EXTRA_SOURCE) ?: SeriesSource.APP.name)
        }.getOrDefault(SeriesSource.APP)
        offlineOnly = intent.getBooleanExtra(EXTRA_OFFLINE_ONLY, false)
        swipeMode = intent.getBooleanExtra(EXTRA_SWIPE_MODE, false) && !offlineOnly
        swipeCards = if (swipeMode) {
            SwipeFeed.merge(
                ids = intent.getStringArrayListExtra(EXTRA_SWIPE_SERIES_IDS),
                titles = intent.getStringArrayListExtra(EXTRA_SWIPE_TITLES),
                covers = intent.getStringArrayListExtra(EXTRA_SWIPE_COVERS),
                descriptions = intent.getStringArrayListExtra(EXTRA_SWIPE_DESCRIPTIONS),
                episodeCounts = intent.getIntArrayExtra(EXTRA_SWIPE_EPISODE_COUNTS),
                collectCounts = intent.getLongArrayExtra(EXTRA_SWIPE_COLLECT_COUNTS),
                heatTexts = intent.getStringArrayListExtra(EXTRA_SWIPE_HEATS),
                tagsList = intent.getStringArrayListExtra(EXTRA_SWIPE_TAGS),
                diggCounts = intent.getLongArrayExtra(EXTRA_SWIPE_DIGG_COUNTS),
            )
        } else {
            emptyList()
        }
        swipeSeriesIds = if (swipeMode) {
            // 以去重后的 id 顺序为准，卡片跟着同一顺序裁一遍，避免错位
            val ids = SwipeQueue.sanitize(swipeCards.map { it.id })
            swipeCards = ids.mapNotNull { id -> swipeCards.firstOrNull { it.id == id } }
            ids
        } else {
            emptyList()
        }
        if (swipeMode) {
            swipeTaste = appContainer.swipeTaste
            swipeExposure = appContainer.swipeExposure
            swipeFeedFromCache = intent.getBooleanExtra(EXTRA_SWIPE_FEED_FROM_CACHE, false)
            swipePersonalized = intent.getBooleanExtra(EXTRA_SWIPE_PERSONALIZED, false)
            swipeTasteOff = intent.getBooleanExtra(EXTRA_SWIPE_TASTE_OFF, false)
            swipeFeedPage = intent.getIntExtra(EXTRA_SWIPE_FEED_PAGE, 1)
            swipeFeedOffset = intent.getIntExtra(EXTRA_SWIPE_FEED_OFFSET, 0)
            swipeFeedSession = intent.getStringExtra(EXTRA_SWIPE_FEED_SESSION).orEmpty()
            swipeHasMore = intent.getBooleanExtra(EXTRA_SWIPE_FEED_HAS_MORE, false)
            swipeFeedTab = runCatching {
                SwipeFeedTab.valueOf(
                    intent.getStringExtra(EXTRA_SWIPE_FEED_TAB) ?: SwipeFeedTab.RECOMMEND.name,
                )
            }.getOrDefault(SwipeFeedTab.RECOMMEND)
        }
        // 内存不足重建时恢复刷剧进度；正常旋转走 onConfigurationChanged 不重建。
        if (swipeMode && savedInstanceState != null) {
            swipeIndex = SwipeQueue.normalize(
                savedInstanceState.getInt(STATE_SWIPE_INDEX, 0),
                swipeSeriesIds.size,
            ).coerceAtLeast(0)
            // 续页游标一并恢复，重建后滑到尾部还能继续补
            swipeFeedPage = savedInstanceState.getInt(STATE_SWIPE_PAGE, swipeFeedPage)
            swipeFeedOffset = savedInstanceState.getInt(STATE_SWIPE_OFFSET, swipeFeedOffset)
            swipeFeedSession = savedInstanceState.getString(STATE_SWIPE_SESSION)
                ?: swipeFeedSession
            swipeHasMore = savedInstanceState.getBoolean(STATE_SWIPE_HAS_MORE, swipeHasMore)
        }
        episodeIds = intent.getStringArrayListExtra(EXTRA_EPISODE_IDS)?.toList().orEmpty()
        episodeNumbers = intent.getIntegerArrayListExtra(EXTRA_EPISODE_NUMBERS)?.toList().orEmpty()

        val initialEpisodeId = intent.getStringExtra(EXTRA_EPISODE_ID)
        val initialNumber = intent.getIntExtra(EXTRA_EPISODE_NUMBER, 0)
        val initialPositionMs = intent.getLongExtra(EXTRA_START_POSITION_MS, 0L)

        touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        media3Content = binding.playerView.findViewById(androidx.media3.ui.R.id.exo_content_frame)
        binding.playerRoot.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) applyVideoTransform()
        }
        media3Content.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (left != oldLeft || top != oldTop || right != oldRight || bottom != oldBottom) applyVideoTransform()
        }
        binding.playerView.useController = false
        episodeWheelScrollBridge = EpisodeScrollBridge(binding.episodeWheelScroll, ::onEpisodeWheelStep)
        // TextureView + 保留最后一帧，减轻 OEM SurfaceView 黑屏
        binding.playerView.setKeepContentOnPlayerReset(true)
        applyVideoTransform()
        applyRoundPlayerChrome()
        bindControls()
        bindSheets()
        restorePlaybackTimer(savedInstanceState)
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (binding.commentImageViewer.visibility == View.VISIBLE) {
                        closeCommentImageViewer()
                    } else if (binding.sheetScrim.visibility == View.VISIBLE) {
                        closeSheets()
                    } else {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                        isEnabled = true
                    }
                }
            },
        )
        bindGestures()
        setupDanmaku()

        lifecycleScope.launch {
            currentQuality = settings.maxQualityNow()
            currentSpeed = settings.playbackSpeedNow()
            kernelPreference = settings.playerKernelNow()
            decodePathPreference = settings.decodePathNow()
            screenOffContinue = settings.screenOffContinueNow()
            danmakuEnabled = settings.danmakuEnabledNow()
            danmakuArea = settings.danmakuAreaNow()
            danmakuOpacity = settings.danmakuOpacityNow()
            danmakuTextScale = settings.danmakuTextScaleNow()
            danmakuSpeedKey = settings.danmakuSpeedNow()
            danmakuMerge = settings.danmakuMergeNow()
            applyDanmakuPreferences()
            powerController.setContinueEnabled(screenOffContinue)
            resetDecodePolicyForDevice()
            PlayerDiagLog.clearSession()
            PlayerDiagLog.i(
                "bvc2 abi=${android.os.Build.SUPPORTED_ABIS.firstOrNull()} " +
                    "process64=${android.os.Process.is64Bit()} enabled=${ByteVc2Support.isUserEnabled()} " +
                    "blocked=${ByteVc2Support.isBlockedForSession()} libhg_bvc2=${ByteVc2Support.hasLibrempeg()}",
            )
            PlayerDiagLog.i(
                "kernel=$activeKernel soft=$softDecodePreferred mode=$videoCodecMode " +
                    "avcOnly=$forceAvcOnly fragileSoc=${WatchDecodePolicy.isFragileSoc()} " +
                    "ijkAbi=${IjkPlayerEngine.isAbiSupported()} screenOffContinue=$screenOffContinue",
            )
            refreshQualityUi()
            refreshSpeedUi()
            if (swipeMode) {
                // 刷剧模式：忽略传入的单集参数，统一从剧单当前部取首集起播。
                binding.commentsButton.visibility = View.GONE
                if (swipeSeriesIds.isEmpty()) {
                    Toast.makeText(this@PlayerActivity, R.string.swipe_empty, Toast.LENGTH_LONG).show()
                    finish()
                    return@launch
                }
                applySwipeChrome()
                // 缓存里排第一的剧可能已下架：往后多试两部，别让用户点进来直接吃提示
                var prepared = prepareSwipeCurrent()
                var attempts = 1
                while (!prepared && attempts < SWIPE_FIRST_TRIES && attempts < swipeSeriesIds.size) {
                    prepared = prepareSwipeCurrent(attempts)
                    attempts++
                }
                if (!prepared) {
                    Toast.makeText(this@PlayerActivity, R.string.swipe_load_failed, Toast.LENGTH_LONG).show()
                    finish()
                    return@launch
                }
                updateSwipeChrome()
                // 起播之后再后台补剧单：首屏只带一页，进入速度优先
                startSwipeFill()
            } else if (offlineOnly) {
                binding.commentsButton.visibility = View.GONE
                val cachedEpisodes = offlineCacheEpisodes(videoCache.listReady(), seriesId)
                if (cachedEpisodes.isEmpty() || cachedEpisodes.none { it.episodeId == initialEpisodeId }) {
                    Toast.makeText(this@PlayerActivity, R.string.offline_entry_missing, Toast.LENGTH_LONG).show()
                    finish()
                    return@launch
                }
                episodeIds = cachedEpisodes.map { it.episodeId }
                episodeNumbers = cachedEpisodes.map { it.episodeNumber }
                if (seriesTitle.isBlank()) seriesTitle = cachedEpisodes.first().seriesTitle
            } else if (episodeIds.isEmpty()) {
                runCatching { repo.detail(seriesId) }
                    .onSuccess { detail ->
                        episodeIds = detail.episodes.map { it.id }
                        episodeNumbers = detail.episodes.map { it.number }
                        seriesTitle = detail.series.title
                        cover = detail.series.cover
                        appContainer.swipeTaste.rememberTags(seriesId, detail.series.tags)
                    }
            }
            val initialEpisode = selectInitialEpisode(
                episodeIds, episodeNumbers, initialEpisodeId, initialNumber, initialPositionMs,
            )
            if (initialEpisode == null) {
                Toast.makeText(this@PlayerActivity, R.string.error_no_play_url, Toast.LENGTH_LONG).show()
                finish()
                return@launch
            }
            episodeIndex = initialEpisode.index
            startPositionMs = initialEpisode.positionMs
            refreshEpisodePicker()
            if (timeLock.isBlocked()) {
                pauseActive()
                TimeLockGate.showLockDialog(
                    activity = this@PlayerActivity,
                    timeLock = timeLock,
                    onUnlocked = {
                        playActive()
                        updatePlayPause()
                    },
                    onCancel = { finish() },
                )
            }
            loadCurrent()
            bindEpisodeWheel()
            // DEBUG only：便于模拟器抓评论附图（adb --ez debug_open_comments true）
            if (BuildConfig.DEBUG && intent.getBooleanExtra(EXTRA_DEBUG_OPEN_COMMENTS, false)) {
                val openImage = intent.getBooleanExtra(EXTRA_DEBUG_OPEN_COMMENT_IMAGE, false)
                binding.root.postDelayed({
                    if (isFinishing || isDestroyed) return@postDelayed
                    openCommentsSheet()
                    lifecycleScope.launch {
                        // 等首屏评论就绪；若首屏无图则继续翻页直到找到附图/贴纸
                        repeat(24) { step ->
                            delay(500L)
                            if (isFinishing || isDestroyed) return@launch
                            val media = commentAdapter.firstImageOrSticker()
                            if (media != null) {
                                val idx = commentAdapter.firstImageOrStickerIndex()
                                if (idx >= 0) {
                                    binding.commentsList.scrollToPosition(idx)
                                }
                                delay(900L) // 给 Coil 缩略图一点时间
                                if (openImage) {
                                    openCommentImageViewer(media)
                                }
                                return@launch
                            }
                            if (!commentsLoading && commentsHasMore && step >= 2) {
                                loadComments(append = true)
                            }
                        }
                    }
                }, 2_500L)
            }
        }
    }

    private fun bindEpisodeWheel() {
        val wheel = EpisodeWheel.create(this, ::onEpisodeWheelStep) ?: return
        episodeWheelRef = wheel
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                try {
                    settings.episodeWheelEnabled.collect { raw ->
                        // 刷剧模式不接选集轮盘：每部只有首集，且竖滑已用于切剧
                        episodeWheelPref = raw
                        val enabled = raw && !swipeMode
                        episodeWheelEnabled = enabled
                        if (BuildConfig.DEBUG) {
                            Log.d(
                                WHEEL_LOG_TAG,
                                "enabled=$enabled index=$episodeIndex total=${episodeIds.size} focus=${hasWindowFocus()}",
                            )
                        }
                        wheel.setEnabled(enabled)
                        episodeWheelScrollBridge?.setEnabled(enabled)
                    }
                } finally {
                    wheel.setEnabled(false)
                    episodeWheelScrollBridge?.setEnabled(false)
                }
            }
        }
    }

    /**
     * The watch framework sends its proprietary wheel callback to the resumed Activity.
     * Its default implementation scrolls the decor view; consume it as an episode step.
     */
    @androidx.annotation.Keep
    fun onEncoderChage(timeSincePreviousMs: Int, scrollDelta: Int) {
        if (BuildConfig.DEBUG) {
            Log.d(
                WHEEL_LOG_TAG,
                "activity callback interval=$timeSincePreviousMs delta=$scrollDelta enabled=$episodeWheelEnabled",
            )
        }
        if (!episodeWheelEnabled) return
        EpisodeWheel.frameworkScrollStep(scrollDelta)?.let(::onEpisodeWheelStep)
    }

    private fun onEpisodeWheelStep(step: Int) {
        val now = SystemClock.uptimeMillis()
        val blockedBy = when {
            !playerForeground -> "background"
            isFinishing -> "finishing"
            !hasWindowFocus() -> "focus"
            userSeeking -> "seeking"
            touchDownTime != null -> "touch"
            binding.sheetScrim.visibility == View.VISIBLE -> "sheet"
            loadingPhaseOverride == PlayerLoadingPolicy.Phase.NEXT_SEASON -> "next-season"
            now - lastEpisodeWheelStepAtMs < EPISODE_WHEEL_DEBOUNCE_MS -> "debounce"
            else -> null
        }
        if (blockedBy != null) {
            if (BuildConfig.DEBUG) {
                Log.d(WHEEL_LOG_TAG, "step=$step ignored=$blockedBy locked=$locked")
            }
            return
        }
        lastEpisodeWheelStepAtMs = now
        if (BuildConfig.DEBUG) Log.d(WHEEL_LOG_TAG, "step=$step episode=$episodeIndex locked=$locked")
        switchEpisode(episodeIndex + step)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            WatchUi.applyImmersive(this)
            // 从桌面回前台时偶发顶栏可点区域被下层盖住；焦点恢复时重排叠层。
            restorePlayerChromeInteraction()
        } else if (::tapDetector.isInitialized) {
            cancelGesture()
        }
    }

    override fun onResume() {
        super.onResume()
        WatchUi.applyImmersive(this)
        restorePlayerChromeInteraction()
        applyGlassLetterbox()
    }

    /**
     * 视频按比例显示时多出来的留白：玻璃风格下铺一层通透玻璃（能透出自定义背景），
     * 原生风格保持原来的纯黑。
     *
     * 玻璃层在所有视频层之下，所以只有视频没覆盖到的地方会露出它；
     * 同时把 PlayerView 的 shutter（无帧时的遮罩）改透明，避免起播瞬间整屏闪黑。
     */
    private fun applyGlassLetterbox() {
        if (!::binding.isInitialized) return
        // 同步读缓存：起播/返回时玻璃留白要首帧就位，不能等协程读盘。
        val snapshot = PersonalLookCache.snapshot()
        if (snapshot == null) {
            lifecycleScope.launch {
                PersonalLookCache.warm(this@PlayerActivity, settings)
                applyGlassLetterbox()
            }
            return
        }
        PersonalGlassMode.style = snapshot.style
        PersonalGlassMode.liveEnabled = snapshot.live
        PersonalGlassMode.blurStrength = snapshot.blurStrength.coerceIn(0f, 1f)
        val on = snapshot.glassEnabled
        binding.glassLetterbox.visibility = if (on) View.VISIBLE else View.GONE
        if (on) {
            binding.glassLetterbox.applyLiquidGlass(0f)
            binding.playerView.setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
        } else {
            binding.glassLetterbox.background = null
            binding.playerView.setShutterBackgroundColor(android.graphics.Color.BLACK)
        }
        applyGlassControls()
        applyGlassSheets()
    }

    /**
     * 播放页控件跟随风格挂玻璃（2.22.7-beta）：顶栏返回/画质/弹幕/评论/更多、中区锁定/倍速、
     * 底栏选集/全屏/旋转、刷剧返回/更多等圆角与圆形按钮。逐个用各自原背景资源调用
     * [applyGlassStyle]，保证原生风格能精确还原（遍历统一首资源会把不同形状还原错）。
     *
     * 刻意不挂：
     *  - 播放大圆（bg_play_accent）、进度条：核心播放控件，保留原样避免弱化操作焦点；
     *    其上的金黄图标文字由 GlassForeground 统一转半透明灰（2.22.8-beta）；
     *  - 顶栏/底栏渐变遮罩（bg_control_bar_top/bottom）：用来压暗视频保证文字可读，染玻璃会让视频泛白看不清；
     *  - 侧边亮度/音量条（bg_side_meter）：细长进度条，玻璃无意义。
     *
     * 注意：面板内部的清晰度/选集等「选项块」由 [applyGlassChipsOnSheets] 单独染成半透明灰，
     * 不在这里处理。
     */
    private fun applyGlassControls() {
        if (!::binding.isInitialized) return
        val cb = R.drawable.bg_control_button
        val pill = R.drawable.bg_player_pill
        val chip = R.drawable.bg_lock_chip
        // 顶栏：圆角方钮
        listOf(
            binding.backButton,
            binding.danmakuButton,
            binding.commentsButton,
            binding.moreButton,
        ).forEach { it.applyGlassStyle(8f, cb) }
        // 顶栏/底栏：胶囊按钮
        listOf(
            binding.qualityButton,
            binding.episodesButton,
            binding.watchFullButton,
            binding.rotateButton,
            binding.swipeBack,
            binding.swipeMore,
            binding.playerTimerChip,
        ).forEach { it.applyGlassStyle(18f, pill) }
        // 中区与锁定态：圆形按钮（半径会被钳制到 min(w,h)/2）
        listOf(
            binding.lockButton,
            binding.speedButton,
            binding.unlockButton,
        ).forEach { it.applyGlassStyle(24f, chip) }
    }

    /**
     * 播放页所有弹出面板（含评论区）跟随风格：玻璃风格挂通透玻璃，原生还原 bg_panel。
     *
     * 2.22.3-beta：此前播放页只给视频留白挂了玻璃，评论/选集/清晰度等 sheet 仍是
     * 不透明深色 bg_panel —— 用户反馈「评论区未覆盖」。
     */
    private fun applyGlassSheets() {
        if (!::binding.isInitialized) return
        val sheets = listOf(
            binding.qualitySheet,
            binding.speedSheet,
            binding.moreSheet,
            binding.timerSheet,
            binding.aspectSheet,
            binding.episodesSheet,
            binding.commentsSheet,
        )
        sheets.forEach { it.applyGlassStyle(8f, R.drawable.bg_panel) }
        // 2.22.8-beta：面板内部的选项块（清晰度/倍速/画面/更多行、选集格）原本是
        // 金黄/深灰实心 selector。玻璃风格统一改成半透明灰，透出后面的画面；原生还原。
        applyGlassChipsOnSheets()
        // 遮罩在玻璃风格下减淡，让面板真正透出后面的画面。
        binding.sheetScrim.setBackgroundColor(
            if (PersonalGlassMode.glassEnabled) 0x66000000.toInt() else 0x99000000.toInt(),
        )
    }

    /** 给播放页 sheet 内的选项块挂半透明灰玻璃染色（含动态 RecyclerView 子项兜底）。 */
    private fun applyGlassChipsOnSheets() {
        val chipResources = listOf(
            R.drawable.bg_quality_chip,
            R.drawable.bg_episode_cell,
            R.drawable.bg_control_button,
            R.drawable.bg_lock_chip,
        )
        listOf(
            binding.qualitySheet,
            binding.speedSheet,
            binding.moreSheet,
            binding.timerSheet,
            binding.aspectSheet,
            binding.episodesSheet,
        ).forEach { it.applyGlassChips(chipResources) }
    }

    /**
     * Home → 再进播放页后，顶栏「弹」/评论/画面/旋转偶发点不动，需离开重进才恢复。
     * 常见原因：sheetScrim 残留 VISIBLE 却无任何 sheet（全屏吃触摸），或手势/叠层卡住。
     */
    private fun restorePlayerChromeInteraction() {
        if (!::binding.isInitialized) return
        // 退后台时若 DOWN 未收到 CANCEL，手势状态会粘住；直接清零。
        cancelLongPressArm()
        endSpeedBoost()
        gestureMode = GestureMode.NONE
        touchDownTime = null
        tapCancelled = false
        pinchSpan = 0f
        clearSwipeFeedback()
        hideGestureHint()

        // 孤儿 scrim：看得见顶栏但点谁都进 scrim，表现为「顶栏控件死了」
        ensureSheetScrimConsistent()

        binding.gestureLayer.isEnabled = true
        binding.gestureLayer.isClickable = true
        // 叠层：手势 → 控件栏 → sheet；锁定态解锁钮压在手势层之上（gestureLayer elevation=1dp 会抢触摸）
        binding.gestureLayer.bringToFront()
        binding.controlsOverlay.bringToFront()
        binding.sheetScrim.bringToFront()
        if (locked && unlockChipVisible && !anyPlayerSheetVisible()) {
            ensureUnlockChipInteractive()
        }

        val topActions = listOf(
            binding.backButton,
            binding.qualityButton,
            binding.danmakuButton,
            binding.commentsButton,
            binding.moreButton,
            binding.rotateButton,
        )
        for (view in topActions) {
            view.isEnabled = true
            view.isClickable = true
        }
        if (offlineOnly) {
            binding.commentsButton.visibility = View.GONE
        }
        if (!locked && controlsVisible) {
            binding.controlsOverlay.visibility = View.VISIBLE
            // 状态条在 overlay 内，但曾被 inset 回调单独 GONE；回前台时一并拉回。
            syncStatusHudWithChrome()
        }
        ViewCompat.requestApplyInsets(binding.controlsOverlay)
    }

    /**
     * 时间/电量在 controlsOverlay 内，隐藏靠 overlay；此处只在应显示时强制 VISIBLE。
     * 切勿在 chrome 隐藏时单独 GONE——inset 回调会把条卡住，直到整页重开。
     */
    private fun syncStatusHudWithChrome() {
        if (!::statusHud.isInitialized) return
        if (!locked && controlsVisible) {
            statusHud.setVisible(true)
        }
    }

    /** 任一 sheet 可见才允许 scrim 盖住全屏；否则强制收起，避免挡顶栏点击。 */
    private fun anyPlayerSheetVisible(): Boolean =
        binding.qualitySheet.visibility == View.VISIBLE ||
            binding.speedSheet.visibility == View.VISIBLE ||
            binding.moreSheet.visibility == View.VISIBLE ||
            binding.timerSheet.visibility == View.VISIBLE ||
            binding.aspectSheet.visibility == View.VISIBLE ||
            binding.episodesSheet.visibility == View.VISIBLE ||
            binding.commentsSheet.visibility == View.VISIBLE

    private fun ensureSheetScrimConsistent() {
        if (!anyPlayerSheetVisible() && binding.sheetScrim.visibility == View.VISIBLE) {
            binding.sheetScrim.visibility = View.GONE
            setCommentsSheetOpen(false)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_LANDSCAPE, landscapePreferred)
        savePlaybackTimer(outState)
        if (swipeMode) {
            outState.putInt(STATE_SWIPE_INDEX, swipeIndex)
            outState.putInt(STATE_SWIPE_PAGE, swipeFeedPage)
            outState.putInt(STATE_SWIPE_OFFSET, swipeFeedOffset)
            outState.putString(STATE_SWIPE_SESSION, swipeFeedSession)
            outState.putBoolean(STATE_SWIPE_HAS_MORE, swipeHasMore)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // 旋转不重建页面：确保根布局始终全宽（不要残留竖屏限宽）。
        (findViewById<android.view.View>(android.R.id.content) as? android.view.ViewGroup)
            ?.getChildAt(0)?.let { WatchUi.applyContentWidth(this, it, restrict = false) }
        WatchUi.applyImmersive(this)
        installPlayerChromeInsets()
        applyRoundPlayerChrome()
        // 横竖切换后重算 IJK / Media3 比例与缩放
        binding.playerRoot.post {
            applyVideoTransform()
            refreshEpisodeGridSpan()
        }
    }

    /** 视频全屏；顶/底 chrome 背景贴物理边，安全边只写到可点控件。 */
    private fun installPlayerChromeInsets() {
        PlayerChromeInsets.install(
            videoRoot = binding.playerRoot,
            chromeOverlay = binding.controlsOverlay,
            topChrome = binding.topChrome,
            bottomBar = binding.bottomBar,
            miniProgress = binding.miniProgress,
            onApplied = { pad ->
                chromeSafePad = pad
                applyRoundPlayerChrome()
                if (swipeMode) applySwipeSafeInsets()
                if (::binding.isInitialized) {
                    updateDanmakuRegion()
                    rebuildDanmakuSchedule(danmakuSession?.currentItems().orEmpty())
                }
            },
        )
    }

    private fun bindControls() {
        binding.backButton.setOnClickListener { finish() }
        binding.lockButton.setOnClickListener { setLocked(true) }
        binding.unlockButton.setOnClickListener {
            // 点在解锁钮上：真正解锁（空白处只负责显隐）
            setLocked(false)
        }
        binding.moreButton.setOnClickListener {
            if (locked) return@setOnClickListener
            openMoreSheet()
        }
        binding.moreAspectRow.setOnClickListener {
            if (locked) return@setOnClickListener
            openAspectSheet()
        }
        binding.rotateButton.setOnClickListener {
            if (locked) return@setOnClickListener
            // 按「当前真实方向」取反，而不是只翻转布尔值：
            // 平板横握启动时 USER 已是横屏，翻布尔值会仍是横屏，看起来就是全屏键没反应。
            val landscapeNow = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            landscapePreferred = !landscapeNow
            applyRequestedOrientation(announce = true)
            scheduleHideControls()
        }
        binding.prevButton.setOnClickListener {
            if (swipeMode) swipePrevious() else switchEpisode(episodeIndex - 1)
            scheduleHideControls()
        }
        binding.nextButton.setOnClickListener {
            if (swipeMode) swipeNext() else switchEpisode(episodeIndex + 1)
            scheduleHideControls()
        }
        binding.playPauseButton.setOnClickListener {
            if (!hasActiveEngine()) return@setOnClickListener
            endSpeedBoost()
            if (isActivelyPlaying()) {
                pauseActive()
                saveProgress(force = true)
            } else {
                playActive()
            }
            updatePlayPause()
            scheduleHideControls()
        }
        binding.retryButton.setOnClickListener {
            // 手动重试：清空失败档与回退计数，再走一遍
            resetPlaybackRecoveryState()
            loadCurrent()
        }
        binding.qualityButton.setOnClickListener { openQualitySheet() }
        binding.danmakuButton.setOnClickListener { toggleDanmaku() }
        // 离线下载仅在详情页发起，播放器不缓存、不预取
        binding.cacheButton.visibility = View.GONE
        binding.speedButton.setOnClickListener { openSpeedSheet() }
        binding.episodesButton.setOnClickListener { openEpisodesSheet() }
        binding.commentsButton.setOnClickListener { openCommentsSheet() }
        binding.commentsButton.contentDescription = getString(R.string.cd_comments)
        binding.seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val duration = activeDuration().takeIf { it > 0 } ?: return
                binding.timeCurrent.text = formatTime(duration * progress / 1000)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                userSeeking = true
                hideControlsJob?.cancel()
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                val bar = seekBar ?: return
                val duration = activeDuration().takeIf { it > 0 } ?: 0L
                if (duration > 0) {
                    seekActive(duration * bar.progress / 1000)
                } else {
                    bar.progress = 0
                    Toast.makeText(
                        this@PlayerActivity,
                        if (durationProbeJob?.isActive == true) R.string.seek_duration_pending
                        else R.string.seek_duration_unavailable,
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                userSeeking = false
                saveProgress(force = true)
                scheduleHideControls()
            }
        })
    }

    private fun bindSheets() {
        episodeAdapter = EpisodeAdapter { episode ->
            val index = episodeIds.indexOf(episode.id)
            if (index >= 0) switchEpisode(index)
            closeSheets()
        }
        binding.episodePicker.layoutManager = GridLayoutManager(this, WatchUi.episodeColumns(this))
        binding.episodePicker.adapter = episodeAdapter

        commentAdapter = EpisodeCommentAdapter(
            onImageClick = ::openCommentImageViewer,
            onLikeClick = { comment -> toggleCommentDigg(comment, like = true) },
            onDislikeClick = { comment -> toggleCommentDigg(comment, like = false) },
        )
        binding.commentsList.layoutManager = LinearLayoutManager(this)
        binding.commentsList.adapter = commentAdapter
        binding.commentsList.addOnScrollListener(
            object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                    if (dy <= 0 || !commentsHasMore || commentsLoading) return
                    val lm = recyclerView.layoutManager as? LinearLayoutManager ?: return
                    val last = lm.findLastVisibleItemPosition()
                    if (last >= commentAdapter.itemCount - 3) {
                        loadComments(append = true)
                    }
                }
            },
        )
        binding.commentsError.setOnClickListener {
            loadComments(append = false, force = true)
        }
        binding.commentsSheetClose.setOnClickListener { closeSheets() }
        binding.commentImageClose.setOnClickListener { closeCommentImageViewer() }
        binding.commentImageViewer.setOnClickListener { closeCommentImageViewer() }
        binding.commentImageFull.setOnClickListener { closeCommentImageViewer() }

        binding.sheetScrim.setOnClickListener { closeSheets() }
        binding.quality360.setOnClickListener { applyQuality(360) }
        binding.quality480.setOnClickListener { applyQuality(480) }
        binding.quality540.setOnClickListener { applyQuality(540) }
        binding.quality720.setOnClickListener { applyQuality(720) }
        binding.quality1080.setOnClickListener { applyQuality(1080) }
        binding.speed075.setOnClickListener { applySpeed(0.75f) }
        binding.speed100.setOnClickListener { applySpeed(1.0f) }
        binding.speed125.setOnClickListener { applySpeed(1.25f) }
        binding.speed150.setOnClickListener { applySpeed(1.5f) }
        binding.speed200.setOnClickListener { applySpeed(2.0f) }
        binding.aspectFit.setOnClickListener { applyResizeMode(VideoResizeMode.FIT) }
        binding.aspectFill.setOnClickListener { applyResizeMode(VideoResizeMode.FILL) }
        binding.aspectStretch.setOnClickListener { applyResizeMode(VideoResizeMode.STRETCH) }
        binding.aspectZoomReset.setOnClickListener {
            videoTransform = VideoAspectHelper.Transform()
            applyVideoTransform()
            showGestureHint(getString(R.string.zoom_reset_done))
            closeSheets()
        }
        binding.moreTimerRow.setOnClickListener {
            if (!locked) openTimerSheet()
        }
        binding.timerMinutesMinus.setOnClickListener { stepTimerMinutes(-1) }
        binding.timerMinutesPlus.setOnClickListener { stepTimerMinutes(1) }
        binding.timerEpisodesMinus.setOnClickListener { stepTimerEpisodes(-1) }
        binding.timerEpisodesPlus.setOnClickListener { stepTimerEpisodes(1) }
        binding.timerAction.setOnClickListener { onTimerActionClick() }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun bindGestures() {
        tapDetector = GestureDetector(
            this,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent): Boolean = true

                override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                    // 刷剧走自己的点按链（单击暂停 / 连击点赞），不用 GestureDetector 那套
                    if (locked || swipeMode || gestureMode != GestureMode.NONE) return false
                    return binding.gestureLayer.performClick()
                }

                override fun onDoubleTap(e: MotionEvent): Boolean = true

                override fun onDoubleTapEvent(e: MotionEvent): Boolean {
                    if (!swipeMode && e.actionMasked == MotionEvent.ACTION_UP &&
                        !locked && gestureMode == GestureMode.NONE
                    ) {
                        togglePlayPauseGesture()
                    }
                    return true
                }
            },
        ).also { it.setIsLongpressEnabled(false) }
        binding.gestureLayer.setOnClickListener {
            if (locked) {
                if (unlockChipVisible) hideUnlockChip() else showUnlockChip(autoHide = true)
            } else if (binding.sheetScrim.visibility == View.VISIBLE) {
                closeSheets()
            } else if (!swipeMode) {
                // 刷剧：单击只暂停，不再弹控件；点按由 handleSwipeTap 统一处理
                toggleControls()
            }
        }
        binding.gestureLayer.setOnTouchListener { _, event -> handleGesture(event) }
    }

    private fun armLongPress() {
        cancelLongPressArm()
        if (locked) return
        longPressArmed = true
        gestureHandler.postDelayed(
            longPressRunnable,
            ViewConfiguration.getLongPressTimeout().toLong(),
        )
    }

    private fun cancelLongPressArm() {
        longPressArmed = false
        gestureHandler.removeCallbacks(longPressRunnable)
    }

    /**
     * 圆盘 / 大圆角：安全边只垫命中目标（状态条、顶栏钮、锁、底栏钮），
     * 不垫 topChrome / bottomBar 整栏——背景与 miniProgress 贴物理边。
     */
    private fun applyRoundPlayerChrome() {
        val side = WatchUi.sideMeterMarginPx(this)
        (binding.brightnessMeter.layoutParams as? android.widget.FrameLayout.LayoutParams)?.let { lp ->
            lp.marginStart = side
            binding.brightnessMeter.layoutParams = lp
        }
        (binding.volumeMeter.layoutParams as? android.widget.FrameLayout.LayoutParams)?.let { lp ->
            lp.marginEnd = side
            binding.volumeMeter.layoutParams = lp
        }
        val round = WatchUi.useRoundLayout(this)
        val cornerSafe = WatchUi.needsCornerSafeInset(this)
        val preferred = WatchUi.preferredInsets(this)
        val safe = chromeSafePad
        val sidePad = safe?.let { maxOf(it.left, it.right) } ?: preferred.horizontal
        val topSafe = safe?.top ?: preferred.top
        val bottomSafe = safe?.bottom ?: preferred.vertical
        // 横屏底栏左右：清圆角即可，勿把角弧全量内收（0.5.6 过大留白）
        val landscape = resources.configuration.orientation ==
            android.content.res.Configuration.ORIENTATION_LANDSCAPE || landscapePreferred
        val metrics = resources.displayMetrics
        val cornerRadius = WatchDisplayGeometry.fallbackCornerRadius(
            widthPx = metrics.widthPixels,
            heightPx = metrics.heightPixels,
            round = round,
            compact = cornerSafe,
        )
        val bottomCornerSide = WatchDisplayGeometry.cornerSideInset(cornerRadius, bottomSafe)
        val bottomSidePad = WatchDisplayGeometry.bottomChromeSidePad(
            sidePad = sidePad,
            cornerSideInset = bottomCornerSide,
            landscape = landscape,
            cornerSafe = cornerSafe,
            landscapeCapPx = WatchUi.dp(this, 18f),
            portraitCapPx = WatchUi.dp(this, 20f),
        )
        // 状态条 / 中区锁：只用常规 sidePad，勿跟底栏巨大角弧 pad
        binding.playerStatusStrip.setPadding(
            sidePad,
            topSafe,
            sidePad,
            binding.playerStatusStrip.paddingBottom,
        )
        binding.midControls.setPadding(sidePad, 0, sidePad, 0)
        // 底栏按钮行：左右+底安全边；整栏容器与进度贴真底
        binding.bottomButtons.setPadding(
            bottomSidePad,
            binding.bottomButtons.paddingTop,
            bottomSidePad,
            bottomSafe,
        )
        applyBottomRoundControlsFit(bottomSidePad)
        val timeRow = binding.timeCurrent.parent as? android.view.View
        timeRow?.setPadding(sidePad, timeRow.paddingTop, sidePad, timeRow.paddingBottom)
        binding.seekBar.setPadding(sidePad, binding.seekBar.paddingTop, sidePad, binding.seekBar.paddingBottom)
        binding.playerNotice.setPadding(sidePad, binding.playerNotice.paddingTop, sidePad, binding.playerNotice.paddingBottom)
        val seasonLp = binding.seasonBanner.layoutParams as? android.widget.FrameLayout.LayoutParams
        if (seasonLp != null) {
            val h = when {
                round -> WatchUi.edgeInsetPx(this)
                cornerSafe -> WatchUi.dp(this, 16f)
                else -> WatchUi.dp(this, 14f)
            }
            seasonLp.marginStart = h
            seasonLp.marginEnd = h
            binding.seasonBanner.layoutParams = seasonLp
        }
        // 定时常驻胶囊：贴在顶栏下方（含顶部安全边），避免压住标题/状态条
        (binding.playerTimerChip.layoutParams as? android.widget.FrameLayout.LayoutParams)?.let { lp ->
            val top = topSafe + WatchUi.dp(this, 56f)
            if (lp.topMargin != top) {
                lp.topMargin = top
                binding.playerTimerChip.layoutParams = lp
            }
        }
        (binding.gestureHint.layoutParams as FrameLayout.LayoutParams).let { lp ->
            val top = topSafe + WatchUi.dp(this, 4f)
            if (lp.topMargin != top || lp.marginStart != sidePad || lp.marginEnd != sidePad) {
                lp.topMargin = top
                lp.marginStart = sidePad
                lp.marginEnd = sidePad
                binding.gestureHint.layoutParams = lp
            }
        }
        // 顶栏行：左右安全边（顶已由 status strip 承担）
        val topExtra = when {
            round -> WatchUi.dp(this, 6f)
            cornerSafe -> WatchUi.dp(this, 4f)
            else -> WatchUi.dp(this, 2f)
        }
        val topSidePad = maxOf(sidePad, topExtra)
        binding.topBar.setPadding(
            topSidePad,
            binding.topBar.paddingTop,
            topSidePad,
            binding.topBar.paddingBottom,
        )
        applyTopChromeFit(topSidePad)
        // 解锁芯片的落点：锁定态已按锁定钮实测位置对齐（applyLockChipAnchor），别在这里改回去；
        // 未锁定时先给默认靠左，作为量不到锚点时的兜底。
        if (!locked) {
            (binding.unlockButton.layoutParams as? android.widget.FrameLayout.LayoutParams)?.let { lp ->
                lp.gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
                lp.marginStart = sidePad
                lp.marginEnd = 0
                binding.unlockButton.layoutParams = lp
            }
        }
        // 状态条只在 chrome 应显示时拉回 VISIBLE；隐藏交给 overlay，避免单独 GONE 卡住。
        syncStatusHudWithChrome()
    }

    /**
     * 底栏圆形控件：始终 width=height，空间不够整体缩小方寸。
     * 行：选集 · 上 · 播 · 下 · 横屏；倍速在中区右侧，不占底栏。
     */
    private fun applyBottomRoundControlsFit(bottomSidePad: Int) {
        val density = resources.displayMetrics.density
        val available = (resources.displayMetrics.widthPixels - bottomSidePad * 2).coerceAtLeast(0)
        val spec = PlayerRoundControlsFit.fit(availablePx = available, density = density)

        fun setSquareNoWeight(view: View, size: Int, pad: Int) {
            val lp = view.layoutParams as? LinearLayout.LayoutParams ?: return
            if (lp.width != size || lp.height != size || lp.weight != 0f) {
                lp.width = size
                lp.height = size
                lp.weight = 0f
                view.layoutParams = lp
            }
            view.minimumWidth = size
            view.minimumHeight = size
            view.setPadding(pad, pad, pad, pad)
        }

        setSquareNoWeight(binding.playPauseButton, spec.playSizePx, spec.playPadPx)
        setSquareNoWeight(binding.episodesButton, spec.pillSizePx, spec.pillPadHPx)
        setSquareNoWeight(binding.rotateButton, spec.pillSizePx, spec.iconPadPx)

        // 上/下集：可吃剩余宽，高度与最小宽同档，避免压扁
        listOf(binding.prevButton, binding.nextButton).forEach { button ->
            val lp = button.layoutParams as? LinearLayout.LayoutParams ?: return@forEach
            if (lp.height != spec.prevNextMinPx || lp.weight != 1f) {
                lp.height = spec.prevNextMinPx
                lp.width = 0
                lp.weight = 1f
                button.layoutParams = lp
            }
            button.minimumWidth = spec.prevNextMinPx
            button.minimumHeight = spec.prevNextMinPx
            button.setPadding(spec.iconPadPx, spec.iconPadPx, spec.iconPadPx, spec.iconPadPx)
        }

        // 中区侧控（锁/倍速）+ 解锁：偏小正方形，不抢画面
        applyMidSideControlsFit()
    }

    /** 左锁 / 右倍速 / 解锁：紧凑 34dp 方控（低于旧 48dp）。 */
    private fun applyMidSideControlsFit() {
        val size = WatchUi.dp(this, 34f)
        val iconPad = WatchUi.dp(this, 7f)
        listOf(binding.lockButton, binding.unlockButton).forEach { chip ->
            val lp = chip.layoutParams ?: return@forEach
            if (lp.width != size || lp.height != size) {
                lp.width = size
                lp.height = size
                chip.layoutParams = lp
            }
            chip.minimumWidth = size
            chip.minimumHeight = size
            chip.setPadding(iconPad, iconPad, iconPad, iconPad)
        }
        val speedLp = binding.speedButton.layoutParams as? LinearLayout.LayoutParams
        if (speedLp != null) {
            if (speedLp.width != size || speedLp.height != size || speedLp.weight != 0f) {
                speedLp.width = size
                speedLp.height = size
                speedLp.weight = 0f
                binding.speedButton.layoutParams = speedLp
            }
            binding.speedButton.minimumWidth = size
            binding.speedButton.minimumHeight = size
            binding.speedButton.setPadding(0, 0, 0, 0)
            binding.speedButton.textSize = 10f
        }
    }

    /**
     * 小屏 / 界面缩放：收顶栏动作（横屏已改底栏右角，不再预留右上）。
     */
    private fun applyTopChromeFit(topSidePad: Int) {
        val density = resources.displayMetrics.density
        val available = (resources.displayMetrics.widthPixels - topSidePad * 2).coerceAtLeast(0)
        val spec = PlayerTopChromeFit.fit(availablePx = available, density = density)

        fun sizeSquare(view: View, size: Int) {
            val lp = view.layoutParams ?: return
            if (lp.width != size || lp.height != size) {
                lp.width = size
                lp.height = size
                view.layoutParams = lp
            }
        }

        sizeSquare(binding.backButton, spec.backSizePx)
        binding.backButton.textSize = (spec.backSizePx / density) * 0.47f

        val titleLp = binding.playerTitle.layoutParams as? LinearLayout.LayoutParams
        if (titleLp != null) {
            binding.playerTitle.minimumWidth = spec.titleMinWidthPx
            val margin = if (spec.titleMinWidthPx == 0) 0 else WatchUi.dp(this, 2f)
            if (titleLp.marginStart != margin || titleLp.marginEnd != margin) {
                titleLp.marginStart = margin
                titleLp.marginEnd = margin
                binding.playerTitle.layoutParams = titleLp
            }
            binding.playerTitle.visibility =
                if (spec.titleMinWidthPx == 0 && available < WatchUi.dp(this, 200f)) {
                    View.GONE
                } else {
                    View.VISIBLE
                }
        }

        val qualityLp = binding.qualityButton.layoutParams
        if (qualityLp != null && qualityLp.height != spec.actionSizePx) {
            qualityLp.height = spec.actionSizePx
            binding.qualityButton.layoutParams = qualityLp
        }
        binding.qualityButton.minWidth = spec.qualityMinWidthPx
        binding.qualityButton.setPadding(
            spec.qualityPadHPx,
            binding.qualityButton.paddingTop,
            spec.qualityPadHPx,
            binding.qualityButton.paddingBottom,
        )

        sizeSquare(binding.danmakuButton, spec.actionSizePx)
        sizeSquare(binding.commentsButton, spec.actionSizePx)
        sizeSquare(binding.moreButton, spec.actionSizePx)
        val iconPad = (spec.actionSizePx * 0.19f).roundToInt().coerceAtLeast(WatchUi.dp(this, 4f))
        binding.commentsButton.setPadding(iconPad, iconPad, iconPad, iconPad)
        binding.moreButton.setPadding(iconPad, iconPad, iconPad, iconPad)
        binding.danmakuGlyph.textSize = (spec.actionSizePx / density) * 0.44f
        binding.topBar.touchDelegate = null
    }

    private fun setLocked(value: Boolean) {
        cancelGesture()
        locked = value
        if (locked) {
            // 先记住锁定钮的位置：解锁钮要长在同一个坑里，点一下同一处才能解开
            captureLockChipAnchor()
            closeSheets()
            hideControls()
            // 防误触：藏控件、吞手势；画面保持可见；小解锁钮可自动隐藏
            binding.controlsOverlay.visibility = View.GONE
            binding.miniProgress.visibility = View.GONE
            binding.brightnessMeter.visibility = View.GONE
            binding.volumeMeter.visibility = View.GONE
            hideGestureHint()
            showUnlockChip(autoHide = true)
        } else {
            hideUnlockChip()
            showControls(autoHide = true)
        }
    }

    /**
     * WearOS AOD：屏幕低亮常亮，视频继续刷帧会烧屏、耗电。
     * 暂停并隐藏画面与控件；退出 AOD 后恢复原来的播放状态。
     */
    override fun onAmbientEntered() {
        if (!::binding.isInitialized || ambientPaused) return
        ambientPaused = isActivelyPlaying()
        if (ambientPaused) {
            pauseActive()
            saveProgress(force = true)
        }
        binding.playerView.visibility = View.INVISIBLE
        binding.controlsOverlay.visibility = View.GONE
        binding.miniProgress.visibility = View.GONE
        binding.playerTimerChip.visibility = View.GONE
        binding.brightnessMeter.visibility = View.GONE
        binding.volumeMeter.visibility = View.GONE
        hideGestureHint()
        updatePlayPause()
    }

    override fun onAmbientExited() {
        if (!::binding.isInitialized) return
        binding.playerView.visibility = View.VISIBLE
        if (locked) {
            binding.controlsOverlay.visibility = View.GONE
            showUnlockChip(autoHide = true)
        } else {
            showControls(autoHide = true)
        }
        if (ambientPaused) {
            ambientPaused = false
            playActive()
            updatePlayPause()
        }
    }

    /**
     * 平板/大屏（sw≥600dp）走明确横竖方向切换，不再交给 USER：
     * 平板系统常关闭自动旋转，USER 会一直停在原方向；且横握启动时
     * landscapePreferred=false + USER 本就是横屏，点全屏键切换布尔值毫无变化。
     */
    private fun isLargeScreenPlayer(): Boolean =
        resources.configuration.smallestScreenWidthDp >= 600

    private fun applyRequestedOrientation(announce: Boolean) {
        requestedOrientation = WatchUi.playerOrientation(
            landscapePreferred = landscapePreferred,
            largeScreen = isLargeScreenPlayer(),
            phone = DeviceFormDetector.of(this) == DeviceForm.PHONE,
        )
        binding.rotateButton.contentDescription = getString(
            if (landscapePreferred) R.string.rotate_portrait else R.string.rotate_landscape,
        )
        if (announce) {
            showGestureHint(
                getString(
                    if (landscapePreferred) R.string.rotate_landscape else R.string.rotate_portrait,
                ),
            )
        }
    }

    private fun refreshEpisodeGridSpan() {
        val lm = binding.episodePicker.layoutManager as? GridLayoutManager ?: return
        lm.spanCount = WatchUi.episodeColumns(this)
    }

    /**
     * 记录锁定钮当前的真实矩形（相对 playerRoot，像素）。
     * 锁定钮在中区里居中，解锁钮是根布局的浮层，两者默认的「靠左 + 垂直居中」不是同一个点，
     * 所以锁定时先量一次，解锁钮之后贴到同一位置。
     */
    private fun captureLockChipAnchor() {
        lockChipAnchorValid = false
        val chip = binding.lockButton
        if (chip.width <= 0 || chip.height <= 0 || chip.visibility != View.VISIBLE) return
        val rootLoc = IntArray(2)
        val chipLoc = IntArray(2)
        binding.playerRoot.getLocationOnScreen(rootLoc)
        chip.getLocationOnScreen(chipLoc)
        val dx = chipLoc[0] - rootLoc[0] - binding.playerRoot.paddingLeft
        val dy = chipLoc[1] - rootLoc[1] - binding.playerRoot.paddingTop
        lockChipAnchor.set(dx, dy, dx + chip.width, dy + chip.height)
        lockChipAnchorValid = dx >= 0 && dy >= 0
    }

    /** 解锁钮贴到锁定钮原来的位置；量不到（控件已隐藏/未布局）就保持默认靠左居中。 */
    private fun applyLockChipAnchor() {
        val lp = binding.unlockButton.layoutParams as? android.widget.FrameLayout.LayoutParams ?: return
        if (!lockChipAnchorValid) return
        lp.gravity = android.view.Gravity.TOP or android.view.Gravity.START
        lp.marginStart = lockChipAnchor.left
        lp.topMargin = lockChipAnchor.top
        lp.marginEnd = 0
        binding.unlockButton.layoutParams = lp
    }

    /** 锁定态小解锁钮：数秒后或点空白隐藏；再点任意处唤出。非全屏遮罩。 */
    private fun showUnlockChip(autoHide: Boolean) {
        if (!locked) return
        unlockChipVisible = true
        ensureUnlockChipInteractive()
        if (autoHide) scheduleHideUnlockChip() else hideUnlockJob?.cancel()
    }

    private fun hideUnlockChip() {
        unlockChipVisible = false
        binding.unlockButton.visibility = View.GONE
        binding.playerRoot.touchDelegate = null
        hideUnlockJob?.cancel()
        hideUnlockJob = null
    }

    /**
     * 解锁钮须可点：gestureLayer elevation=1dp 会盖住无 elevation 的兄弟；
     * 收小到 34dp 后扩大命中，避免只看见点不着。
     */
    private fun ensureUnlockChipInteractive() {
        if (!::binding.isInitialized || !locked) return
        val chip = binding.unlockButton
        chip.visibility = View.VISIBLE
        applyLockChipAnchor()
        chip.isEnabled = true
        chip.isClickable = true
        chip.isFocusable = true
        chip.elevation = WatchUi.dp(this, 6f).toFloat()
        chip.bringToFront()
        binding.playerRoot.post {
            if (!::binding.isInitialized || !locked || !unlockChipVisible) return@post
            expandUnlockTouchDelegate()
        }
    }

    private fun expandUnlockTouchDelegate() {
        val parent = binding.playerRoot
        val child = binding.unlockButton
        val hit = Rect()
        child.getHitRect(hit)
        val extra = WatchUi.dp(this, 14f)
        hit.left = (hit.left - extra).coerceAtLeast(0)
        hit.top = (hit.top - extra).coerceAtLeast(0)
        hit.right = (hit.right + extra).coerceAtMost(parent.width)
        hit.bottom = (hit.bottom + extra).coerceAtMost(parent.height)
        parent.touchDelegate = TouchDelegate(hit, child)
    }

    /** 手势层坐标是否落在解锁钮（含扩大边）内。 */
    private fun isWithinUnlockHit(event: MotionEvent): Boolean {
        val chip = binding.unlockButton
        if (chip.visibility != View.VISIBLE) return false
        val extra = WatchUi.dp(this, 14f).toFloat()
        val layer = binding.gestureLayer
        val left = chip.left - layer.left - extra
        val top = chip.top - layer.top - extra
        val right = chip.right - layer.left + extra
        val bottom = chip.bottom - layer.top + extra
        return event.x in left..right && event.y in top..bottom
    }

    private fun scheduleHideUnlockChip() {
        hideUnlockJob?.cancel()
        hideUnlockJob = lifecycleScope.launch {
            delay(UNLOCK_CHIP_AUTO_HIDE_MS)
            if (locked && unlockChipVisible) {
                hideUnlockChip()
            }
        }
    }

    private fun handleGesture(event: MotionEvent): Boolean {
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            touchDownTime = event.downTime
            downX = event.x
            downY = event.y
            downContentX = downX + binding.gestureLayer.left - binding.playerRoot.paddingLeft
            tapCancelled = false
            if (!locked) {
                hideControlsJob?.cancel()
                scrubStartPos = activePosition()
                brightnessStart = currentBrightness()
                syncVolumeFromSystemIfChanged()
                volumeStart = currentVolumeFraction()
                tapDetector.onTouchEvent(event)
                armLongPress()
            }
            return true
        }

        if (touchDownTime != event.downTime) return true
        if (locked) {
            if (action == MotionEvent.ACTION_POINTER_DOWN ||
                action == MotionEvent.ACTION_MOVE &&
                PlayerGestureArbiter.shouldCancelLongPress(event.x - downX, event.y - downY, touchSlop.toFloat())
            ) {
                tapCancelled = true
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                touchDownTime = null
                if (action == MotionEvent.ACTION_UP && !tapCancelled) {
                    // 兜底：部分机型 elevation/叠层异常时手势层仍吃到解锁区触摸
                    if (unlockChipVisible && isWithinUnlockHit(event)) {
                        setLocked(false)
                    } else {
                        binding.gestureLayer.performClick()
                    }
                }
            }
            return true
        }

        // A claimed hold owns this stream, including drift and extra fingers, until it ends.
        if (gestureMode == GestureMode.BOOST) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) finishGesture(false)
            return true
        }

        if (action == MotionEvent.ACTION_POINTER_DOWN) {
            if (gestureMode != GestureMode.PINCH) {
                cancelLongPressArm()
                cancelTap()
                clearSwipeFeedback()
                gestureMode = GestureMode.PINCH
                hideControls()
                hideGestureHint()
            }
            updatePinch(event)
            return true
        }

        if (gestureMode == GestureMode.PINCH) {
            when (action) {
                MotionEvent.ACTION_MOVE, MotionEvent.ACTION_POINTER_UP -> updatePinch(event)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> finishGesture(false)
            }
            return true
        }

        when (action) {
            MotionEvent.ACTION_MOVE -> handleSwipe(event)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val cleanTap = gestureMode == GestureMode.NONE && !tapCancelled
                if (cleanTap && action == MotionEvent.ACTION_UP && swipeMode) {
                    handleSwipeTap()
                } else if (cleanTap) {
                    tapDetector.onTouchEvent(event)
                }
                finishGesture(action == MotionEvent.ACTION_UP)
            }
        }
        return true
    }

    private fun handleSwipe(event: MotionEvent) {
        val dx = event.x - downX
        val dy = event.y - downY
        val slop = touchSlop.toFloat()
        if (gestureMode == GestureMode.NONE) {
            // 翻页动画/拉数据期间不接新手势，避免连滑两页
            if (swipeMode && (swipeSettling || swipeTransitioning)) return
            if (PlayerGestureArbiter.shouldCancelLongPress(dx, dy, slop)) {
                cancelLongPressArm()
                cancelTap()
            }
            if (!PlayerGestureArbiter.shouldClaimSwipe(dx, dy, slop)) return
            gestureMode = classifyGesture(downContentX, dx, dy)
            if (gestureMode == GestureMode.PAN) {
                previousTouchX = downX
                previousTouchY = downY
            }
            if (gestureMode != GestureMode.SEEK) {
                hideControls()
                hideGestureHint()
            }
            hideControlsJob?.cancel()
        }

        when (gestureMode) {
            GestureMode.PAN -> {
                val viewport = videoViewport() ?: return
                videoTransform = viewport.moveFocus(
                    videoTransform, 1f, previousTouchX, previousTouchY, event.x, event.y,
                )
                previousTouchX = event.x
                previousTouchY = event.y
                applyVideoTransform()
            }
            GestureMode.SEEK -> {
                val duration = activeDuration().takeIf { it > 0 } ?: return
                val delta = ((dx / playerContentWidth()) * duration * 0.5f).toLong()
                val target = (scrubStartPos + delta).coerceIn(0L, duration)
                scrubTarget = target
                val progress = ((target * 1000) / duration).toInt().coerceIn(0, 1000)
                binding.seekBar.progress = progress
                binding.miniProgress.progress = progress
                binding.timeCurrent.text = formatTime(target)
                val sign = if (delta >= 0) "+" else "−"
                showGestureHint("$sign${formatTime(abs(delta))}  ${formatTime(target)}")
            }
            GestureMode.BRIGHTNESS -> {
                // 允许 0%：卧看时 5% 下限仍偏亮；系统 window 亮度 0 仍可点亮控件。
                val next = (brightnessStart - dy / playerContentHeight()).coerceIn(0f, 1f)
                val percent = (next * 100).roundToInt()
                applyBrightness(next)
                binding.brightnessBar.progress = percent
                binding.brightnessPercent.text = getString(R.string.gesture_value_percent, percent)
                binding.brightnessMeter.visibility = View.VISIBLE
            }
            GestureMode.VOLUME -> {
                // 下限 0% 静音：系统 STREAM 一档常约 6–7%，用手势拆增益可细调到静音。
                val next = PlayerVolumeControl.clampFraction(
                    volumeStart - dy / playerContentHeight(),
                )
                val percent = applyVolumeFraction(next)
                binding.volumeBar.progress = percent
                binding.volumePercent.text = getString(R.string.gesture_value_percent, percent)
                binding.volumeMeter.visibility = View.VISIBLE
            }
            GestureMode.SWIPE_DRAMA -> {
                // 整页跟手：视频、文案、右栏一起上下走，下一部封面从底部补位
                swipeDramaDy = dy
                applySwipeDrag(dy)
            }
            else -> Unit
        }
    }

    private fun updatePinch(event: MotionEvent) {
        val lifted = if (event.actionMasked == MotionEvent.ACTION_POINTER_UP) event.actionIndex else -1
        if (event.pointerCount - (if (lifted >= 0) 1 else 0) < 2) {
            pinchSpan = 0f
            return
        }
        val first = if (lifted == 0) 1 else 0
        val second = if (lifted == 0 || lifted == 1) 2 else 1
        val x = (event.getX(first) + event.getX(second)) / 2f
        val y = (event.getY(first) + event.getY(second)) / 2f
        val span = PlayerGestureArbiter.movement(
            event.getX(second) - event.getX(first), event.getY(second) - event.getY(first),
        ).coerceAtLeast(touchSlop.toFloat().coerceAtLeast(1f))
        // Re-anchor when the pointer set changes. The platform detector's minimum span can
        // exceed the width of a watch, so scale from the actual spacing of the fingers.
        if (event.actionMasked == MotionEvent.ACTION_MOVE && pinchSpan > 0f) {
            val viewport = videoViewport()
            if (viewport != null) {
                val oldPercent = (videoTransform.zoom * 100f).roundToInt()
                videoTransform = viewport.moveFocus(videoTransform, span / pinchSpan, previousTouchX, previousTouchY, x, y)
                applyVideoTransform()
                val percent = (videoTransform.zoom * 100f).roundToInt()
                if (percent != oldPercent) showGestureHint(getString(R.string.zoom_hint, percent))
            }
        }
        previousTouchX = x
        previousTouchY = y
        pinchSpan = span
    }

    private fun finishGesture(commitSeek: Boolean) {
        cancelLongPressArm()
        val target = scrubTarget
        val wasDrama = gestureMode == GestureMode.SWIPE_DRAMA
        val dramaDy = swipeDramaDy
        val gestureMs = touchDownTime?.let { SystemClock.uptimeMillis() - it } ?: 0L
        endSpeedBoost()
        gestureMode = GestureMode.NONE
        touchDownTime = null
        pinchSpan = 0f
        clearSwipeFeedback()
        if (commitSeek && target != null) {
            seekActive(target)
            saveProgress(force = true)
        }
        // 刷剧竖滑抬手：过阈值或快速轻扫才翻页；取消事件(commitSeek=false)只回弹不切
        if (wasDrama && swipeMode) {
            if (commitSeek) settleSwipe(dramaDy, gestureMs) else animateSwipeOffset(dramaDy, 0f) {}
        }
        swipeDramaDy = 0f
        if (controlsVisible) scheduleHideControls()
    }

    private fun clearSwipeFeedback() {
        val hadSeek = scrubTarget != null
        scrubTarget = null
        binding.brightnessMeter.visibility = View.GONE
        binding.volumeMeter.visibility = View.GONE
        if (hadSeek) updateSeekUi()
    }

    private fun cancelGesture() {
        if (touchDownTime == null) return
        cancelTap()
        finishGesture(false)
        hideGestureHint()
    }

    private fun cancelTap() {
        if (tapCancelled) return
        tapCancelled = true
        val down = touchDownTime ?: return
        val cancel = MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, downX, downY, 0)
        try {
            tapDetector.onTouchEvent(cancel)
        } finally {
            cancel.recycle()
        }
    }

    /** 左右分区沿全屏手势层的宽度计算。 */
    private fun classifyGesture(startX: Float, dx: Float, dy: Float): GestureMode {
        // 刷剧模式：以竖向为主的滑动优先作为切剧手势（上滑下一部 / 下滑上一部）。
        // 横向滑动仍交给原有亮度/音量/进度逻辑，互不干扰。
        if (swipeMode && !locked && kotlin.math.abs(dy) > kotlin.math.abs(dx)) {
            return GestureMode.SWIPE_DRAMA
        }
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
            landscapePreferred
        return when (
            PlayerGestureZones.classify(
                startXInContent = startX,
                dx = dx,
                dy = dy,
                contentWidth = playerContentWidth(),
                landscape = landscape,
                zoomed = videoTransform.zoom > VideoAspectHelper.MIN_USER_ZOOM,
            )
        ) {
            PlayerGestureZones.Mode.BRIGHTNESS -> GestureMode.BRIGHTNESS
            PlayerGestureZones.Mode.VOLUME -> GestureMode.VOLUME
            PlayerGestureZones.Mode.SEEK -> GestureMode.SEEK
            PlayerGestureZones.Mode.PAN -> GestureMode.PAN
        }
    }

    private fun playerContentWidth(): Int = PlayerGestureZones.contentWidth(
        binding.playerRoot.width,
        binding.playerRoot.paddingLeft,
        binding.playerRoot.paddingRight,
    )

    private fun playerContentHeight(): Int = PlayerGestureZones.contentHeight(
        binding.playerRoot.height,
        binding.playerRoot.paddingTop,
        binding.playerRoot.paddingBottom,
    )

    private fun currentBrightness(): Float {
        val lp = window.attributes
        return if (lp.screenBrightness in 0f..1f) {
            lp.screenBrightness
        } else {
            runCatching {
                Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f
            }.getOrDefault(0.5f)
        }
    }

    private fun applyBrightness(value: Float) {
        val lp = window.attributes
        lp.screenBrightness = value
        window.attributes = lp
        // 亮屏策略交给 PlaybackPowerController（前台在播才 KEEP_SCREEN_ON）
        syncPlaybackPower()
    }

    private fun currentVolumeFraction(): Float {
        volumeFraction?.let { return it }
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val stream = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        return PlayerVolumeControl.fractionFromStream(stream, max)
    }

    /** 硬键改过系统档则丢弃细调增益，避免档位跳了增益还卡在低值。 */
    private fun syncVolumeFromSystemIfChanged() {
        val stream = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val last = lastAppliedStreamIndex
        if (volumeFraction != null && last != null && stream != last) {
            volumeFraction = null
            playerVolumeGain = 1f
            lastAppliedStreamIndex = null
            applyPlayerVolumeGain(1f)
        }
    }

    /** @return UI 百分比 0…100（0 = 静音） */
    private fun applyVolumeFraction(fraction: Float): Int {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val applied = PlayerVolumeControl.resolve(fraction, max)
        volumeFraction = applied.fraction
        playerVolumeGain = applied.playerGain
        lastAppliedStreamIndex = applied.streamIndex
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, applied.streamIndex, 0)
        applyPlayerVolumeGain(applied.playerGain)
        return applied.percent
    }

    private fun applyPlayerVolumeGain(gain: Float) {
        val v = gain.coerceIn(0f, 1f)
        player?.volume = v
        ijkEngine?.setVolume(v)
    }

    private fun toggleControls() {
        if (controlsVisible) hideControls() else showControls(autoHide = true)
    }

    private fun showControls(autoHide: Boolean) {
        if (locked) return
        controlsVisible = true
        // 刷剧叠层让位：控件栏与右栏/文案不同时出现，避免小屏打架
        setSwipeChromeVisible(false)
        val overlay = binding.controlsOverlay
        val wasVisible = overlay.visibility == View.VISIBLE
        overlay.visibility = View.VISIBLE
        if (wasVisible) {
            // 上一段收起还没走完：直接回到全亮，别先暗一下再亮
            WatchMotion.cancel(overlay)
            overlay.alpha = 1f
        } else {
            overlay.alpha = 0f
            WatchMotion.fadeIn(overlay, durationMs = 150L, startAlpha = 0f)
        }
        binding.miniProgress.visibility = View.GONE
        binding.seasonBanner.visibility = if (nextSeasonWork != null) View.VISIBLE else View.GONE
        // 状态条可能在 chrome 隐藏期间被 inset 回调设为 GONE，唤出时必须拉回。
        syncStatusHudWithChrome()
        syncTimerChipVisibility()
        if (autoHide) scheduleHideControls() else hideControlsJob?.cancel()
    }

    private fun hideControls() {
        ensureSheetScrimConsistent()
        if (binding.sheetScrim.visibility == View.VISIBLE) return
        controlsVisible = false
        if (swipeMode) setSwipeChromeVisible(!locked)
        val overlay = binding.controlsOverlay
        if (overlay.visibility == View.VISIBLE && WatchMotion.enabled()) {
            // 控制栏淡出后再收起，点屏幕唤出时不会"啪"地闪一下
            WatchMotion.fadeOut(overlay, durationMs = 130L) { overlay.visibility = View.GONE }
        } else {
            WatchMotion.cancel(overlay)
            overlay.visibility = View.GONE
        }
        binding.seasonBanner.visibility = View.GONE
        syncTimerChipVisibility()
        if (locked) {
            binding.miniProgress.visibility = View.GONE
        } else {
            // 与控制栏淡出同步浮现，避免底边进度条"跳"出来
            binding.miniProgress.visibility = View.VISIBLE
            WatchMotion.fadeIn(binding.miniProgress, durationMs = 160L, startAlpha = 0f)
        }
        // 不单独 GONE 状态条：随 overlay 隐藏即可；避免再显时条仍 GONE。
        hideControlsJob?.cancel()
        updateSeekUi()
    }

    private fun scheduleHideControls() {
        hideControlsJob?.cancel()
        hideControlsJob = lifecycleScope.launch {
            delay(3_200)
            if (!userSeeking && touchDownTime == null && isActivelyPlaying() && !locked) {
                hideControls()
            }
        }
    }

    /** 面板关闭动画进行中：遮罩还在，避免连点重复触发。 */
    private var sheetClosing = false

    /**
     * 打开播放器面板：遮罩淡入 + 面板轻微上浮。
     *
     * 面板本身只是改 Visibility，系统窗口动画被 ROM 关掉后就是硬切；
     * 这里用 [WatchMotion] 的帧驱动补上层次感。面板之间直接互切时只给短淡入，
     * 避免遮罩反复黑一下。
     */
    private fun showSheetPanel(panel: View) {
        val panels = arrayOf(
            binding.qualitySheet,
            binding.speedSheet,
            binding.moreSheet,
            binding.timerSheet,
            binding.aspectSheet,
            binding.episodesSheet,
            binding.commentsSheet,
        )
        panels.forEach { other ->
            if (other !== panel) {
                WatchMotion.cancel(other)
                other.visibility = View.GONE
            }
        }
        // 若上一段关闭动画还没收尾，直接接手（closeSheets 的收尾不会再跑）
        sheetClosing = false
        val scrimAlreadyShown = binding.sheetScrim.visibility == View.VISIBLE
        // 先在动画层停住，再改可见性：否则上一段淡出的收尾会把遮罩重新置 GONE
        WatchMotion.cancel(binding.sheetScrim)
        WatchMotion.cancel(panel)
        binding.sheetScrim.visibility = View.VISIBLE
        panel.visibility = View.VISIBLE
        if (scrimAlreadyShown) {
            WatchMotion.enter(
                panel,
                from = WatchMotion.Slide.NONE,
                distanceDp = 0f,
                durationMs = 150L,
                startAlpha = 0f,
            )
        } else {
            WatchMotion.fadeIn(binding.sheetScrim, durationMs = 200L, startAlpha = 0f)
            // 只做位移，透明度交给遮罩整体淡入，避免两层 alpha 相乘显得拖沓
            WatchMotion.enter(
                panel,
                from = WatchMotion.Slide.UP,
                distanceDp = 10f,
                durationMs = 220L,
                startAlpha = 1f,
            )
        }
    }

    private fun openQualitySheet() {
        if (locked) return
        showSheetPanel(binding.qualitySheet)
        setCommentsSheetOpen(false)
        refreshQualityUi()
        hideControlsJob?.cancel()
        showControls(autoHide = false)
    }

    private fun openSpeedSheet() {
        if (locked) return
        endSpeedBoost()
        showSheetPanel(binding.speedSheet)
        setCommentsSheetOpen(false)
        refreshSpeedUi()
        hideControlsJob?.cancel()
        showControls(autoHide = false)
    }

    private fun openMoreSheet() {
        if (locked) return
        showSheetPanel(binding.moreSheet)
        setCommentsSheetOpen(false)
        hideControlsJob?.cancel()
        showControls(autoHide = false)
    }

    private fun openTimerSheet() {
        if (locked) return
        updateTimerUi()
        showSheetPanel(binding.timerSheet)
        setCommentsSheetOpen(false)
        hideControlsJob?.cancel()
        showControls(autoHide = false)
    }

    private fun stepTimerMinutes(deltaSteps: Int) {
        timerEditMinutes = PlaybackTimer.stepMinutes(timerEditMinutes, deltaSteps)
        updateTimerUi()
    }

    private fun stepTimerEpisodes(delta: Int) {
        timerEditEpisodes = PlaybackTimer.stepEpisodes(timerEditEpisodes, delta)
        updateTimerUi()
    }

    private fun onTimerActionClick() {
        if (playbackTimer.active) {
            cancelPlaybackTimer(showToast = true)
            closeSheets()
            return
        }
        val started = PlaybackTimer.start(
            nowElapsedMs = SystemClock.elapsedRealtime(),
            minutes = timerEditMinutes,
            episodes = timerEditEpisodes,
        )
        if (!started.active) return
        playbackTimer = started
        startTimerTicker()
        val summary = timerShortSummary(SystemClock.elapsedRealtime()).orEmpty()
        Toast.makeText(this, getString(R.string.timer_started_toast, summary), Toast.LENGTH_SHORT).show()
        closeSheets()
    }

    private fun cancelPlaybackTimer(showToast: Boolean) {
        playbackTimer = PlaybackTimer.OFF
        timerTickJob?.cancel()
        timerTickJob = null
        updateTimerUi()
        if (showToast) {
            Toast.makeText(this, R.string.timer_cancelled_toast, Toast.LENGTH_SHORT).show()
        }
    }

    private fun startTimerTicker() {
        timerTickJob?.cancel()
        timerTickJob = null
        if (!playbackTimer.active) {
            updateTimerUi()
            return
        }
        timerTickJob = lifecycleScope.launch {
            while (isActive) {
                val now = SystemClock.elapsedRealtime()
                if (playbackTimer.isTimeUp(now)) {
                    stopPlaybackByTimer(R.string.timer_time_up_toast)
                    break
                }
                updateTimerUi()
                delay(TIMER_TICK_MS)
            }
        }
    }

    /**
     * 定时到点/集数播完后的统一收尾：清空定时、暂停播放、落盘进度、浮出提示与控件。
     * 刷剧模式不弹常规控件栏（会破坏刷剧层），改用短暂手势提示条。
     */
    private fun stopPlaybackByTimer(toastRes: Int, save: Boolean = true) {
        playbackTimer = PlaybackTimer.OFF
        timerTickJob?.cancel()
        timerTickJob = null
        if (hasActiveEngine()) pauseActive()
        updatePlayPause()
        if (save) saveProgress(force = true)
        if (binding.sheetScrim.visibility == View.VISIBLE) closeSheets()
        if (swipeMode) {
            showGestureHint(getString(toastRes), autoHide = true, durationMs = TIMER_STOP_HINT_MS)
        } else if (!locked) {
            showControls(autoHide = false)
        }
        updateTimerUi()
        Toast.makeText(this, toastRes, Toast.LENGTH_SHORT).show()
    }

    private fun restorePlaybackTimer(savedInstanceState: Bundle?) {
        if (savedInstanceState != null) {
            val deadline = savedInstanceState.getLong(STATE_TIMER_DEADLINE, -1L)
            val episodes = savedInstanceState.getInt(STATE_TIMER_EPISODES, 0)
            playbackTimer = PlaybackTimer(
                deadlineElapsedMs = deadline.takeIf { it > 0L },
                remainingEpisodes = episodes.coerceAtLeast(0),
            )
            timerEditMinutes = savedInstanceState
                .getInt(STATE_TIMER_EDIT_MINUTES, DEFAULT_TIMER_MINUTES)
                .coerceIn(0, PlaybackTimer.MAX_MINUTES)
            timerEditEpisodes = savedInstanceState
                .getInt(STATE_TIMER_EDIT_EPISODES, 0)
                .coerceIn(0, PlaybackTimer.MAX_EPISODES)
        }
        updateTimerUi()
        if (playbackTimer.active) startTimerTicker()
    }

    private fun savePlaybackTimer(outState: Bundle) {
        outState.putLong(STATE_TIMER_DEADLINE, playbackTimer.deadlineElapsedMs ?: -1L)
        outState.putInt(STATE_TIMER_EPISODES, playbackTimer.remainingEpisodes)
        outState.putInt(STATE_TIMER_EDIT_MINUTES, timerEditMinutes)
        outState.putInt(STATE_TIMER_EDIT_EPISODES, timerEditEpisodes)
    }

    private fun timerSummary(nowElapsedMs: Long): String? {
        val timer = playbackTimer
        val time = timer.remainingMs(nowElapsedMs)?.let(PlaybackTimer::formatRemaining)
        return when {
            time != null && timer.remainingEpisodes > 0 ->
                getString(R.string.timer_active_both, time, timer.remainingEpisodes)
            time != null -> getString(R.string.timer_active_time, time)
            timer.remainingEpisodes > 0 ->
                getString(R.string.timer_active_episodes, timer.remainingEpisodes)
            else -> null
        }
    }

    private fun timerShortSummary(nowElapsedMs: Long): String? {
        val timer = playbackTimer
        val time = timer.remainingMs(nowElapsedMs)?.let(PlaybackTimer::formatRemaining)
        return when {
            time != null && timer.remainingEpisodes > 0 ->
                getString(R.string.timer_short_both, time, timer.remainingEpisodes)
            time != null -> getString(R.string.timer_short_time, time)
            timer.remainingEpisodes > 0 ->
                getString(R.string.timer_short_episodes, timer.remainingEpisodes)
            else -> null
        }
    }

    /** 仅当定时生效且控件可见（非刷剧、未锁定）时显示倒计时胶囊。 */
    private fun syncTimerChipVisibility() {
        if (!::binding.isInitialized) return
        val show = playbackTimer.active && !swipeMode && controlsVisible && !locked
        binding.playerTimerChip.visibility = if (show) View.VISIBLE else View.GONE
    }

    private fun updateTimerUi() {
        if (!::binding.isInitialized) return
        val now = SystemClock.elapsedRealtime()
        val active = playbackTimer.active
        val shortSummary = timerShortSummary(now)

        binding.moreTimerSummary.text = shortSummary ?: getString(R.string.more_timer_off)
        binding.moreTimerSummary.setTextColor(
            getColor(if (active) R.color.text_primary else R.color.text_secondary),
        )

        // 定时胶囊跟随控件层显隐：控件收起时一并隐藏，避免常驻遮挡画面
        syncTimerChipVisibility()
        if (active) {
            binding.playerTimerChip.text = getString(R.string.timer_chip, shortSummary.orEmpty())
        }

        binding.timerStateText.text = timerSummary(now) ?: getString(R.string.timer_sheet_idle)
        binding.timerEditGroup.visibility = if (active) View.GONE else View.VISIBLE
        binding.timerAction.text = getString(if (active) R.string.timer_cancel else R.string.timer_start)
        val actionEnabled = active || timerEditMinutes > 0 || timerEditEpisodes > 0
        binding.timerAction.isEnabled = actionEnabled
        binding.timerAction.alpha = if (actionEnabled) 1f else 0.45f

        binding.timerMinutesValue.text = if (timerEditMinutes > 0) {
            getString(R.string.timer_minutes_value, timerEditMinutes)
        } else {
            getString(R.string.timer_minutes_unlimited)
        }
        binding.timerEpisodesValue.text = if (timerEditEpisodes > 0) {
            getString(R.string.timer_episodes_value, timerEditEpisodes)
        } else {
            getString(R.string.timer_episodes_unlimited)
        }
    }

    private fun openAspectSheet() {
        if (locked) return
        showSheetPanel(binding.aspectSheet)
        setCommentsSheetOpen(false)
        refreshAspectUi()
        hideControlsJob?.cancel()
        showControls(autoHide = false)
    }

    private fun openEpisodesSheet() {
        if (locked) return
        refreshEpisodePicker()
        showSheetPanel(binding.episodesSheet)
        setCommentsSheetOpen(false)
        hideControlsJob?.cancel()
        showControls(autoHide = false)
        binding.episodePicker.post {
            binding.episodePicker.scrollToPosition(episodeIndex.coerceAtLeast(0))
        }
    }

    /** 打开评论 sheet；不暂停播放；仅此时才拉第一页。离线包入口不展示评论钮。 */
    private fun openCommentsSheet() {
        if (locked || offlineOnly) return
        showSheetPanel(binding.commentsSheet)
        setCommentsSheetOpen(true)
        hideControlsJob?.cancel()
        showControls(autoHide = false)
        val episodeId = episodeIds.getOrNull(episodeIndex).orEmpty()
        if (episodeId.isBlank()) {
            showCommentsEmpty()
            return
        }
        if (commentsEpisodeId != episodeId) {
            resetCommentsState(episodeId)
        }
        if (!commentsLoadedOnce) {
            loadComments(append = false)
        } else {
            showCommentsContentState()
        }
    }

    private fun setCommentsSheetOpen(open: Boolean) {
        // 可选：评论 sheet 打开时暂缓弹幕绘制帧预算，关闭后恢复
        if (open) {
            binding.danmakuOverlay.setDrawingEnabled(false)
        } else if (danmakuActive()) {
            binding.danmakuOverlay.setDrawingEnabled(true)
        }
    }

    private fun resetCommentsState(episodeId: String) {
        commentsJob?.cancel()
        commentsJob = null
        commentsEpisodeId = episodeId
        commentsNextCursor = ""
        commentsHasMore = false
        commentsLoading = false
        commentsLoadedOnce = false
        commentAdapter.clear()
        binding.commentsList.scrollToPosition(0)
    }

    private val commentDiggInFlight = mutableSetOf<String>()
    /** 本会话成功点赞态；刷新列表时盖过服务端/缓存，避免 user_digged 丢。 */
    private val commentDiggOverrides = mutableMapOf<String, Boolean>()

    private fun toggleCommentDigg(
        comment: com.duanjuwu.watch.upstream.EpisodeComment,
        like: Boolean,
    ) {
        if (!redfruitAccount.hasCloudSession()) {
            Toast.makeText(this, R.string.comment_digg_need_login, Toast.LENGTH_SHORT).show()
            return
        }
        if (seriesId.isBlank() || comment.id.isBlank()) return
        if (!commentDiggInFlight.add(comment.id)) return
        val snapshot = commentAdapter.find(comment.id) ?: comment
        val episodeId = episodeIds.getOrNull(episodeIndex).orEmpty()
        lifecycleScope.launch {
            try {
                if (like) {
                    val nextDigged = !snapshot.userDigged
                    redfruitAccount.agreeVideoComment(
                        commentId = snapshot.id,
                        agree = nextDigged,
                    )
                    commentDiggOverrides[snapshot.id] = nextDigged
                    if (episodeId.isNotBlank()) {
                        repo.clearEpisodeCommentsFor(seriesId, episodeId)
                    }
                    commentAdapter.patch(snapshot.id) { row ->
                        val count =
                            when {
                                nextDigged && !row.userDigged -> row.diggCount + 1
                                !nextDigged && row.userDigged -> (row.diggCount - 1).coerceAtLeast(0)
                                else -> row.diggCount
                            }
                        row.copy(
                            userDigged = nextDigged,
                            userDisliked = if (nextDigged) false else row.userDisliked,
                            diggCount = count,
                        )
                    }
                } else {
                    if (snapshot.userDigged) {
                        redfruitAccount.agreeVideoComment(
                            commentId = snapshot.id,
                            agree = false,
                        )
                        commentDiggOverrides[snapshot.id] = false
                        if (episodeId.isNotBlank()) {
                            repo.clearEpisodeCommentsFor(seriesId, episodeId)
                        }
                    }
                    commentAdapter.patch(snapshot.id) { row ->
                        val undigged = row.userDigged
                        row.copy(
                            userDigged = false,
                            userDisliked = !row.userDisliked,
                            diggCount =
                                if (undigged) (row.diggCount - 1).coerceAtLeast(0) else row.diggCount,
                        )
                    }
                }
            } catch (error: Exception) {
                com.duanjuwu.watch.player.PlayerDiagLog.e(
                    "comment digg failed id=${snapshot.id} book=$seriesId like=$like",
                    error,
                )
                Toast.makeText(this@PlayerActivity, R.string.comment_digg_failed, Toast.LENGTH_SHORT)
                    .show()
            } finally {
                commentDiggInFlight.remove(comment.id)
            }
        }
    }

    private fun loadComments(append: Boolean, force: Boolean = false) {
        val episodeId = episodeIds.getOrNull(episodeIndex) ?: return
        if (seriesId.isBlank() || episodeId.isBlank()) return
        if (commentsLoading) return
        if (append && !commentsHasMore) return
        if (!append && commentsLoadedOnce && !force) return
        val cursor = if (append) commentsNextCursor else ""
        if (append && cursor.isBlank()) return
        commentsLoading = true
        if (!append) {
            binding.commentsLoading.visibility = View.VISIBLE
            binding.commentsEmpty.visibility = View.GONE
            binding.commentsError.visibility = View.GONE
            if (force) commentAdapter.clear()
        }
        val requestSeries = seriesId
        val requestEpisode = episodeId
        commentsJob?.cancel()
        commentsJob = lifecycleScope.launch {
            try {
                val page = repo.episodeComments(requestSeries, requestEpisode, cursor)
                if (seriesId != requestSeries || episodeIds.getOrNull(episodeIndex) != requestEpisode) {
                    return@launch
                }
                commentsNextCursor = page.nextCursor
                commentsHasMore = page.hasMore
                commentsLoadedOnce = true
                commentAdapter.submit(
                    page.items,
                    append = append,
                    diggOverrides = commentDiggOverrides,
                )
                showCommentsContentState()
            } catch (_: Exception) {
                if (!append && commentAdapter.itemCount == 0) {
                    showCommentsError()
                }
            } finally {
                commentsLoading = false
                binding.commentsLoading.visibility = View.GONE
            }
        }
    }

    private fun showCommentsContentState() {
        binding.commentsLoading.visibility = View.GONE
        binding.commentsError.visibility = View.GONE
        if (commentAdapter.itemCount == 0) {
            binding.commentsEmpty.visibility = View.VISIBLE
            binding.commentsList.visibility = View.INVISIBLE
        } else {
            binding.commentsEmpty.visibility = View.GONE
            binding.commentsList.visibility = View.VISIBLE
        }
    }

    private fun showCommentsEmpty() {
        binding.commentsLoading.visibility = View.GONE
        binding.commentsError.visibility = View.GONE
        binding.commentsEmpty.visibility = View.VISIBLE
        binding.commentsList.visibility = View.INVISIBLE
    }

    private fun showCommentsError() {
        binding.commentsLoading.visibility = View.GONE
        binding.commentsEmpty.visibility = View.GONE
        binding.commentsError.visibility = View.VISIBLE
        binding.commentsList.visibility = View.INVISIBLE
    }

    private fun closeSheets() {
        if (sheetClosing) return
        closeCommentImageViewer()
        val panels = arrayOf(
            binding.qualitySheet,
            binding.speedSheet,
            binding.moreSheet,
            binding.timerSheet,
            binding.aspectSheet,
            binding.episodesSheet,
            binding.commentsSheet,
        )
        val visible = panels.firstOrNull { it.visibility == View.VISIBLE }
        setCommentsSheetOpen(false)
        if (visible == null || !WatchMotion.enabled() || binding.sheetScrim.visibility != View.VISIBLE) {
            binding.sheetScrim.visibility = View.GONE
            panels.forEach { it.visibility = View.GONE }
            ensureSheetScrimConsistent()
            scheduleHideControls()
            return
        }
        // 面板下沉淡出 + 遮罩淡出，与打开互为反向；动画结束再真正收起
        sheetClosing = true
        panels.forEach { if (it !== visible) it.visibility = View.GONE }
        WatchMotion.exit(visible, to = WatchMotion.Slide.DOWN, distanceDp = 10f, durationMs = 150L) {
            visible.visibility = View.GONE
        }
        WatchMotion.fadeOut(binding.sheetScrim, durationMs = 150L) {
            binding.sheetScrim.visibility = View.GONE
            sheetClosing = false
            scheduleHideControls()
        }
    }

    /** 手表精简全屏：点缩略图看原图/大图，再点关闭；不暂停播放。 */
    private fun openCommentImageViewer(image: EpisodeCommentImage) {
        val full =
            CoverUrls.normalize(image.fullUrl)
                .ifBlank { CoverUrls.normalize(image.thumbUrl) }
                .ifBlank { null }
        val thumb = CoverUrls.normalize(image.thumbUrl).ifBlank { null }
        // 全屏盖住评论 sheet，避免缩略图点开后仍被半高面板挡住
        binding.commentsSheet.visibility = View.GONE
        binding.commentImageViewer.visibility = View.VISIBLE
        binding.commentImageViewer.bringToFront()
        binding.commentImageViewer.elevation = 48f
        binding.commentImageError.visibility = View.GONE
        binding.commentImageLoading.visibility = View.VISIBLE
        binding.commentImageFull.setImageDrawable(null)
        val primary = full ?: thumb
        if (primary == null) {
            binding.commentImageLoading.visibility = View.GONE
            binding.commentImageError.visibility = View.VISIBLE
            return
        }
        binding.commentImageFull.load(primary) {
            crossfade(false)
            listener(
                onSuccess = { _, _ ->
                    binding.commentImageLoading.visibility = View.GONE
                    binding.commentImageError.visibility = View.GONE
                },
                onError = { _, _ ->
                    if (thumb != null && thumb != primary) {
                        binding.commentImageFull.load(thumb) {
                            crossfade(false)
                            listener(
                                onSuccess = { _, _ ->
                                    binding.commentImageLoading.visibility = View.GONE
                                    binding.commentImageError.visibility = View.GONE
                                },
                                onError = { _, _ ->
                                    binding.commentImageLoading.visibility = View.GONE
                                    binding.commentImageError.visibility = View.VISIBLE
                                },
                            )
                        }
                    } else {
                        binding.commentImageLoading.visibility = View.GONE
                        binding.commentImageError.visibility = View.VISIBLE
                    }
                },
            )
        }
    }

    private fun closeCommentImageViewer() {
        if (binding.commentImageViewer.visibility != View.VISIBLE) return
        binding.commentImageViewer.visibility = View.GONE
        binding.commentImageLoading.visibility = View.GONE
        binding.commentImageError.visibility = View.GONE
        binding.commentImageFull.setImageDrawable(null)
        // 从原图返回时恢复评论 sheet（若仍在评论流程中）
        if (binding.sheetScrim.visibility == View.VISIBLE &&
            binding.qualitySheet.visibility != View.VISIBLE &&
            binding.speedSheet.visibility != View.VISIBLE &&
            binding.moreSheet.visibility != View.VISIBLE &&
            binding.timerSheet.visibility != View.VISIBLE &&
            binding.aspectSheet.visibility != View.VISIBLE &&
            binding.episodesSheet.visibility != View.VISIBLE
        ) {
            binding.commentsSheet.visibility = View.VISIBLE
            setCommentsSheetOpen(true)
        }
    }

    private fun applyResizeMode(mode: VideoResizeMode) {
        resizeMode = mode
        videoTransform = videoTransform.copy(x = 0f, y = 0f)
        applyVideoTransform()
        refreshAspectUi()
        showGestureHint(
            getString(
                when (mode) {
                    VideoResizeMode.FIT -> R.string.aspect_hint_fit
                    VideoResizeMode.FILL -> R.string.aspect_hint_fill
                    VideoResizeMode.STRETCH -> R.string.aspect_hint_stretch
                },
            ),
        )
        closeSheets()
    }

    private fun refreshAspectUi() {
        binding.aspectFit.isSelected = resizeMode == VideoResizeMode.FIT
        binding.aspectFill.isSelected = resizeMode == VideoResizeMode.FILL
        binding.aspectStretch.isSelected = resizeMode == VideoResizeMode.STRETCH
        binding.moreAspectRow.contentDescription = getString(
            when (resizeMode) {
                VideoResizeMode.FIT -> R.string.aspect_hint_fit
                VideoResizeMode.FILL -> R.string.aspect_hint_fill
                VideoResizeMode.STRETCH -> R.string.aspect_hint_stretch
            },
        )
    }

    @OptIn(UnstableApi::class)
    /**
     * 刷剧形态的画面策略：竖屏短剧铺满（裁掉少量上下），横屏素材仍留黑边完整显示。
     * 只改内存里的 resizeMode，退出刷剧时还原用户设置，不污染偏好。
     */
    private fun applySwipeFillAspect(videoWidth: Int, videoHeight: Int) {
        if (!swipeMode || videoWidth <= 0 || videoHeight <= 0) return
        val viewWidth = binding.playerView.width
        val viewHeight = binding.playerView.height
        if (viewWidth <= 0 || viewHeight <= 0) return
        val videoAspect = videoWidth.toFloat() / videoHeight
        val viewAspect = viewWidth.toFloat() / viewHeight
        // 比屏幕更"竖"的视频铺满；比屏幕更"横"的留边，避免把横屏素材裁成一条
        val target = if (videoAspect < viewAspect) VideoResizeMode.FILL else VideoResizeMode.FIT
        if (resizeMode != target) resizeMode = target
    }

    private fun applyVideoTransform() {
        val mode = media3ResizeMode(resizeMode)
        if (binding.playerView.resizeMode != mode) binding.playerView.resizeMode = mode
        videoViewport()?.let { videoTransform = it.constrain(videoTransform) }
        ijkEngine?.setAspect(resizeMode, videoTransform)
        // Keep PlayerView as the clipping viewport so FILL retains its offscreen picture for panning.
        media3Content.scaleX = videoTransform.zoom
        media3Content.scaleY = videoTransform.zoom
        media3Content.translationX = videoTransform.x
        media3Content.translationY = videoTransform.y
    }

    private fun videoViewport(): VideoAspectHelper.Viewport? {
        if (activeKernel == PlayerKernel.IJK) return ijkEngine?.videoViewport(resizeMode)
        val width = binding.playerView.width.toFloat()
        val height = binding.playerView.height.toFloat()
        if (!videoFrameRendered || width <= 0f || height <= 0f || media3Content.width <= 0 || media3Content.height <= 0) {
            return null
        }
        return VideoAspectHelper.Viewport(width, height, media3Content.width.toFloat(), media3Content.height.toFloat())
    }

    @OptIn(UnstableApi::class)
    private fun media3ResizeMode(mode: VideoResizeMode): Int = when (mode) {
        VideoResizeMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        VideoResizeMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        VideoResizeMode.STRETCH -> AspectRatioFrameLayout.RESIZE_MODE_FILL
    }

    /**
     * 缓冲指示显示控制（单一 loadingBox，避免与 PlayerView 叠圈）：
     * - immediate=true：切集 / 起播 / 跨季等强制立刻显示
     * - immediate=false：播放中缓冲防抖，短暂卡顿不闪字
     * - 文案：起播「加载中…」/ 中途「网络较慢…」/ 久卡「即将切线…」
     */
    private fun setLoadingIndicator(
        visible: Boolean,
        immediate: Boolean,
        phaseOverride: PlayerLoadingPolicy.Phase? = null,
    ) {
        loadingShowJob?.cancel()
        loadingShowJob = null
        if (!visible) {
            loadingWanted = false
            loadingProlonged = false
            loadingPhaseOverride = null
            loadingProlongedJob?.cancel()
            loadingProlongedJob = null
            binding.loadingBox.visibility = View.GONE
            return
        }
        loadingWanted = true
        // null = 按首帧/久卡自动推导；显式相位（如跨季）写入覆盖
        loadingPhaseOverride = phaseOverride
        if (phaseOverride != null) {
            loadingProlonged = false
        }
        applyLoadingText()
        ensureProlongedHintScheduled()
        // 刷剧切剧的封面遮罩自带一个圈（swipeCoverSpinner）。两个圈都在屏幕正中，
        // 同时转就是用户看到的「加载时有两个圈分别在转」——遮罩在场时只留它那一个。
        if (binding.swipeCoverLayer.visibility == View.VISIBLE) {
            binding.loadingBox.visibility = View.GONE
            return
        }
        val alreadyVisible = binding.loadingBox.visibility == View.VISIBLE
        if (immediate || alreadyVisible) {
            binding.loadingBox.visibility = View.VISIBLE
            return
        }
        loadingShowJob = lifecycleScope.launch {
            delay(PlayerLoadingPolicy.INDICATOR_DELAY_MS)
            if (loadingWanted && binding.swipeCoverLayer.visibility != View.VISIBLE) {
                applyLoadingText()
                binding.loadingBox.visibility = View.VISIBLE
            }
        }
    }

    private fun resolveLoadingPhase(): PlayerLoadingPolicy.Phase {
        loadingPhaseOverride?.let { return it }
        return PlayerLoadingPolicy.phase(
            firstFrameRendered = videoFrameRendered,
            bufferingElapsedMs = if (loadingProlonged) {
                PlayerLoadingPolicy.PROLONGED_HINT_MS
            } else {
                0L
            },
        )
    }

    private fun applyLoadingText() {
        val res = when (resolveLoadingPhase()) {
            PlayerLoadingPolicy.Phase.INITIAL -> R.string.loading
            PlayerLoadingPolicy.Phase.REBUFFER -> R.string.player_buffering
            PlayerLoadingPolicy.Phase.REBUFFER_PROLONGED ->
                R.string.player_buffering_failover_hint
            PlayerLoadingPolicy.Phase.NEXT_SEASON -> R.string.next_season_loading
        }
        binding.loadingText.setText(res)
    }

    /** 首帧后持续缓冲达阈值 → 静默改文案，提示可能自动切线。 */
    private fun ensureProlongedHintScheduled() {
        if (loadingPhaseOverride == PlayerLoadingPolicy.Phase.NEXT_SEASON) return
        if (!videoFrameRendered) return
        if (loadingProlonged) return
        if (loadingProlongedJob?.isActive == true) return
        loadingProlongedJob = lifecycleScope.launch {
            delay(PlayerLoadingPolicy.PROLONGED_HINT_MS)
            if (!loadingWanted || !videoFrameRendered) return@launch
            if (loadingPhaseOverride != null) return@launch
            loadingProlonged = true
            applyLoadingText()
        }
    }

    private fun applyQuality(height: Int) {
        val normalized = SettingsStore.normalizeQuality(height)
        // 同档再点：直接重载，不重复弹窗
        if (normalized != currentQuality &&
            WatchDecodePolicy.needsAboveCapConfirm(this, normalized)
        ) {
            val dialog = WatchAlertDialogs.builder(this)
                .setTitle(R.string.quality_above_cap_title)
                .setMessage(
                    getString(
                        R.string.quality_above_cap_message,
                        WatchDecodePolicy.FRAGILE_DEFAULT_MAX_QUALITY,
                        normalized,
                    ),
                )
                .setPositiveButton(R.string.quality_above_cap_continue) { _, _ ->
                    PlayerDiagLog.i(
                        "quality above-cap confirmed user=${normalized}p " +
                            "defaultCap=${WatchDecodePolicy.FRAGILE_DEFAULT_MAX_QUALITY}p",
                    )
                    commitQuality(normalized)
                }
                .setNegativeButton(R.string.quality_above_cap_cancel) { _, _ ->
                    refreshQualityUi()
                }
                .create()
            WatchAlertDialogs.show(this, dialog)
            return
        }
        commitQuality(normalized)
    }

    /** 写入清晰度并重载；fragile 高于默认档须先经 [applyQuality] 知情确认。 */
    private fun commitQuality(height: Int) {
        lifecycleScope.launch {
            settings.setMaxQuality(height)
            currentQuality = SettingsStore.normalizeQuality(height)
            // 用户改清晰度：尊重新上限，清空本集失败档（不永久写入更低档）
            episodeInformedMaxQuality = null
            if (CodecLabels.isBvc2(activeStreamInfo?.codec.orEmpty())) resetDecodePolicyForDevice()
            resetStreamFailoverSession()
            refreshQualityUi()
            closeSheets()
            startPositionMs = activePosition()
            loadCurrent()
        }
    }

    private fun refreshQualityUi() {
        // 按钮 + 芯片都跟实播清晰度；设置上限仍由 currentQuality / DataStore 表示
        val playingLabel = if (decodedVideoQuality > 0) {
            val label = "${decodedVideoQuality}p"
            if (!playingFromCache && episodeInformedMaxQuality != null && decodedVideoQuality > currentQuality &&
                decodedVideoQuality <= PlaybackQualityConsent.MAX_FALLBACK_QUALITY
            ) {
                CacheQualityLabel.withEpisodeNote(label, episodeQualityNote())
            } else {
                label
            }
        } else {
            activeStreamInfo?.quality?.trim()?.takeIf { it.isNotEmpty() && !playingFromCache }
        }
        binding.qualityButton.text = playingLabel ?: if (playingFromCache) {
            getString(R.string.cache_ready)
        } else {
            "${currentQuality}p"
        }
        val playingQuality = playingLabel?.let(CacheQualityLabel::heightOrZero)?.takeIf { it > 0 }
        val selectedChip = playingQuality ?: currentQuality
        // 官方按 definition 有档才展示；无档才隐藏（含当前源 bytevc2 DROP 但仍声明的档）
        val visible = QualitySheetOptions.visibleOptions(
            offeredQualities = ladderOfferedQualities,
            playableQualities = ladderRenditions.map { it.quality },
        )
        val chips = listOf(
            360 to binding.quality360,
            480 to binding.quality480,
            540 to binding.quality540,
            720 to binding.quality720,
            1080 to binding.quality1080,
        )
        for ((q, view) in chips) {
            view.visibility = if (q in visible) View.VISIBLE else View.GONE
            view.isSelected = selectedChip == q
        }
    }

    private suspend fun confirmSeriesHighQuality(target: Int): Boolean =
        suspendCancellableCoroutine { continuation ->
            pauseActive()
            setLoadingIndicator(visible = false, immediate = true)
            binding.retryButton.visibility = View.VISIBLE
            val dialog = WatchAlertDialogs.builder(this)
                .setTitle(R.string.quality_above_cap_title)
                .setMessage(
                    getString(
                        R.string.quality_only_over_cap_message,
                        target,
                        PlaybackQualityConsent.MAX_FALLBACK_QUALITY,
                    ),
                )
                .setPositiveButton(R.string.quality_series_allow) { _, _ ->
                    if (continuation.isActive) continuation.resume(true)
                }
                .setNegativeButton(R.string.quality_series_decline) { _, _ ->
                    if (continuation.isActive) continuation.resume(false)
                }
                .setOnCancelListener {
                    if (continuation.isActive) continuation.resume(false)
                }
                .create()
            WatchAlertDialogs.show(this, dialog)
            continuation.invokeOnCancellation { runCatching { dialog.dismiss() } }
        }

    private fun episodeQualityNote(): CacheQualityLabel.EpisodeNote =
        CacheQualityLabel.EpisodeNote.forDevice(
            fragileSoc = WatchDecodePolicy.isFragileSoc(),
            watchLike = WatchDecodePolicy.isWatchLike(this),
        )

    private fun updateDecodedVideoQuality(width: Int, height: Int, token: Int) {
        val quality = minOf(width, height)
        if (quality <= 0 || token != playGeneration) return
        decodedVideoQuality = quality
        refreshQualityUi()

        val stream = activeStreamInfo ?: return
        if (playingFromCache || quality <= resolveEffectiveMaxQuality()) return
        pauseActive()
        // Defer release until the decoder has returned from its size callback.
        binding.root.post {
            if (token != playGeneration || activeStreamInfo !== stream) return@post
            val allowed = resolveEffectiveMaxQuality()
            if (quality <= allowed) return@post
            val key = activeStreamKey ?: StreamFailover.key(stream.quality, stream.codec, stream.url)
            failedStreamKeys.add(key)
            val position = activePosition()
            if (position > 0) startPositionMs = position
            PlayerDiagLog.w("refuse decoded quality reported=${stream.quality} actual=${quality}p cap=${allowed}p")
            val canUseAnotherRendition = playerForeground &&
                playbackFailoverAttempts < StreamFailover.MAX_ATTEMPTS &&
                ladderEpisodeId == episodeIds.getOrNull(episodeIndex) &&
                StreamFailover.hasCandidate(
                    renditions = ladderRenditions,
                    maxQuality = allowed,
                    excludeKeys = failedStreamKeys,
                    avcOnly = forceAvcOnly,
                    allowAboveCap = false,
                )
            releasePlayer(save = false)
            activeStreamInfo = null
            syncPlaybackPower()
            if (canUseAnotherRendition) {
                playbackFailoverAttempts++
                loadCurrent()
            } else {
                refreshQualityUi()
                setLoadingIndicator(visible = false, immediate = true)
                binding.retryButton.visibility = View.VISIBLE
                Toast.makeText(
                    this,
                    getString(R.string.quality_decoded_above_cap, quality, allowed),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    /**
     * 本集知情越级实播标签：高于用户设置上限时加括号备注；
     * fragile/手表 →「（硬扛）」；手机/车机等高端 →「（临时）」；不用静默「（兼容）」。
     */
    private fun labelEpisodeInformedStream(
        stream: StreamInfo,
        settingsCap: Int,
    ): StreamInfo {
        if (episodeInformedMaxQuality == null) return stream
        val playing = CacheQualityLabel.heightOrZero(stream.quality)
        if (playing <= 0 || playing <= settingsCap) return stream
        val labeled = CacheQualityLabel.withEpisodeNote(stream.quality, episodeQualityNote())
        return if (labeled == stream.quality) stream else stream.copy(quality = labeled)
    }

    private fun refreshSpeedUi() {
        currentSpeed = SettingsStore.normalizeSpeed(currentSpeed)
        val label = SettingsStore.formatSpeed(currentSpeed)
        binding.speedButton.text = label
        binding.speedLabel.text = label
        binding.speed075.isSelected = currentSpeed == 0.75f
        binding.speed100.isSelected = currentSpeed == 1.0f
        binding.speed125.isSelected = currentSpeed == 1.25f
        binding.speed150.isSelected = currentSpeed == 1.5f
        binding.speed200.isSelected = currentSpeed == 2.0f
    }

    private fun applySpeed(speed: Float) {
        lifecycleScope.launch {
            endSpeedBoost()
            settings.setPlaybackSpeed(speed)
            currentSpeed = SettingsStore.normalizeSpeed(speed)
            refreshSpeedUi()
            setActiveSpeed(currentSpeed)
            closeSheets()
            scheduleHideControls()
        }
    }

    /** 双击画面：播/停；不进入锁定态逻辑。 */
    private fun togglePlayPauseGesture() {
        if (!hasActiveEngine()) return
        endSpeedBoost()
        if (isActivelyPlaying()) {
            pauseActive()
            saveProgress(force = true)
            showGestureHint(getString(R.string.gesture_paused))
        } else {
            playActive()
            showGestureHint(getString(R.string.gesture_playing))
        }
        updatePlayPause()
        scheduleHideControls()
    }

    /** 长按临时 2x；不改用户倍速偏好，松手恢复 [currentSpeed]。 */
    private fun startSpeedBoost() {
        if (locked || !isActivelyPlaying()) return
        cancelTap()
        gestureMode = GestureMode.BOOST
        hideControls()
        setActiveSpeed(LONG_PRESS_BOOST_SPEED)
        binding.speedButton.text = SettingsStore.formatSpeed(LONG_PRESS_BOOST_SPEED)
        showGestureHint(getString(R.string.speed_boost_hint, binding.speedButton.text), autoHide = false)
    }

    private fun endSpeedBoost() {
        if (gestureMode != GestureMode.BOOST) return
        gestureMode = GestureMode.NONE
        setActiveSpeed(currentSpeed)
        refreshSpeedUi()
        hideGestureHint()
    }

    private fun refreshEpisodePicker() {
        val episodes = episodeIds.indices.map { i ->
            val number = episodeNumbers.getOrNull(i) ?: (i + 1)
            Episode(
                id = episodeIds[i],
                number = number,
                title = "第 ${number} 集",
                seriesId = seriesId,
                seriesTitle = seriesTitle,
                cover = cover,
            )
        }
        val currentEpisode = episodes.getOrNull(episodeIndex)
        episodeAdapter.submit(episodes, currentEpisode?.id)
        val listPosition = episodeIndex + 1
        binding.episodesSheetTitle.text = when {
            currentEpisode == null -> getString(R.string.episodes)
            currentEpisode.number == listPosition ->
                getString(R.string.episode_picker_progress, listPosition, episodes.size)
            else -> getString(
                R.string.episode_picker_source_progress,
                currentEpisode.number,
                listPosition,
                episodes.size,
            )
        }
    }

    private fun switchEpisode(index: Int) {
        if (index !in episodeIds.indices) return
        saveProgress(force = true)
        // 切集前抓上一帧铺到遮罩层，盖住 release→首帧之间的黑屏（仅普通连播）
        showFrameCoverIfPossible()
        // The previous engine can still finish while the next URL is being fetched.
        releasePlayer(save = false)
        syncPlaybackPower()
        seasonGeneration++
        seasonJob?.cancel()
        episodeIndex = index
        startPositionMs = 0L
        seasonPrepared = false
        nextSeasonWork = null
        binding.seasonBanner.visibility = View.GONE
        // 切集重置回退/切流状态，但保留设备默认软解偏好
        resetPlaybackRecoveryState()
        resetDanmakuForEpisode()
        // 切集丢弃评论短缓存与列表态；关 sheet 时保留当前页以免闪烁
        val previousEpisode = commentsEpisodeId
        if (!previousEpisode.isNullOrBlank()) {
            repo.clearEpisodeCommentsFor(seriesId, previousEpisode)
        }
        resetCommentsState(episodeIds.getOrNull(index).orEmpty())
        if (binding.commentsSheet.visibility == View.VISIBLE) {
            loadComments(append = false)
        }
        refreshEpisodePicker()
        updatePlayPause()
        loadCurrent()
    }

    private fun resetPlaybackRecoveryState() {
        resetDecodePolicyForDevice()
        resetStreamFailoverSession()
        // 切集：丢弃本集知情越级，下一集回用户设置上限
        episodeInformedMaxQuality = null
    }

    private fun resetStreamFailoverSession() {
        retryCachedBvc2WithIjk = false
        ladderRenditions = emptyList()
        ladderOfferedQualities = emptyList()
        ladderEpisodeId = null
        failedStreamKeys.clear()
        playbackFailoverAttempts = 0
        cdnBackupAttempts = 0
        sourceRefreshRetries = 0
        activeStreamKey = null
        activeStreamInfo = null
        decodedVideoQuality = 0
        stallWatchJob?.cancel()
        stallWatchJob = null
        sessionSoftQualityCap = null
        softLagStepDownDone = false
        softPlayStartedAtElapsedMs = 0L
    }

    /** 用户设置 ∩ 会话软解降档 ∪ 本集知情越级（不写设置）。 */
    private fun resolveEffectiveMaxQuality(userMax: Int = currentQuality): Int {
        val device = WatchDecodePolicy.effectiveMaxQuality(
            context = this,
            userMaxQuality = userMax,
            softDecode = softDecodePreferred,
        )
        return WatchDecodePolicy.playbackMaxQuality(
            userMaxQuality = device,
            episodeInformedMax = episodeInformedMaxQuality,
            sessionSoftCap = sessionSoftQualityCap,
        )
    }

    /** fragileSoc+软解+cap≤480：禁止越级选更高 rung 软解。 */
    private fun resolveAllowAboveCap(effectiveMax: Int = resolveEffectiveMaxQuality()): Boolean =
        WatchDecodePolicy.allowAboveCapEscalation(
            softDecode = softDecodePreferred,
            fragileSoc = WatchDecodePolicy.isFragileSoc(),
            effectiveMaxQuality = effectiveMax,
        )

    /**
     * 软解久播后再遇久卡：会话内降到 ≤360p 一次（不改用户设置）。
     * @return true 已发起重载。
     */
    private fun trySoftLagQualityStepDown(positionMs: Long, reason: String): Boolean {
        if (softLagStepDownDone || playingFromCache) return false
        if (!softDecodePreferred || !WatchDecodePolicy.isFragileSoc()) return false
        if (softPlayStartedAtElapsedMs <= 0L) return false
        val played = android.os.SystemClock.elapsedRealtime() - softPlayStartedAtElapsedMs
        if (played < WatchDecodePolicy.SOFT_LAG_STEP_DOWN_AFTER_MS) return false
        val target = WatchDecodePolicy.SOFT_LAG_STEP_DOWN_QUALITY
        val currentEff = resolveEffectiveMaxQuality()
        if (currentEff <= target) return false
        softLagStepDownDone = true
        sessionSoftQualityCap = target
        episodeInformedMaxQuality = null
        PlayerDiagLog.w(
            "softLag step-down[$reason] → ${target}p after ${played}ms soft " +
                "(was effective=${currentEff}p)",
        )
        startPositionMs = positionMs.coerceAtLeast(0L)
        // 允许同档以外的更低档；不清 failed keys，避免立刻回到高温档
        loadCurrent()
        return true
    }

    private fun resetDecodePolicyForDevice() {
        softDecodePreferred = WatchDecodePolicy.resolveSoftDecode(this, decodePathPreference)
        activeKernel = WatchDecodePolicy.resolveKernel(this, kernelPreference)
        videoCodecMode =
            if (softDecodePreferred) {
                WatchDecodePolicy.VideoCodecMode.SoftwareFirst
            } else {
                WatchDecodePolicy.VideoCodecMode.Default
            }
        // IJK 软解不再永久禁 HEVC；Media3 也不因 Unisoc  alone 永久禁 HEVC
        forceAvcOnly = WatchDecodePolicy.shouldForceAvcOnlyInitially(activeKernel)
        blackScreenRecoveryStage = 0
    }

    /** Only a ByteVC2 stream can override the configured kernel here. */
    private fun configureByteVc2(codec: String, cached: Boolean) {
        if (!CodecLabels.isBvc2(codec) || !ByteVc2Support.hasBuiltinSoftDecoder()) return
        val useNative = ByteVc2Support.hasLibrempeg() && !(cached && retryCachedBvc2WithIjk)
        activeKernel = if (useNative) PlayerKernel.MEDIA3 else PlayerKernel.IJK
        softDecodePreferred = true
        PlayerDiagLog.i("bvc2 route=${if (useNative) "librempeg-bytevc2" else "ijk-ffmpeg-soft"} cache=$cached")
    }

    private fun loadCurrent() {
        loggedUnknownDuration = false
        probedDurationMs = 0L
        durationProbeHintUs = C.TIME_UNSET
        durationProbeJob?.cancel()
        durationProbeJob = null
        val episodeId = episodeIds.getOrNull(episodeIndex) ?: return
        val episodeNumber = episodeNumbers.getOrNull(episodeIndex) ?: (episodeIndex + 1)
        val requestedSeriesId = seriesId
        val requestedIndex = episodeIndex
        // 刷剧模式的标题在底部文案里，顶栏不参与；普通模式仍显示「正在播放」
        if (!swipeMode) {
            binding.playerTitle.text = getString(R.string.playing_now, seriesTitle, episodeNumber)
            binding.playerTitle.isSelected = true
        }
        binding.retryButton.visibility = View.GONE
        setLoadingIndicator(visible = true, immediate = true)
        // 刷剧起播不弹控件栏：否则会盖住底部文案与右栏
        if (!locked && !swipeMode) showControls(autoHide = false)

        // 取消上一次取流，避免快速切集时旧结果覆盖当前集
        playJob?.cancel()
        bvc2PrepareWatch?.cancel()
        firstFrameWatchJob?.cancel()
        val token = ++playGeneration
        playJob = lifecycleScope.launch {
            // 优先本地缓存：弱网 / 无网可播；Wi‑Fi 限制不拦缓存命中
            val cachedFile = runCatching {
                videoCache.resolvePlayFile(requestedSeriesId, episodeId)
            }.getOrNull()
            if (cachedFile != null) {
                if (token != playGeneration) return@launch
                val entry = videoCache.findReady(requestedSeriesId, episodeId)
                val codec = entry?.codec.orEmpty()
                // Do not reopen a failed cached file when reselecting an online stream.
                if (!CodecLabels.isBvc2(codec) || offlineOnly ||
                    ByteVc2Support.shouldKeep(CacheQualityLabel.heightOrZero(entry?.quality.orEmpty()))
                ) {
                    PlayerDiagLog.i("play from cache codec=${codec.ifBlank { "?" }}")
                    setPlayingFromCache(true)
                    playCachedFile(cachedFile, codec, startPositionMs, token)
                    return@launch
                }
            }

            if (offlineOnly) {
                if (token != playGeneration) return@launch
                PlayerDiagLog.e("offline cache missing series=$requestedSeriesId episode=$episodeId")
                Toast.makeText(this@PlayerActivity, R.string.offline_entry_missing, Toast.LENGTH_LONG).show()
                finish()
                return@launch
            }

            if (settings.wifiOnlyNow() && !isWifi()) {
                if (token != playGeneration) return@launch
                Toast.makeText(this@PlayerActivity, R.string.error_wifi_only, Toast.LENGTH_LONG).show()
                binding.retryButton.visibility = View.VISIBLE
                setLoadingIndicator(visible = false, immediate = true)
                return@launch
            }
            var selectedStreamForRecovery: StreamInfo? = null
            try {
                setPlayingFromCache(false)
                val userMax = settings.maxQualityNow()
                currentQuality = userMax
                val effectiveMax = resolveEffectiveMaxQuality(userMax)
                val allowAboveCap = resolveAllowAboveCap(effectiveMax)
                if (token != playGeneration) return@launch
                refreshQualityUi()
                if (effectiveMax < userMax) {
                    PlayerDiagLog.i(
                        "quality clamp soft=$softDecodePreferred " +
                            "user=${userMax}p → effective=${effectiveMax}p " +
                            "sessionCap=${sessionSoftQualityCap}",
                    )
                }
                if (!allowAboveCap) {
                    PlayerDiagLog.i(
                        "stream policy refuseAboveCap soft=$softDecodePreferred " +
                            "fragileSoc=${WatchDecodePolicy.isFragileSoc()} cap=${effectiveMax}p",
                    )
                }
                val selection = selectPlayableStreamWithConsent(
                    seriesId = requestedSeriesId,
                    episodeId = episodeId,
                    effectiveMax = effectiveMax,
                    allowAboveCap = allowAboveCap,
                    token = token,
                )
                if (token != playGeneration) return@launch
                if (!playerForeground) return@launch
                if (seriesId != requestedSeriesId || episodeIndex != requestedIndex) return@launch
                if (episodeIds.getOrNull(episodeIndex) != episodeId) return@launch
                ladderRenditions = selection.renditions
                if (selection.offeredQualities.isNotEmpty()) {
                    ladderOfferedQualities = selection.offeredQualities
                } else if (ladderOfferedQualities.isEmpty()) {
                    ladderOfferedQualities = selection.renditions.map { it.quality }.filter { it > 0 }
                }
                ladderEpisodeId = episodeId
                activeStreamKey = selection.selectedKey
                // 本集知情硬扛：顶栏须带括号备注（如 1080p（硬扛）），勿裸 1080p
                val stream = labelEpisodeInformedStream(selection.stream, settingsCap = userMax)
                selectedStreamForRecovery = stream
                // avcOnly 会话：拒绝把 HEVC/bytevc1 交给播放器（选流层已硬拦，此处再防）
                if (forceAvcOnly && CodecLabels.isHevc(stream.codec)) {
                    PlayerDiagLog.e(
                        "refuse start: avcOnly=true but codec=${stream.codec} q=${stream.quality}",
                    )
                    throw IllegalStateException(
                        "本机仅支持 AVC，当前源为 ${stream.codec.ifBlank { "HEVC" }}",
                    )
                }
                configureByteVc2(stream.codec, cached = false)
                // 下一档为 HEVC 时优先 IJK 软解（手表更安全）
                if (
                    CodecLabels.isHevc(stream.codec) &&
                    IjkPlayerEngine.isAbiSupported() &&
                    playbackFailoverAttempts > 0
                ) {
                    activeKernel = PlayerKernel.IJK
                    softDecodePreferred = true
                }
                when {
                    stream.isPreview -> {
                        binding.playerNotice.setText(R.string.play_preview_notice)
                        binding.playerNotice.visibility = View.VISIBLE
                        refreshQualityUi()
                    }
                    else -> {
                        binding.playerNotice.visibility = View.GONE
                        refreshQualityUi()
                    }
                }
                PlayerDiagLog.markPlayStart(
                    codec = stream.codec.ifBlank { "?" },
                    quality = stream.quality,
                    mode = "kernel=$activeKernel soft=$softDecodePreferred " +
                        "media3=$videoCodecMode avcOnly=$forceAvcOnly " +
                        "failover=$playbackFailoverAttempts",
                )
                PlayerDiagLog.i(
                    "selected codec_id=${stream.codec.ifBlank { "?" }} " +
                        "isAvc=${CodecLabels.isAvc(stream.codec)} isHevc=${CodecLabels.isHevc(stream.codec)}",
                )
                playStream(stream, startPositionMs)
            } catch (e: Exception) {
                if (token != playGeneration) return@launch
                if (e is CancellationException) throw e
                val sourceFailure = e as? PlaybackSourceException
                val status = mediaHttpStatus(e)
                PlayerDiagLog.e(
                    "fetchStream/play failed type=${e.javaClass.simpleName} " +
                        "reason=${sourceFailure?.reason} status=${sourceFailure?.upstreamCode ?: status}",
                )
                if (e is NoPlayableRenditionException &&
                    e.renditions.isNotEmpty()
                ) {
                    ladderRenditions = e.renditions
                    if (e.offeredQualities.isNotEmpty()) {
                        ladderOfferedQualities = e.offeredQualities
                    }
                    ladderEpisodeId = episodeId
                    // 勿继续展示上一集的越级标签；失败时按钮回落到用户上限
                    if (selectedStreamForRecovery == null) {
                        activeStreamInfo = null
                    }
                    refreshQualityUi()
                }
                // 上限内无可用档时，换解码器无法补回缺失的低清片源。
                if (e !is NoPlayableRenditionException || resolveAllowAboveCap()) {
                    // Source lookup failures cannot be fixed by changing decoder; only retry a selected
                    // stream or reselect from a verified ladder for this episode.
                    val failedLadder =
                        e is NoPlayableRenditionException && e.renditions.isNotEmpty() &&
                            ladderEpisodeId == episodeId && ladderRenditions.isNotEmpty()
                    val recoverableStream = selectedStreamForRecovery
                    val recoveryTarget = recoverableStream
                        ?: if (failedLadder) StreamInfo(url = "", quality = "", codec = "") else null
                    if (recoveryTarget != null &&
                        tryPlaybackFailover(
                            recoveryTarget,
                            startPositionMs,
                            reason = "fetch_or_select_failed",
                            trySameQualityBackup = recoverableStream != null &&
                                (isMediaReadFailure(e) || isExplicitMediaRejection(status)),
                            httpStatus = status,
                        )
                    ) {
                        return@launch
                    }
                }
                Toast.makeText(
                    this@PlayerActivity,
                    when (e) {
                        is EmptyPlaybackResponseException -> getString(R.string.error_playback_empty)
                        is NoPlayableRenditionException ->
                            e.message?.takeIf { it.isNotBlank() }
                                ?: getString(
                                    R.string.error_no_playable_under_cap,
                                    resolveEffectiveMaxQuality(),
                                )
                        is InterruptedIOException, is SocketException, is UnknownHostException ->
                            getString(R.string.error_network)
                        else -> e.message ?: getString(R.string.error_no_play_url)
                    },
                    Toast.LENGTH_LONG,
                ).show()
                binding.retryButton.visibility = View.VISIBLE
                setLoadingIndicator(visible = false, immediate = true)
            }
        }
    }

    private suspend fun selectPlayableStreamWithConsent(
        seriesId: String,
        episodeId: String,
        effectiveMax: Int,
        allowAboveCap: Boolean,
        token: Int,
    ): StreamSelection {
        try {
            return selectPlayableStream(seriesId, episodeId, effectiveMax, allowAboveCap)
        } catch (failure: NoPlayableRenditionException) {
            if (sessionSoftQualityCap != null || episodeInformedMaxQuality != null) throw failure
            val target = PlaybackQualityConsent.lowestFallback(
                renditions = failure.renditions,
                cap = effectiveMax,
                avcOnly = forceAvcOnly,
                excluded = failedStreamKeys,
            ) ?: throw failure
            if (!playerForeground || token != playGeneration) throw CancellationException()
            // 本会话 bvc2 已因解码失败被停用、低清档又全是 bvc2 时：直接越级到最低非 bvc2 档，
            // 不弹确认、也不受用户此前对越级的拒绝影响（例如切到下一集时再次卡死）。
            val bvc2Blocked = failure.renditions.any { CodecLabels.isBvc2(it.codec) } &&
                !ByteVc2Support.isSelectable()
            if (bvc2Blocked) {
                val selection = repo.selectFromLadder(
                    renditions = failure.renditions,
                    maxHeight = target,
                    preferAvc = true,
                    avcOnly = forceAvcOnly,
                    excludeKeys = failedStreamKeys,
                    allowAboveCap = false,
                    offeredQualities = failure.offeredQualities,
                )
                val quality = CacheQualityLabel.heightOrZero(selection.stream.quality)
                if (quality !in 1..target) throw failure
                episodeInformedMaxQuality = target
                binding.retryButton.visibility = View.GONE
                setLoadingIndicator(visible = true, immediate = true)
                PlayerDiagLog.w(
                    "bvc2 blocked auto escalate cap=${effectiveMax}p→${target}p actual=${quality}p",
                )
                return selection
            }
            val consent = settings.playbackQualityConsent
            val allowed = consent.choice(seriesId) ?: confirmSeriesHighQuality(target).also {
                if (!playerForeground || token != playGeneration) throw CancellationException()
                consent.remember(seriesId, it)
            }
            if (!allowed) throw failure

            val selection = repo.selectFromLadder(
                renditions = failure.renditions,
                maxHeight = target,
                preferAvc = true,
                avcOnly = forceAvcOnly,
                excludeKeys = failedStreamKeys,
                allowAboveCap = false,
                offeredQualities = failure.offeredQualities,
            )
            val quality = CacheQualityLabel.heightOrZero(selection.stream.quality)
            if (quality !in 1..target) throw failure
            episodeInformedMaxQuality = target
            binding.retryButton.visibility = View.GONE
            setLoadingIndicator(visible = true, immediate = true)
            PlayerDiagLog.i("quality fallback cap=${effectiveMax}p target=${target}p actual=${quality}p")
            return selection
        }
    }

    /**
     * 本地阶梯优先；soft/fragile 拒绝越级且本梯无 ≤cap 可播档时，清空缓存并重拉一次。
     */
    private suspend fun selectPlayableStream(
        seriesId: String,
        episodeId: String,
        effectiveMax: Int,
        allowAboveCap: Boolean,
    ): StreamSelection {
        // 预取命中：切集时直接本地选流，跳过几秒的联网解析（失败自动回落下方联网路径）
        val hit = nextPrefetch.take(seriesId, episodeId)
        if (hit != null) {
            PlayerDiagLog.i("prefetch hit episode=$episodeId rungs=${hit.renditions.size}")
            try {
                return repo.selectFromLadder(
                    renditions = hit.renditions,
                    maxHeight = effectiveMax,
                    preferAvc = true,
                    avcOnly = forceAvcOnly,
                    excludeKeys = failedStreamKeys,
                    allowAboveCap = allowAboveCap,
                    offeredQualities = hit.offeredQualities,
                )
            } catch (e: NoPlayableRenditionException) {
                PlayerDiagLog.w("prefetched ladder unusable under cap=${effectiveMax}p; re-fetch")
            }
        }
        val cached =
            ladderEpisodeId == episodeId && ladderRenditions.isNotEmpty()
        if (cached) {
            try {
                return repo.selectFromLadder(
                    renditions = ladderRenditions,
                    maxHeight = effectiveMax,
                    preferAvc = true,
                    avcOnly = forceAvcOnly,
                    excludeKeys = failedStreamKeys,
                    allowAboveCap = allowAboveCap,
                    offeredQualities = ladderOfferedQualities,
                )
            } catch (e: NoPlayableRenditionException) {
                if (allowAboveCap) throw e
                PlayerDiagLog.w(
                    "cached ladder in-cap empty under cap=${effectiveMax}p; clear & re-fetch",
                )
                ladderRenditions = emptyList()
                ladderEpisodeId = null
            }
        }
        return repo.streamSelection(
            seriesId = seriesId,
            episodeId = episodeId,
            preferAvc = true,
            avcOnly = forceAvcOnly,
            maxHeight = effectiveMax,
            excludeKeys = failedStreamKeys,
            allowAboveCap = allowAboveCap,
        )
    }

    @OptIn(UnstableApi::class)
    /**
     * 独立于播放引擎读取 MP4 的 moov 时长。部分上游 480p 片源的 mvhd.duration=0，
     * 而 IJK（find_stream_info=0）与 Media3 的 Mp4Extractor 都只信 mvhd，
     * 于是两条路径都会得到 duration=0 → 进度条显示 `--:--` 且拖动被 clamp。
     * 这里只取前缀（必要时取尾部）1MB，不影响播放流量。
     */
    private fun scheduleDurationProbe(stream: StreamInfo, token: Int) {
        durationProbeJob?.cancel()
        probedDurationMs = 0L
        durationProbeHintUs = C.TIME_UNSET
        val headers = buildMap {
            stream.userAgent?.takeIf { it.isNotBlank() }?.let { put("User-Agent", it) }
                ?: put("User-Agent", "HongguoWatch/${BuildConfig.VERSION_NAME}")
            stream.referer?.takeIf { it.isNotBlank() }?.let { put("Referer", it) }
        }
        durationProbeJob = lifecycleScope.launch(Dispatchers.IO) {
            val info = Mp4DurationProbe.probe(stream.url, headers, mediaHttp)
            if (!isActive || token != playGeneration || !playerForeground) return@launch
            val durationUs = info.durationUs
            if (durationUs <= 0L || durationUs == C.TIME_UNSET) {
                PlayerDiagLog.i(
                    "duration probe miss source=${info.source} mvhdTs=${info.mvhdTimescale} " +
                        "mvhdDur=${info.mvhdDuration} boxes=${info.boxes}",
                )
                return@launch
            }
            probedDurationMs = durationUs / 1_000L
            durationProbeHintUs = durationUs
            PlayerDiagLog.i(
                "duration probe ok durationUs=$durationUs source=${info.source} " +
                    "mvhdTs=${info.mvhdTimescale} mvhdDur=${info.mvhdDuration} " +
                    "mdhdDur=${info.mdhdDuration} sttsTicks=${info.sttsTicks}",
            )
            withContext(Dispatchers.Main) { updateSeekUi() }
        }
    }

    private suspend fun playStream(stream: StreamInfo, positionMs: Long) {
        val token = playGeneration
        if (!playerForeground || token != playGeneration) return
        releasePlayer(save = false)
        videoFrameRendered = false
        firstFrameWatchJob?.cancel()
        stallWatchJob?.cancel()
        activeStreamInfo = stream
        if (activeStreamKey.isNullOrBlank()) {
            activeStreamKey = StreamFailover.key(stream.quality, stream.codec, stream.url)
        }
        refreshQualityUi()
        scheduleDurationProbe(stream, token)
        if (activeKernel == PlayerKernel.IJK) {
            playWithIjk(stream, positionMs, token)
        } else {
            playWithMedia3(stream, positionMs, token)
        }
    }

    /** 本地缓存播放态 + 顶栏小绿点；切集/回网络时更新，勿 Toast。 */
    private fun setPlayingFromCache(fromCache: Boolean) {
        playingFromCache = fromCache
        binding.offlinePlayDot.visibility = if (fromCache) View.VISIBLE else View.GONE
    }

    /** 本地解密文件：IJK / Media3 均走 file URI，不再经过 RemoteVideo。 */
    @OptIn(UnstableApi::class)
    private suspend fun playCachedFile(file: File, codec: String, positionMs: Long, token: Int) {
        if (!playerForeground || token != playGeneration) return
        val local = StreamInfo(
            url = file.toURI().toString(),
            quality = getString(R.string.cache_ready),
            isPreview = false,
            decryptionKey = null,
            codec = codec,
        )
        releasePlayer(save = false)
        configureByteVc2(codec, cached = true)
        activeStreamInfo = local
        refreshQualityUi()
        scheduleDurationProbe(local, token)
        videoFrameRendered = false
        firstFrameWatchJob?.cancel()
        binding.playerNotice.visibility = View.GONE
        PlayerDiagLog.markPlayStart(
            codec = codec.ifBlank { "cache" },
            quality = local.quality,
            mode = "kernel=$activeKernel soft=$softDecodePreferred local=1",
        )
        if (activeKernel == PlayerKernel.IJK) {
            playWithIjk(local, positionMs, token)
        } else {
            playWithMedia3(local, positionMs, token)
        }
        // 静默绿点指示离线/本地缓存；勿每集 Toast「本地缓存播放」
    }

    private suspend fun playWithIjk(stream: StreamInfo, positionMs: Long, token: Int) {
        binding.playerView.visibility = View.GONE
        binding.playerView.player = null
        binding.ijkTexture.visibility = View.VISIBLE
        val remote = if (stream.decryptionKey != null || stream.isCdnBackup) {
            prepareRemoteVideo(stream)
        } else {
            null
        }
        if (!playerForeground || token != playGeneration) {
            remote?.close()
            return
        }
        remoteVideo = remote
        lateinit var engine: IjkPlayerEngine
        engine = IjkPlayerEngine(
            context = this,
            textureView = binding.ijkTexture,
            softDecode = softDecodePreferred,
            lightSoftLoad = WatchDecodePolicy.preferLightIjkSoftLoad(this, softDecodePreferred),
            listener = object : IjkPlayerEngine.Listener {
                override fun onPrepared() {
                    if (token != playGeneration) return
                    PlayerDiagLog.markVideoDecoder(
                        if (softDecodePreferred) "ijk-ffmpeg-soft" else "ijk-mediacodec",
                    )
                    setLoadingIndicator(visible = false, immediate = true)
                    updatePlayPause()
                    syncPlaybackPower()
                    if (!locked) scheduleHideControls()
                    scheduleFirstFrameWatch(token, stream)
                }

                override fun onFirstFrame() {
                    if (token != playGeneration) return
                    videoFrameRendered = true
                    hideSwipeCover()
                    hideFrameCover()
                    firstFrameWatchJob?.cancel()
                    PlayerDiagLog.markFirstFrame()
                    if (softDecodePreferred && softPlayStartedAtElapsedMs <= 0L) {
                        softPlayStartedAtElapsedMs = android.os.SystemClock.elapsedRealtime()
                    }
                    if (loadingWanted) {
                        applyLoadingText()
                        ensureProlongedHintScheduled()
                    }
                }

                override fun onBuffering(buffering: Boolean) {
                    if (token != playGeneration) return
                    setLoadingIndicator(visible = buffering, immediate = false)
                    watchStall(buffering, token, stream)
                }

                override fun onCompletion() {
                    if (ijkEngine !== engine || token != playGeneration) return
                    onEpisodeCompleted()
                }

                override fun onError(what: Int, extra: Int, message: String?) {
                    if (ijkEngine !== engine || (token != playGeneration && playJob?.isActive == true)) return
                    PlayerDiagLog.e(message ?: "ijk error")
                    // bvc2（内置 VVC 软解）失败：全进程停用 bvc2 并排除本集 bvc2 档，改走原 1080 硬扛路径
                    if (CodecLabels.isBvc2(stream.codec)) {
                        PlayerDiagLog.w(
                            "bvc2 play failed → block bvc2 for session & fallback to non-bvc2 rung",
                        )
                        if (tryPlaybackFailover(
                                stream, activePosition(), reason = "ijk_bvc2_error",
                                trySameQualityBackup = false,
                            )
                        ) return
                        binding.retryButton.visibility = View.VISIBLE
                        setLoadingIndicator(visible = false, immediate = true)
                        return
                    }
                    val ioFailure = what == IMediaPlayer.MEDIA_ERROR_IO ||
                        extra == IMediaPlayer.MEDIA_ERROR_IO ||
                        what == IMediaPlayer.MEDIA_ERROR_TIMED_OUT ||
                        extra == IMediaPlayer.MEDIA_ERROR_TIMED_OUT
                    if (tryPlaybackFailover(
                            stream, activePosition(), reason = "ijk_error",
                            trySameQualityBackup = ioFailure && remote != null,
                        )
                    ) return
                    binding.retryButton.visibility = View.VISIBLE
                    setLoadingIndicator(visible = false, immediate = true)
                    if (!locked) showControls(autoHide = false)
                    Toast.makeText(
                        this@PlayerActivity,
                        message ?: "播放失败",
                        Toast.LENGTH_LONG,
                    ).show()
                }

                override fun onVideoSize(width: Int, height: Int, sarNum: Int, sarDen: Int) {
                    updateDecodedVideoQuality(width, height, token)
                    applySwipeFillAspect(width, height)
                    PlayerDiagLog.i(
                        "video size ${width}x$height sar=$sarNum:$sarDen mode=$resizeMode zoom=${videoTransform.zoom}",
                    )
                    applyVideoTransform()
                }
            },
        )
        ijkEngine = engine
        engine.setAspect(resizeMode, videoTransform)
        engine.start(stream, remote, positionMs, currentSpeed)
        applyPlayerVolumeGain(playerVolumeGain)
        startProgressLoop()
        updatePlayPause()
        setLoadingIndicator(visible = true, immediate = true)
    }

    private suspend fun prepareRemoteVideo(stream: StreamInfo): RemoteVideo = withContext(Dispatchers.IO) {
        // 命中预取：视频头已联网 prepare + warm，跳过探测，首帧来得更早
        val warmed = remoteVideoPrefetch.take(stream.url)
        if (warmed is RemoteVideo) {
            PlayerDiagLog.i("remote head prefetch hit url=${stream.url.take(64)}")
            return@withContext warmed
        }
        suspendCancellableCoroutine { continuation ->
            val remote = RemoteVideo(
                mediaHttp,
                UpstreamStreamInfo(stream.url, stream.decryptionKey, stream.quality, stream.isCdnBackup),
            )
            continuation.invokeOnCancellation { remote.close() }
            continuation.resumeWith(runCatching { remote.prepare() }.onFailure { remote.close() })
        }
    }

    /**
     * 视频头预热（须在 IO 线程调用）：对走 RemoteVideo 的加密/备用流，提前联网 prepare + warm，
     * 把加密头与首包留在本地。切集起播若选中同一 url，[prepareRemoteVideo] 直接命中跳过探测。
     * 失败静默，不影响播放；非 RemoteVideo 的明文流由播放器自行处理，这里无事可做。
     */
    private fun warmRemoteHeadIfNeeded(stream: StreamInfo) {
        if (!remoteVideoPrefetch.enabled) return
        if (stream.decryptionKey == null && !stream.isCdnBackup) return
        val url = stream.url
        if (url.isBlank() || remoteVideoPrefetch.has(url)) return
        val remote = RemoteVideo(
            mediaHttp,
            UpstreamStreamInfo(url, stream.decryptionKey, stream.quality, stream.isCdnBackup),
        )
        val ok = runCatching { remote.prepare().warm(REMOTE_HEAD_WARM_BYTES) }.isSuccess
        if (ok) {
            remoteVideoPrefetch.store(url, remote)
            PlayerDiagLog.i("remote head warmed url=${url.take(64)}")
        } else {
            runCatching { remote.close() }
        }
    }

    @OptIn(UnstableApi::class)
    private suspend fun playWithMedia3(stream: StreamInfo, positionMs: Long, token: Int) {
        binding.ijkTexture.visibility = View.GONE
        binding.playerView.visibility = View.VISIBLE
        applyVideoTransform()
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(1_500, 8_000, 1_000, 1_500)
            .build()
        val librempeg = CodecLabels.isBvc2(stream.codec) && ByteVc2Support.hasLibrempeg()
        // 让 moov 时长探测尽量先于 Media3 的 seekMap 回调，以便必要时补上 duration hint。
        if (librempeg) {
            withContext(Dispatchers.IO) {
                withTimeoutOrNull(PROBE_WAIT_MS) { durationProbeJob?.join() }
            }
        }
        val renderersFactory = if (librempeg) ByteVc2RenderersFactory(this, videoCodecMode)
            else WatchDecodePolicy.renderersFactory(this, videoCodecMode)
        fun byteVc2Source(factory: androidx.media3.datasource.DataSource.Factory) =
            ProgressiveMediaSource.Factory(
                factory,
                Bvc2ExtractorsFactory(durationHintUs = { durationProbeHintUs }),
            )

        val localFile = stream.url.startsWith("file:", ignoreCase = true)
        val exo = if (stream.decryptionKey != null || stream.isCdnBackup) {
            val remote = prepareRemoteVideo(stream)
            if (!playerForeground || token != playGeneration) {
                remote.close()
                return
            }
            remoteVideo = remote
            ExoPlayer.Builder(this, renderersFactory)
                .setMediaSourceFactory(
                    if (librempeg) byteVc2Source { VideoDataSource(remote) }
                    else ProgressiveMediaSource.Factory { VideoDataSource(remote) },
                )
                .setLoadControl(loadControl)
                .build()
        } else if (localFile) {
            // 本地缓存：DefaultDataSource 可读 file://，勿走仅 HTTP 的 DataSource
            if (!playerForeground || token != playGeneration) return
            ExoPlayer.Builder(this, renderersFactory)
                .setMediaSourceFactory(
                    if (librempeg) byteVc2Source(DefaultDataSource.Factory(this))
                    else DefaultMediaSourceFactory(this),
                )
                .setLoadControl(loadControl)
                .build()
        } else {
            if (!playerForeground || token != playGeneration) return
            val factory = DefaultHttpDataSource.Factory()
                .setUserAgent(stream.userAgent ?: "HongguoWatch/0.1")
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(8_000)
                .setReadTimeoutMs(12_000)
                .setDefaultRequestProperties(
                    buildMap {
                        if (!stream.referer.isNullOrBlank()) put("Referer", stream.referer)
                    },
                )
            ExoPlayer.Builder(this, renderersFactory)
                .setMediaSourceFactory(
                    if (librempeg) byteVc2Source(factory) else DefaultMediaSourceFactory(factory),
                )
                .setLoadControl(loadControl)
                .build()
        }
        if (!playerForeground || token != playGeneration) {
            exo.release()
            remoteVideo?.close()
            remoteVideo = null
            return
        }

        exo.addAnalyticsListener(object : AnalyticsListener {
            override fun onVideoDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long,
            ) {
                if (player !== exo || token != playGeneration) return
                PlayerDiagLog.markVideoDecoder(decoderName)
                // Media3 can remain BUFFERING while it waits for the first video frame.
                if (librempeg) {
                    bvc2PrepareWatch?.cancel()
                    scheduleFirstFrameWatch(token, stream)
                }
            }

            override fun onAudioDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long,
            ) {
                if (player === exo && token == playGeneration) PlayerDiagLog.markAudioDecoder(decoderName)
            }
        })

        exo.addListener(object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                if (!librempeg || player !== exo || token != playGeneration) return
                val video = tracks.groups.filter { it.type == androidx.media3.common.C.TRACK_TYPE_VIDEO }
                PlayerDiagLog.i("bvc2 video tracks=${video.size} selected=${video.any { it.isSelected }}")
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (player !== exo || token != playGeneration && playJob?.isActive == true) return
                updatePlayPause()
                when (playbackState) {
                    Player.STATE_BUFFERING -> {
                        setLoadingIndicator(visible = true, immediate = false)
                        watchStall(buffering = true, token = token, stream = stream)
                    }
                    Player.STATE_IDLE -> Unit
                    else -> {
                        setLoadingIndicator(visible = false, immediate = true)
                        watchStall(buffering = false, token = token, stream = stream)
                    }
                }
                if (playbackState == Player.STATE_READY && !locked) scheduleHideControls()
                if (playbackState == Player.STATE_READY) {
                    if (librempeg) bvc2PrepareWatch?.cancel()
                    scheduleFirstFrameWatch(token, stream)
                }
                if (playbackState == Player.STATE_ENDED) {
                    if (librempeg && !videoFrameRendered) {
                        failByteVc2Start(stream, positionMs, "ended_without_frame")
                        return
                    }
                    onEpisodeCompleted()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updatePlayPause()
                syncPlaybackPower()
                if (isPlaying) {
                    if (!locked) scheduleHideControls()
                    scheduleFirstFrameWatch(token, stream)
                } else if (exo.playWhenReady.not()) {
                    // 仅用户暂停 / playWhenReady=false 时落盘；缓冲导致的 isPlaying=false 不打断控件栏
                    hideControlsJob?.cancel()
                    saveProgress(force = true)
                }
            }

            override fun onRenderedFirstFrame() {
                if (player !== exo || token != playGeneration && playJob?.isActive == true) return
                if (librempeg) {
                    bvc2PrepareWatch?.cancel()
                    bvc2PreparedOnce = true
                }
                videoFrameRendered = true
                hideSwipeCover()
                hideFrameCover()
                applyVideoTransform()
                firstFrameWatchJob?.cancel()
                PlayerDiagLog.markFirstFrame()
                if (softDecodePreferred && softPlayStartedAtElapsedMs <= 0L) {
                    softPlayStartedAtElapsedMs = android.os.SystemClock.elapsedRealtime()
                }
                if (loadingWanted) {
                    applyLoadingText()
                    ensureProlongedHintScheduled()
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (player === exo && videoSize.width > 0 && videoSize.height > 0) {
                    updateDecodedVideoQuality(videoSize.width, videoSize.height, token)
                    applySwipeFillAspect(videoSize.width, videoSize.height)
                    applyVideoTransform()
                    PlayerDiagLog.i(
                        "video size ${videoSize.width}x${videoSize.height} " +
                            "pw=${videoSize.pixelWidthHeightRatio} mode=$resizeMode zoom=${videoTransform.zoom}",
                    )
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (player !== exo || (token != playGeneration && playJob?.isActive == true)) return
                if (librempeg) {
                    bvc2PrepareWatch?.cancel()
                    firstFrameWatchJob?.cancel()
                }
                val status = mediaHttpStatus(error)
                PlayerDiagLog.e(
                    "player error code=${error.errorCode} status=$status cause=${error.cause?.javaClass?.simpleName}",
                )
                val reason = when {
                    error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
                        error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ||
                        error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
                        "decode_error"
                    error.errorCode >= PlaybackException.ERROR_CODE_IO_UNSPECIFIED &&
                        error.errorCode < PlaybackException.ERROR_CODE_DRM_UNSPECIFIED ->
                        "http_or_io_error"
                    else -> "player_error"
                }
                val tryBackup = reason == "http_or_io_error" && (
                    isMediaReadFailure(error) ||
                        status == null && (
                            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                                error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
                            )
                    )
                if (tryPlaybackFailover(stream, exo.currentPosition, reason, tryBackup, status)) {
                    return
                }
                binding.retryButton.visibility = View.VISIBLE
                setLoadingIndicator(visible = false, immediate = true)
                if (!locked) showControls(autoHide = false)
                Toast.makeText(this@PlayerActivity, error.message ?: "播放失败", Toast.LENGTH_LONG).show()
            }
        })

        binding.playerView.player = exo
        player = exo
        exo.setMediaItem(MediaItem.fromUri(stream.url))
        if (librempeg) {
            val timeout = if (bvc2PreparedOnce) 12_000L else 25_000L
            bvc2PrepareWatch = lifecycleScope.launch {
                delay(timeout)
                if (player === exo && token == playGeneration && playerForeground &&
                    exo.playWhenReady && !videoFrameRendered
                ) {
                    PlayerDiagLog.w("bvc2 prepare timeout ${timeout}ms")
                    failByteVc2Start(stream, positionMs, "prepare_timeout")
                }
            }
        }
        exo.prepare()
        if (positionMs > 0) exo.seekTo(positionMs)
        exo.setPlaybackSpeed(currentSpeed)
        applyPlayerVolumeGain(playerVolumeGain)
        exo.playWhenReady = true
        startProgressLoop()
        updatePlayPause()
        setLoadingIndicator(visible = true, immediate = true)
    }

    /**
     * 有声无画：READY 后仍无首帧 → 先切流再抬升解码策略。
     * 另：视频解码器名为空（仅音频起来）时尽快拒绝并回退。
     * 硬解「成功」但不吐帧时 Media3 不会走 decoder fallback。
     */
    private fun failByteVc2Start(stream: StreamInfo, positionMs: Long, reason: String) {
        bvc2PrepareWatch?.cancel()
        firstFrameWatchJob?.cancel()
        if (!tryPlaybackFailover(stream, positionMs, reason)) {
            setLoadingIndicator(visible = false, immediate = true)
            binding.retryButton.visibility = View.VISIBLE
            Toast.makeText(this, R.string.player_no_picture, Toast.LENGTH_LONG).show()
        }
    }

    private fun scheduleFirstFrameWatch(token: Int, stream: StreamInfo) {
        if (videoFrameRendered || playbackFailoverAttempts >= StreamFailover.MAX_ATTEMPTS) return
        if (firstFrameWatchJob?.isActive == true) return
        // bvc2（VVC）软解计算量远大于 HEVC，首帧常需数秒；用通用 3.5s 会误判超时并回退。
        val baseTimeout = WatchDecodePolicy.firstFrameTimeoutMs(this)
        val timeout = when {
            CodecLabels.isBvc2(stream.codec) -> maxOf(baseTimeout, BVC2_FIRST_FRAME_TIMEOUT_MS)
            // 1080p 软解首帧也要数秒（实测首次 >3.5s），通用阈值会误杀并多走一轮重试
            softDecodePreferred && CacheQualityLabel.heightOrZero(stream.quality) >= 1080 ->
                maxOf(baseTimeout, HEAVY_SOFT_FIRST_FRAME_TIMEOUT_MS)
            else -> baseTimeout
        }
        firstFrameWatchJob = lifecycleScope.launch {
            // 短窗：READY 后视频解码器仍为空 → 立即恢复（CD12 Max / bytevc1 静默无解码器）
            delay(1_200L)
            if (token != playGeneration || !playerForeground) return@launch
            if (videoFrameRendered) return@launch
            val early = player
            if (!CodecLabels.isBvc2(stream.codec) && early != null &&
                early.playbackState == Player.STATE_READY &&
                PlayerDiagLog.lastVideoDecoder.isBlank()
            ) {
                PlayerDiagLog.w(
                    "video decoder null after prepare; codec=${stream.codec} " +
                        "audio=${PlayerDiagLog.lastAudioDecoder.ifBlank { "-" }} " +
                        "kernel=$activeKernel mode=$videoCodecMode " +
                        "failover=$playbackFailoverAttempts",
                )
                if (tryPlaybackFailover(stream, early.currentPosition, reason = "null_video_decoder")) {
                    return@launch
                }
            }
            val remaining = (timeout - 1_200L).coerceAtLeast(0L)
            if (remaining > 0L) delay(remaining)
            if (token != playGeneration || !playerForeground) return@launch
            if (videoFrameRendered || playbackFailoverAttempts >= StreamFailover.MAX_ATTEMPTS) {
                return@launch
            }
            if (!hasActiveEngine()) return@launch
            val exo = player
            if (exo != null && !exo.playWhenReady && exo.playbackState != Player.STATE_READY) {
                return@launch
            }
            val decoderHint = if (PlayerDiagLog.lastVideoDecoder.isBlank()) {
                " videoDecoder=null"
            } else {
                " videoDecoder=${PlayerDiagLog.lastVideoDecoder}"
            }
            PlayerDiagLog.w(
                "no first frame after ${timeout}ms; codec=${stream.codec} " +
                    "kernel=$activeKernel mode=$videoCodecMode " +
                    "failover=$playbackFailoverAttempts$decoderHint",
            )
            val reason = if (PlayerDiagLog.lastVideoDecoder.isBlank()) {
                "null_video_decoder"
            } else {
                "first_frame_timeout"
            }
            if (activeKernel == PlayerKernel.IJK) {
                NativeLogDump.dumpIjk("first_frame_timeout_${stream.codec}")
            }
            if (!tryPlaybackFailover(stream, activePosition(), reason = reason)) {
                binding.retryButton.visibility = View.VISIBLE
                Toast.makeText(
                    this@PlayerActivity,
                    R.string.player_no_picture,
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    /** 首帧后长时间缓冲且进度不前进 → 软解久播先降档，再切流。 */
    private fun watchStall(buffering: Boolean, token: Int, stream: StreamInfo) {
        if (!buffering || !videoFrameRendered || playingFromCache) {
            stallWatchJob?.cancel()
            return
        }
        stallAnchorPositionMs = activePosition()
        stallWatchJob?.cancel()
        stallWatchJob = lifecycleScope.launch {
            delay(StreamFailover.STALL_TIMEOUT_MS)
            if (token != playGeneration || !playerForeground) return@launch
            if (!hasActiveEngine() || !videoFrameRendered) return@launch
            val pos = activePosition()
            if (pos - stallAnchorPositionMs >= 400L) return@launch
            PlayerDiagLog.w(
                "stall timeout ${StreamFailover.STALL_TIMEOUT_MS}ms " +
                    "pos=$pos anchor=$stallAnchorPositionMs codec=${stream.codec}",
            )
            if (trySoftLagQualityStepDown(pos, reason = "stall_timeout")) return@launch
            if (!tryPlaybackFailover(
                    stream, pos, reason = "stall_timeout", trySameQualityBackup = remoteVideo != null,
                )
            ) {
                binding.retryButton.visibility = View.VISIBLE
                setLoadingIndicator(visible = false, immediate = true)
                if (!locked) showControls(autoHide = false)
                Toast.makeText(
                    this@PlayerActivity,
                    R.string.player_stall_failed,
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    /**
     * bvc2 低清档解码失败后的统一收拾：
     * - 全进程停用 bvc2 选流（不写设置，重启/重开设置开关恢复）；
     * - 本集所有 bvc2 档记入失败集合，任何回退路径都不会再挑到它们；
     * - 清掉 avcOnly（本 Type 片源常只剩 1080 bytevc1，avcOnly 会把唯一可播档也拒掉）；
     * - arm64 上保持 IJK 软解（内置 FFmpeg 含 H.264/HEVC 软解，是硬扛路径的载体）。
     */
    private fun prepareBvc2Fallback(stream: StreamInfo, reason: String) {
        ByteVc2Support.blockForSession()
        if (activeKernel == PlayerKernel.IJK) NativeLogDump.dumpIjk("bvc2_$reason")
        ladderRenditions.filter { CodecLabels.isBvc2(it.codec) }
            .forEach { failedStreamKeys.add(StreamFailover.key(it)) }
        if (stream.url.isNotBlank()) {
            failedStreamKeys.add(StreamFailover.key(stream.quality, stream.codec, stream.url))
        }
        activeStreamKey?.let { failedStreamKeys.add(it) }
        forceAvcOnly = false
        if (IjkPlayerEngine.isAbiSupported()) {
            activeKernel = PlayerKernel.IJK
            softDecodePreferred = true
        }
        // bvc2 全停后若 ≤cap 里没有其它可播档（例如低清档全是 bytevc2，仅 1080p 是 bytevc1），
        // 按“缺低档时用最低高档”兜底：本集临时允许越级到最低的非 bvc2 档（1080p 软解），
        // 不再因为上限硬顶直接报「没有可用的 ≤480p 片源」。
        val cap = resolveEffectiveMaxQuality()
        val bvc2Excluded = ladderRenditions.filter { CodecLabels.isBvc2(it.codec) }
            .mapTo(HashSet()) { StreamFailover.key(it) }
        val hasInCapNonBvc2 = ladderRenditions.any {
            !CodecLabels.isBvc2(it.codec) && it.quality in 1..cap &&
                StreamFailover.key(it) !in failedStreamKeys && StreamFailover.key(it) !in bvc2Excluded
        }
        var escalated = -1
        if (!hasInCapNonBvc2) {
            val above = ladderRenditions
                .filter {
                    !CodecLabels.isBvc2(it.codec) && it.quality > cap &&
                        it.quality <= PlaybackQualityConsent.MAX_FALLBACK_QUALITY
                }
                .minByOrNull { it.quality }
            if (above != null) {
                episodeInformedMaxQuality = above.quality
                escalated = above.quality
            }
        }
        PlayerDiagLog.w(
            "bvc2[$reason] stop bvc2 for session; excluded=${failedStreamKeys.size} " +
                "kernel=$activeKernel soft=$softDecodePreferred avcOnly=$forceAvcOnly" +
                if (escalated > 0) " escalateAboveCap=${cap}p→${escalated}p" else "",
        )
    }

    /**
     * 播放失败自动恢复：先沿阶梯切下一档（偏 AVC / 降档），再切解码策略。
     * 切流时才把当前档记入失败集；解码回退可对同一 URL 换内核重试。
     * @return true 表示已发起重试（勿再 toast 终态错误）。
     */
    private fun tryPlaybackFailover(
        stream: StreamInfo,
        positionMs: Long,
        reason: String,
        trySameQualityBackup: Boolean = false,
        httpStatus: Int? = null,
    ): Boolean {
        val rejection = remoteVideo?.upstreamRejection()?.statusCode ?: httpStatus
        if (isExplicitMediaRejection(rejection)) {
            // 401/403/429 多为 CDN 签名过期/边缘节点拒绝，重试往往就好；先重新取流换签名再试，
            // 不直接判死。次数用尽后再试同档备用 CDN，仍失败才报错。
            if (trySourceRefreshRetry(reason, rejection ?: 0, positionMs)) return true
            if (trySameQualityBackup && tryCdnBackup(stream, positionMs, reason)) return true
            return false
        }
        val wasBvc2 = CodecLabels.isBvc2(stream.codec)
        if (trySameQualityBackup && tryCdnBackup(stream, positionMs, reason)) return true
        if (wasBvc2 && playingFromCache && offlineOnly) {
            // No online fallback for an explicit offline request. Try the old decoder once.
            if (activeKernel != PlayerKernel.MEDIA3 || retryCachedBvc2WithIjk ||
                !ByteVc2Support.hasBuiltinSoftDecoder()
            ) return false
            retryCachedBvc2WithIjk = true
            startPositionMs = positionMs.coerceAtLeast(0L)
            PlayerDiagLog.w("bvc2[$reason] offline retry with IJK")
            releasePlayer(save = false)
            loadCurrent()
            return true
        }
        if (wasBvc2) prepareBvc2Fallback(stream, reason)
        if (playbackFailoverAttempts >= StreamFailover.MAX_ATTEMPTS) {
            PlayerDiagLog.w("failover cap reached ($playbackFailoverAttempts) reason=$reason")
            return false
        }
        // bvc2 失败不再走「同流换内核/阶段降级」：直接重选非 bvc2 档（如 1080 bytevc1 硬扛）
        if (wasBvc2) {
            playbackFailoverAttempts++
            startPositionMs = positionMs.coerceAtLeast(0L)
            PlayerDiagLog.w(
                "failover[$reason] bvc2 → reselect non-bvc2 rung attempt=$playbackFailoverAttempts " +
                    "kernel=$activeKernel soft=$softDecodePreferred avcOnly=$forceAvcOnly",
            )
            releasePlayer(save = false)
            loadCurrent()
            return true
        }
        // 硬解失败：先同档同流切软解重试（保住 480p），再走阶梯降档切流
        if (WatchDecodePolicy.shouldRetryDecodeBeforeFailover(
                reason = reason,
                softDecode = softDecodePreferred,
                recoveryStage = blackScreenRecoveryStage,
            )
        ) {
            if (tryDecodeRecovery(stream, positionMs, reason)) return true
        }
        val currentKey = activeStreamKey
            ?: StreamFailover.key(stream.quality, stream.codec, stream.url)
        // currentQuality 已与用户设置同步；切流不改写 DataStore
        val userMax = currentQuality
        val effectiveMax = resolveEffectiveMaxQuality(userMax)

        val currentEpisodeId = episodeIds.getOrNull(episodeIndex)
        val hasCurrentLadder = ladderRenditions.isNotEmpty() && ladderEpisodeId == currentEpisodeId
        if (!playingFromCache && hasCurrentLadder &&
            (stream.url.isNotBlank() || reason == "fetch_or_select_failed")
        ) {
            val exclude = buildSet {
                if (stream.url.isNotBlank() && currentKey.isNotBlank()) {
                    add(currentKey)
                }
                addAll(failedStreamKeys)
                // bvc2 软解失败时把同集所有 bvc2 档一并排除，直接回退到可播的 1080 档
                if (CodecLabels.isBvc2(stream.codec)) {
                    ladderRenditions.filter { CodecLabels.isBvc2(it.codec) }
                        .forEach { add(StreamFailover.key(it)) }
                }
            }
            val next = StreamFailover.pick(
                renditions = ladderRenditions,
                maxQuality = effectiveMax,
                excludeKeys = exclude,
                preferAvc = true,
                avcOnly = forceAvcOnly,
                allowAboveCap = resolveAllowAboveCap(effectiveMax),
            )
            if (next != null) {
                if (stream.url.isNotBlank() && currentKey.isNotBlank()) failedStreamKeys.add(currentKey)
                playbackFailoverAttempts++
                if (StreamFailover.shouldPreferIjkSoft(next) && IjkPlayerEngine.isAbiSupported()) {
                    activeKernel = PlayerKernel.IJK
                    softDecodePreferred = true
                    forceAvcOnly = false
                }
                val label = StreamFailover.describe(next)
                PlayerDiagLog.w(
                    "failover[$reason] → stream $label attempt=$playbackFailoverAttempts " +
                        "kernel=$activeKernel soft=$softDecodePreferred avcOnly=$forceAvcOnly " +
                        "userMax=${userMax}p effective=${effectiveMax}p",
                )
                startPositionMs = positionMs.coerceAtLeast(0L)
                Toast.makeText(
                    this,
                    getString(R.string.player_failover_stream, label),
                    Toast.LENGTH_SHORT,
                ).show()
                loadCurrent()
                return true
            }
        }

        return tryDecodeRecovery(stream, positionMs, reason)
    }

    /** 明确拒绝（401/403/429）先重新走取流拿新签名 URL，最多重试 [MAX_SOURCE_REFRESH_RETRIES] 次。 */
    private fun trySourceRefreshRetry(reason: String, code: Int, positionMs: Long): Boolean {
        if (sourceRefreshRetries >= MAX_SOURCE_REFRESH_RETRIES) return false
        sourceRefreshRetries++
        PlayerDiagLog.w(
            "source refresh retry ${sourceRefreshRetries}/${MAX_SOURCE_REFRESH_RETRIES} " +
                "status=$code reason=$reason; refetch stream url",
        )
        startPositionMs = positionMs.coerceAtLeast(0L)
        gestureHandler.postDelayed(
            {
                if (!isFinishing && !isDestroyed) loadCurrent()
            },
            SOURCE_REFRESH_DELAY_MS * sourceRefreshRetries,
        )
        return true
    }

    private fun tryCdnBackup(stream: StreamInfo, positionMs: Long, reason: String): Boolean {
        if (playingFromCache || cdnBackupAttempts >= 2 ||
            ladderEpisodeId != episodeIds.getOrNull(episodeIndex)
        ) return false
        val currentKey = activeStreamKey ?: return false
        val current = ladderRenditions.firstOrNull {
            it.url == stream.url && StreamFailover.key(it) == currentKey
        } ?: return false
        val backup = StreamFailover.pickBackup(current, failedStreamKeys) ?: return false
        // Replace this one rung so selection retains quality and the decoder policy on retry.
        ladderRenditions = ladderRenditions.map { if (it === current) backup else it }
        failedStreamKeys.add(currentKey)
        cdnBackupAttempts++
        PlayerDiagLog.w("cdn backup[$reason] attempt=$cdnBackupAttempts quality=${current.quality}")
        startPositionMs = positionMs.coerceAtLeast(0L)
        loadCurrent()
        return true
    }

    private fun mediaHttpStatus(error: Throwable): Int? =
        generateSequence(error) { it.cause }.take(8).firstNotNullOfOrNull {
            when (it) {
                is HttpDataSource.InvalidResponseCodeException -> it.responseCode
                is MediaRangeHttpException -> it.statusCode
                else -> null
            }
        }

    private fun isMediaReadFailure(error: Throwable): Boolean {
        mediaHttpStatus(error)?.let { code ->
            return code == 200 || code == 204 || code in 300..399 ||
                code == 404 || code == 408 || code == 410 || code == 416 || code in 500..599
        }
        return generateSequence(error) { it.cause }.take(8).any {
            it is MediaRangeFormatException || it is EOFException || it is InterruptedIOException ||
                it is SocketException || it is UnknownHostException
        }
    }

    private fun isExplicitMediaRejection(code: Int?): Boolean = code == 401 || code == 403 || code == 429

    /**
     * @return true 表示已发起兼容重试。
     */
    private fun tryDecodeRecovery(
        stream: StreamInfo,
        positionMs: Long,
        reason: String,
    ): Boolean {
        if (playbackFailoverAttempts >= StreamFailover.MAX_ATTEMPTS) return false
        val nextStage = blackScreenRecoveryStage + 1
        if (nextStage > 2) return false
        playbackFailoverAttempts++
        blackScreenRecoveryStage = nextStage
        when (nextStage) {
            1 -> {
                // 架构差：优先切 IJK 软解，而不是只靠 MediaCodec 重排
                if (IjkPlayerEngine.isAbiSupported()) {
                    activeKernel = PlayerKernel.IJK
                    softDecodePreferred = true
                    forceAvcOnly = false
                } else {
                    videoCodecMode = WatchDecodePolicy.VideoCodecMode.SoftwareFirst
                    forceAvcOnly = CodecLabels.isHevc(stream.codec)
                }
            }
            else -> {
                if (activeKernel == PlayerKernel.IJK) {
                    if (IjkPlayerEngine.isAbiSupported()) {
                        // 有内置 FFmpeg 软解时绝不切 Media3 + avcOnly：
                        // 这类片源常只剩 1080 bytevc1，avcOnly 会把唯一可播档拒掉，直接死路。
                        activeKernel = PlayerKernel.IJK
                        softDecodePreferred = true
                        forceAvcOnly = false
                    } else {
                        // IJK 已失败且无内置软解：回 Media3 仅软解 + 偏 AVC（仍非永久禁 HEVC）
                        activeKernel = PlayerKernel.MEDIA3
                        videoCodecMode = WatchDecodePolicy.VideoCodecMode.SoftwareOnly
                        softDecodePreferred = true
                        forceAvcOnly = true
                    }
                } else {
                    activeKernel = PlayerKernel.IJK
                    softDecodePreferred = true
                    forceAvcOnly = false
                    if (!IjkPlayerEngine.isAbiSupported()) {
                        videoCodecMode = WatchDecodePolicy.VideoCodecMode.SoftwareOnly
                        forceAvcOnly = true
                        activeKernel = PlayerKernel.MEDIA3
                    }
                }
            }
        }
        PlayerDiagLog.w(
            "recover[$reason] → stage=$blackScreenRecoveryStage kernel=$activeKernel " +
                "soft=$softDecodePreferred media3=$videoCodecMode avcOnly=$forceAvcOnly " +
                "attempt=$playbackFailoverAttempts prevCodec=${stream.codec.ifBlank { "?" }}",
        )
        startPositionMs = positionMs.coerceAtLeast(0L)
        Toast.makeText(this, R.string.player_retry_compat, Toast.LENGTH_SHORT).show()
        loadCurrent()
        return true
    }

    private fun updatePlayPause() {
        val playing = isActivelyPlaying()
        binding.playPauseButton.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
        binding.playPauseButton.contentDescription =
            getString(if (playing) R.string.cd_pause else R.string.cd_play)
        binding.prevButton.isEnabled = if (swipeMode) swipeIndex > 0 else episodeIndex > 0
        binding.nextButton.isEnabled = if (swipeMode) {
            swipeSeriesIds.size > 1
        } else {
            episodeIndex < episodeIds.lastIndex || nextSeasonWork != null
        }
        binding.prevButton.alpha = if (binding.prevButton.isEnabled) 1f else 0.35f
        binding.nextButton.alpha = if (binding.nextButton.isEnabled) 1f else 0.35f
    }

    private fun hasActiveEngine(): Boolean = player != null || ijkEngine != null

    /**
     * 播放键图标应对齐「用户期望的播/停」，而不是瞬时 [Player.isPlaying]。
     * Media3 缓冲时 isPlaying=false 但 playWhenReady=true → 仍应显示暂停；
     * IJK 在 prepared 后同步 start，用引擎 isPlaying。
     */
    private fun isActivelyPlaying(): Boolean {
        val ijk = ijkEngine
        if (ijk != null) return ijk.isPlaying()
        val exo = player ?: return false
        return exo.playWhenReady && exo.playbackState != Player.STATE_ENDED
    }

    private fun activePosition(): Long =
        ijkEngine?.currentPosition() ?: player?.currentPosition?.coerceAtLeast(0L) ?: 0L

    private fun activeDuration(): Long =
        ijkEngine?.duration()?.takeIf { it > 0L }
            ?: player?.duration?.takeIf { it > 0L && it != C.TIME_UNSET }
            ?: probedDurationMs

    private fun playActive() {
        ijkEngine?.play()
        player?.play()
        syncPlaybackPower()
    }

    private fun pauseActive() {
        ijkEngine?.pause()
        player?.pause()
        syncPlaybackPower()
    }

    /** 同步 KEEP_SCREEN_ON / 息屏续听唤醒锁 / 音频焦点。 */
    private fun syncPlaybackPower() {
        if (!::powerController.isInitialized) return
        powerController.sync(
            foreground = playerForeground,
            playing = isActivelyPlaying(),
        )
    }

    private fun seekActive(positionMs: Long) {
        val target = positionMs.coerceAtLeast(0L)
        PlayerDiagLog.i(
            "seekActive target=$target nativeDuration=${ijkEngine?.duration() ?: player?.duration ?: 0L} " +
                "probed=$probedDurationMs engine=${if (ijkEngine != null) "ijk" else "media3"}",
        )
        ijkEngine?.seekTo(target)
        player?.seekTo(target)
        danmakuClock.reconcile(target, isActivelyPlaying(), currentSpeed)
        binding.danmakuOverlay.setClockPosition(danmakuClock.current())
    }

    private fun setActiveSpeed(speed: Float) {
        ijkEngine?.setSpeed(speed)
        player?.setPlaybackSpeed(speed)
    }

    private fun startProgressLoop() {
        progressJob?.cancel()
        progressJob = lifecycleScope.launch {
            var ticks = 0
            while (isActive) {
                updateSeekUi()
                maybePrepareSeason()
                if (swipeMode) maybePrefetchSwipeNeighbors() else maybePrefetchNextEpisode()
                ensureDanmakuEpisodeBound()
                delay(500)
                ticks++
                // ~8s 写一次历史（500ms×16）；暂停/退出另有 force 落盘
                if (ticks % 16 == 0 && isActive) saveProgress(force = false)
                // 时间锁：播放中累计观看时长；超额后整应用锁死至 PIN
                if (isActivelyPlaying()) {
                    timeLock.addUsage(500L)
                    if (ticks % 4 == 0 && timeLock.isBlocked()) {
                        pauseActive()
                        updatePlayPause()
                        saveProgress(force = true)
                        withContext(Dispatchers.Main) {
                            TimeLockGate.showLockDialog(
                                activity = this@PlayerActivity,
                                timeLock = timeLock,
                                onUnlocked = {
                                    playActive()
                                    updatePlayPause()
                                },
                                onCancel = { finish() },
                            )
                        }
                    }
                }
            }
        }
        startDanmakuDrawLoop()
    }

    private fun setupDanmaku() {
        binding.danmakuOverlay.isClickable = false
        binding.danmakuOverlay.isFocusable = false
        danmakuSession = DanmakuSession(lifecycleScope) { series, episode, start, duration, cursor ->
            repo.danmakuWindow(series, episode, start, duration, cursor)
        }.also { session ->
            session.setOnItemsChanged { items ->
                rebuildDanmakuSchedule(items)
            }
        }
        binding.danmakuOverlay.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            rebuildDanmakuSchedule(danmakuSession?.currentItems().orEmpty())
        }
        applyDanmakuPreferences()
    }

    private fun startDanmakuDrawLoop() {
        danmakuDrawJob?.cancel()
        danmakuDrawJob = lifecycleScope.launch {
            while (isActive) {
                tickDanmakuFrame()
                delay(if (isActivelyPlaying() && danmakuActive()) 16L else 200L)
            }
        }
    }

    private fun danmakuActive(): Boolean =
        danmakuEnabled && danmakuArea != DanmakuArea.OFF && !offlineOnly

    private fun applyDanmakuPreferences() {
        val active = danmakuActive()
        binding.danmakuGlyph.alpha = if (active) 1f else 0.55f
        binding.danmakuOnBadge.visibility = if (active) View.VISIBLE else View.GONE
        binding.danmakuButton.contentDescription = getString(
            if (active) R.string.danmaku_on else R.string.danmaku_off,
        )
        binding.danmakuOverlay.setDrawingEnabled(active)
        val baseSp = resources.getDimension(R.dimen.watch_meta)
        val textPx = baseSp * danmakuTextScale * 1.15f
        binding.danmakuOverlay.setStyle(textPx, danmakuOpacity)
        updateDanmakuRegion()
        danmakuSession?.setEnabled(active)
        if (active) {
            ensureDanmakuEpisodeBound()
            rebuildDanmakuSchedule(danmakuSession?.currentItems().orEmpty())
        } else {
            danmakuSession?.clear()
            binding.danmakuOverlay.setScheduled(emptyList())
        }
    }

    private fun updateDanmakuRegion() {
        val overlay = binding.danmakuOverlay
        val h = overlay.height.takeIf { it > 0 } ?: return
        val pad = chromeSafePad
        val topInset = (pad?.top ?: 0) + (h * 0.02f).toInt()
        val bottomInset = (pad?.bottom ?: 0) + (h * 0.08f).toInt()
        val textH = overlay.textHeightPx()
        val region = danmakuArea.region(h, topInset, bottomInset, textH)
        val lanes = region.laneCount(
            textHeightPx = textH,
            lineHeightPx = overlay.lineHeightPx(),
            maxRows = danmakuArea.maxLanes(WatchUi.useRoundLayout(this)),
        )
        overlay.setRegion(region, lanes)
    }

    private fun ensureDanmakuEpisodeBound() {
        if (!danmakuActive()) return
        val episodeId = episodeIds.getOrNull(episodeIndex) ?: return
        val duration = activeDuration().takeIf { it > 0 } ?: 90_000L
        danmakuSession?.bindEpisode(seriesId, episodeId, duration)
    }

    private fun resetDanmakuForEpisode() {
        danmakuClock.reset(0L)
        danmakuSession?.clear()
        repo.clearDanmakuCache()
        binding.danmakuOverlay.setScheduled(emptyList())
        ensureDanmakuEpisodeBound()
        applyDanmakuPreferences()
    }

    private fun tickDanmakuFrame() {
        if (!::binding.isInitialized) return
        if (!danmakuActive()) {
            danmakuClock.reconcile(activePosition(), false, currentSpeed)
            return
        }
        ensureDanmakuEpisodeBound()
        updateDanmakuRegion()
        val playing = isActivelyPlaying()
        danmakuClock.reconcile(activePosition(), playing, currentSpeed)
        val clock = danmakuClock.current()
        danmakuSession?.tick(clock)
        binding.danmakuOverlay.setClockPosition(clock)
    }

    private fun rebuildDanmakuSchedule(items: List<DanmakuItem>) {
        if (!danmakuActive()) {
            binding.danmakuOverlay.setScheduled(emptyList())
            return
        }
        updateDanmakuRegion()
        val overlay = binding.danmakuOverlay
        val width = overlay.width.takeIf { it > 0 } ?: return
        val textH = overlay.textHeightPx()
        val pad = chromeSafePad
        val topInset = (pad?.top ?: 0) + (overlay.height * 0.02f).toInt()
        val bottomInset = (pad?.bottom ?: 0) + (overlay.height * 0.08f).toInt()
        val region = danmakuArea.region(overlay.height.coerceAtLeast(1), topInset, bottomInset, textH)
        val lanes = region.laneCount(
            textHeightPx = textH,
            lineHeightPx = overlay.lineHeightPx(),
            maxRows = danmakuArea.maxLanes(WatchUi.useRoundLayout(this)),
        )
        if (lanes <= 0) {
            overlay.setScheduled(emptyList())
            return
        }
        // 低端限流：fragile SoC 再砍一半候选
        val capped = if (WatchDecodePolicy.isFragileSoc() && items.size > 160) {
            items.filterIndexed { index, _ -> index % 2 == 0 }
        } else {
            items
        }
        val travel = SettingsStore.danmakuTravelMs(danmakuSpeedKey)
        val gapPx = (8 * resources.displayMetrics.density).roundToInt()
        val revision = ++danmakuScheduledRevision
        lifecycleScope.launch(Dispatchers.Default) {
            val scheduled = DanmakuLayout.assign(
                items = capped,
                lanes = lanes,
                travelMs = travel,
                viewportWidthPx = width,
                gapPx = gapPx,
                merge = danmakuMerge,
                allowOverlap = false,
                measureText = { text ->
                    // measure on UI thread paint via overlay helper; approximate by char count if detached
                    text.length * textH * 0.62f
                },
            )
            withContext(Dispatchers.Main) {
                if (revision != danmakuScheduledRevision) return@withContext
                // 用真实字宽再排一次（轻量；条目已限流）
                val measured = DanmakuLayout.assign(
                    items = capped,
                    lanes = lanes,
                    travelMs = travel,
                    viewportWidthPx = width,
                    gapPx = gapPx,
                    merge = danmakuMerge,
                    allowOverlap = false,
                    measureText = overlay::measureTextWidth,
                )
                overlay.setRegion(region, lanes)
                overlay.setScheduled(measured.ifEmpty { scheduled })
            }
        }
    }

    private fun toggleDanmaku() {
        lifecycleScope.launch {
            danmakuEnabled = !danmakuEnabled
            settings.setDanmakuEnabled(danmakuEnabled)
            applyDanmakuPreferences()
            showGestureHint(getString(if (danmakuActive()) R.string.danmaku_on else R.string.danmaku_off))
        }
    }

    /** 末集过半程：只预取下一季元数据（对照 hongguoTV offerNextSeason）。 */
    private fun maybePrepareSeason() {
        if (!hasActiveEngine()) return
        if (episodeIndex != episodeIds.lastIndex) return
        if (seasonPrepared) return
        val duration = activeDuration().takeIf { it > 0 } ?: return
        if (activePosition() < duration / 2) return
        if (!isActivelyPlaying()) return
        seasonPrepared = true
        val token = ++seasonGeneration
        seasonJob?.cancel()
        seasonJob = lifecycleScope.launch {
            val next = runCatching { repo.resolveNextSeason(seriesId, seriesTitle) }.getOrNull()
            if (token != seasonGeneration) return@launch
            nextSeasonWork = next
            if (next != null) {
                binding.seasonBanner.text =
                    getString(R.string.next_season_banner, next.series.title)
                binding.seasonBanner.visibility = if (controlsVisible && !locked) View.VISIBLE else View.GONE
            } else {
                binding.seasonBanner.visibility = View.GONE
            }
            updatePlayPause()
        }
    }

    /**
     * 下一集取流预取：本集已出首帧、播过半程且是联网流时，后台提前拉好下一集的完整阶梯。
     * 切集时 [selectPlayableStream] 命中即本地选流，跳过几秒的联网解析。
     * 只缓存几 KB 元数据、不下载视频，且尊重「仅 WiFi」与本地已缓存分集。
     */
    private suspend fun maybePrefetchNextEpisode() {
        if (!nextPrefetch.enabled) return
        if (swipeMode || offlineOnly || playingFromCache) return
        if (prefetchJob?.isActive == true) return
        if (!hasActiveEngine() || !videoFrameRendered || !isActivelyPlaying()) return
        if (episodeIndex >= episodeIds.lastIndex) return
        val duration = activeDuration().takeIf { it > 0 } ?: return
        if (activePosition() < duration * NEXT_PREFETCH_AFTER_RATIO) return
        if (settings.wifiOnlyNow() && !isWifi()) return

        val nextSeriesId = seriesId
        val nextEpisodeId = episodeIds.getOrNull(episodeIndex + 1) ?: return
        if (nextEpisodeId.isBlank()) return
        if (nextPrefetch.has(nextSeriesId, nextEpisodeId)) return
        // 下一集若已本地缓存，切集直接走文件播放，无需预取流
        if (videoCache.isReady(nextSeriesId, nextEpisodeId)) return

        val token = playGeneration
        prefetchJob = lifecycleScope.launch(Dispatchers.IO) {
            try {
                val userMax = settings.maxQualityNow()
                val effectiveMax = resolveEffectiveMaxQuality(userMax)
                val selection = repo.streamSelection(
                    seriesId = nextSeriesId,
                    episodeId = nextEpisodeId,
                    preferAvc = true,
                    avcOnly = forceAvcOnly,
                    maxHeight = effectiveMax,
                    excludeKeys = failedStreamKeys,
                    allowAboveCap = resolveAllowAboveCap(effectiveMax),
                )
                // 播放已切换到别集/别剧、或退到后台，丢弃过期结果
                if (token != playGeneration) return@launch
                if (!playerForeground) return@launch
                if (seriesId != nextSeriesId || episodeIds.getOrNull(episodeIndex + 1) != nextEpisodeId) {
                    return@launch
                }
                if (selection.renditions.isEmpty()) return@launch
                nextPrefetch.store(
                    seriesId = nextSeriesId,
                    episodeId = nextEpisodeId,
                    renditions = selection.renditions,
                    offeredQualities = selection.offeredQualities,
                )
                PlayerDiagLog.i("prefetched next episode=$nextEpisodeId rungs=${selection.renditions.size}")
                warmRemoteHeadIfNeeded(selection.stream)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // 预取失败静默：不影响本集播放，切集时回落正常联网取流
                PlayerDiagLog.w("prefetch next failed: ${e.message}")
            }
        }
    }

    /**
     * 刷剧相邻剧预取：当前部播放稳定后，后台把前/后各一部的「详情 + 首集阶梯」备好。
     * 刷剧切剧要联网两次（详情 12s 目录兜底 + 取流 12s），是明显卡顿主因；命中缓存则两次全免，
     * 配合切剧时已有的封面遮罩平滑过渡。只缓存几 KB 元数据，不下载视频。
     */
    private suspend fun maybePrefetchSwipeNeighbors() {
        if (!swipeMode || !swipeDetailCache.enabled) return
        if (!hasActiveEngine() || !videoFrameRendered || !isActivelyPlaying()) return
        if (swipeCards.size < 2) return
        if (swipePrefetchJob?.isActive == true) return
        if (swipePrefetchedIndex == swipeIndex) return
        if (settings.wifiOnlyNow() && !isWifi()) return

        // 只预取紧邻的下一部（最常见的前进方向），末部则退而预取前一部
        val target = SwipeQueue.nextIndex(swipeIndex, swipeSeriesIds.size)
            .takeIf { it != swipeIndex }
            ?: SwipeQueue.previousIndex(swipeIndex, swipeSeriesIds.size)
        val targetId = SwipeQueue.at(swipeSeriesIds, target) ?: return
        if (targetId.isBlank()) return
        swipePrefetchedIndex = swipeIndex
        val token = ++swipePrefetchGeneration
        val fromIndex = swipeIndex

        swipePrefetchJob = lifecycleScope.launch(Dispatchers.IO) {
            try {
                // 1) 详情：命中缓存直接用，否则联网拉并缓存
                val detail = swipeDetailCache.get(targetId) ?: runCatching { repo.detail(targetId) }
                    .getOrNull()?.also { swipeDetailCache.store(targetId, it) }
                    ?: return@launch
                if (token != swipePrefetchGeneration) return@launch
                val first = detail.episodes.firstOrNull { it.id.isNotBlank() }
                    ?: detail.episodes.firstOrNull() ?: return@launch
                // 2) 首集阶梯：命中则跳过
                if (nextPrefetch.has(targetId, first.id)) return@launch
                val userMax = settings.maxQualityNow()
                val effectiveMax = resolveEffectiveMaxQuality(userMax)
                val selection = repo.streamSelection(
                    seriesId = targetId,
                    episodeId = first.id,
                    preferAvc = true,
                    avcOnly = forceAvcOnly,
                    maxHeight = effectiveMax,
                    excludeKeys = failedStreamKeys,
                    allowAboveCap = resolveAllowAboveCap(effectiveMax),
                )
                if (token != swipePrefetchGeneration) return@launch
                if (!playerForeground || !swipeMode || swipeIndex != fromIndex) return@launch
                if (selection.renditions.isEmpty()) return@launch
                nextPrefetch.store(
                    seriesId = targetId,
                    episodeId = first.id,
                    renditions = selection.renditions,
                    offeredQualities = selection.offeredQualities,
                )
                PlayerDiagLog.i("swipe prefetch ready id=$targetId first=${first.id} rungs=${selection.renditions.size}")
                warmRemoteHeadIfNeeded(selection.stream)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                PlayerDiagLog.w("swipe prefetch failed id=$targetId: ${e.message}")
            }
        }
    }

    private fun finishSeasonOrStop() {
        val next = nextSeasonWork
        if (next == null) {
            if (!locked) showControls(autoHide = false)
            return
        }
        val token = seasonGeneration
        setLoadingIndicator(
            visible = true,
            immediate = true,
            phaseOverride = PlayerLoadingPolicy.Phase.NEXT_SEASON,
        )
        showGestureHint(getString(R.string.next_season_loading))
        seasonJob?.cancel()
        seasonJob = lifecycleScope.launch {
            try {
                val detail = repo.detail(next.series.id)
                if (token != seasonGeneration) return@launch
                seriesId = detail.series.id
                seriesTitle = detail.series.title
                cover = detail.series.cover
                source = detail.series.source
                episodeIds = detail.episodes.map { it.id }
                episodeNumbers = detail.episodes.map { it.number }
                episodeIndex = 0
                startPositionMs = 0L
                nextSeasonWork = null
                seasonPrepared = false
                binding.seasonBanner.visibility = View.GONE
                resetPlaybackRecoveryState()
                resetDanmakuForEpisode()
                refreshEpisodePicker()
                // loadCurrent 会立刻显示起播「加载中…」
                loadCurrent()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                if (token != seasonGeneration) return@launch
                setLoadingIndicator(visible = false, immediate = true)
                Toast.makeText(
                    this@PlayerActivity,
                    e.message ?: getString(R.string.next_season_failed),
                    Toast.LENGTH_LONG,
                ).show()
                if (!locked) showControls(autoHide = false)
            }
        }
    }

    // ==================== 刷剧模式（沉浸式短剧流）====================

    /**
     * 进入刷剧形态：收起播放器控件，露出分类频道、右侧操作栏与底部文案。
     * 视频 + 文案 + 右栏作为一页随手指整体上下滑动，顶部频道与返回固定。
     */
    private fun applySwipeChrome() {
        binding.watchFullButton.visibility = View.GONE
        binding.episodesButton.visibility = View.GONE
        binding.commentsButton.visibility = View.GONE
        binding.cacheButton.visibility = View.GONE
        binding.seasonBanner.visibility = View.GONE
        // 刷剧每部只播首集，选集轮盘无意义，禁用避免与竖滑切剧手势冲突
        episodeWheelEnabled = false
        episodeWheelRef?.setEnabled(false)
        episodeWheelScrollBridge?.setEnabled(false)

        binding.swipeFavButton.attachPressFeedback()
        binding.swipeLikeButton.attachPressFeedback()
        binding.swipeCommentButton.attachPressFeedback()
        binding.swipeDislikeButton.attachPressFeedback()
        binding.swipeFullButton.attachPressFeedback()
        binding.swipeChangeButton.attachPressFeedback()
        binding.swipeBack.attachPressFeedback()
        binding.swipeMore.attachPressFeedback()

        binding.swipeBack.setOnClickListener { finish() }
        // 刷剧默认不弹控件，进度/清晰度/选集都收在这里；打开时刷剧层让位，点画面即收起
        binding.swipeMore.setOnClickListener {
            // 不自动收：调进度/选集时面板别中途消失；点画面即可收起
            if (!locked && !controlsVisible) showControls(autoHide = false)
        }
        binding.swipeFullButton.setOnClickListener { exitSwipeToFullSeries() }
        binding.swipeChangeButton.setOnClickListener { swipeNext() }
        binding.swipeFavButton.setOnClickListener { toggleSwipeFavorite() }
        binding.swipeLikeButton.setOnClickListener { toggleSwipeLike() }
        binding.swipeCommentButton.setOnClickListener {
            if (!locked) binding.commentsButton.performClick()
        }
        binding.swipeDislikeButton.setOnClickListener { dislikeSwipeSeries() }
        binding.swipeUndoAction.attachPressFeedback()
        binding.swipeUndoAction.setOnClickListener { undoSwipeDislike() }
        binding.swipeExpand.setOnClickListener { toggleSwipeDescription() }
        // 换一批已合并到「推荐」：已在推荐流则刷新换一批，否则先切回推荐流
        binding.swipeTabRecommend.setOnClickListener {
            if (swipeFeedTab == SwipeFeedTab.RECOMMEND) refreshSwipeFeed()
            else selectSwipeTab(SwipeFeedTab.RECOMMEND)
        }
        binding.swipeTabHot.setOnClickListener { selectSwipeTab(SwipeFeedTab.HOT) }
        binding.swipeTabComic.setOnClickListener { selectSwipeTab(SwipeFeedTab.COMIC) }

        // 手势层在 bindControls 里被 bringToFront 且 elevation=1dp，会盖住无层级的兄弟；
        // 刷剧层 elevation=3dp 已高于它，这里再按「手势 → 文案 → 频道 → 返回 → 控件栏 → sheet」排一遍，
        // 否则右栏/顶部频道/返回键都会点不动。
        binding.swipeChrome.bringToFront()
        binding.swipeTopTabs.bringToFront()
        binding.swipeBack.bringToFront()
        binding.swipeMore.bringToFront()
        binding.controlsOverlay.bringToFront()
        binding.sheetScrim.bringToFront()

        if (swipeSavedResizeMode == null) swipeSavedResizeMode = resizeMode
        applySwipeSafeInsets()
        updateSwipeTabUi()
        hideControls()
        setSwipeChromeVisible(true)
        updateSwipeChrome()
        // 首刷提示短暂出现后自动消失
        binding.root.postDelayed({
            if (!isFinishing && !isDestroyed && swipeMode && !controlsVisible) {
                // 首刷提示要读完两行，给足时间
                showGestureHint(getString(R.string.swipe_first_hint), autoHide = true, durationMs = 2_600L)
            }
        }, 900L)
    }

    /** 刷剧叠层显隐：播放器控件出现时让位，控件收起后再回来。 */
    private fun setSwipeChromeVisible(visible: Boolean) {
        if (!swipeMode || !::binding.isInitialized) return
        val v = if (visible) View.VISIBLE else View.GONE
        // 离开刷剧层时撤销条一并收起，别悬在普通播放页上
        if (!visible) hideSwipeUndo()
        binding.swipeChrome.visibility = v
        binding.swipeTopTabs.visibility = v
        binding.swipeBack.visibility = v
        binding.swipeMore.visibility = v
    }

    /** 圆屏/系统栏安全边：只给可点区域垫边，渐变背景仍贴物理边。 */
    private fun applySwipeSafeInsets() {
        val pad = chromeSafePad ?: return
        val topGap = WatchUi.dp(this, 2f)
        binding.swipeTopTabs.setPadding(0, pad.top + topGap, 0, WatchUi.dp(this, 8f))
        binding.swipeChrome.setPadding(0, 0, 0, pad.bottom)
        (binding.swipeBack.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
            lp.leftMargin = pad.left + WatchUi.dp(this, 4f)
            lp.topMargin = pad.top + WatchUi.dp(this, 8f)
            binding.swipeBack.layoutParams = lp
        }
        // 更多与返回对称，圆屏右侧同样要让开弧线
        (binding.swipeMore.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
            lp.rightMargin = pad.right + WatchUi.dp(this, 4f)
            lp.topMargin = pad.top + WatchUi.dp(this, 8f)
            binding.swipeMore.layoutParams = lp
        }
        applySwipeRoundChrome()
    }

    /**
     * 2.22.26-beta：刷剧页圆屏精简。
     *
     * 圆屏下右栏与底部文案都贴左右下角，会被圆弧裁掉一截（既点不到也读不全）。
     * 这里按各元素离底边的高度算出圆弧内收量并整体内收，同时隐藏头像/热度这类
     * 次要信息，把空间让给真正要点的操作。方屏（含大圆角）保持原布局不变。
     */
    private fun applySwipeRoundChrome() {
        val round = WatchUi.useRoundLayout(this)
        val metrics = resources.displayMetrics
        val radius = if (round) minOf(metrics.widthPixels, metrics.heightPixels) / 2 else 0
        val cap = SwipeRoundLayout.maxInset(minOf(metrics.widthPixels, metrics.heightPixels))

        // 次要信息让位：圆屏隐藏头像，保留点赞/收藏/评论/不感兴趣。
        val vis = SwipeRoundLayout.visibility(round)
        binding.swipeAvatar.visibility = if (vis.avatar) View.VISIBLE else View.GONE

        // 右栏：贴右下角，按其底边离屏底的高度内收。
        val railGap = WatchUi.dp(this, 18f)
        val railInset = SwipeRoundLayout.railInset(radius, railGap, cap)
        (binding.swipeRail.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
            val want = if (round) railInset + WatchUi.dp(this, 2f) else WatchUi.dp(this, 2f)
            if (lp.marginEnd != want) {
                lp.marginEnd = want
                binding.swipeRail.layoutParams = lp
            }
        }

        // 文案区：底边贴得更近，取其自身底边处的内收，保证最下面一行也读得全。
        val captionInset = SwipeRoundLayout.captionInset(radius, WatchUi.dp(this, 26f), cap)
        val startPad = WatchUi.dp(this, 12f)
        val endPad = resources.getDimensionPixelSize(R.dimen.swipe_caption_pad_end) + captionInset
        binding.swipeCaption.setPadding(startPad, binding.swipeCaption.paddingTop, endPad, binding.swipeCaption.paddingBottom)
    }

    /**
     * 拉取剧单当前部的详情，把播放器切到它的首集（刷剧每部只看一集）。
     * 在 lifecycleScope 的 suspend 上下文中调用；返回是否成功准备。
     */
    private suspend fun prepareSwipeCurrent(index: Int = swipeIndex): Boolean {
        val id = SwipeQueue.at(swipeSeriesIds, index) ?: return false
        val cached = swipeCards.getOrNull(index)
        // 命中预取详情：切剧免联网（省去 detail 的 12s 目录兜底），只有首集 id 有效才算命中
        val preloaded = swipeDetailCache.get(id)
        val detail = if (preloaded != null && preloaded.episodes.any { it.id.isNotBlank() }) {
            PlayerDiagLog.i("swipe detail prefetch hit id=$id")
            preloaded
        } else {
            runCatching { repo.detail(id) }.getOrNull() ?: return false
        }
        val first = detail.episodes.firstOrNull { it.id.isNotBlank() }
            ?: detail.episodes.firstOrNull()
            ?: return false
        seriesId = detail.series.id.ifBlank { id }
        seriesTitle = detail.series.title.ifBlank { cached?.title.orEmpty() }
        cover = detail.series.cover.ifBlank { cached?.cover.orEmpty() }
        source = detail.series.source
        // 记住题材：下次收藏/补种口味时不用再拉一次详情
        appContainer.swipeTaste.rememberTags(seriesId, detail.series.tags)
        // 刷剧只保留当前部首集：播完即切下一部，而非在本部连播
        episodeIds = listOf(first.id)
        episodeNumbers = listOf(first.number)
        // 详情里的收藏/热度/简介回填卡片，下一次滑动时信息已是准的
        swipeCards = swipeCards.toMutableList().also { list ->
            if (index in list.indices) {
                val old = list[index]
                list[index] = old.copy(
                    title = seriesTitle.ifBlank { old.title },
                    cover = cover.ifBlank { old.cover },
                    description = detail.series.description.ifBlank { old.description },
                    episodeCount = detail.series.episodeCount.takeIf { it > 0 } ?: old.episodeCount,
                    collectCount = detail.series.collectCount.takeIf { it > 0 } ?: old.collectCount,
                    heatText = detail.series.heatText.ifBlank { old.heatText },
                    tags = detail.series.tags.ifEmpty { old.tags },
                )
            }
        }
        // 全部数据就绪后才提交索引，避免失败时标题/索引与实际播放错位
        swipeIndex = index
        swipeEnteredAt = SystemClock.elapsedRealtime()
        // 真正刷到这一部了才记曝光（不是整批记）：下次重排把它沉底，换出没看过的
        if (!swipeTasteOff) {
            swipeCards.getOrNull(index)?.let { card -> rememberSwipeExposure(listOf(card)) }
        }
        return true
    }

    /** 按当前索引刷新整层文案/右栏/相邻卡片。 */
    private fun updateSwipeChrome() {
        if (!swipeMode || swipeCards.isEmpty()) return
        renderSwipeChrome(swipeCards.getOrNull(swipeIndex), seriesTitle)
        refreshSwipeFavorite()
        updateNeighborCards()
    }

    private fun renderSwipeChrome(card: SwipeCard?, titleOverride: String = "") {
        val title = titleOverride.ifBlank { card?.title.orEmpty() }
        binding.swipeTitle.text = title
        val episodes = card?.episodeCount ?: 0
        if (episodes > 0) {
            binding.swipeChip.text = getString(R.string.swipe_chip_episodes, episodes)
            binding.swipeChip.visibility = View.VISIBLE
        } else {
            binding.swipeChip.visibility = View.GONE
        }
        // Agent 语义推荐理由：只在 AI 生效且为本剧产出理由时显示，让用户看得见推荐依据
        val aiReason = if (swipeTasteOff) "" else
            card?.id?.let { appContainer.agentTaste.reasonFor(it) }.orEmpty()
        if (aiReason.isNotBlank()) {
            binding.swipeAiReason.text = "✦ AI 推荐：${aiReason.take(24)}"
            binding.swipeAiReason.visibility = View.VISIBLE
        } else {
            binding.swipeAiReason.visibility = View.GONE
        }
        val desc = card?.description.orEmpty()
        binding.swipeDesc.text = desc
        binding.swipeDesc.maxLines = if (swipeDescExpanded) 8 else 2
        binding.swipeExpand.visibility =
            if (desc.length > SWIPE_DESC_COLLAPSED) View.VISIBLE else View.GONE
        binding.swipeExpand.text =
            getString(if (swipeDescExpanded) R.string.swipe_collapse else R.string.swipe_expand)
        val coverUrl = card?.cover.orEmpty().ifBlank { cover }
        if (coverUrl.isNotBlank()) {
            // 右栏是圆形封面：必须在这里裁圆，光靠 clipToOutline 在部分机型上仍会画到描边外
            binding.swipeAvatar.load(CoverUrls.normalize(coverUrl)) {
                transformations(CircleCropTransformation())
            }
        } else {
            binding.swipeAvatar.setImageDrawable(null)
        }
        binding.swipeFavCount.text = ChaseUpdatePolicy.formatCollectCount(card?.collectCount ?: 0L)
        refreshSwipeLike()
        // 热度已移入详情页（DetailActivity 的 heatText），刷剧右栏不再展示。
    }

    /** 追剧状态：本地库查询，异步回来时确认还是同一部，避免连滑后串台。 */
    private fun refreshSwipeFavorite() {
        if (!swipeMode) return
        val id = seriesId
        if (id.isBlank()) return
        lifecycleScope.launch {
            val fav = runCatching { repo.isFavorite(id) }.getOrDefault(false)
            if (!swipeMode || seriesId != id) return@launch
            swipeFavorited = fav
            binding.swipeFavIcon.setImageResource(
                if (fav) R.drawable.ic_swipe_star_filled else R.drawable.ic_swipe_star_outline,
            )
        }
    }

    /** 相邻两部封面页：下一部在下方、上一部在上方就位。 */
    private fun updateNeighborCards() {
        if (!swipeMode) return
        if (binding.playerRoot.height <= 0) {
            binding.playerRoot.post { if (swipeMode) updateNeighborCards() }
            return
        }
        val prev = swipeCards.getOrNull(swipeIndex - 1)
        val next = if (swipeCards.size > 1) swipeCards.getOrNull(swipeIndex + 1) else null
        bindNeighborCard(
            prev, binding.swipePrevCard, binding.swipePrevCover,
            binding.swipePrevTitle, binding.swipePrevMeta, above = true,
        )
        bindNeighborCard(
            next, binding.swipeNextCard, binding.swipeNextCover,
            binding.swipeNextTitle, binding.swipeNextMeta, above = false,
        )
    }

    private fun bindNeighborCard(
        card: SwipeCard?,
        page: View,
        coverView: ImageView,
        titleView: TextView,
        metaView: TextView,
        above: Boolean,
    ) {
        if (card == null) {
            page.visibility = View.GONE
            return
        }
        page.visibility = View.VISIBLE
        titleView.text = card.title
        metaView.text = buildList {
            if (card.episodeCount > 0) add(getString(R.string.swipe_chip_episodes, card.episodeCount))
            if (card.heatText.isNotBlank()) add(card.heatText)
        }.joinToString(" · ")
        if (card.cover.isNotBlank()) coverView.load(CoverUrls.normalize(card.cover))
        val h = binding.playerRoot.height.toFloat().coerceAtLeast(1f)
        page.translationY = if (above) -h else h
    }

    /** 切剧瞬间用封面顶住整屏，等首帧出来再淡出，避免黑屏/旧画面闪回。 */
    private fun showSwipeCover(card: SwipeCard?) {
        if (!swipeMode) return
        swipeCoverHideJob?.cancel()
        binding.swipeCoverLayer.visibility = View.VISIBLE
        binding.swipeCoverLayer.alpha = 1f
        binding.swipeCoverLayer.translationY = 0f
        binding.swipeCoverSpinner.visibility = View.VISIBLE
        // 遮罩自带转圈：此刻把 loadingBox 收掉，保证屏幕上只有一个圈。
        binding.loadingBox.visibility = View.GONE
        val url = card?.cover.orEmpty().let { if (it.isBlank()) "" else CoverUrls.normalize(it) }
        if (url.isBlank()) {
            binding.swipeCoverImage.setImageDrawable(null)
        } else {
            binding.swipeCoverImage.load(url) { crossfade(false) }
        }
        swipeCoverHideJob = lifecycleScope.launch {
            delay(SWIPE_COVER_TIMEOUT_MS)
            hideSwipeCover()
        }
    }

    private fun hideSwipeCover() {
        if (!::binding.isInitialized) return
        if (frameCoverActive) return // 普通连播切帧遮罩在场时，别被刷剧的 hide 误收
        if (binding.swipeCoverLayer.visibility != View.VISIBLE) return
        swipeCoverHideJob?.cancel()
        binding.swipeCoverSpinner.visibility = View.GONE
        WatchMotion.fadeOut(binding.swipeCoverLayer, durationMs = 180L) {
            binding.swipeCoverLayer.visibility = View.GONE
            binding.swipeCoverLayer.alpha = 1f
            // 遮罩退场后把缓冲指示交还给 loadingBox（若此刻仍在缓冲）。
            if (loadingWanted) {
                applyLoadingText()
                binding.loadingBox.visibility = View.VISIBLE
            }
        }
    }

    /**
     * 普通连播切集过渡：releasePlayer 之前抓当前视频最后一帧，铺到遮罩层盖住切集黑屏；
     * 新集首帧就绪后 [hideFrameCover] 淡出。观感是「画面定格一下就续上」，而非黑屏转圈。
     * 只抓一次、降采样，开销可忽略；抓不到则不放遮罩（回落原行为，不更糟）。
     */
    private fun showFrameCoverIfPossible() {
        if (swipeMode || !::binding.isInitialized) return
        val bmp = captureCurrentFrame()
        if (bmp == null) {
            PlayerDiagLog.i("frame cover skipped: no frame captured")
            return
        }
        frameCoverHideJob?.cancel()
        frameCoverActive = true
        binding.swipeCoverLayer.visibility = View.VISIBLE
        binding.swipeCoverLayer.alpha = 1f
        binding.swipeCoverLayer.translationY = 0f
        binding.swipeCoverSpinner.visibility = View.GONE
        binding.loadingBox.visibility = View.GONE
        binding.swipeCoverImage.setImageBitmap(bmp)
        frameCoverHideJob = lifecycleScope.launch {
            delay(FRAME_COVER_TIMEOUT_MS)
            hideFrameCover()
        }
    }

    /** 抓当前视频面最后一帧；Media3/IJK 两张面都兼容，降采样降低开销。 */
    private fun captureCurrentFrame(): Bitmap? {
        return try {
            val view: TextureView? = when {
                binding.ijkTexture.visibility == View.VISIBLE -> binding.ijkTexture
                else -> binding.playerView.videoSurfaceView as? TextureView
            }
            if (view == null || view.width <= 0 || view.height <= 0) return null
            val scale = (FRAME_COVER_MAX_EDGE.toFloat() / maxOf(view.width, view.height)).coerceAtMost(1f)
            val w = maxOf(1, (view.width * scale).toInt())
            val h = maxOf(1, (view.height * scale).toInt())
            view.getBitmap(w, h)
        } catch (e: Throwable) {
            PlayerDiagLog.w("capture frame failed: ${e.message}")
            null
        }
    }

    private fun hideFrameCover() {
        if (!::binding.isInitialized) return
        if (!frameCoverActive) return
        frameCoverActive = false
        frameCoverHideJob?.cancel()
        binding.swipeCoverSpinner.visibility = View.GONE
        WatchMotion.fadeOut(binding.swipeCoverLayer, durationMs = 160L) {
            if (frameCoverActive) return@fadeOut // 期间又开了新遮罩，别误收
            binding.swipeCoverLayer.visibility = View.GONE
            binding.swipeCoverLayer.alpha = 1f
            binding.swipeCoverImage.setImageDrawable(null)
            if (loadingWanted) {
                applyLoadingText()
                binding.loadingBox.visibility = View.VISIBLE
            }
        }
    }

    /** 当前剧的题材标签；详情回来后已回填到卡片上。 */
    private fun currentSwipeTags(): List<String> =
        swipeCards.getOrNull(swipeIndex)?.tags.orEmpty()

    /** 记一次口味反馈。存储异常只吞掉，不影响播放。 */
    private fun learnSwipeTaste(
        id: String,
        tags: List<String>,
        weight: Float,
        liked: Boolean? = null,
        digged: Boolean? = null,
    ) {
        if (!swipeMode || swipeTasteOff) return
        if (id.isBlank() || weight == 0f && liked == null && digged == null) return
        runCatching { swipeTaste.learn(id, tags, weight, liked, digged) }
    }

    /** 离开当前剧：停留够久算弱正反馈，快速划走不做负反馈。 */
    private fun recordSwipeDwell() {
        if (!swipeMode || swipeEnteredAt <= 0L) return
        val id = seriesId
        if (id.isBlank()) return
        val dwell = SystemClock.elapsedRealtime() - swipeEnteredAt
        swipeEnteredAt = SystemClock.elapsedRealtime()
        if (dwell < SWIPE_DWELL_MS) return
        learnSwipeTaste(id, currentSwipeTags(), SWIPE_DWELL_WEIGHT)
    }

    /**
     * 滑到尾部前预取下一页：服务端还有更多就往后接，失败保持现有剧单。
     * 只追加、不重排，避免当前索引对应的剧被换掉。
     */
    private fun maybeLoadSwipeMore() {
        if (!swipeMode || swipeLoadingMore || !swipeHasMore) return
        // 后台加深任务在跑时，补页交给它，避免两个协程抢同一个游标
        if (swipeFillJob?.isActive == true) return
        if (swipeCards.size - swipeIndex > SWIPE_PREFETCH_REMAIN) return
        val tab = swipeFeedTab
        val page = swipeFeedPage
        val offset = swipeFeedOffset
        val session = swipeFeedSession
        swipeLoadingMore = true
        swipeMoreJob = lifecycleScope.launch {
            val batch = SwipeFeedLoader.next(
                repo, tab, page, offset, session, personalized = serverPersonalized(),
            )
            if (swipeMode && swipeFeedTab == tab) {
                val filtered = batch.cards.filter { !swipeTaste.isHidden(it.id) }
                val base = if (keepServerOrder(tab)) filtered else rankSwipe(filtered, tab)
                val preferred = mixPreferenceBatch(base, tab)
                val merged = SwipeFeedLoader.append(swipeCards, preferred)
                if (merged.size > swipeCards.size) {
                    swipeCards = merged
                    swipeSeriesIds = merged.map { it.id }
                    updateNeighborCards()
                }
                swipeHasMore = batch.hasMore
                swipeFeedPage = batch.page
                swipeFeedOffset = batch.offset
                swipeFeedSession = batch.sessionId
            }
            swipeLoadingMore = false
        }
    }

    /**
     * 首屏之后的「加深」：用户在看的还是第一集，这些请求全在后台完成。
     *
     * ① 缓存起播时先拉一次最新推荐首页，新上的剧插到当前部后面；
     * ② 顺着游标继续翻页，把剧单补到 [SWIPE_TARGET_DEPTH] 部；
     * ③ 拿口味里最重的题材去频道捞同类型新剧，插到再往后几个位置。
     *
     * 三步都不阻塞进入、也不打乱当前索引（新卡一律插在当前部之后）。
     */
    private fun startSwipeFill() {
        if (!swipeMode || isFinishing) return
        if (swipeFillJob?.isActive == true) return
        val tab = swipeFeedTab
        swipeFillJob = lifecycleScope.launch {
            if (swipeFeedFromCache) {
                swipeFeedFromCache = false
                val fresh = SwipeFeedLoader.firstPage(repo, tab, personalized = serverPersonalized())
                if (!isAlive(tab)) return@launch
                if (fresh.cards.isNotEmpty()) {
                    val cards = mixPreferenceBatch(rankSwipe(fresh.cards, tab), tab)
                    mergeSwipeCards(cards, swipeIndex + 2)
                    applySwipeCursor(fresh)
                }
            }
            var pages = 0
            while (
                isAlive(tab) && swipeHasMore &&
                swipeCards.size < SWIPE_TARGET_DEPTH && pages < SWIPE_FILL_PAGES
            ) {
                val batch = SwipeFeedLoader.next(
                    repo = repo,
                    tab = tab,
                    page = swipeFeedPage,
                    offset = swipeFeedOffset,
                    sessionId = swipeFeedSession,
                    personalized = serverPersonalized(),
                )
                if (!isAlive(tab)) return@launch
                if (batch.cards.isEmpty()) {
                    swipeHasMore = false
                    break
                }
                val cards = mixPreferenceBatch(rankSwipe(batch.cards, tab), tab)
                mergeSwipeCards(cards, swipeCards.size)
                applySwipeCursor(batch)
                pages++
            }
            if (!isAlive(tab)) return@launch
            // Agent 语义画像后台刷新：不阻塞刷剧，下次排序读缓存即生效
            if (!keepServerOrder(tab) && appContainer.agentTaste.isActive()) {
                val snapshot = swipeCards.toList()
                lifecycleScope.launch(Dispatchers.IO) {
                    runCatching { appContainer.agentTaste.refresh(snapshot) }
                }
            }
            // 账号推荐已经由服务端按画像算过，不再叠一层本机同题材补位
            if (keepServerOrder(tab)) return@launch
            // 同题材频道：口味越明确，越会多几条「像你爱看的」
            val similar = runCatching {
                SwipeInterest.gather(
                    repo = repo,
                    profile = swipeTaste.profile(),
                    cache = appContainer.swipeInterestCache,
                )
            }.getOrDefault(emptyList())
            if (!isAlive(tab) || similar.isEmpty()) return@launch
            mergeSwipeCards(similar, swipeIndex + 4)
        }
    }

    private fun isAlive(tab: SwipeFeedTab): Boolean =
        !isFinishing && !isDestroyed && swipeMode && swipeFeedTab == tab

    /**
     * 是否保持服务端顺序：
     * 登录账号的推荐流（服务端按画像个性化）、以及热榜/漫剧频道（本身有排序）。
     */
    private fun keepServerOrder(tab: SwipeFeedTab): Boolean =
        swipeTasteOff || tab != SwipeFeedTab.RECOMMEND || swipePersonalized

    /** 推荐请求是否带账号身份：设置里关了个性化就不带。 */
    private fun serverPersonalized(): Boolean = !swipeTasteOff && swipePersonalized

    /** 召回页码：随每次补卡推进，确保持续拉到新的偏好内容而不是反复同一批。 */
    private var preferenceRecallPage = 1

    /**
     * 按用户偏好实时召回内容，与默认批次按 3:1 混排。
     * 只在推荐频道、偏好已生效时执行；召回失败原样返回默认批次，绝不影响刷剧。
     */
    private suspend fun mixPreferenceBatch(
        default: List<com.duanjuwu.watch.data.SwipeCard>,
        tab: SwipeFeedTab,
    ): List<com.duanjuwu.watch.data.SwipeCard> {
        if (tab != SwipeFeedTab.RECOMMEND || !appContainer.agentTaste.preferenceActive()) return default
        val exclude = (default.map { it.id } + swipeCards.map { it.id }).toSet()
        val preferred = appContainer.agentTaste.recallPreference(
            repo = repo,
            excludeIds = exclude,
            page = preferenceRecallPage,
        )
        preferenceRecallPage++
        if (preferred.isEmpty()) return default
        return com.duanjuwu.watch.data.agent.AgentPreferenceFeed.interleave(
            preferred = com.duanjuwu.watch.data.SwipeFeed.fromSeries(preferred),
            default = default,
            ratio = com.duanjuwu.watch.data.agent.AgentPreferenceFeed.INTEREST_RATIO,
        ) { it.id }
    }

    /**
     * 统一入口：个性化关掉时原样返回，绝不偷偷重排。
     * 「不感兴趣」的剧无论如何都剔除——那是用户的明确指令，不受个性化开关影响。
     *
     * 走 [SwipeRecommender]：质量分（收藏/点赞/热度）+（非服务端个性化时）本地口味 +
     * 曝光去重沉底 + 题材打散。曝光去重与「最近推过」历史，即使看过的老剧也会沉到队尾，
     * 避免每次进入刷剧都是同一批老面孔。
     */
    private fun rankSwipe(cards: List<SwipeCard>, tab: SwipeFeedTab): List<SwipeCard> {
        val profile = swipeTaste.profile()
        val visible = if (profile.hidden.isEmpty()) {
            cards
        } else {
            cards.filter { it.id !in profile.hidden }
        }
        if (swipeTasteOff) return visible
        val agentFirst = appContainer.agentTaste.hasConfirmedProfile()
        val local = !keepServerOrder(tab) || agentFirst
        return SwipeRecommender.rank(
            cards = visible,
            profile = profile,
            exposure = swipeExposure.read(),
            now = System.currentTimeMillis(),
            config = SwipeRecommender.Config(
                personalizeLocal = local,
                semanticBoost = if (local) appContainer.agentTaste.cachedSemantic(visible).boost else emptyMap(),
                semanticWeight = if (agentFirst) 5f else 1f,
                // 3:1 已在召回层 mixPreferenceBatch 完成，这里不再二次交错
                agentMixRatio = 0,
                exploreEvery = if (agentFirst) 12 else SwipeRecommender.DEFAULT_EXPLORE_EVERY,
            ),
        )
    }

    /** 把刚推到用户面前的剧记入曝光历史：下次重排会被沉底，换出新鲜内容。 */
    private fun rememberSwipeExposure(cards: List<SwipeCard>) {
        val ids = cards.mapNotNull { card -> card.id.takeIf { it.isNotBlank() } }
        if (ids.isEmpty()) return
        runCatching { swipeExposure.record(ids) }
    }

    /** 后台补卡：去重后插在当前部之后，当前索引不动，相邻封面立即刷新。 */
    private fun mergeSwipeCards(fresh: List<SwipeCard>, insertAfter: Int) {
        // 服务端/同题材频道仍可能把拉黑过的剧送回来，统一在这里挡掉
        val visible = fresh.filter { !swipeTaste.isHidden(it.id) }
        if (visible.isEmpty()) return
        val lower = (swipeIndex + 2).coerceAtMost(swipeCards.size)
        val at = maxOf(insertAfter, lower)
        val merged = SwipeFeed.insertAfter(swipeCards, visible, at, swipeIndex)
        if (merged.size == swipeCards.size) return
        swipeCards = merged
        swipeSeriesIds = merged.map { it.id }
        updateNeighborCards()
    }

    private fun applySwipeCursor(batch: SwipeFeedLoader.Batch) {
        swipeFeedPage = batch.page
        swipeFeedOffset = batch.offset
        swipeFeedSession = batch.sessionId
        swipeHasMore = batch.hasMore
    }

    /**
     * 刷剧点按：单击暂停/继续，连击（≥2）点赞。
     *
     * 两者共用同一块画面，只能靠时间窗口区分：第一次抬手先挂 [SwipeTapGesture.WINDOW_MS]，
     * 窗口内再抬一次就升级成点赞；窗口过了才落到暂停。点赞后静默两倍窗口，
     * 免得连击的余波被当成新的单击又暂停一次。
     * 收藏不再吃手势，只能点右栏图标——避免「想点赞却追了剧」。
     */
    private fun handleSwipeTap() {
        if (!swipeMode || locked) return
        val now = SystemClock.elapsedRealtime()
        if (now < swipeTapSuppressUntil) return
        // 上一击还挂着单击动作：撤掉，升级为连击
        swipeTapPending?.let {
            gestureHandler.removeCallbacks(it)
            swipeTapPending = null
        }
        swipeTapChain = SwipeTapGesture.nextChain(swipeTapAt, now, swipeTapChain)
        swipeTapAt = now
        if (SwipeTapGesture.isLike(swipeTapChain)) {
            swipeTapChain = 0
            swipeTapSuppressUntil = now + SwipeTapGesture.suppressMs()
            likeSwipeSeries()
            return
        }
        val pending = Runnable {
            swipeTapPending = null
            swipeTapChain = 0
            if (isFinishing || isDestroyed || !swipeMode || locked) return@Runnable
            // 控件面板开着时，点画面先收面板，不要顺手暂停
            if (controlsVisible) hideControls() else togglePlayPauseGesture()
        }
        swipeTapPending = pending
        gestureHandler.postDelayed(pending, SwipeTapGesture.WINDOW_MS)
    }

    private fun cancelSwipeTapPending() {
        swipeTapPending?.let { gestureHandler.removeCallbacks(it) }
        swipeTapPending = null
        swipeTapChain = 0
    }

    private fun toggleSwipeFavorite() {
        if (swipeFavorited) setSwipeFavorite(false) else setSwipeFavorite(true)
    }

    /** 点图标：可赞可取消。 */
    private fun toggleSwipeLike() {
        if (seriesId.isBlank()) return
        setSwipeLike(!swipeLiked)
    }

    /** 连击点赞：按抖音习惯只加不减；已赞只给轻反馈。 */
    private fun likeSwipeSeries() {
        if (!swipeMode || seriesId.isBlank()) return
        if (swipeLiked) {
            WatchMotion.bump(binding.swipeLikeIcon)
            showGestureHint(getString(R.string.swipe_like_already))
            return
        }
        setSwipeLike(true)
    }

    /**
     * 点赞状态只存本机：红果没有公开的「给剧集点赞」写接口，
     * 但口味模型会把它当显式正反馈（高于看完、低于收藏）。
     */
    private fun setSwipeLike(add: Boolean) {
        if (!swipeMode || seriesId.isBlank()) return
        val id = seriesId
        val tags = currentSwipeTags()
        if (swipeLiked == add) {
            WatchMotion.bump(binding.swipeLikeIcon)
            return
        }
        swipeLiked = add
        learnSwipeTaste(
            id = id,
            tags = tags,
            weight = if (add) SwipeTaste.WEIGHT_LIKE else -SwipeTaste.WEIGHT_LIKE,
            digged = add,
        )
        refreshSwipeLike()
        WatchMotion.bump(binding.swipeLikeIcon)
        if (add) showGestureHint(getString(R.string.swipe_like_added))
    }

    /** 当前剧的点赞图标 + 计数；没有官方计数时显示「点赞」两个字。 */
    private fun refreshSwipeLike() {
        if (!swipeMode) return
        val id = seriesId
        swipeLiked = id.isNotBlank() && runCatching { swipeTaste.isDigged(id) }.getOrDefault(false)
        binding.swipeLikeIcon.setImageResource(
            if (swipeLiked) R.drawable.ic_swipe_heart_filled else R.drawable.ic_swipe_heart_outline,
        )
        val base = swipeCards.getOrNull(swipeIndex)?.diggCount ?: 0L
        val total = if (base > 0L) base + if (swipeLiked) 1L else 0L else 0L
        binding.swipeLikeCount.text = ChaseUpdatePolicy.formatCollectCount(total)
            .ifBlank { getString(R.string.swipe_like) }
    }

    /** 收藏/取消的目标态明确传入，异步回来时再校验是否还是同一部剧。 */
    private fun setSwipeFavorite(add: Boolean) {
        if (!swipeMode || swipeTransitioning || seriesId.isBlank()) return
        val id = seriesId
        val title = seriesTitle
        val card = swipeCards.getOrNull(swipeIndex)
        val tags = currentSwipeTags()
        lifecycleScope.launch {
            val already = runCatching { repo.isFavorite(id) }.getOrDefault(false)
            val added = if (already == add) {
                already
            } else {
                runCatching {
                    repo.toggleFavorite(
                        seriesId = id,
                        seriesTitle = title,
                        cover = cover,
                        source = source,
                        episodeCount = card?.episodeCount ?: 0,
                    )
                }.getOrNull() ?: return@launch
            }
            // 期间可能已经滑到别的剧：不要再改图标和口味
            if (!swipeMode || seriesId != id) return@launch
            val changed = already != added
            swipeFavorited = added
            if (changed) {
                learnSwipeTaste(
                    id = id,
                    tags = tags,
                    weight = if (added) SwipeTaste.WEIGHT_FAVORITE else -SwipeTaste.WEIGHT_FAVORITE,
                    liked = added,
                )
            }
            binding.swipeFavIcon.setImageResource(
                if (added) R.drawable.ic_swipe_star_filled else R.drawable.ic_swipe_star_outline,
            )
            WatchMotion.bump(binding.swipeFavIcon)
            Toast.makeText(
                this@PlayerActivity,
                if (added) {
                    if (changed) R.string.swipe_fav_added else R.string.swipe_fav_already
                } else {
                    R.string.swipe_fav_removed
                },
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    private fun toggleSwipeDescription() {
        swipeDescExpanded = !swipeDescExpanded
        renderSwipeChrome(swipeCards.getOrNull(swipeIndex), seriesTitle)
    }

    /**
     * 「换一批」：重拉当前频道第一页，整条流换掉并从第一部起播。
     *
     * 未登录按本机口味重排（已看过的会降权，顺序通常会变）；登录态保持官方顺序。
     * 服务端偶尔对同一账号返回同一页，此时把「当前这部」挪到末尾，
     * 保证按下去一定能看到不同的剧，而不是原地重播。
     */
    private fun refreshSwipeFeed() {
        if (!swipeMode || swipeTransitioning || swipeSettling) return
        if (swipeFeedJob?.isActive == true || swipeLoadingMore) return
        // 换一批等于换一条流，旧剧单的撤销条没有意义了
        hideSwipeUndo()
        val tab = swipeFeedTab
        swipeTransitioning = true
        swipeFillJob?.cancel()
        swipeFeedJob = lifecycleScope.launch {
            var batch = SwipeFeedLoader.firstPage(repo, tab, personalized = serverPersonalized())
            if (!isAlive(tab)) {
                swipeTransitioning = false
                return@launch
            }
            // 第一页重排后仍是老面孔（服务端第一页固定）时，沿游标多翻几页凑新，换一批才真换得出东西
            if (!swipeTasteOff) {
                val config = SwipeRecommender.Config(personalizeLocal = !keepServerOrder(tab))
                var pool = batch.cards
                var more = 0
                while (more < SWIPE_REFRESH_RECALL_PAGES && batch.hasMore &&
                    SwipeRecommender.freshCount(pool, swipeExposure.read(), System.currentTimeMillis(), config) <
                    SwipeRecommender.MIN_FRESH
                ) {
                    val next = SwipeFeedLoader.next(
                        repo = repo,
                        tab = tab,
                        page = batch.page,
                        offset = batch.offset,
                        sessionId = batch.sessionId,
                        personalized = serverPersonalized(),
                    )
                    if (!isAlive(tab)) {
                        swipeTransitioning = false
                        return@launch
                    }
                    if (next.cards.isEmpty()) break
                    batch = next
                    pool = SwipeFeedLoader.append(pool, next.cards)
                    more++
                }
                batch = batch.copy(cards = pool)
            }
            var cards = rankSwipe(batch.cards, tab)
            val current = seriesId
            if (cards.size > 1 && cards.first().id == current) {
                cards = cards.drop(1) + cards.first()
            }
            if (cards.isEmpty()) {
                swipeTransitioning = false
                Toast.makeText(
                    this@PlayerActivity, R.string.swipe_feed_empty, Toast.LENGTH_SHORT,
                ).show()
                return@launch
            }
            // 只有一部且还是当前这部：服务端确实没给新的，别装作换过
            if (cards.size == 1 && cards.first().id == current) {
                swipeTransitioning = false
                Toast.makeText(
                    this@PlayerActivity, R.string.swipe_refresh_same, Toast.LENGTH_SHORT,
                ).show()
                return@launch
            }
            saveProgress(force = true)
            swipeFeedFromCache = false
            swipeCards = cards
            swipeSeriesIds = cards.map { it.id }
            swipeFeedPage = batch.page
            swipeFeedOffset = batch.offset
            swipeFeedSession = batch.sessionId
            swipeHasMore = batch.hasMore
            swipeIndex = 0
            // 换频道=全新剧单，清掉旧频道的预取缓存，避免占用容量
            swipeDetailCache.clear()
            nextPrefetch.clear()
            remoteVideoPrefetch.clear()
            showSwipeCover(cards.first())
            seasonGeneration++
            seasonJob?.cancel()
            val ok = switchSwipeTo(0)
            swipeTransitioning = false
            if (!ok) {
                hideSwipeCover()
                Toast.makeText(
                    this@PlayerActivity, R.string.swipe_load_failed, Toast.LENGTH_SHORT,
                ).show()
            } else {
                startSwipeFill()
                Toast.makeText(
                    this@PlayerActivity, R.string.swipe_refreshed, Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    /**
     * 不感兴趣：当前这部立刻从剧单移除，并整部拉黑，以后无论从哪个频道回来都不再出现。
     *
     * 个性化开着时再给它的题材记一笔负分（[SwipeTaste.WEIGHT_DISLIKE]），同类往下压；
     * 个性化关掉时只拉黑不记分——「不感兴趣」是用户指令，不是口味推断，必须照做。
     *
     * 不碰收藏/点赞状态：误点只需按下随后出现的「撤销」，就能原样退回。
     */
    private fun dislikeSwipeSeries() {
        if (!swipeMode || swipeTransitioning || swipeSettling) return
        val card = swipeCards.getOrNull(swipeIndex) ?: return
        val id = card.id
        if (id.isBlank()) return
        val removedAt = swipeIndex
        val weight = if (swipeTasteOff) 0f else -SwipeTaste.WEIGHT_DISLIKE
        runCatching {
            swipeTaste.learn(
                seriesId = id,
                tags = card.tags,
                weight = weight,
                hidden = true,
                title = card.title,
            )
        }
        showSwipeUndo(card, removedAt, weight)
        dismissCurrentSwipeCard(id)
    }

    /** 亮出撤销条：5 秒内可退回，超时自动收起（拉黑保持有效）。 */
    private fun showSwipeUndo(card: SwipeCard, index: Int, weight: Float) {
        swipeUndoJob?.cancel()
        swipeUndoCard = card
        swipeUndoIndex = index
        swipeUndoWeight = weight
        binding.swipeUndoBar.visibility = View.VISIBLE
        swipeUndoJob = lifecycleScope.launch {
            delay(SWIPE_UNDO_MS)
            swipeUndoJob = null
            swipeUndoCard = null
            binding.swipeUndoBar.visibility = View.GONE
        }
    }

    private fun hideSwipeUndo() {
        swipeUndoJob?.cancel()
        swipeUndoJob = null
        swipeUndoCard = null
        binding.swipeUndoBar.visibility = View.GONE
    }

    /**
     * 撤销刚才的不感兴趣：解除拉黑、把题材负分加回去，并把这部剧插回原来的位置。
     *
     * 不切播：用户已经在看下一部了，插回队列只是让上滑时能再遇到它。
     * 剧单已被换频道/刷新换掉时只解除拉黑，下次推荐会重新出现。
     */
    private fun undoSwipeDislike() {
        val card = swipeUndoCard ?: return
        val id = card.id
        val at = swipeUndoIndex
        val weight = swipeUndoWeight
        hideSwipeUndo()
        runCatching {
            swipeTaste.learn(
                seriesId = id,
                tags = card.tags,
                weight = -weight,
                hidden = false,
            )
        }
        if (swipeMode && swipeCards.none { it.id == id }) {
            val restored = swipeCards.toMutableList().apply {
                add(at.coerceIn(0, size), card)
            }
            swipeCards = restored
            swipeSeriesIds = restored.map { it.id }
            // 插在当前这部之前时，当前播放的卡顺延一格，别再指回被撤销的那部
            if (at <= swipeIndex) swipeIndex++
        }
        Toast.makeText(this, R.string.swipe_undo_done, Toast.LENGTH_SHORT).show()
    }

    /** 把当前这部从剧单里删掉并前进到下一部；全删空就重拉当前频道一页。 */
    private fun dismissCurrentSwipeCard(id: String) {
        val removedAt = swipeIndex
        val remaining = swipeCards.filterIndexed { index, card ->
            index != removedAt || card.id != id
        }
        if (remaining.isEmpty()) {
            refreshSwipeFeed()
            return
        }
        cancelSwipeTapPending()
        saveProgress(force = true)
        swipeTransitioning = true
        swipeCards = remaining
        swipeSeriesIds = remaining.map { it.id }
        swipeIndex = removedAt.coerceAtMost(remaining.lastIndex)
        showSwipeCover(swipeCards.getOrNull(swipeIndex))
        seasonGeneration++
        seasonJob?.cancel()
        lifecycleScope.launch {
            var tries = 0
            var ok = false
            while (tries < SWIPE_DISMISS_TRIES && swipeIndex < swipeCards.size) {
                if (switchSwipeTo(swipeIndex)) {
                    ok = true
                    break
                }
                // 下一部也起不来：一并剔掉，别把用户卡在原地
                val left = swipeCards.filterIndexed { index, _ -> index != swipeIndex }
                if (left.isEmpty()) break
                swipeCards = left
                swipeSeriesIds = left.map { it.id }
                swipeIndex = swipeIndex.coerceAtMost(left.lastIndex)
                tries++
            }
            swipeTransitioning = false
            if (!ok) {
                hideSwipeCover()
                Toast.makeText(
                    this@PlayerActivity, R.string.swipe_load_failed, Toast.LENGTH_SHORT,
                ).show()
                return@launch
            }
            startSwipeFill()
        }
    }

    /** 顶部频道切换：先拉一页立刻起播，剩下的深度交给后台补。 */
    private fun selectSwipeTab(tab: SwipeFeedTab) {
        if (!swipeMode || tab == swipeFeedTab || swipeTransitioning || swipeSettling) return
        if (swipeFeedJob?.isActive == true) return
        // 换频道会整条换流，撤销条跟着失效
        hideSwipeUndo()
        swipeTransitioning = true
        swipeFillJob?.cancel()
        swipeFeedJob = lifecycleScope.launch {
            val previous = swipeFeedTab
            updateSwipeTabUi(tab)
            // 只拉第一页：切频道也要快，缺的量播放器后台补
            val batch = SwipeFeedLoader.firstPage(repo, tab, personalized = serverPersonalized())
            val cards = rankSwipe(batch.cards, tab)
            // 先确认首部真的能取到详情，失败就不动当前剧单，频道高亮也退回去
            val firstPlayable = cards.isNotEmpty() &&
                cards.first().id.isNotBlank() &&
                runCatching { repo.detail(cards.first().id) }.getOrNull()
                    ?.episodes?.isNotEmpty() == true
            if (!firstPlayable) {
                updateSwipeTabUi(previous)
                swipeTransitioning = false
                Toast.makeText(
                    this@PlayerActivity,
                    if (cards.isEmpty()) R.string.swipe_feed_empty else R.string.swipe_load_failed,
                    Toast.LENGTH_SHORT,
                ).show()
                return@launch
            }
            saveProgress(force = true)
            swipeFeedTab = tab
            swipeFeedFromCache = false
            swipeCards = cards
            swipeSeriesIds = cards.map { it.id }
            swipeFeedPage = batch.page
            swipeFeedOffset = batch.offset
            swipeFeedSession = batch.sessionId
            swipeHasMore = batch.hasMore
            swipeIndex = 0
            updateSwipeTabUi(tab)
            showSwipeCover(cards.first())
            seasonGeneration++
            seasonJob?.cancel()
            val ok = switchSwipeTo(0)
            swipeTransitioning = false
            if (!ok) {
                hideSwipeCover()
                Toast.makeText(
                    this@PlayerActivity, R.string.swipe_load_failed, Toast.LENGTH_SHORT,
                ).show()
            } else {
                startSwipeFill()
            }
        }
    }

    private fun updateSwipeTabUi(selected: SwipeFeedTab = swipeFeedTab) {
        if (!::binding.isInitialized) return
        val inactive = 0xA6FFFFFF.toInt()
        val rows = listOf(
            Triple(binding.swipeTabRecommend, binding.swipeTabRecommendText, binding.swipeTabRecommendLine),
            Triple(binding.swipeTabHot, binding.swipeTabHotText, binding.swipeTabHotLine),
            Triple(binding.swipeTabComic, binding.swipeTabComicText, binding.swipeTabComicLine),
        )
        rows.forEachIndexed { index, (_, text, line) ->
            val active = index == selected.ordinal
            text.setTextColor(if (active) getColor(R.color.text_primary) else inactive)
            text.setTypeface(null, if (active) Typeface.BOLD else Typeface.NORMAL)
            line.visibility = if (active) View.VISIBLE else View.INVISIBLE
        }
    }

    /**
     * 切到剧单的另一部剧（落位后调用）。先落盘旧剧进度，再换 seriesId，
     * 避免把旧剧的播放位置写到新剧上；失败时旧剧继续播，只收起封面层。
     */
    private fun swipeTo(targetIndex: Int) {
        if (!swipeMode || swipeTransitioning || swipeCards.isEmpty()) return
        // 挂起的单击不能落到新剧上
        cancelSwipeTapPending()
        val normalized = SwipeQueue.normalize(targetIndex, swipeCards.size)
        if (normalized < 0 || normalized == swipeIndex) return
        swipeTransitioning = true
        seasonGeneration++
        seasonJob?.cancel()
        seasonJob = lifecycleScope.launch {
            recordSwipeDwell()
            // 旧剧进度必须先落盘：prepareSwipeCurrent 会把 seriesId 换成新剧
            saveProgress(force = true)
            showSwipeCover(swipeCards.getOrNull(normalized))
            val ok = switchSwipeTo(normalized)
            if (!ok) {
                swipeTransitioning = false
                hideSwipeCover()
                // 索引没提交，把文案/右栏拉回仍在播的旧剧，别让标题和画面错位
                updateSwipeChrome()
                Toast.makeText(
                    this@PlayerActivity, R.string.swipe_load_failed, Toast.LENGTH_SHORT,
                ).show()
                return@launch
            }
            swipeTransitioning = false
        }
    }

    /** 把当前剧换成剧单第 [index] 部的首集并起播（数据已就绪，直接重置播放器）。 */
    private suspend fun switchSwipeTo(index: Int): Boolean {
        if (!prepareSwipeCurrent(index)) return false
        // 作废飞行中的相邻剧预取（目标是旧位置的邻居），让新位置重新预取；已命中的缓存保留
        swipePrefetchGeneration++
        swipePrefetchJob?.cancel()
        swipePrefetchedIndex = -1
        releasePlayer(save = false)
        syncPlaybackPower()
        episodeIndex = 0
        startPositionMs = 0L
        seasonPrepared = false
        nextSeasonWork = null
        binding.seasonBanner.visibility = View.GONE
        resetPlaybackRecoveryState()
        resetDanmakuForEpisode()
        resetCommentsState(episodeIds.firstOrNull().orEmpty())
        refreshEpisodePicker()
        updateSwipeChrome()
        loadCurrent()
        maybeLoadSwipeMore()
        return true
    }

    /** 手指拖动：视频页、文案、右栏作为一页整体跟手，下一/上一部封面从上下补位。 */
    private fun applySwipeDrag(dy: Float) {
        if (!swipeMode || swipeSettling || swipeTransitioning) return
        val canNext = swipeCards.size > 1
        val canPrev = swipeIndex > 0
        setSwipeOffset(
            SwipePager.dragWithEdgeResistance(dy, canNext, canPrev, SWIPE_EDGE_RESISTANCE),
        )
        if (dy < 0f) maybeLoadSwipeMore()
    }

    private fun setSwipeOffset(dy: Float) {
        val h = binding.playerRoot.height.toFloat().coerceAtLeast(1f)
        binding.playerView.translationY = dy
        binding.ijkTexture.translationY = dy
        binding.danmakuOverlay.translationY = dy
        binding.swipeChrome.translationY = dy
        // 封面顶屏时也跟手：视频没起播前拖的是一张封面，不该定住不动
        binding.swipeCoverLayer.translationY = dy
        // 两张封面页常在屏幕外就位，按同一位移公式跟着走，落位时不会跳
        binding.swipeNextCard.translationY = h + dy
        binding.swipePrevCard.translationY = -h + dy
    }

    /**
     * 抬手判定：过 16% 屏高或快速轻扫即翻页，否则回弹到当前页。
     * 到位后先用目标封面盖住整屏，再归零位移并切剧，观感上是「下一页已经在那儿」。
     */
    private fun settleSwipe(dy: Float, gestureMs: Long) {
        if (!swipeMode || swipeSettling) return
        val h = binding.playerRoot.height.toFloat().coerceAtLeast(1f)
        val direction = SwipePager.decide(
            dy = dy,
            heightPx = binding.playerRoot.height,
            gestureMs = gestureMs,
            touchSlop = touchSlop,
            canNext = swipeCards.size > 1,
            canPrev = swipeIndex > 0,
        )
        if (direction == SwipePager.Direction.NONE) {
            animateSwipeOffset(dy, 0f) {}
            return
        }
        val commitNext = direction == SwipePager.Direction.NEXT
        val dir = if (commitNext) -1f else 1f
        animateSwipeOffset(dy, dir * h) {
            val target = if (commitNext) {
                SwipeQueue.nextIndex(swipeIndex, swipeCards.size)
            } else {
                SwipeQueue.previousIndex(swipeIndex, swipeCards.size)
            }
            val card = swipeCards.getOrNull(target)
            showSwipeCover(card)
            renderSwipeChrome(card, card?.title.orEmpty())
            setSwipeOffset(0f)
            updateNeighborCards()
            swipeTo(target)
        }
    }

    private fun animateSwipeOffset(from: Float, to: Float, onEnd: () -> Unit) {
        swipeAnimator?.cancel()
        // 动画期间锁住新手势：否则回弹到一半再拖会从错位的位移继续算
        swipeSettling = true
        val animator = ValueAnimator.ofFloat(from, to)
        animator.duration = SWIPE_SETTLE_MS
        animator.interpolator = DecelerateInterpolator(1.6f)
        animator.addUpdateListener { setSwipeOffset(it.animatedValue as Float) }
        animator.addListener(object : AnimatorListenerAdapter() {
            private var cancelled = false
            override fun onAnimationCancel(animation: Animator) {
                cancelled = true
            }

            override fun onAnimationEnd(animation: Animator) {
                if (swipeAnimator === animation) swipeAnimator = null
                swipeSettling = false
                if (!cancelled) onEnd()
            }
        })
        swipeAnimator = animator
        animator.start()
    }

    /** 上滑：下一部（末部循环回首部）。 */
    private fun swipeNext() {
        if (!swipeMode) return
        swipeTo(SwipeQueue.nextIndex(swipeIndex, swipeSeriesIds.size))
    }

    /** 下滑：上一部（首部停住）。 */
    private fun swipePrevious() {
        if (!swipeMode) return
        swipeTo(SwipeQueue.previousIndex(swipeIndex, swipeSeriesIds.size))
    }

    /** 播完当前集：集数定时先结算；未要求停止时走原刷剧/选集/跨季逻辑。 */
    private fun onEpisodeCompleted() {
        saveProgress(force = true)
        if (playbackTimer.episodeEnabled) {
            val transition = playbackTimer.onEpisodeFinished()
            playbackTimer = transition.timer
            if (transition.stop) {
                stopPlaybackByTimer(R.string.timer_episodes_up_toast, save = false)
                return
            }
            updateTimerUi()
        }
        if (swipeMode) {
            learnSwipeTaste(seriesId, currentSwipeTags(), SwipeTaste.WEIGHT_FINISH)
            swipeNext()
        } else if (episodeIndex < episodeIds.lastIndex) {
            switchEpisode(episodeIndex + 1)
        } else {
            finishSeasonOrStop()
        }
    }

    /**
     * 「看全剧」：退出刷剧模式，把当前部按普通连播方式重开（拉全部集、从首集起播）。
     * 保留 seriesId，清掉刷剧 UI 与手势分支，回到标准播放器。
     */
    private fun exitSwipeToFullSeries() {
        if (!swipeMode) return
        cancelSwipeTapPending()
        learnSwipeTaste(seriesId, currentSwipeTags(), SwipeTaste.WEIGHT_WATCH_FULL)
        swipeAnimator?.cancel()
        setSwipeChromeVisible(false)
        hideSwipeCover()
        binding.swipeNextCard.visibility = View.GONE
        binding.swipePrevCard.visibility = View.GONE
        setSwipeOffset(0f)
        swipeMode = false
        swipeSeriesIds = emptyList()
        // 还原用户原画面比例，并把画面从铺满裁切切回去
        swipeSavedResizeMode?.let { resizeMode = it }
        swipeSavedResizeMode = null
        applyVideoTransform()
        swipeCards = emptyList()
        binding.watchFullButton.visibility = View.GONE
        binding.episodesButton.visibility = View.VISIBLE
        binding.commentsButton.visibility = View.VISIBLE
        binding.cacheButton.visibility = View.VISIBLE
        // 恢复用户设置下的选集轮盘（刷剧期间被禁用）
        episodeWheelEnabled = episodeWheelPref
        episodeWheelRef?.setEnabled(episodeWheelPref)
        episodeWheelScrollBridge?.setEnabled(episodeWheelPref)
        saveProgress(force = true)
        releasePlayer(save = false)
        syncPlaybackPower()
        seasonGeneration++
        seasonJob?.cancel()
        seasonJob = lifecycleScope.launch {
            val detail = runCatching { repo.detail(seriesId) }.getOrNull()
            if (detail == null) {
                Toast.makeText(
                    this@PlayerActivity, R.string.swipe_load_failed, Toast.LENGTH_SHORT,
                ).show()
                return@launch
            }
            seriesTitle = detail.series.title
            cover = detail.series.cover
            episodeIds = detail.episodes.map { it.id }
            episodeNumbers = detail.episodes.map { it.number }
            episodeIndex = 0
            startPositionMs = 0L
            seasonPrepared = false
            nextSeasonWork = null
            resetPlaybackRecoveryState()
            resetDanmakuForEpisode()
            refreshEpisodePicker()
            updatePlayPause()
            loadCurrent()
        }
    }

    private fun updateSeekUi() {
        if (!hasActiveEngine()) return
        if (userSeeking || scrubTarget != null) return
        val duration = activeDuration().takeIf { it > 0 } ?: 0L
        val position = activePosition()
        if (duration > 0) {
            val progress = ((position * 1000) / duration).toInt().coerceIn(0, 1000)
            binding.seekBar.progress = progress
            binding.miniProgress.progress = progress
            val buffered = player?.bufferedPosition?.coerceAtLeast(0L) ?: position
            val secondary = ((buffered * 1000) / duration).toInt().coerceIn(0, 1000)
            binding.seekBar.secondaryProgress = secondary
            binding.miniProgress.secondaryProgress = secondary
            binding.timeTotal.text = formatTime(duration)
        } else {
            // 时长未知时复位进度条，避免拖动过的 thumb 停在错误位置且永久不回弹
            binding.seekBar.progress = 0
            binding.seekBar.secondaryProgress = 0
            binding.miniProgress.progress = 0
            binding.miniProgress.secondaryProgress = 0
            binding.timeTotal.text = "--:--"
            if (!loggedUnknownDuration) {
                loggedUnknownDuration = true
                PlayerDiagLog.w(
                    "playback duration unknown engine=${if (ijkEngine != null) "ijk" else "media3"} " +
                        "position=$position codec=${activeStreamInfo?.codec.orEmpty()} " +
                        "probe=${if (durationProbeJob?.isActive == true) "pending" else "done"}",
                )
            }
        }
        binding.timeCurrent.text = formatTime(position)
        // IJK 无 isPlaying 回调：进度循环顺带校正播放键，避免偶发不同步
        if (ijkEngine != null && controlsVisible) updatePlayPause()
    }

    private fun formatTime(ms: Long): String {
        val totalSec = (ms / 1000).coerceAtLeast(0)
        val m = totalSec / 60
        val s = totalSec % 60
        return "%d:%02d".format(m, s)
    }

    private fun showGestureHint(text: String, autoHide: Boolean = true, durationMs: Long = 700L) {
        if (gestureMode == GestureMode.BOOST && autoHide) return
        hintJob?.cancel()
        binding.gestureHint.text = text
        binding.gestureHint.visibility = View.VISIBLE
        if (!autoHide) return
        hintJob = lifecycleScope.launch {
            delay(durationMs)
            binding.gestureHint.visibility = View.GONE
        }
    }

    private fun hideGestureHint() {
        hintJob?.cancel()
        binding.gestureHint.visibility = View.GONE
    }

    private var lastHistoryWriteMs = 0L

    /**
     * @param blocking 同步落本地库。返回下层页时 onResume 早于本页 onStop，
     * 必须在 onPause 阻塞写完，否则详情/历史会读到旧进度。
     */
    private fun saveProgress(force: Boolean = false, blocking: Boolean = false) {
        if (!hasActiveEngine()) return
        val episodeId = episodeIds.getOrNull(episodeIndex) ?: return
        val episodeNumber = episodeNumbers.getOrNull(episodeIndex) ?: (episodeIndex + 1)
        val now = System.currentTimeMillis()
        if (!force && now - lastHistoryWriteMs < 5_000L) return
        lastHistoryWriteMs = now
        val position = activePosition()
        val duration = activeDuration()
        val write: suspend () -> Unit = {
            repo.saveProgress(
                seriesId = seriesId,
                seriesTitle = seriesTitle,
                cover = cover,
                episodeId = episodeId,
                episodeNumber = episodeNumber,
                positionMs = position,
                durationMs = duration,
                source = source,
                episodeCount = episodeIds.size,
                forceCloudSync = force,
            )
        }
        if (blocking) {
            runBlocking {
                runCatching { write() }
            }
        } else {
            lifecycleScope.launch {
                runCatching { write() }
            }
        }
    }

    private fun isWifi(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private fun releasePlayer(save: Boolean = true) {
        cancelGesture()
        progressJob?.cancel()
        danmakuDrawJob?.cancel()
        bvc2PrepareWatch?.cancel()
        firstFrameWatchJob?.cancel()
        stallWatchJob?.cancel()
        if (save) saveProgress(force = true)
        decodedVideoQuality = 0
        binding.playerView.player = null
        val exo = player
        player = null
        exo?.release()
        val ijk = ijkEngine
        ijkEngine = null
        if (ijk != null) {
            // IJK 引擎拥有并关闭 RemoteVideo
            ijk.release()
            remoteVideo = null
        } else {
            remoteVideo?.close()
            remoteVideo = null
        }
        // 清掉 IJK 矩阵；Media3 缩放由 applyVideoTransform 维持
        binding.ijkTexture.setTransform(android.graphics.Matrix())
        applyVideoTransform()
    }

    override fun onStart() {
        super.onStart()
        playerForeground = true
        lifecycleScope.launch {
            screenOffContinue = settings.screenOffContinueNow()
            powerController.setContinueEnabled(screenOffContinue)
            syncPlaybackPower()
        }
        syncPlaybackPower()
    }

    override fun onPause() {
        // 下层 Activity.onResume 早于本页 onStop；此处同步落盘，详情/历史才能读到最新进度。
        saveProgress(force = true, blocking = true)
        super.onPause()
    }

    override fun onStop() {
        val continuePlay = ScreenOffPlaybackPolicy.shouldContinueWhenStopping(
            continueEnabled = screenOffContinue,
            isFinishing = isFinishing,
            isActivelyPlaying = isActivelyPlaying(),
        )
        playerForeground = false
        cancelGesture()
        if (continuePlay) {
            // 息屏续听：不停播、不取消取流；清亮屏锁、持有 PARTIAL_WAKE_LOCK
            saveProgress(force = true)
            syncPlaybackPower()
            PlayerDiagLog.i("screen-off continue playing")
        } else {
            // 默认省电：熄屏/退后台暂停；作废进行中的取流
            playGeneration++
            playJob?.cancel()
            playJob = null
            pauseActive()
            saveProgress(force = true)
            // 退后台取消未完成跨季与预取
            seasonGeneration++
            seasonJob?.cancel()
            prefetchJob?.cancel()
            nextPrefetch.clear()
            remoteVideoPrefetch.clear()
            hideFrameCover()
            swipePrefetchGeneration++
            swipePrefetchJob?.cancel()
            swipeDetailCache.clear()
            if (loadingPhaseOverride == PlayerLoadingPolicy.Phase.NEXT_SEASON) {
                setLoadingIndicator(visible = false, immediate = true)
            }
            syncPlaybackPower()
        }
        super.onStop()
    }

    override fun onDestroy() {
        playerForeground = false
        cancelLongPressArm()
        playGeneration++
        playJob?.cancel()
        hideControlsJob?.cancel()
        hideUnlockJob?.cancel()
        hintJob?.cancel()
        timerTickJob?.cancel()
        timerTickJob = null
        seasonJob?.cancel()
        prefetchJob?.cancel()
        nextPrefetch.clear()
        remoteVideoPrefetch.clear()
        frameCoverHideJob?.cancel()
        frameCoverActive = false
        swipePrefetchGeneration++
        swipePrefetchJob?.cancel()
        swipeDetailCache.clear()
        swipeFeedJob?.cancel()
        swipeMoreJob?.cancel()
        swipeFillJob?.cancel()
        swipeAnimator?.cancel()
        cancelSwipeTapPending()
        swipeAnimator = null
        loadingShowJob?.cancel()
        loadingProlongedJob?.cancel()
        if (::powerController.isInitialized) powerController.release()
        releasePlayer()
        super.onDestroy()
    }

    companion object {
        private const val MAX_SOURCE_REFRESH_RETRIES = 2
        private const val SOURCE_REFRESH_DELAY_MS = 350L
        private var bvc2PreparedOnce = false
        private const val BVC2_FIRST_FRAME_TIMEOUT_MS = 10_000L
        private const val HEAVY_SOFT_FIRST_FRAME_TIMEOUT_MS = 8_000L
        private const val WHEEL_LOG_TAG = "HgwWheelScroll"
        private const val EPISODE_WHEEL_DEBOUNCE_MS = 500L
        /** 本集播过这个比例后才预取下一集，避免起播即抢带宽。 */
        private const val NEXT_PREFETCH_AFTER_RATIO = 0.5f

        private const val TAG = PlayerDiagLog.TAG
        /** 锁定后小解锁钮自动隐藏（与普通控件栏相近）。 */
        private const val UNLOCK_CHIP_AUTO_HIDE_MS = 3_200L
        /** 长按临时加速倍率（松手恢复用户倍速）。 */
        private const val LONG_PRESS_BOOST_SPEED = 2.0f
        private const val STATE_LANDSCAPE = "landscape_preferred"
        private const val STATE_SWIPE_INDEX = "swipe_index"
        private const val STATE_SWIPE_PAGE = "swipe_page"
        private const val STATE_SWIPE_OFFSET = "swipe_offset"
        private const val STATE_SWIPE_SESSION = "swipe_session"
        private const val STATE_SWIPE_HAS_MORE = "swipe_has_more"
        private const val DEFAULT_TIMER_MINUTES = 30
        private const val TIMER_TICK_MS = 500L
        private const val TIMER_STOP_HINT_MS = 2_400L
        private const val STATE_TIMER_DEADLINE = "timer_deadline"
        private const val STATE_TIMER_EPISODES = "timer_episodes"
        private const val STATE_TIMER_EDIT_MINUTES = "timer_edit_minutes"
        private const val STATE_TIMER_EDIT_EPISODES = "timer_edit_episodes"
        private const val SWIPE_SETTLE_MS = 240L
        /** 首/末部继续拉时的阻尼，给出"到头了"的手感。 */
        private const val SWIPE_EDGE_RESISTANCE = 0.26f
        /** 简介超过这个长度才给「展开」。 */
        private const val SWIPE_DESC_COLLAPSED = 42
        /** 封面兜底：9s 还没首帧就收起遮罩，让错误提示露出来。 */
        private const val SWIPE_COVER_TIMEOUT_MS = 9_000L
        /** 普通连播切帧遮罩：这一时间内首帧还没来就收起，避免永久盖住错误提示。 */
        private const val FRAME_COVER_TIMEOUT_MS = 5_000L
        /** 抓帧降采样后的最大边长，控制内存/拷贝开销。 */
        private const val FRAME_COVER_MAX_EDGE = 320
        /** 视频头预热拉取的首包字节数（RemoteVideo.warm 接受 256KB..4MB）。 */
        private const val REMOTE_HEAD_WARM_BYTES = 512 * 1024
        /** 剩余不到这么多部就开始补页，滑到尾部时新卡已在。 */
        private const val SWIPE_PREFETCH_REMAIN = 4
        /** 后台加深的目标深度：够刷很久，又不至于一次拉太多页。 */
        private const val SWIPE_TARGET_DEPTH = 36
        /** 起播时最多往后试几部（缓存里的剧可能已下线）。 */
        private const val SWIPE_FIRST_TRIES = 3
        /** 后台加深最多再翻几页。 */
        private const val SWIPE_FILL_PAGES = 4
        /** 换一批时，第一页老面孔太多最多再沿游标翻几页凑新。 */
        private const val SWIPE_REFRESH_RECALL_PAGES = 3
        /** 停留超过 20s 视作真看了，给一点弱正反馈；快速划走不扣分。 */
        private const val SWIPE_DWELL_MS = 20_000L
        private const val SWIPE_DWELL_WEIGHT = 0.4f

        const val EXTRA_SERIES_ID = "series_id"
        const val EXTRA_SERIES_TITLE = "series_title"
        const val EXTRA_COVER = "cover"
        const val EXTRA_SOURCE = "source"
        const val EXTRA_EPISODE_ID = "episode_id"
        const val EXTRA_EPISODE_NUMBER = "episode_number"
        const val EXTRA_EPISODE_IDS = "episode_ids"
        const val EXTRA_EPISODE_NUMBERS = "episode_numbers"
        const val EXTRA_START_POSITION_MS = "start_position_ms"
        const val EXTRA_OFFLINE_ONLY = "offline_only"
        /** 刷剧模式开关：整部剧单沉浸式上下滑切换。 */
        const val EXTRA_SWIPE_MODE = "swipe_mode"
        /** 刷剧剧单：seriesId 列表（配合 EXTRA_SWIPE_MODE）。 */
        const val EXTRA_SWIPE_SERIES_IDS = "swipe_series_ids"
        /** 刷剧卡片元数据：与 ids 同序，滑动时下一部封面/标题直接可画。 */
        const val EXTRA_SWIPE_TITLES = "swipe_titles"
        const val EXTRA_SWIPE_COVERS = "swipe_covers"
        const val EXTRA_SWIPE_DESCRIPTIONS = "swipe_descriptions"
        const val EXTRA_SWIPE_HEATS = "swipe_heats"
        const val EXTRA_SWIPE_EPISODE_COUNTS = "swipe_episode_counts"
        const val EXTRA_SWIPE_COLLECT_COUNTS = "swipe_collect_counts"
        const val EXTRA_SWIPE_DIGG_COUNTS = "swipe_digg_counts"
        /** 题材标签：每张卡的多个 tag 用 \u0001 连接，供本机口味模型使用。 */
        const val EXTRA_SWIPE_TAGS = "swipe_tags"
        /** 续页游标：入口已拉过多页时，把「下一站在哪」一并带进来。 */
        const val EXTRA_SWIPE_FEED_PAGE = "swipe_feed_page"
        const val EXTRA_SWIPE_FEED_OFFSET = "swipe_feed_offset"
        const val EXTRA_SWIPE_FEED_SESSION = "swipe_feed_session"
        const val EXTRA_SWIPE_FEED_HAS_MORE = "swipe_feed_has_more"
        const val EXTRA_SWIPE_FEED_TAB = "swipe_feed_tab"
        /** 这次剧单来自首页缓存：进播放器后先拉一次最新首页替换。 */
        const val EXTRA_SWIPE_FEED_FROM_CACHE = "swipe_feed_from_cache"
        /** 点「不感兴趣」后，最多试几部能起播的（连续下架时一路跳过）。 */
        private const val SWIPE_DISMISS_TRIES = 3

        /** 「不感兴趣」后撤销条停留时长。 */
        private const val SWIPE_UNDO_MS = 5_000L

        /** 剧单来自登录账号的推荐流：服务端已按画像个性化。 */
        const val EXTRA_SWIPE_PERSONALIZED = "swipe_personalized"
        /** 设置里关掉了个性化推荐：播放器保持服务端原序、不学习口味。 */
        const val EXTRA_SWIPE_TASTE_OFF = "swipe_taste_off"
        /** DEBUG：启动后自动打开评论 sheet（仅 BuildConfig.DEBUG）。 */
        const val EXTRA_DEBUG_OPEN_COMMENTS = "debug_open_comments"
        /** DEBUG：评论加载后自动打开首张附图/贴纸全屏（仅 BuildConfig.DEBUG）。 */
        const val EXTRA_DEBUG_OPEN_COMMENT_IMAGE = "debug_open_comment_image"

        /** Media3 起播前最多等待 moov 时长探测的时间，避免 hint 晚于 seekMap 回调。 */
        private const val PROBE_WAIT_MS = 250L

        private val mediaHttp: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

}
