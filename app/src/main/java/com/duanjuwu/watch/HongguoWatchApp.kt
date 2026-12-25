package com.duanjuwu.watch

import android.app.ActivityManager
import android.app.Application
import android.os.Build
import android.util.Log
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import com.duanjuwu.watch.data.AppContainer
import com.duanjuwu.watch.data.UpdateApkInstaller
import com.duanjuwu.watch.player.PlayerDiagLog
import com.duanjuwu.watch.ui.SplashGate
import com.duanjuwu.watch.ui.WatchDisplaySettings
import com.duanjuwu.watch.upstream.MetaSecPlayback
import com.duanjuwu.watch.upstream.VendorConstants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class HongguoWatchApp : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        // 崩溃诊断页运行在独立 :crash 进程，这里不做任何容器/玻璃/播放器初始化，
        // 否则会再次触发原崩溃（或反复弹诊断页）。
        if (isCrashProcess()) return
        // 启动崩溃自诊断：必须最先安装，之后任何同步初始化异常都会落盘堆栈并弹出诊断页。
        runCatching { com.duanjuwu.watch.player.StartupCrashLog.install(this) }
        // 冷启动门闩：仅本进程首次 Splash 展示开屏；热启动不闪。
        SplashGate.onApplicationCreated()
        logAbiPackaging()
        // 诊断本机落盘：杀进程后仍可上传近期播放日志
        runCatching { PlayerDiagLog.initialize(this) }
        container = runCatching { AppContainer(this) }.getOrElse { err ->
            runCatching {
                com.duanjuwu.watch.player.StartupCrashLog.record(this, "main", err)
                com.duanjuwu.watch.ui.CrashReportActivity.start(this)
            }
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                android.os.Process.killProcess(android.os.Process.myPid())
            }, 1_500L)
            return
        }
        MetaSecPlayback.bindApp(this)
        // 覆盖安装后冷启动：扫 files/external/cache 下残留更新包（含 .part）
        appScope.launch(Dispatchers.IO) {
            runCatching { UpdateApkInstaller.cleanupOnAppStart(this@HongguoWatchApp) }
                .onFailure { Log.w("UpdateApk", "cold-start cleanup: ${it.message}") }
        }
        appScope.launch {
            runCatching {
                WatchDisplaySettings.migrateShape(this@HongguoWatchApp, container.settings.roundAdaptOverrideNow())
            }.onFailure { Log.w("WatchDisplay", "migrateShape failed: ${it.message}") }
        }
        // 同步确定整套视觉外观（风格 / 照片路径 / 开关 / 模糊强度）：首帧就要让
        // PersonalGlassMode.glassEnabled 与 PersonalLookCache 全部就位，
        // 且必须把 ready 也置 true——否则所有非首页页面首帧仍走异步 warm，
        // 先显示原生圆角、过一会才挂玻璃，表现为「部分胶囊先方后圆、形状会变」。
        runCatching {
            val look = kotlinx.coroutines.runBlocking {
                container.settings.personalLookNow()
            }
            val normalizedStyle = com.duanjuwu.watch.ui.PersonalGlassMode.normalizeStyleFor(look.style)
            com.duanjuwu.watch.ui.PersonalGlassMode.style = normalizedStyle
            com.duanjuwu.watch.ui.PersonalLookCache.warmStyleSync(
                style = normalizedStyle,
                path = look.path,
                glassForeground = look.glassForeground,
                live = look.live,
                blurStrength = look.blurStrength,
            )
        }.onFailure { Log.w("PersonalLook", "warmStyleSync failed: ${it.message}") }
        // 照片解码与其余开关异步预热，之后各页面同步取用。
        appScope.launch {
            runCatching {
                com.duanjuwu.watch.ui.PersonalLookCache.warm(this@HongguoWatchApp, container.settings)
            }.onFailure { Log.w("PersonalLook", "warm failed: ${it.message}") }
        }
        // Reflect experimental MetaSec preference without loading the .so until first use.
        appScope.launch(Dispatchers.IO) {
            runCatching {
                MetaSecPlayback.setExperimentalEnabled(container.settings.metasecExperimental.first())
            }
        }
        // bytevc2 档位：默认开；内置 bvc2 软解（arm64）放行 ≤720p 低清档（见 ByteVc2Support）
        appScope.launch(Dispatchers.IO) {
            runCatching {
                com.duanjuwu.watch.upstream.ByteVc2Support.setUserEnabled(
                    container.settings.byteVc2Enabled.first(),
                )
            }
        }
    }

    /** 当前进程是否是独立崩溃诊断进程（`:crash`）。 */
    private fun isCrashProcess(): Boolean = runCatching {
        val name = if (Build.VERSION.SDK_INT >= 28) {
            Application.getProcessName()
        } else {
            java.io.File("/proc/self/cmdline").readText().trim('\u0000')
        }
        name.endsWith(":crash")
    }.getOrDefault(false)

    override fun newImageLoader(): ImageLoader {
        val budgets = imageCacheBudgets()
        // 封面 CDN 常校验 Referer；手表 ROM 对无头请求更苛刻。
        // 不主动要 AVIF：部分 MTK 7.x ROM 解码器会原生崩溃。
        val imageHttp = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .addInterceptor { chain ->
                val host = chain.request().url.host
                // 剧封 CDN 常校验 Referer；账号头像多在 passport/byteacctimg 等域，带 Referer 易 403。
                val builder = chain.request().newBuilder()
                    .header("User-Agent", VendorConstants.VIDEO_UA)
                    .header("Accept", "image/webp,image/*,*/*;q=0.8")
                if (COVER_REFERER_HOST.containsMatchIn(host)) {
                    builder.header("Referer", "https://novel.snssdk.com/")
                }
                chain.proceed(builder.build())
            }
            .build()
        return ImageLoader.Builder(this)
            .okHttpClient(imageHttp)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizeBytes(budgets.memoryBytes)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("coil_disk"))
                    .maxSizeBytes(budgets.diskBytes)
                    .build()
            }
            .respectCacheHeaders(false)
            .diskCachePolicy(CachePolicy.ENABLED)
            .crossfade(false)
            .build()
    }

    private data class ImageCacheBudgets(val memoryBytes: Int, val diskBytes: Long)

    private fun imageCacheBudgets(): ImageCacheBudgets {
        val am = getSystemService(ActivityManager::class.java)
        val memoryClassMb = am?.memoryClass ?: 64
        val lowRam = am?.isLowRamDevice == true || memoryClassMb <= 64
        val memoryBytes = when {
            lowRam -> 4 * 1024 * 1024
            memoryClassMb <= 96 -> 8 * 1024 * 1024
            else -> 12 * 1024 * 1024
        }
        val diskBytes = if (lowRam) 20L * 1024 * 1024 else 40L * 1024 * 1024
        return ImageCacheBudgets(memoryBytes, diskBytes)
    }

    /** 诊断：确认进程 ABI 与 nativeLibraryDir，便于查合包在低端 ROM 上的解包问题。 */
    private fun logAbiPackaging() {
        runCatching {
            val dir = applicationInfo.nativeLibraryDir.orEmpty()
            val so = java.io.File(dir).list()?.sorted().orEmpty()
            Log.i(
                "NativeAbi",
                "sdk=${Build.VERSION.SDK_INT} abis=${Build.SUPPORTED_ABIS.joinToString()} " +
                    "nativeDir=$dir so=${so.joinToString()}",
            )
        }
    }

    companion object {
        /** 仅这些封面域需要 Referer；头像等其它 HTTPS 图不加。 */
        private val COVER_REFERER_HOST = Regex(
            """(^|\.)(fqnovelpic\.com|byteimg\.com|pstatp\.com)$""",
            RegexOption.IGNORE_CASE,
        )
    }
}
