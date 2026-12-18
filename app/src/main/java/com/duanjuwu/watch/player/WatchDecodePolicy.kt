package com.duanjuwu.watch.player

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import java.util.Locale

/**
 * 手表 / 展讯·联发低配 SoC 上的解码策略：
 * - 按设备能力分档（[PlaybackTier]）：HIGH（已验证可硬解）/ MID（未知，先硬解快速回退）/
 *   SOFT（硬解不可靠但 CPU 足够，默认软解且不激进丢帧）/ FRAGILE（精确硬件指纹命中的已验证问题平台，软解+轻量丢帧兜底）
 * - 「手表形态」不再一票判软解：只影响首帧超时与默认清晰度上限，避免强芯片手表被误伤
 * - 黑屏二段回退：仅保留软件 MediaCodec（排除硬解）
 * - 清晰度选择侧再强偏 AVC，避免 HEVC 硬解黑屏
 */
object WatchDecodePolicy {
    private const val WATCH_MAX_SHORT_SIDE_PX = 480
    private const val WATCH_MAX_LONG_SIDE_PX = 640

    /** 脆弱 SoC / 低内存默认清晰度上限（≤480p；短播不偷偷压到 360）。 */
    const val FRAGILE_DEFAULT_MAX_QUALITY = 480

    /** 低内存阈值（MB）；CD12 Max / UWS6152 实测 memClass=192。 */
    const val LOW_MEM_CLASS_MB = 192

    /** 软解久播卡顿后，会话内一次性降一档的目标（480→360）；不改用户设置。 */
    const val SOFT_LAG_STEP_DOWN_QUALITY = 360

    /** 软解连续播放多久后，若再遇久卡才允许会话内降一档（毫秒）。 */
    const val SOFT_LAG_STEP_DOWN_AFTER_MS = 3 * 60_000L

    /** 已验证可硬解的高性能平台标识（当前暂无实测通过的型号，保留以便后续按实测加入）。 */
    private val HIGH_TIER_MARKERS = emptyList<String>()

    /**
     * W527 家族：CPU 足够（A75+A55）但真机硬解不可靠（CD56 Max 实测 Media3 硬解无首帧 →
     * 弹「画面异常，正在切换兼容解码…」）。因此默认软解，但不开启 skip_frame=8 等激进丢帧，
     * 只保留 IJK 普通 framedrop=4。
     */
    private val SOFT_TIER_MARKERS = listOf(
        "w527", // 展锐 12nm 穿戴平台名
        "cd56", // 超戴 CD56 Max 等 W527 机型（Build 字段不含 w527 字样时靠型号兜底）
        "cd55", // 超戴 CD55 Max（同 W527 平台）
    )

    /**
     * 已验证问题平台的具体硬件指纹（平台代号级别）。
     *
     * 不再用 `unisoc` / `spreadtrum` / `sprd` 这类家族/品牌词：它们会把同品牌新芯片
     * 一并拖进 fragile。未知展锐/其他新平台落 [PlaybackTier.MID]，先走硬解 + 失败快速回退。
     */
    private val FRAGILE_SOC_MARKERS = listOf(
        "ums",
        "uws", // CD12 Max / UWS6152（paste kzty6）
        "sc98",
        "sc77",
        "sp7731",
        "sp9832",
        "cd12",
    )

    enum class VideoCodecMode {
        /** 系统默认顺序 */
        Default,

        /** 软件实现排前，硬解仍可作 fallback */
        SoftwareFirst,

        /** 仅软件实现；无软解时才退回原列表 */
        SoftwareOnly,
    }

    /**
     * 默认是否优先软解。
     *
     * - [PlaybackTier.HIGH]：否（已验证硬解可用，即使低内存/手表形态也不回软解）
     * - [PlaybackTier.SOFT]：是（硬解不可靠但 CPU 足够，软解但不激进丢帧）
     * - [PlaybackTier.FRAGILE]：是（已验证问题平台，软解兜底）
     * - [PlaybackTier.MID]：仅低内存（memoryClass ≤ [LOW_MEM_CLASS_MB]）时软解
     *
     * 手表形态（[isWatchLike]）不再一票决定软解，只影响首帧超时与默认清晰度上限。
     */
    fun shouldPreferSoftwareDecode(context: Context): Boolean =
        shouldPreferSoftwareDecode(playbackTier(), memoryClassMb(context))

    fun shouldPreferSoftwareDecode(tier: PlaybackTier, memClassMb: Int): Boolean = when (tier) {
        PlaybackTier.HIGH -> false
        PlaybackTier.SOFT -> true
        PlaybackTier.FRAGILE -> true
        PlaybackTier.MID -> memClassMb in 1..LOW_MEM_CLASS_MB
    }

    /** 首帧超时：FRAGILE 更短尽快切 AVC；SOFT 软解留 4s；未知手表 4s 加速自愈。 */
    fun firstFrameTimeoutMs(context: Context): Long =
        firstFrameTimeoutMs(playbackTier(), isWatchLike(context))

    fun firstFrameTimeoutMs(tier: PlaybackTier, watchLike: Boolean): Long = when (tier) {
        PlaybackTier.FRAGILE -> 3_500L
        PlaybackTier.SOFT -> 4_000L
        PlaybackTier.HIGH -> 5_000L
        PlaybackTier.MID -> if (watchLike) 4_000L else 5_000L
    }

    /**
     * 0.4.6：停止因 Unisoc/手表 alone 永久禁 HEVC。
     * 同机其它 IJK+FFmpeg 客户端可播，说明根因是内核差，不是「永远不能碰 HEVC」。
     * 黑屏回退仍可阶段性 avcOnly；选流默认 preferAvc。
     */
    @Suppress("UNUSED_PARAMETER")
    fun shouldForceAvcOnlyInitially(
        kernel: PlayerKernel = PlayerKernel.MEDIA3,
    ): Boolean {
        // 保留参数便于调用点显式声明当前内核；当前策略：初始均不永久禁 HEVC
        return false
    }

    @Deprecated("Use shouldForceAvcOnlyInitially(kernel)")
    @Suppress("UNUSED_PARAMETER", "DEPRECATION")
    fun shouldForceAvcOnlyInitially(context: Context): Boolean =
        shouldForceAvcOnlyInitially(PlayerKernel.MEDIA3)

    fun resolveKernel(context: Context, preference: PlayerKernel): PlayerKernel {
        val resolved = when (preference) {
            PlayerKernel.MEDIA3 -> PlayerKernel.MEDIA3
            PlayerKernel.IJK -> PlayerKernel.IJK
            PlayerKernel.AUTO ->
                if (shouldPreferSoftwareDecode(context)) PlayerKernel.IJK else PlayerKernel.MEDIA3
        }
        if (resolved == PlayerKernel.IJK && !IjkPlayerEngine.isAbiSupported()) {
            return PlayerKernel.MEDIA3
        }
        return resolved
    }

    fun resolveSoftDecode(context: Context, preference: DecodePath): Boolean {
        return when (preference) {
            DecodePath.HARDWARE -> false
            DecodePath.SOFTWARE -> true
            DecodePath.AUTO -> shouldPreferSoftwareDecode(context)
        }
    }

    /**
     * 有效清晰度上限：尊重用户设置（默认仍为 ≤480p）。
     * fragile 低内存机不再静默钳到 480——高于默认档须经 UI 知情确认后再写入设置；
     * 未确认时设置保持默认；自动选流靠 [allowAboveCapEscalation]=false 禁止静默越级。
     * 软解 HEVC 久播卡顿仍由会话内降档（→360）。选流仍 preferAvc。
     */
    @Suppress("UNUSED_PARAMETER")
    fun effectiveMaxQuality(
        context: Context,
        userMaxQuality: Int,
        softDecode: Boolean = true,
    ): Int =
        effectiveMaxQuality(
            userMaxQuality = userMaxQuality,
            fragileSoc = isFragileSoc(),
            memClassMb = memoryClassMb(context),
        )

    @Suppress("UNUSED_PARAMETER")
    fun effectiveMaxQuality(
        userMaxQuality: Int,
        fragileSoc: Boolean,
        memClassMb: Int,
    ): Int = userMaxQuality.coerceIn(240, 1080)

    /**
     * 播放选流有效上限：软解降档优先。其余情况下，本集可按知情确认临时抬高上限。
     */
    fun playbackMaxQuality(
        userMaxQuality: Int,
        episodeInformedMax: Int? = null,
        sessionSoftCap: Int? = null,
    ): Int {
        val user = userMaxQuality.coerceIn(240, 1080)
        if (sessionSoftCap != null) return minOf(user, sessionSoftCap.coerceIn(240, 1080))
        val informed = episodeInformedMax?.coerceIn(240, 1080) ?: return user
        return maxOf(user, informed)
    }

    /**
     * fragile 低内存：用户要点选高于默认 480 时，先弹短确认（继续后才写入设置）。
     * 同档重选 / ≤480 / 非该类机 → 不弹。
     */
    fun needsAboveCapConfirm(
        context: Context,
        requestedQuality: Int,
    ): Boolean =
        needsAboveCapConfirm(
            requestedQuality = requestedQuality,
            fragileSoc = isFragileSoc(),
            memClassMb = memoryClassMb(context),
        )

    fun needsAboveCapConfirm(
        requestedQuality: Int,
        fragileSoc: Boolean,
        memClassMb: Int,
    ): Boolean {
        val quality = requestedQuality.coerceIn(240, 1080)
        if (quality <= FRAGILE_DEFAULT_MAX_QUALITY) return false
        if (!fragileSoc) return false
        return memClassMb in 1..LOW_MEM_CLASS_MB
    }

    /**
     * 自动选流是否允许越过用户有效上限。
     *
     * 恒为 false：用户上限是硬顶。低档全 bytevc2 DROP、仅剩 1080 时不得默默选
     * 「1080p（兼容）」；硬解偏好 / 非 fragile 同样禁止，避免先越级再回落软解。
     * 需要更高档时：设置或播放器面板经 [needsAboveCapConfirm] 知情写入更高上限，
     * 或仅有更高档时由 UI 弹窗知情后再抬 cap（见 PlayerActivity）。
     */
    @Suppress("UNUSED_PARAMETER")
    fun allowAboveCapEscalation(
        softDecode: Boolean,
        fragileSoc: Boolean = isFragileSoc(),
        effectiveMaxQuality: Int,
    ): Boolean = false

    /** IJK 软解在脆弱 SoC / 低内存 MID 上减轻解码/缓冲压力（丢帧；不砍默认清晰度）；SOFT/HIGH 不主动丢帧。 */
    fun preferLightIjkSoftLoad(context: Context, softDecode: Boolean): Boolean =
        preferLightIjkSoftLoad(playbackTier(), softDecode, memoryClassMb(context))

    fun preferLightIjkSoftLoad(
        tier: PlaybackTier,
        softDecode: Boolean,
        memClassMb: Int,
    ): Boolean =
        softDecode && when (tier) {
            PlaybackTier.FRAGILE -> true
            PlaybackTier.MID -> memClassMb in 1..LOW_MEM_CLASS_MB
            PlaybackTier.SOFT, PlaybackTier.HIGH -> false
        }

    /**
     * 设备播放分档：
     * - [HIGH]：已验证可硬解的高性能平台（当前暂无实测通过型号）
     *   → 默认硬解 + AVC 优先 + 不丢帧 + 首帧超时 5s
     * - [MID]：未知/通用平台（含未收录的新平台）
     *   → 默认硬解，失败先同档软解重试再降档（[shouldRetryDecodeBeforeFailover]）；
     *     仅低内存（≤192MB）落回软解；手表形态首帧超时 4s 加速自愈
     * - [SOFT]：W527 家族（`w527` / `cd56` / `cd55`，如 CD56 Max）
     *   → CPU 足够但真机硬解不可靠：默认 IJK 软解，**不开启 `skip_frame=8` 激进丢帧**（仅普通 `framedrop=4`）
     * - [FRAGILE]：精确硬件指纹命中的已验证问题平台（老展锐 W377E / 8541E / UWS6152 / CD12 等）
     *   → 继续软解 + 轻量丢帧的「硬扛」策略
     */
    enum class PlaybackTier { HIGH, MID, SOFT, FRAGILE }

    fun playbackTier(
        manufacturer: String = Build.MANUFACTURER.orEmpty(),
        brand: String = Build.BRAND.orEmpty(),
        hardware: String = Build.HARDWARE.orEmpty(),
        board: String = Build.BOARD.orEmpty(),
        model: String = Build.MODEL.orEmpty(),
        device: String = Build.DEVICE.orEmpty(),
        product: String = Build.PRODUCT.orEmpty(),
        socModel: String = socModelOrEmpty(),
    ): PlaybackTier {
        val id = listOf(manufacturer, brand, hardware, board, model, device, product, socModel)
            .joinToString(" ")
            .lowercase(Locale.US)
        // 先判白名单：同机 manufacturer/brand/hardware 常仍含老平台字样，需先于 fragile 匹配。
        if (HIGH_TIER_MARKERS.any { it in id }) return PlaybackTier.HIGH
        if (SOFT_TIER_MARKERS.any { it in id }) return PlaybackTier.SOFT
        return if (FRAGILE_SOC_MARKERS.any { it in id }) {
            PlaybackTier.FRAGILE
        } else {
            PlaybackTier.MID
        }
    }

    fun isFragileSoc(
        manufacturer: String = Build.MANUFACTURER.orEmpty(),
        brand: String = Build.BRAND.orEmpty(),
        hardware: String = Build.HARDWARE.orEmpty(),
        board: String = Build.BOARD.orEmpty(),
        model: String = Build.MODEL.orEmpty(),
        device: String = Build.DEVICE.orEmpty(),
        product: String = Build.PRODUCT.orEmpty(),
        socModel: String = socModelOrEmpty(),
    ): Boolean =
        playbackTier(
            manufacturer, brand, hardware, board, model, device, product, socModel,
        ) == PlaybackTier.FRAGILE

    /**
     * 硬解失败（解码错误 / 首帧超时 / 解码器为空）时：先在同清晰度、同流上切软解重试，
     * 再考虑走清晰度阶梯降档切流。避免像 W527 这样本可硬解的设备一次失败就被切到 360p。
     */
    fun shouldRetryDecodeBeforeFailover(
        reason: String,
        softDecode: Boolean,
        recoveryStage: Int,
    ): Boolean {
        if (softDecode) return false
        if (recoveryStage > 0) return false
        return reason == "decode_error" ||
            reason == "first_frame_timeout" ||
            reason == "null_video_decoder"
    }

    private fun socModelOrEmpty(): String {
        if (Build.VERSION.SDK_INT < 31) return ""
        @Suppress("NewApi")
        return Build.SOC_MODEL.orEmpty()
    }

    fun isWatchLike(context: Context): Boolean {
        val pm = context.packageManager
        if (pm.hasSystemFeature(PackageManager.FEATURE_WATCH)) return true
        val metrics = context.resources.displayMetrics
        return isWatchLike(
            Build.MODEL,
            Build.BRAND,
            Build.MANUFACTURER,
            Build.PRODUCT,
            metrics.widthPixels,
            metrics.heightPixels,
        )
    }

    fun isWatchLike(
        model: String?,
        brand: String?,
        manufacturer: String?,
        product: String?,
        widthPixels: Int,
        heightPixels: Int,
    ): Boolean {
        val identity = listOf(model, brand, manufacturer, product)
            .joinToString(" ") { it.orEmpty() }
            .lowercase(Locale.US)
        if (
            "watch" in identity ||
            "smartwatch" in identity ||
            "wear" in identity ||
            "aqsh" in identity ||
            "dove_evb" in identity ||
            "cd12" in identity
        ) {
            return true
        }
        if (widthPixels <= 0 || heightPixels <= 0) return false
        val shortSide = minOf(widthPixels, heightPixels)
        val longSide = maxOf(widthPixels, heightPixels)
        return shortSide <= WATCH_MAX_SHORT_SIDE_PX && longSide <= WATCH_MAX_LONG_SIDE_PX
    }

    @OptIn(UnstableApi::class)
    fun renderersFactory(context: Context, mode: VideoCodecMode): DefaultRenderersFactory {
        val factory = DefaultRenderersFactory(context.applicationContext)
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
        when (mode) {
            VideoCodecMode.Default -> Unit
            VideoCodecMode.SoftwareFirst ->
                factory.setMediaCodecSelector(softwareFirstVideoSelector())
            VideoCodecMode.SoftwareOnly ->
                factory.setMediaCodecSelector(softwareOnlyVideoSelector())
        }
        return factory
    }

    /** 兼容旧调用：preferSoftware → SoftwareFirst。 */
    @OptIn(UnstableApi::class)
    fun renderersFactory(context: Context, preferSoftwareVideo: Boolean): DefaultRenderersFactory =
        renderersFactory(
            context,
            if (preferSoftwareVideo) VideoCodecMode.SoftwareFirst else VideoCodecMode.Default,
        )

    @OptIn(UnstableApi::class)
    fun softwareFirstVideoSelector(): MediaCodecSelector =
        MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
            val infos = MediaCodecUtil.getDecoderInfos(
                mimeType,
                requiresSecureDecoder,
                requiresTunnelingDecoder,
            )
            if (!MimeTypes.isVideo(mimeType) || infos.size <= 1) {
                return@MediaCodecSelector infos
            }
            infos.sortedWith(
                compareByDescending<androidx.media3.exoplayer.mediacodec.MediaCodecInfo> {
                    softwareRank(it)
                }.thenBy { it.name },
            )
        }

    /**
     * 排除硬解：黑屏二段回退用。若过滤后为空则回退原列表，避免完全无法播。
     */
    @OptIn(UnstableApi::class)
    fun softwareOnlyVideoSelector(): MediaCodecSelector =
        MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
            val infos = MediaCodecUtil.getDecoderInfos(
                mimeType,
                requiresSecureDecoder,
                requiresTunnelingDecoder,
            )
            if (!MimeTypes.isVideo(mimeType)) return@MediaCodecSelector infos
            val soft = infos.filter { softwareRank(it) >= 2 }
            if (soft.isEmpty()) infos else soft.sortedBy { it.name }
        }

    @OptIn(UnstableApi::class)
    fun softwareRank(info: androidx.media3.exoplayer.mediacodec.MediaCodecInfo): Int {
        if (info.softwareOnly) return 3
        val name = info.name.lowercase(Locale.US)
        return when {
            name.startsWith("c2.android.") || name.startsWith("omx.google.") -> 3
            ".sw." in name || name.endsWith(".sw") || name.contains("soft") -> 2
            info.hardwareAccelerated -> 0
            else -> 1
        }
    }

    fun deviceSnapshot(context: Context): Map<String, String> {
        val metrics = context.resources.displayMetrics
        return linkedMapOf(
            "model" to Build.MODEL.orEmpty(),
            "brand" to Build.BRAND.orEmpty(),
            "manufacturer" to Build.MANUFACTURER.orEmpty(),
            "device" to Build.DEVICE.orEmpty(),
            "product" to Build.PRODUCT.orEmpty(),
            "hardware" to Build.HARDWARE.orEmpty(),
            "board" to Build.BOARD.orEmpty(),
            "soc" to buildString {
                append(Build.HARDWARE.orEmpty())
                append(' ')
                append(Build.BOARD.orEmpty())
                if (Build.VERSION.SDK_INT >= 31) {
                    append(' ')
                    @Suppress("NewApi")
                    append(Build.SOC_MODEL.orEmpty())
                }
            },
            "abi" to Build.SUPPORTED_ABIS.joinToString(","),
            "sdk" to Build.VERSION.SDK_INT.toString(),
            "release" to Build.VERSION.RELEASE.orEmpty(),
            "screen" to "${metrics.widthPixels}x${metrics.heightPixels}",
            "watchLike" to isWatchLike(context).toString(),
            "playbackTier" to playbackTier().name,
            "fragileSoc" to isFragileSoc().toString(),
            "preferSoftDefault" to shouldPreferSoftwareDecode(context).toString(),
            "memClassMb" to memoryClassMb(context).toString(),
        )
    }

    private fun memoryClassMb(context: Context): Int =
        runCatching {
            (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)
                ?.memoryClass
                ?: 0
        }.getOrDefault(0)
}
