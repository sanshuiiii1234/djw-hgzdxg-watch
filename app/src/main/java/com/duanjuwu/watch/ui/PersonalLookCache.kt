// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import android.content.Context
import android.graphics.Bitmap
import com.duanjuwu.watch.data.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 个性化外观的进程级缓存：风格 / 照片 / 两个开关只读一次，之后各页面**同步**取用。
 *
 * 为什么需要（2.22.2-beta）：旧实现每个页面 onCreate / onResume 都起协程读 DataStore、
 * 再解码一次 1600px 的照片，然后才把背景与玻璃挂上去。结果是页面转场动画已经开始播放，
 * 背景和玻璃才姗姗来迟——录屏里表现为「新页面先黑几帧、卡片是深色不透明，随后照片和玻璃
 * 才突然出现」，也就是用户说的「开启透明玻璃后过渡动画/交互有 bug」。
 *
 * 现在：
 *  - [warm] 在 Application 启动时预热一次（读 DataStore + 解码照片）；
 *  - 页面进入时 [snapshot] 同步读缓存，背景与玻璃在首帧就位；
 *  - 个性化页改设置后调用 [invalidate] / [update]，返回上一页即时生效。
 */
object PersonalLookCache {

    /** 一次完整的外观快照。 */
    data class Snapshot(
        val style: Int,
        val path: String,
        val glassForeground: Boolean,
        val live: Boolean,
        val bitmap: Bitmap?,
        /** 生效的背景模糊强度 0..1（通透默认 0、雾面默认 1，可被滑块覆盖）。 */
        val blurStrength: Float = 0f,
    ) {
        val glassEnabled: Boolean
            get() = style == PersonalGlassMode.STYLE_GLASS || style == PersonalGlassMode.STYLE_BLUR

        /** 是否需要铺照片：只有玻璃风格且选过照片。 */
        val hasPhoto: Boolean get() = bitmap != null

        /** 声明选过照片路径（哪怕 bitmap 此刻还没解码出来）。用于页面落地时兜底补解码。 */
        val wantsPhoto: Boolean get() = glassEnabled && path.isNotBlank()
    }

    @Volatile
    private var style: Int = PersonalGlassMode.STYLE_ORIGINAL

    @Volatile
    private var path: String = ""

    @Volatile
    private var glassForeground: Boolean = true

    @Volatile
    private var live: Boolean = true

    @Volatile
    private var bitmap: Bitmap? = null

    @Volatile
    private var blurStrength: Float = 0f

    /** 缓存是否已填充；未填充时页面仍走异步兜底。 */
    @Volatile
    var ready: Boolean = false
        private set

    /** 同步快照；未预热时返回 null（调用方走异步兜底）。 */
    fun snapshot(): Snapshot? {
        if (!ready) return null
        val s = style
        return Snapshot(
            style = s,
            path = path,
            glassForeground = glassForeground,
            live = live,
            // 用快照自身的 style 判断，而不是全局 PersonalGlassMode.style：
            // 个性化页 update 了「新风格 + 新 bitmap」，若此刻全局 style 尚未同步，
            // 用全局判断会把刚写入的 bitmap 吞成 null → 返回页面背景不铺。
            bitmap = if (PersonalGlassMode.glassEnabledFor(s)) bitmap else null,
            blurStrength = blurStrength,
        )
    }

    /**
     * 读一次 DataStore 并（必要时）解码照片，刷新缓存。
     * 照片解码放 IO 线程；重复调用时若文件未变则复用已解码的 Bitmap。
     */
    suspend fun warm(context: Context, settings: SettingsStore) {
        val s = settings.visualStyle.first()
        val p = settings.personalBgPath.first()
        val fg = settings.personalGlassForeground.first()
        val lv = settings.personalLiveGlass.first()
        val blur = PersonalGlassMode.resolveBlurStrength(settings.personalBlurStrength.first(), s)
        val decoded = if (PersonalGlassMode.glassEnabledFor(s) && p.isNotBlank()) {
            withContext(Dispatchers.IO) { PersonalBackground.decode(context) }
        } else {
            null
        }
        style = s
        path = p
        glassForeground = fg
        live = lv
        bitmap = decoded
        blurStrength = blur
        ready = true
    }

    /** 个性化页改了设置后直接写缓存，返回上一页无需再读盘。 */
    fun update(
        style: Int,
        path: String,
        glassForeground: Boolean,
        live: Boolean,
        bitmap: Bitmap?,
        blurStrength: Float = PersonalGlassMode.blurStrength,
    ) {
        this.style = style
        this.path = path
        this.glassForeground = glassForeground
        this.live = live
        this.bitmap = bitmap
        this.blurStrength = blurStrength.coerceIn(0f, 1f)
        ready = true
    }

    /** 只换照片（选图 / 清除后）。 */
    fun updatePhoto(path: String, bitmap: Bitmap?) {
        this.path = path
        this.bitmap = bitmap
        ready = true
    }

    /**
     * 首帧同步写入整套外观并标记 [ready]：Application 启动时首帧就要让
     * glassEnabled / 照片路径 / 模糊强度全部就位。
     *
     * 2.38.2-beta：此前只写 style、ready 仍为 false，导致所有非首页页面
     * （设置页 / Agent 页 / 我的页等）首帧都走异步 [warm]，先显示原生圆角、
     * 过一会才挂玻璃——正是「部分胶囊形状会变、先方后圆」的根因。
     * 图片 bitmap 仍由页面里的 ensureBitmap 兜底同步解码（解过即入缓存）。
     */
    fun warmStyleSync(
        style: Int,
        path: String = "",
        glassForeground: Boolean = true,
        live: Boolean = true,
        blurStrength: Float = PersonalGlassMode.BLUR_UNSET,
    ) {
        this.style = style
        this.path = path
        this.glassForeground = glassForeground
        this.live = live
        this.blurStrength = PersonalGlassMode.resolveBlurStrength(blurStrength, style)
        this.ready = true
    }

    /** 清空缓存，下次 [warm] 重读。 */
    fun invalidate() {
        ready = false
    }

    /**
     * 兜底：快照声明有照片但 bitmap 为 null 时，同步解码一次并回填缓存。
     * 首帧就拿到照片，避免「path 有值却因为某个时序丢了 bitmap → 背景不铺」。
     * 解码在调用线程执行（小图、几毫秒），页面落地同步调用保证首帧就位。
     * 返回解码出的 bitmap（成功回填）或 null（文件不存在/损坏）。
     */
    fun ensureBitmap(context: Context): Bitmap? {
        if (bitmap != null) return bitmap
        if (path.isBlank() || !PersonalGlassMode.glassEnabledFor(style)) return null
        val decoded = PersonalBackground.decode(context)
        if (decoded != null) bitmap = decoded
        return decoded
    }

    /** 照片文件是否存在（个性化页状态展示用）。 */
    fun photoFile(context: Context): File = PersonalBackground.file(context)
}
