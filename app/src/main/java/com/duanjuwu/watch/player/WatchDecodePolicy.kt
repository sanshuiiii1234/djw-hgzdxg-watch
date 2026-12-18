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
 * - 默认优先软件视频解码（硬解常「成功」却只出黑帧、音频正常）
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

    /** 展锐 W527 穿戴平台标识（model / board / hardware / device / product / SOC_MODEL 任一命中）。 */
    private const val W527_MARKER = "w527"

    /** 仍需 fragile 兜底的老展锐（含展讯）平台关键字。 */
    private val FRAGILE_SOC_MARKERS = listOf(
        "unisoc",
        "spreadtrum",
        "sprd",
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

    fun shouldPreferSoftwareDecode(context: Context): Boolean {
        // 展锐 W527：12nm A75+A55，硬解可用，不进手表/低内存软解兜底（否则仍会被 isWatchLike 截住）
        if (unisocWearTier() == UnisocWearTier.W527) return false
        if (isWatchLike(context)) return true
        if (isFragileSoc()) return true
        val mem = memoryClassMb(context)
        return mem in 1..LOW_MEM_CLASS_MB
    }

    /** 脆弱 SoC / 手表：首帧超时更短，尽快切到 AVC + 更强软解。 */
    fun firstFrameTimeoutMs(context: Context): Long {
        return if (shouldPreferSoftwareDecode(context)) 3_500L else 5_000L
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

    /** IJK 软解在脆弱 SoC 上减轻解码/缓冲压力（丢帧；不砍默认清晰度）。 */
    fun preferLightIjkSoftLoad(context: Context, softDecode: Boolean): Boolean =
        softDecode && (isFragileSoc() || shouldPreferSoftwareDecode(context))

    /**
     * 展锐（Unisoc）穿戴平台分档：
     * - [W527]：12nm、1×A75 2.0GHz + 3×A55 1.8GHz、IMG8300，支持 1080P30 H.264/H.265 硬解
     *   → 性能足够，不按 fragile 兜底，默认硬解 + AVC 优先；
     * - [FRAGILE]：W377E / 8541E / UWS6152 / CD12 等老展锐穿戴平台
     *   → 继续软解 + 轻量丢帧的「硬扛」策略；
     * - [OTHER]：非展锐平台，走默认策略。
     */
    enum class UnisocWearTier { W527, FRAGILE, OTHER }

    fun unisocWearTier(
        manufacturer: String = Build.MANUFACTURER.orEmpty(),
        brand: String = Build.BRAND.orEmpty(),
        hardware: String = Build.HARDWARE.orEmpty(),
        board: String = Build.BOARD.orEmpty(),
        model: String = Build.MODEL.orEmpty(),
        device: String = Build.DEVICE.orEmpty(),
        product: String = Build.PRODUCT.orEmpty(),
        socModel: String = socModelOrEmpty(),
    ): UnisocWearTier {
        val id = listOf(manufacturer, brand, hardware, board, model, device, product, socModel)
            .joinToString(" ")
            .lowercase(Locale.US)
        // 先判 W527 豁免：同机 manufacturer/brand/hardware 往往仍带 unisoc/sprd/ums，
        // 只删列表里的 "w527" 会被下方的展锐通用关键字再次命中。
        if (W527_MARKER in id) return UnisocWearTier.W527
        return if (FRAGILE_SOC_MARKERS.any { it in id }) {
            UnisocWearTier.FRAGILE
        } else {
            UnisocWearTier.OTHER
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
        unisocWearTier(
            manufacturer, brand, hardware, board, model, device, product, socModel,
        ) == UnisocWearTier.FRAGILE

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
            "unisocWearTier" to unisocWearTier().name,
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
