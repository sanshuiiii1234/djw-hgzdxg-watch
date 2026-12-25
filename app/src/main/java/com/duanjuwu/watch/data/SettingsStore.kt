package com.duanjuwu.watch.data

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.duanjuwu.watch.player.DanmakuArea
import com.duanjuwu.watch.player.DecodePath
import com.duanjuwu.watch.player.PlaybackQualityConsent
import com.duanjuwu.watch.player.PlayerKernel
import com.duanjuwu.watch.player.ScreenOffPlaybackPolicy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

// 偏好文件损坏（写盘中断 / 旧版本遗留）时自动重置为空偏好，避免启动协程抛异常导致
// 所有版本一进即闪退、且降级也无法恢复（必须卸载重装）的问题。
private val Context.dataStore by preferencesDataStore(
    name = "settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/**
 * 设置页首帧所需的一次性快照：从同一份 DataStore Preferences 映射出全部展示值，
 * 避免进入设置页时在主线程串行 await 十几次 `first()`，导致转场动画期间右侧数值延迟弹出。
 */
data class SettingsPageSnapshot(
    val wifiOnly: Boolean,
    val swipePersonalize: Boolean,
    val maxQuality: Int,
    val playerKernel: PlayerKernel,
    val decodePath: DecodePath,
    val playbackRoute: PlaybackRoutePreference,
    val playbackProxyUrl: String,
    val playbackProxyToken: String,
    val metasecExperimental: Boolean,
    val byteVc2Enabled: Boolean,
    val danmakuEnabled: Boolean,
    val danmakuArea: DanmakuArea,
    val danmakuOpacity: Float,
    val danmakuTextScale: Float,
    val danmakuSpeed: String,
    val danmakuMerge: Boolean,
    val personalBgPath: String,
)

/** 首帧预热用的完整外观值（见 [SettingsStore.personalLookNow]）。 */
data class PersonalLookNow(
    val style: Int,
    val path: String,
    val glassForeground: Boolean,
    val live: Boolean,
    val blurStrength: Float,
)

class SettingsStore(private val context: Context) {
    internal val playbackQualityConsent = PlaybackQualityConsent()
    private val wifiOnlyKey = booleanPreferencesKey("wifi_only")
    private val maxQualityKey = intPreferencesKey("max_quality")
    private val playbackSpeedKey = floatPreferencesKey("playback_speed")
    /** 0=跟随检测 · 1=强制开 · 2=强制关 */
    private val roundAdaptModeKey = intPreferencesKey("round_adapt_mode")
    private val playerKernelKey = stringPreferencesKey("player_kernel")
    private val decodePathKey = stringPreferencesKey("decode_path")
    private val playbackRouteKey = stringPreferencesKey("playback_route")
    /** Playback signing proxy base URL; blank = off (local Medusa V5 ladder). Experimental. */
    private val playbackProxyUrlKey = stringPreferencesKey("playback_proxy_url")
    private val playbackProxyTokenKey = stringPreferencesKey("playback_proxy_token")
    /**
     * Experimental: try device-side MetaSec (`libmetasec_ml.so`) for play signing.
     * Default **off** — Medusa V5 remains the production path.
     */
    private val metasecExperimentalKey = booleanPreferencesKey("metasec_experimental")
    /**
     * 保留上游 bytevc2（H.266/VVC 变体）低清档，走内置 FFmpeg bvc2 软解。
     * 仅内置软解可用的 arm64-v8a 生效，且强制 ≤720p；默认开，失败时回退其它档。
     */
    private val byteVc2EnabledKey = booleanPreferencesKey("bytevc2_enabled")
    /** 息屏/退后台续听；默认关（省电）。 */
    private val screenOffContinueKey = booleanPreferencesKey("screen_off_continue")
    private val episodeWheelEnabledKey = booleanPreferencesKey("episode_wheel_enabled")
    /**
     * 刷剧个性化推荐；默认 **开**（登录账号也默认开）。
     * 开：推荐流带账号 Cookie 走服务端画像、按本机口味重排、记录停留/点赞/追剧反馈。
     * 关：不带账号 Cookie、保持服务端原序、不再写口味档案。
     */
    private val swipePersonalizeKey = booleanPreferencesKey("swipe_personalize")
    /**
     * 个性化背景：用户选的照片（已复制进应用私有目录的绝对路径），空串=用纯黑背景。
     * 只要非空就自动启用照片背景，前景随之转玻璃质感描边字。
     */
    private val personalBgPathKey = stringPreferencesKey("personal_bg_path")
    /** 前景玻璃质感描边字开关；有照片背景时默认开，用户可手动关。 */
    private val personalGlassForegroundKey = booleanPreferencesKey("personal_glass_foreground")
    /** 实时渲染开关（流光/漂移光斑逐帧），关闭时用静态玻璃。跟随「过渡效果」默认开。 */
    private val personalLiveGlassKey = booleanPreferencesKey("personal_live_glass")
    /**
     * 全局视觉风格：0=原生（默认，无玻璃/无自定义背景）；1=玻璃（可自定义背景，
     * 背景模糊滑块在 0% 通透 ↔ 100% 雾面之间连续调节）；旧值 2（雾面）读取时迁移为 1。
     */
    private val visualStyleKey = intPreferencesKey("visual_style")
    /**
     * 背景模糊强度 0..1；负数 = 未自定义，按风格取默认（通透 0 / 雾面 1）。
     */
    private val personalBlurStrengthKey = floatPreferencesKey("personal_blur_strength")
    /**
     * 首页与库共用布局模式（推荐/榜单/分类 + 收藏/历史/离线）：
     * false=海报（默认）；true=列表（原列表 UI）。
     * 偏好键沿用 library_layout_classic，避免已有设置丢失；新代码以
     * library_layout_style（list/grid/waterfall）为准，布尔键仅作旧版兼容与回落。
     */
    private val libraryLayoutListKey = booleanPreferencesKey("library_layout_classic")
    /** 布局样式：list / grid（对齐宫格）/ waterfall（错落瀑布流）。 */
    private val libraryLayoutStyleKey = stringPreferencesKey("library_layout_style")
    /**
     * 短剧屋 v1.7 一次性迁移：覆盖安装老用户首次启动强制切到方案B（三列完整海报）。
     * 只在未迁移过时执行；之后用户在设置里的手动选择不再被覆盖。
     */
    private val homeLayoutPosterMigratedKey = booleanPreferencesKey("home_layout_poster_v17_migrated")
    /** 更新检查与 APK 下载模式（默认 AUTO）。 */
    /** 选中的官方源或镜像前缀。 */
    private val danmakuEnabledKey = booleanPreferencesKey("danmaku_enabled")
    private val danmakuAreaKey = stringPreferencesKey("danmaku_area")
    private val danmakuOpacityKey = floatPreferencesKey("danmaku_opacity")
    private val danmakuTextScaleKey = floatPreferencesKey("danmaku_text_scale")
    private val danmakuSpeedKey = stringPreferencesKey("danmaku_speed")
    private val danmakuMergeKey = booleanPreferencesKey("danmaku_merge")
    /** 已读公告 id（逗号分隔）；避免同一个公告重复弹。 */
    private val seenNoticeIdsKey = stringPreferencesKey("seen_notice_ids")

    val wifiOnly: Flow<Boolean> = context.dataStore.data.map { it[wifiOnlyKey] ?: false }
    /** 首页+库共用的布局样式；未写过新键时按旧布尔键回落（true=列表，false=瀑布流）。 */
    val libraryLayoutStyle: Flow<LibraryLayoutStyle> = context.dataStore.data.map { prefs ->
        LibraryLayoutStyle.parse(prefs[libraryLayoutStyleKey])
            ?: if (prefs[libraryLayoutListKey] == true) {
                LibraryLayoutStyle.LIST
            } else {
                LibraryLayoutStyle.WATERFALL
            }
    }
    /** 兼容旧调用：true = 列表模式。 */
    val libraryLayoutList: Flow<Boolean> = libraryLayoutStyle.map {
        it == LibraryLayoutStyle.LIST
    }
    /** 熄屏续听：关=熄屏暂停（默认）；开=熄屏继续出声。 */
    val screenOffContinue: Flow<Boolean> = context.dataStore.data.map {
        it[screenOffContinueKey] ?: ScreenOffPlaybackPolicy.DEFAULT_CONTINUE_ENABLED
    }
    val episodeWheelEnabled: Flow<Boolean> = context.dataStore.data.map {
        it[episodeWheelEnabledKey] ?: false
    }
    /** 刷剧个性化推荐；默认开。 */
    val swipePersonalize: Flow<Boolean> = context.dataStore.data.map {
        it[swipePersonalizeKey] ?: true
    }
    /** 个性化背景照片的本地绝对路径；空串表示未设置。 */
    val personalBgPath: Flow<String> = context.dataStore.data.map {
        it[personalBgPathKey] ?: ""
    }
    /** 前景玻璃质感描边字，默认开。 */
    val personalGlassForeground: Flow<Boolean> = context.dataStore.data.map {
        it[personalGlassForegroundKey] ?: true
    }
    /** 实时渲染玻璃流光，默认开（仍受「过渡效果」总开关约束）。 */
    val personalLiveGlass: Flow<Boolean> = context.dataStore.data.map {
        it[personalLiveGlassKey] ?: true
    }
    /** 全局视觉风格，默认 0=原生。旧「雾面」值 2 迁移为 1（玻璃 + 100% 模糊见下方）。 */
    val visualStyle: Flow<Int> = context.dataStore.data.map {
        val raw = (it[visualStyleKey] ?: 0).coerceIn(0, 2)
        if (raw == 2) 1 else raw
    }
    /**
     * 背景模糊强度原始存储值；负数表示未自定义（玻璃默认 0% 通透）。
     * 旧「雾面」风格（visual_style=2）且未自定义模糊时兼容为 1（满强度），保持旧观感。
     */
    val personalBlurStrength: Flow<Float> = context.dataStore.data.map {
        val saved = it[personalBlurStrengthKey]
        when {
            saved != null -> saved.coerceIn(0f, 1f)
            (it[visualStyleKey] ?: 0) == 2 -> 1f
            else -> com.duanjuwu.watch.ui.PersonalGlassMode.BLUR_UNSET
        }
    }
    /** 默认 480；可选 720 / 1080（手动高清，低配表可能发热/卡顿）。 */
    val maxQuality: Flow<Int> = context.dataStore.data.map {
        normalizeQuality(it[maxQualityKey] ?: 480)
    }
    /** 默认 1.0x；可选 0.75 / 1.0 / 1.25 / 1.5 / 2.0。 */
    val playbackSpeed: Flow<Float> = context.dataStore.data.map {
        normalizeSpeed(it[playbackSpeedKey] ?: 1.0f)
    }
    /** 圆屏适配模式；缺省 AUTO（跟 isRoundScreen）。 */
    val roundAdaptMode: Flow<Int> = context.dataStore.data.map {
        normalizeRoundAdaptMode(it[roundAdaptModeKey] ?: ROUND_ADAPT_AUTO)
    }
    /** 播放内核：AUTO / MEDIA3 / IJK。 */
    val playerKernel: Flow<PlayerKernel> = context.dataStore.data.map {
        PlayerKernel.fromStorage(it[playerKernelKey])
    }
    /** 解码路径：AUTO / HARDWARE / SOFTWARE。 */
    val decodePath: Flow<DecodePath> = context.dataStore.data.map {
        DecodePath.fromStorage(it[decodePathKey])
    }
    val playbackRoute: Flow<PlaybackRoutePreference> = context.dataStore.data.map {
        PlaybackRoutePreference.fromStorage(it[playbackRouteKey])
    }
    /** Empty → proxy disabled. */
    val playbackProxyUrl: Flow<String> = context.dataStore.data.map {
        normalizeProxyUrl(it[playbackProxyUrlKey].orEmpty())
    }
    val playbackProxyToken: Flow<String> = context.dataStore.data.map {
        it[playbackProxyTokenKey].orEmpty().trim()
    }
    /** Experimental MetaSec native signer; default false. */
    val metasecExperimental: Flow<Boolean> = context.dataStore.data.map {
        it[metasecExperimentalKey] ?: false
    }
    /** bytevc2 低清档内置软解；默认开（仅 arm64 且内置解码器可用时生效）。 */
    val byteVc2Enabled: Flow<Boolean> = context.dataStore.data.map {
        it[byteVc2EnabledKey] ?: com.duanjuwu.watch.upstream.ByteVc2Support.DEFAULT_USER_ENABLED
    }
    /** 显示弹幕；关则不拉不绘。低配性能优化：默认关（原版默认开）。 */
    val danmakuEnabled: Flow<Boolean> = context.dataStore.data.map {
        it[danmakuEnabledKey] ?: false
    }
    val danmakuArea: Flow<DanmakuArea> = context.dataStore.data.map {
        DanmakuArea.fromPreference(it[danmakuAreaKey])
    }
    val danmakuOpacity: Flow<Float> = context.dataStore.data.map {
        normalizeDanmakuOpacity(it[danmakuOpacityKey] ?: 0.85f)
    }
    val danmakuTextScale: Flow<Float> = context.dataStore.data.map {
        normalizeDanmakuTextScale(it[danmakuTextScaleKey] ?: 0.85f)
    }
    val danmakuSpeed: Flow<String> = context.dataStore.data.map {
        normalizeDanmakuSpeed(it[danmakuSpeedKey])
    }
    val danmakuMerge: Flow<Boolean> = context.dataStore.data.map {
        it[danmakuMergeKey] ?: true
    }
    /** 已读公告 id 集合。 */
    val seenNoticeIds: Flow<Set<String>> = context.dataStore.data.map { prefs ->
        (prefs[seenNoticeIdsKey].orEmpty())
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    suspend fun setWifiOnly(enabled: Boolean) {
        context.dataStore.edit { it[wifiOnlyKey] = enabled }
    }

    suspend fun setScreenOffContinue(enabled: Boolean) {
        context.dataStore.edit { it[screenOffContinueKey] = enabled }
    }

    suspend fun setEpisodeWheelEnabled(enabled: Boolean) {
        context.dataStore.edit { it[episodeWheelEnabledKey] = enabled }
    }

    suspend fun setSwipePersonalize(enabled: Boolean) {
        context.dataStore.edit { it[swipePersonalizeKey] = enabled }
    }

    /** 设置个性化背景照片路径；传空串即清除背景。 */
    suspend fun setPersonalBgPath(path: String) {
        context.dataStore.edit { it[personalBgPathKey] = path }
    }

    suspend fun setPersonalGlassForeground(enabled: Boolean) {
        context.dataStore.edit { it[personalGlassForegroundKey] = enabled }
    }

    suspend fun setPersonalLiveGlass(enabled: Boolean) {
        context.dataStore.edit { it[personalLiveGlassKey] = enabled }
    }

    /** 保存背景模糊强度（0..1，覆盖风格默认）。 */
    suspend fun setPersonalBlurStrength(strength: Float) {
        context.dataStore.edit { it[personalBlurStrengthKey] = strength.coerceIn(0f, 1f) }
    }

    /** 设置全局视觉风格（0 原生 / 1 透明玻璃 / 2 高斯模糊毛玻璃）。 */
    suspend fun setVisualStyle(style: Int) {
        val normalized = if (style == 2) 1 else style.coerceIn(0, 2)
        context.dataStore.edit { it[visualStyleKey] = normalized }
    }

    suspend fun setLibraryLayoutStyle(style: LibraryLayoutStyle) {
        context.dataStore.edit {
            it[libraryLayoutStyleKey] = style.storageValue
            it[libraryLayoutListKey] = style == LibraryLayoutStyle.LIST
            // 用户一旦手动选择，视为已迁移，之后不再强制回方案B。
            it[homeLayoutPosterMigratedKey] = true
        }
    }

    suspend fun setLibraryLayoutList(listMode: Boolean) {
        setLibraryLayoutStyle(
            if (listMode) LibraryLayoutStyle.LIST else LibraryLayoutStyle.WATERFALL,
        )
    }

    /**
     * 覆盖安装一次性迁移：老用户 DataStore 里已是列表(true)，改默认值不会生效。
     * 首次调用把布局强制切到方案B（三列海报 false），并写迁移标志；重复调用无副作用。
     */
    suspend fun migrateHomeLayoutToPosterOnce() {
        context.dataStore.edit { prefs ->
            if (prefs[homeLayoutPosterMigratedKey] != true) {
                prefs[libraryLayoutListKey] = false
                prefs[homeLayoutPosterMigratedKey] = true
            }
        }
    }

    suspend fun setMaxQuality(height: Int) {
        context.dataStore.edit {
            it[maxQualityKey] = normalizeQuality(height)
            playbackQualityConsent.clear()
        }
    }

    suspend fun setPlaybackSpeed(speed: Float) {
        context.dataStore.edit { it[playbackSpeedKey] = normalizeSpeed(speed) }
    }

    suspend fun setRoundAdaptMode(mode: Int) {
        context.dataStore.edit { it[roundAdaptModeKey] = normalizeRoundAdaptMode(mode) }
    }

    /** 开关式写入：开=强制开，关=强制关（不再停留 AUTO）。 */
    suspend fun setRoundAdaptEnabled(enabled: Boolean) {
        setRoundAdaptMode(if (enabled) ROUND_ADAPT_ON else ROUND_ADAPT_OFF)
    }

    suspend fun setPlayerKernel(kernel: PlayerKernel) {
        setPlaybackSetting(playerKernelKey, kernel.name)
    }

    suspend fun setDecodePath(path: DecodePath) {
        setPlaybackSetting(decodePathKey, path.name)
    }

    suspend fun setPlaybackRoute(preference: PlaybackRoutePreference) {
        setPlaybackSetting(playbackRouteKey, preference.name)
    }

    suspend fun setPlaybackProxyUrl(url: String) {
        setPlaybackSetting(playbackProxyUrlKey, normalizeProxyUrl(url))
    }

    suspend fun setPlaybackProxyToken(token: String) {
        setPlaybackSetting(playbackProxyTokenKey, token.trim())
    }

    suspend fun setMetasecExperimental(enabled: Boolean) {
        setPlaybackSetting(metasecExperimentalKey, enabled)
    }

    suspend fun setByteVc2Enabled(enabled: Boolean) {
        setPlaybackSetting(byteVc2EnabledKey, enabled)
    }

    private suspend fun <T> setPlaybackSetting(key: Preferences.Key<T>, value: T) {
        context.dataStore.edit { preferences ->
            if (preferences[key] != value) {
                preferences[key] = value
                playbackQualityConsent.clear()
            }
        }
    }

    suspend fun setDanmakuEnabled(enabled: Boolean) {
        context.dataStore.edit { it[danmakuEnabledKey] = enabled }
    }

    suspend fun setDanmakuArea(area: DanmakuArea) {
        context.dataStore.edit { it[danmakuAreaKey] = area.preference }
    }

    suspend fun setDanmakuOpacity(opacity: Float) {
        context.dataStore.edit { it[danmakuOpacityKey] = normalizeDanmakuOpacity(opacity) }
    }

    suspend fun setDanmakuTextScale(scale: Float) {
        context.dataStore.edit { it[danmakuTextScaleKey] = normalizeDanmakuTextScale(scale) }
    }

    suspend fun setDanmakuSpeed(speed: String) {
        context.dataStore.edit { it[danmakuSpeedKey] = normalizeDanmakuSpeed(speed) }
    }

    /** 记录一个公告为已读（幂等）。 */
    suspend fun markNoticeSeen(id: String) {
        if (id.isBlank()) return
        context.dataStore.edit { prefs ->
            val current = (prefs[seenNoticeIdsKey].orEmpty())
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toMutableSet()
            if (current.add(id.trim())) {
                prefs[seenNoticeIdsKey] = current.joinToString(",")
            }
        }
    }

    suspend fun setDanmakuMerge(merge: Boolean) {
        context.dataStore.edit { it[danmakuMergeKey] = merge }
    }

    /** 一次读取 DataStore，映射出设置页所需的全部展示字段（默认值与各 Flow 保持一致）。 */
    suspend fun settingsPageSnapshot(): SettingsPageSnapshot {
        val p = context.dataStore.data.first()
        return SettingsPageSnapshot(
            wifiOnly = p[wifiOnlyKey] ?: false,
            swipePersonalize = p[swipePersonalizeKey] ?: true,
            maxQuality = normalizeQuality(p[maxQualityKey] ?: 480),
            playerKernel = PlayerKernel.fromStorage(p[playerKernelKey]),
            decodePath = DecodePath.fromStorage(p[decodePathKey]),
            playbackRoute = PlaybackRoutePreference.fromStorage(p[playbackRouteKey]),
            playbackProxyUrl = normalizeProxyUrl(p[playbackProxyUrlKey].orEmpty()),
            playbackProxyToken = p[playbackProxyTokenKey].orEmpty().trim(),
            metasecExperimental = p[metasecExperimentalKey] ?: false,
            byteVc2Enabled = p[byteVc2EnabledKey] ?: com.duanjuwu.watch.upstream.ByteVc2Support.DEFAULT_USER_ENABLED,
            danmakuEnabled = p[danmakuEnabledKey] ?: false,
            danmakuArea = DanmakuArea.fromPreference(p[danmakuAreaKey]),
            danmakuOpacity = normalizeDanmakuOpacity(p[danmakuOpacityKey] ?: 0.85f),
            danmakuTextScale = normalizeDanmakuTextScale(p[danmakuTextScaleKey] ?: 0.85f),
            danmakuSpeed = normalizeDanmakuSpeed(p[danmakuSpeedKey]),
            danmakuMerge = p[danmakuMergeKey] ?: true,
            personalBgPath = p[personalBgPathKey] ?: "",
        )
    }

    suspend fun wifiOnlyNow(): Boolean = wifiOnly.first()
    suspend fun screenOffContinueNow(): Boolean = screenOffContinue.first()
    suspend fun swipePersonalizeNow(): Boolean = swipePersonalize.first()
    suspend fun visualStyleNow(): Int = visualStyle.first()

    /**
     * 2.38.2-beta：一次同步读取整套个性化外观，供 Application 首帧预热使用
     * （风格/照片路径/两个开关/模糊强度都必须首帧就位，否则页面先原生后玻璃，
     * 胶囊圆角会先方后圆）。
     */
    suspend fun personalLookNow(): PersonalLookNow = PersonalLookNow(
        style = visualStyle.first(),
        path = personalBgPath.first(),
        glassForeground = personalGlassForeground.first(),
        live = personalLiveGlass.first(),
        blurStrength = personalBlurStrength.first(),
    )
    suspend fun libraryLayoutStyleNow(): LibraryLayoutStyle = libraryLayoutStyle.first()
    suspend fun libraryLayoutListNow(): Boolean = libraryLayoutList.first()
    suspend fun maxQualityNow(): Int = maxQuality.first()
    suspend fun playbackSpeedNow(): Float = playbackSpeed.first()
    suspend fun roundAdaptModeNow(): Int = roundAdaptMode.first()
    suspend fun playerKernelNow(): PlayerKernel = playerKernel.first()
    suspend fun decodePathNow(): DecodePath = decodePath.first()
    suspend fun playbackRouteNow(): PlaybackRoutePreference = playbackRoute.first()
    suspend fun seenNoticeIdsNow(): Set<String> = seenNoticeIds.first()
    suspend fun playbackProxyUrlNow(): String = playbackProxyUrl.first()
    suspend fun playbackProxyTokenNow(): String = playbackProxyToken.first()
    suspend fun metasecExperimentalNow(): Boolean = metasecExperimental.first()
    suspend fun byteVc2EnabledNow(): Boolean = byteVc2Enabled.first()
    suspend fun danmakuEnabledNow(): Boolean = danmakuEnabled.first()
    suspend fun danmakuAreaNow(): DanmakuArea = danmakuArea.first()
    suspend fun danmakuOpacityNow(): Float = danmakuOpacity.first()
    suspend fun danmakuTextScaleNow(): Float = danmakuTextScale.first()
    suspend fun danmakuSpeedNow(): String = danmakuSpeed.first()
    suspend fun danmakuMergeNow(): Boolean = danmakuMerge.first()

    /** 供 WatchUi 缓存：AUTO→null，ON→true，OFF→false。 */
    suspend fun roundAdaptOverrideNow(): Boolean? = when (roundAdaptModeNow()) {
        ROUND_ADAPT_ON -> true
        ROUND_ADAPT_OFF -> false
        else -> null
    }

    companion object {
        const val ROUND_ADAPT_AUTO = 0
        const val ROUND_ADAPT_ON = 1
        const val ROUND_ADAPT_OFF = 2

        val QUALITY_OPTIONS = listOf(360, 480, 540, 720, 1080)
        val SPEED_OPTIONS = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
        val DANMAKU_OPACITY_OPTIONS = listOf(0.60f, 0.85f, 1.0f)
        val DANMAKU_TEXT_SCALE_OPTIONS = listOf(0.70f, 0.85f, 1.0f)
        val DANMAKU_SPEED_OPTIONS = listOf("slow", "normal", "fast")

        fun normalizeRoundAdaptMode(mode: Int): Int = when (mode) {
            ROUND_ADAPT_ON, ROUND_ADAPT_OFF -> mode
            else -> ROUND_ADAPT_AUTO
        }

        fun normalizeQuality(height: Int): Int = when {
            height >= 1080 -> 1080
            height >= 720 -> 720
            height >= 540 -> 540
            height >= 480 -> 480
            else -> 360
        }

        fun normalizeSpeed(speed: Float): Float {
            return SPEED_OPTIONS.minByOrNull { kotlin.math.abs(it - speed) } ?: 1.0f
        }

        fun formatSpeed(speed: Float): String {
            val normalized = normalizeSpeed(speed)
            return if (normalized == normalized.toInt().toFloat()) {
                "${normalized.toInt()}.0x"
            } else {
                "${normalized}x"
            }
        }

        fun normalizeDanmakuOpacity(value: Float): Float =
            DANMAKU_OPACITY_OPTIONS.minByOrNull { kotlin.math.abs(it - value) } ?: 0.85f

        fun normalizeDanmakuTextScale(value: Float): Float =
            DANMAKU_TEXT_SCALE_OPTIONS.minByOrNull { kotlin.math.abs(it - value) } ?: 0.85f

        fun normalizeDanmakuSpeed(value: String?): String =
            when (value) {
                "slow", "fast" -> value
                else -> "normal"
            }

        /** 弹幕横穿基准时长（ms）；速度档越大越快（时长越短）。 */
        fun danmakuTravelMs(speedKey: String): Int = when (normalizeDanmakuSpeed(speedKey)) {
            "slow" -> 10_000
            "fast" -> 5_500
            else -> 7_500
        }

        fun formatDanmakuOpacity(value: Float): String =
            "${(normalizeDanmakuOpacity(value) * 100).toInt()}%"

        fun formatDanmakuTextScale(value: Float): String = when (normalizeDanmakuTextScale(value)) {
            0.70f -> "小"
            1.0f -> "大"
            else -> "标准"
        }

        fun formatDanmakuSpeed(value: String?): String = when (normalizeDanmakuSpeed(value)) {
            "slow" -> "慢"
            "fast" -> "快"
            else -> "标准"
        }

        /** Allow http(s) origins only; strip trailing slash. Blank disables proxy. */
        fun normalizeProxyUrl(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return ""
            val noSlash = trimmed.trimEnd('/')
            val ok = noSlash.startsWith("http://") || noSlash.startsWith("https://")
            return if (ok) noSlash else ""
        }
    }
}
