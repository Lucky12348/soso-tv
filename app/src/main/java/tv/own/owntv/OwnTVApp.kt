package tv.own.owntv

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.allowRgb565
import coil3.request.crossfade
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okio.Path.Companion.toOkioPath
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.logger.Level
import tv.own.owntv.core.CoreBuildInfo
import tv.own.owntv.core.di.coreModule
import tv.own.owntv.core.di.dataModule
import tv.own.owntv.core.di.databaseModule
import tv.own.owntv.core.i18n.AppLocale
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.player.FfmpegAudioSetting
import tv.own.owntv.core.player.LiveSessionLimit
import tv.own.owntv.core.sync.work.KoinWorkerFactory
import tv.own.owntv.core.util.CrashRecorder
import tv.own.owntv.core.util.Perf
import tv.own.owntv.di.appModule
import tv.own.owntv.di.playerModule
import tv.own.owntv.features.autostart.AutoStart
import tv.own.owntv.features.autostart.AutoStartProfileGate
import tv.own.owntv.features.pip.startAsHandOff
import tv.own.owntv.player.LiveDiagnosticsLog
import tv.own.owntv.player.LiveStreamQuirks
import tv.own.owntv.player.PlaybackEngines
import tv.own.owntv.player.PlaybackStartup
import tv.own.owntv.soso.app.Freezes
import tv.own.owntv.soso.ui.KnownLogos

/** What is set up once, before the first page. Nothing here may read the lists: they are large and the start would wait. */
class OwnTVApp : Application(), SingletonImageLoader.Factory, androidx.work.Configuration.Provider {

    override val workManagerConfiguration: androidx.work.Configuration
        get() = androidx.work.Configuration.Builder().setWorkerFactory(KoinWorkerFactory()).build()

    /** The pages are written in French and in English: what the library says has to be in the same language. */
    override fun attachBaseContext(base: Context) {
        val tag = AppLanguage.tag(base)
        val store = LocaleStore.from(base)
        if (store.readBlocking() != tag) runBlocking { store.set(tag) }
        AppLocale.applyGlobally(tag)
        super.attachBaseContext(AppLocale.wrap(base, tag))
    }

    /** Android goes back to the language of the television at every change of configuration. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        AppLocale.applyGlobally(AppLanguage.tag(this))
    }

    override fun onCreate() {
        Perf.begin()
        super.onCreate()
        // The process that waits for the television to wake up needs nothing of what follows.
        if (AutoStart.isAutoStartProcess(this)) return
        CoreBuildInfo.versionName = BuildConfig.VERSION_NAME
        CoreBuildInfo.versionCode = BuildConfig.VERSION_CODE
        CoreBuildInfo.debug = BuildConfig.DEBUG
        CoreBuildInfo.releaseRepo = "Lucky12348/soso-tv"
        FfmpegAudioSetting.load(this)
        CrashRecorder.diagnostics = { LiveDiagnosticsLog.snapshot() }
        CrashRecorder.install(this)
        Freezes.watch(this)
        // How many screens a source allows is learnt with its lists, and it is the player that has to respect it.
        LiveSessionLimit.report = LiveStreamQuirks::rememberSessionLimit
        val koin = startKoin {
            androidLogger(if (BuildConfig.DEBUG) Level.ERROR else Level.NONE)
            androidContext(this@OwnTVApp)
            modules(coreModule, appModule, databaseModule, dataModule, playerModule)
        }.koin
        Perf.stamp("koin-started")
        AutoStart.onAppStarted(this)
        AutoStartProfileGate(this).register()
        val scope = koin.get<CoroutineScope>()
        PlaybackStartup.start(context = this, scope = scope, settings = koin.get())
        scope.launch(Dispatchers.IO) { KnownLogos.load(this@OwnTVApp) }
    }

    override fun startActivity(intent: Intent) = startAsHandOff(intent) { super.startActivity(it) }

    override fun startActivity(intent: Intent, options: Bundle?) = startAsHandOff(intent) { super.startActivity(it, options) }

    /** The posters and the logos. Their memory stays small: on a 4K television it belongs to the picture that plays. */
    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val lowRam = context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true
        // The client of the lists gives up at the first failure and keeps to HTTP/1.1, which sources need. The sites
        // the posters come from are better served by a second address and by HTTP/2.
        val client = GlobalContext.get().get<OkHttpClient>().newBuilder()
            .retryOnConnectionFailure(true)
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .build()
        return ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { client })) }
            .memoryCache { MemoryCache.Builder().maxSizeBytes(imageMemoryCacheBytes(Runtime.getRuntime().maxMemory(), lowRam)).build() }
            .diskCache { DiskCache.Builder().directory(cacheDir.resolve("image_cache").toOkioPath()).maxSizeBytes(imageDiskCacheBytes(cacheDir.usableSpace)).build() }
            .allowRgb565(true)
            .crossfade(if (lowRam) 0 else 120)
            .build()
    }

    /** Short of memory: the pictures go first, then what the players hold in advance. */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        @Suppress("DEPRECATION") // no longer sent by Android 14, and the only sign before it
        if (level >= TRIM_MEMORY_RUNNING_LOW) runCatching { SingletonImageLoader.get(this).memoryCache?.clear() }
        runCatching { GlobalContext.getOrNull()?.getOrNull<PlaybackEngines>()?.onTrimMemory(level) }
    }
}

private const val MB = 1024L * 1024

/** 15% of the memory of the app, 64 MB at most. 10% on a small television box. */
internal fun imageMemoryCacheBytes(heapBytes: Long, lowRam: Boolean): Long =
    if (lowRam) (heapBytes * 0.10).toLong() else minOf((heapBytes * 0.15).toLong(), 64 * MB)

/** 5% of the free space, between 32 and 250 MB. */
internal fun imageDiskCacheBytes(freeBytes: Long): Long = (freeBytes * 0.05).toLong().coerceIn(32 * MB, 250 * MB)
