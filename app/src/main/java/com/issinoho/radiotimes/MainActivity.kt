package com.issinoho.radiotimes

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Setup (once) and the channel list. ☰ opens the guide (over the focused
 * channel, playing); Settings at the foot of the group rail reopens setup.
 * Without tvtimes (a choice made in the wizard or Settings) the list is
 * just the Plex servers and Settings.
 *
 * The links can also be sent from a computer, which saves typing tokens
 * with the remote; this works whether or not the app is already open:
 *   adb shell am start -n com.issinoho.radiotimes/.MainActivity \
 *     --es url 'tvtimess://host?token=…' \
 *     --es plex 'plex://host:32400?X-Plex-Token=… plex://other:32400?X-Plex-Token=…'
 */
class MainActivity : ComponentActivity() {
    private enum class Screen { Wizard, Setup, Channels }

    private val screen = mutableStateOf(Screen.Channels)
    /** Bumped on every Plex link change (plex.tv/link, phone, adb, Advanced) so Settings re-reads them. */
    private val plexVersion = mutableStateOf(0)
    private var focusedChannel: Pair<Channel, List<Channel>>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Tv.init(this)
        Updates.check(this)
        Plex.configure(Prefs.plexLinks(this), filesDir.absolutePath)
        if (!acceptLinkFrom(intent)) {
            val saved = Prefs.tvtimesUrl(this)
            if (saved == null) {
                // A fresh install: the step-by-step wizard. (Settings later
                // opens the one-page setup screen instead.) Plex only, set
                // up without tvtimes, goes straight to the list.
                if (!Prefs.withoutTvtimes(this)) screen.value = Screen.Wizard
            } else if (Tv.lineup.value == Tv.Lineup.Idle) {
                Tv.connect(saved, cacheDir.absolutePath)
            }
        }

        // A Plex server that was down at launch is noticed coming back, while
        // this screen is showing.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    Plex.retryUnreachable()
                    delay(60_000)
                }
            }
        }

        setContent {
            RadiotimesTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = Palette.background) {
                    when (screen.value) {
                        Screen.Wizard -> {
                            // The phone page runs for the whole wizard; what it
                            // receives is applied without leaving the wizard,
                            // whose steps show it arriving.
                            var phoneUrl by remember { mutableStateOf<String?>(null) }
                            DisposableEffect(Unit) {
                                val server = SetupServer { tvtimes, plex ->
                                    if (plex.isNotEmpty()) setPlex(plex)
                                    tvtimes?.let { useTvtimes(it) }
                                }
                                phoneUrl = server.start()
                                onDispose { server.stop() }
                            }
                            val lineup by Tv.lineup.collectAsState()
                            val plexServers by Plex.servers.collectAsState()
                            SetupWizard(
                                phoneUrl = phoneUrl,
                                lineup = lineup,
                                plexServers = plexServers,
                                onTvtimes = { useTvtimes(it) },
                                onPlexLinked = { setPlex(it) },
                                onDone = {
                                    // Finished without a tvtimes link: that was skipped on purpose.
                                    if (Prefs.tvtimesUrl(this) == null) Prefs.setWithoutTvtimes(this, true)
                                    screen.value = Screen.Channels
                                },
                            )
                        }
                        Screen.Setup -> {
                            val canCancel = Prefs.setUp(this)
                            BackHandler(enabled = canCancel) { screen.value = Screen.Channels }
                            // The phone setup page lives exactly as long as this screen.
                            var phoneUrl by remember { mutableStateOf<String?>(null) }
                            DisposableEffect(Unit) {
                                val server = SetupServer { tvtimes, plex ->
                                    if (plex.isNotEmpty()) setPlex(plex)
                                    when {
                                        tvtimes != null -> connect(tvtimes)
                                        Prefs.setUp(this@MainActivity) -> screen.value = Screen.Channels
                                    }
                                }
                                phoneUrl = server.start()
                                onDispose { server.stop() }
                            }
                            val lineup by Tv.lineup.collectAsState()
                            val plexServers by Plex.servers.collectAsState()
                            SetupScreen(
                                initial = Prefs.tvtimesUrl(this).orEmpty(),
                                lineup = lineup,
                                plexServers = plexServers,
                                initialPlex = remember(plexVersion.value) { Prefs.plexLinks(this).joinToString(" ") },
                                canCancel = canCancel,
                                phoneUrl = phoneUrl,
                                onPlexLinked = { setPlex(it) },
                                onConnect = { url, plex ->
                                    setPlex(Prefs.splitLinks(plex))
                                    if (url.isBlank()) withoutTvtimes() else connect(url)
                                },
                                onCancel = { screen.value = Screen.Channels },
                            )
                        }
                        Screen.Channels -> {
                            val lineup by Tv.lineup.collectAsState()
                            val guide by Tv.guide.collectAsState()
                            val nowNext by Tv.nowNext.collectAsState()
                            val lastPlayed by Tv.lastPlayed.collectAsState()
                            val plexServers by Plex.servers.collectAsState()
                            val favourites by Tv.favourites.collectAsState()
                            val watchlist by Tv.watchlist.collectAsState()
                            ChannelsScreen(
                                hasTvtimes = Prefs.tvtimesUrl(this) != null,
                                lineup = lineup,
                                guide = guide,
                                nowNext = nowNext,
                                lastPlayed = lastPlayed,
                                favourites = favourites,
                                watchlist = watchlist,
                                onPlay = { channel, list -> play(channel, list) },
                                onFocusChannel = { channel, list -> focusedChannel = channel to list },
                                plexServers = plexServers,
                                onPlex = { startActivity(PlexActivity.intent(this, it)) },
                                onRetry = { Prefs.tvtimesUrl(this)?.let { connect(it) } },
                                onChangeLink = { screen.value = Screen.Setup },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // The app can sit open for days on a TV; look again (at most hourly).
        Updates.check(this)
        // ...and for channels added in tvtimes meanwhile (at most every 5 min).
        Tv.foregrounded()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        acceptLinkFrom(intent)
    }

    /** Takes `--es url` / `--es plex` links sent over adb. Returns whether there was a tvtimes link. */
    private fun acceptLinkFrom(intent: Intent?): Boolean {
        intent?.getStringExtra(EXTRA_PLEX)?.let {
            intent.removeExtra(EXTRA_PLEX)
            setPlex(Prefs.splitLinks(it))
        }
        val url = intent?.getStringExtra(EXTRA_URL)?.trim()?.ifEmpty { null } ?: return false
        intent.removeExtra(EXTRA_URL)
        connect(url)
        return true
    }

    private fun setPlex(links: List<String>) {
        Prefs.setPlexLinks(this, links)
        plexVersion.value++
        Plex.configure(links, filesDir.absolutePath)
    }

    private fun connect(url: String) {
        useTvtimes(url)
        screen.value = Screen.Channels
    }

    private fun useTvtimes(url: String) {
        Prefs.setTvtimesUrl(this, url)
        Prefs.setWithoutTvtimes(this, false)
        Tv.connect(url, cacheDir.absolutePath)
    }

    /** Plex only: forget the tvtimes link (Advanced, saved with it blank). */
    private fun withoutTvtimes() {
        Prefs.clearTvtimesUrl(this)
        Prefs.setWithoutTvtimes(this, true)
        Tv.disconnect()
        focusedChannel = null
        screen.value = Screen.Channels
    }

    private fun play(channel: Channel, list: List<Channel>, openGuide: Boolean = false) {
        Tv.zapList = list
        Tv.played(this, channel)
        startActivity(PlayerActivity.intent(this, channel, openGuide))
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // ☰ on the channel list: watch the focused channel with the guide up.
        if (event.keyCode == KeyEvent.KEYCODE_MENU && screen.value == Screen.Channels) {
            if (event.action == KeyEvent.ACTION_UP) focusedChannel?.let { (c, list) -> play(c, list, openGuide = true) }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    companion object {
        const val EXTRA_URL = "url"
        const val EXTRA_PLEX = "plex"
    }
}
