package tv.own.owntv

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.room.useWriterConnection
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.koin.android.ext.android.get
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import tv.own.owntv.core.database.DatabaseUpgrade
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.i18n.AppLocale
import tv.own.owntv.core.launcher.LauncherDeepLink
import tv.own.owntv.core.player.PlaybackVisibilityWatch
import tv.own.owntv.core.util.Perf
import tv.own.owntv.features.pip.AppHandOff
import tv.own.owntv.features.pip.PictureInPictureWindow
import tv.own.owntv.features.pip.startAsHandOff
import tv.own.owntv.player.OwnTVPlayer
import tv.own.owntv.player.PlaybackEngines
import tv.own.owntv.soso.app.AppViewModel
import tv.own.owntv.soso.app.DataMoving
import tv.own.owntv.soso.app.DataTrouble
import tv.own.owntv.soso.app.Notices
import tv.own.owntv.soso.app.SosoApp
import tv.own.owntv.soso.source.GuideKeeper
import tv.own.owntv.soso.source.Subscriptions
import tv.own.owntv.soso.update.AutoUpdate

/** The only window of the app: it opens the database, then shows the pages, and stops the picture when it is left. */
class MainActivity : ComponentActivity() {

    private val player: OwnTVPlayer by inject()
    private val engines: PlaybackEngines by inject()
    private val visibility: PlaybackVisibilityWatch by inject()
    private val handOff: AppHandOff by inject()
    private val autoUpdate: AutoUpdate by inject()
    private val guideKeeper: GuideKeeper by inject()
    private val subscriptions: Subscriptions by inject()
    private val app: AppViewModel by viewModel()

    /** A page is ready to be drawn: the logo may go. */
    @Volatile
    private var contentReady = false
    private var deepLink by mutableStateOf<LauncherDeepLink?>(null)

    /**
     * Out of sight, whichever way (Home, another app, the television switched off): the players stop and give
     * their memory back. In sight again, they return to where they were.
     */
    private val onVisibility: (Boolean) -> Unit = { visible ->
        if (visible) {
            engines.onAppForegrounded()
            autoUpdate.onShown()
            guideKeeper.onShown()
            subscriptions.onShown()
            Notices.onShown(this, lifecycleScope)
        } else {
            engines.onAppBackgrounded()
            autoUpdate.onHidden()
            guideKeeper.onHidden()
            Notices.onHidden()
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase, AppLanguage.tag(newBase)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen() // has to come first
        super.onCreate(savedInstanceState)
        PictureInPictureWindow.attach(this, get())
        visibility.addListener(onVisibility)
        // A television has no bars. What is not one shows them over the page.
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        val latest = SystemClock.uptimeMillis() + SPLASH_MS
        splash.setKeepOnScreenCondition { !contentReady && !DatabaseUpgrade.running.value && SystemClock.uptimeMillis() < latest }
        deepLink = LauncherDeepLink.parse(intent.data)

        if (!databaseOpens()) {
            contentReady = true
            setContent {
                DataTrouble(
                    onRetry = { recreate() },
                    onErase = {
                        runCatching { deleteDatabase(OwnTVDatabase.NAME) }
                        finishAffinity()
                    },
                    onExit = ::finish,
                )
            }
            return
        }
        Perf.stamp("db-probed")
        setContent {
            // A short move of the data goes unseen.
            val moving by DatabaseUpgrade.running.collectAsStateWithLifecycle()
            val longMove by produceState(false, moving) { value = false; if (moving) { delay(1_000); value = true } }
            if (moving && longMove) {
                DataMoving()
                return@setContent
            }
            KeepAwake()
            InAppLanguage {
                SosoApp(
                    app, engines, deepLink,
                    onLinkOpened = { deepLink = null },
                    onReady = {
                        if (!contentReady) Perf.stamp("destination-ready")
                        contentReady = true
                    },
                    onExit = ::finish,
                )
            }
        }
    }

    /** No screensaver over a picture that plays, or that waits for its data. */
    @Composable
    private fun KeepAwake() {
        val playing by player.isPlaying.collectAsStateWithLifecycle()
        val buffering by player.buffering.collectAsStateWithLifecycle()
        val failed by player.error.collectAsStateWithLifecycle()
        val awake = (playing || buffering) && failed == null
        LaunchedEffect(awake) {
            if (awake) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    /**
     * Opens the database before anything reads it, so that a file which cannot be opened gives a page that says so
     * rather than a crash at every start. One that takes long is taken for healthy.
     */
    private fun databaseOpens(): Boolean {
        var error: Throwable? = null
        val opening = Thread {
            runCatching { runBlocking { get<OwnTVDatabase>().useWriterConnection { } } }.onFailure { error = it }
        }
        opening.start()
        opening.join(DATABASE_MS)
        error?.let { Log.e("SosoTV", "the database does not open", it) }
        return error == null
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        deepLink = LauncherDeepLink.parse(intent.data)
    }

    override fun onStart() {
        super.onStart()
        visibility.activityStarted()
        app.refreshLists(atStart = false)
    }

    override fun onResume() {
        super.onResume()
        handOff.onActivityResumed()
    }

    override fun onStop() {
        super.onStop()
        // The small window only pauses the activity: what plays there never gets here.
        if (!isChangingConfigurations) visibility.activityStopped()
        handOff.onActivityStopped()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onDestroy() {
        visibility.removeListener(onVisibility)
        super.onDestroy()
    }

    override fun startActivity(intent: Intent, options: Bundle?) {
        autoUpdate.onHandOff()
        startAsHandOff(intent) { super.startActivity(it, options) }
    }

    private companion object {
        const val DATABASE_MS = 5_000L

        /** The logo never stays longer, whatever is still being read. */
        const val SPLASH_MS = 2_000L
    }
}
