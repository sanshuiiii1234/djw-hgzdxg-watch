package com.duanjuwu.watch.player

import com.duanjuwu.watch.upstream.ByteVc2Support
import com.duanjuwu.watch.upstream.CodecLabels
import com.duanjuwu.watch.upstream.Rendition
import com.duanjuwu.watch.upstream.StreamFailover

/** In-memory choices for series played with the current playback settings. */
internal class PlaybackQualityConsent {
    private val choices = mutableMapOf<String, Boolean>()

    @Synchronized
    fun choice(seriesId: String): Boolean? = choices[seriesId]

    @Synchronized
    fun remember(seriesId: String, allow: Boolean) {
        choices[seriesId] = allow
    }

    @Synchronized
    fun clear() {
        choices.clear()
    }

    companion object {
        const val MAX_FALLBACK_QUALITY = 1080

        fun lowestFallback(
            renditions: List<Rendition>,
            cap: Int,
            avcOnly: Boolean,
            excluded: Set<String>,
        ): Int? = renditions.asSequence()
            .filter {
                // 本会话已停用 bvc2（解码失败）时不再把它算作“最低可播高档”
                (!CodecLabels.isBvc2(it.codec) || ByteVc2Support.isSelectable()) &&
                    it.quality > cap && it.quality <= MAX_FALLBACK_QUALITY &&
                    it.url.isNotBlank() && (!avcOnly || it.isAvc) &&
                    StreamFailover.key(it) !in excluded
            }
            .minOfOrNull { it.quality }
    }
}
