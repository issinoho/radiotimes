package com.issinoho.radiotimes

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Browsing one Plex server: libraries (with tvdinner's "On Deck" first),
 * then a poster grid, shows → seasons → an episode list. OK drills in or
 * plays; Back goes up a level, and out at the top. Holding OK, or ☰, opens
 * a menu on a movie, episode or season: mark watched / unwatched, and in On
 * Deck remove it.
 */
class PlexActivity : ComponentActivity() {
    /** One level of the drill-down. `focus` is restored when coming back up to it. */
    private class Level(val node: PlexNode?, val title: String) {
        var items by mutableStateOf<List<PlexNode>?>(null)
        var detail by mutableStateOf<PlexDetail?>(null)
        var error by mutableStateOf<String?>(null)
        var query by mutableStateOf("")
        var focus = 0
        /** A library's tab: "all", "recently_added" or "recently_released". */
        var view by mutableStateOf("all")
        /** False after a tab switch, so the reloaded grid doesn't pull focus off the tabs. */
        var grabFocus = true
        /** Bumped when the focused item has gone, to lay the list out afresh with focus on its neighbour. */
        var generation by mutableStateOf(0)
        /** Something was watched or marked further down; reload on the way back up. */
        var stale = false
        val isOnDeck get() = node?.kind == "continue_watching"
        val isSearch get() = node?.kind == SEARCH
        val isLibrary get() = node?.kind == "library_movie" || node?.kind == "library_show"
        val isDetail get() = node != null && !node.container && !isSearch
    }

    private val stack = mutableStateListOf<Level>()
    private var server = 0

    private class MenuAction(val label: String, val run: () -> Unit)
    private class Menu(val title: String, val actions: List<MenuAction>)

    /**
     * Drawn over the list; focus stays on the item underneath (moving it
     * here and back would lose the item) and [dispatchKeyEvent] has the keys.
     */
    private val menu = mutableStateOf<Menu?>(null)
    private val menuIndex = mutableStateOf(0)
    /** Key of the item with focus, or null when it's on the tabs or search box. */
    private val focusedKey = mutableStateOf<String?>(null)
    private var okDown: KeyEvent? = null
    private var okHeld = false
    private var menuKeyDown = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        server = intent.getIntExtra(EXTRA_SERVER, 0)
        val name = intent.getStringExtra(EXTRA_NAME).orEmpty()
        if (stack.isEmpty()) push(Level(null, name))

        setContent {
            RadiotimesTheme {
                Surface(Modifier.fillMaxSize(), color = Palette.background) {
                    BackHandler {
                        if (stack.size > 1) pop() else finish()
                    }
                    val level = stack.lastOrNull() ?: return@Surface
                    val detail = level.detail
                    when {
                        level.isDetail && detail != null -> PlexDetailScreen(
                            detail,
                            onMark = { watched -> mark(level.node!!, watched) },
                            onPlay = { fromStart ->
                                // Watched/in-progress state will move on.
                                stack.forEach { it.stale = true }
                                startActivity(VodPlayerActivity.intent(this@PlexActivity, server, detail.json, fromStart))
                            },
                        )
                        else -> Browser(path = stack.map { it.title }, level = level, onOpen = ::open, onSearch = ::search, onView = ::switchView)
                    }
                    menu.value?.let { ActionMenu(it.title, it.actions.map { a -> a.label }, menuIndex.value) }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Back from the player: watched/in-progress state has moved on.
        stack.lastOrNull()?.takeIf { it.items != null || it.detail != null }?.let { reload(it) }
    }

    private fun pop() {
        focusedKey.value = null
        stack.removeAt(stack.lastIndex)
        // The libraries themselves have no watched state.
        stack.last().takeIf { it.stale && it.node != null }?.let { reload(it) }
    }

    private fun push(level: Level) {
        focusedKey.value = null
        stack.add(level)
        reload(level)
    }

    private fun reload(level: Level) {
        if (level.isSearch && level.query.isBlank()) {
            level.items = emptyList()
            return
        }
        level.stale = false
        val view = level.view
        val query = level.query
        lifecycleScope.launch {
            val json = when {
                level.isSearch -> Engine.callPlex("plex_search", server, level.query)
                level.isDetail -> Engine.callPlex("plex_resolve", server, level.node!!.json)
                level.isLibrary -> Engine.callPlex("plex_library_view", server, level.node!!.json, level.view)
                else -> Engine.callPlex("plex_children", server, level.node?.json)
            }
            // The tab or search moved on meanwhile; its own load is coming.
            if (level.view != view || level.query != query) return@launch
            val error = bridgeError(json)
            if (error != null) {
                level.stale = true // still needs it, next time up
                level.error = redactTokens(error)
                Log.w(TAG, "plex | ${level.title}: ${level.error}")
                return@launch
            }
            level.error = null
            when {
                level.isDetail -> level.detail = PlexDetail(json)
                level.node == null -> level.items = listOf(searchNode) + parsePlexNodes(json)
                else -> show(level, parsePlexNodes(json))
            }
        }
    }

    /** Replace a list, keeping focus where it was, or on whatever took that place if the item has gone. */
    private fun show(level: Level, items: List<PlexNode>) {
        val old = level.items
        if (old != null && level === stack.lastOrNull()) {
            val was = focusedKey.value?.let { key -> old.indexOfFirst { it.key == key } }?.takeIf { it >= 0 }
            if (was != null && items.none { it.key == old[was].key }) {
                level.focus = was.coerceIn(0, (items.size - 1).coerceAtLeast(0))
                level.grabFocus = true
                level.generation++
                focusedKey.value = null
            }
        }
        level.items = items
    }

    private val PlexNode.key get() = kind + ratingKey

    private fun actionsFor(level: Level, node: PlexNode, watched: Boolean, started: Boolean): List<MenuAction> = buildList {
        if (node.kind !in MARKABLE) return@buildList
        // Part-watched can go either way.
        if (!watched) add(MenuAction("Mark as watched") { mark(node, true) })
        if (watched || started) add(MenuAction("Mark as unwatched") { mark(node, false) })
        if (level.isOnDeck) add(MenuAction("Remove from On Deck") { removeFromOnDeck(node) })
    }

    /** The menu for the focused item (or the details page showing), or null if it has none. */
    private fun menuFor(level: Level): Menu? {
        val detail = level.detail
        if (level.isDetail) {
            val watched = detail?.watched ?: return null
            return Menu(detail.title, actionsFor(level, level.node!!, watched, detail.resumeSeconds != null))
        }
        val node = level.items?.find { it.key == focusedKey.value } ?: return null
        val title = node.seriesTitle?.let { "$it  ·  ${node.title}" } ?: node.title
        return Menu(title, actionsFor(level, node, node.watched, node.progress != null)).takeIf { it.actions.isNotEmpty() }
    }

    private fun openMenu(m: Menu) {
        menuIndex.value = 0
        menu.value = m
    }

    private fun mark(node: PlexNode, watched: Boolean) =
        change("Couldn't mark ${node.title}") { Engine.callPlex("plex_mark", server, node.ratingKey, watched) }

    private fun removeFromOnDeck(node: PlexNode) =
        change("Couldn't remove ${node.title}") { Engine.callPlex("plex_remove_on_deck", server, node.ratingKey) }

    private fun change(failure: String, call: suspend () -> String) {
        lifecycleScope.launch {
            val error = bridgeError(call())
            if (error != null) {
                Log.w(TAG, "plex | $failure: ${redactTokens(error)}")
                Toast.makeText(this@PlexActivity, "$failure: ${redactTokens(error)}", Toast.LENGTH_LONG).show()
                return@launch
            }
            stack.forEach { it.stale = true }
            WatchNext.requestSync()
            stack.lastOrNull()?.takeIf { it.node != null && (it.items != null || it.detail != null) }?.let { reload(it) }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val ok = event.keyCode in OK_KEYS
        val up = event.action == KeyEvent.ACTION_UP
        // ☰ acts on its own press and release, so a release that began
        // elsewhere (the player closing) does nothing here.
        if (event.keyCode == KeyEvent.KEYCODE_MENU) {
            if (!up) {
                menuKeyDown = true
            } else if (menuKeyDown) {
                menuKeyDown = false
                if (menu.value != null) menu.value = null else stack.lastOrNull()?.let(::menuFor)?.let(::openMenu)
            }
            return true
        }
        val open = menu.value
        if (open != null) {
            when {
                // The release that ends the hold which opened the menu isn't a choice.
                ok && okHeld -> if (up) okHeld = false
                ok && !up -> if (event.repeatCount == 0) okDown = event
                ok -> if (okDown != null) {
                    okDown = null
                    menu.value = null
                    open.actions[menuIndex.value].run()
                }
                event.keyCode == KeyEvent.KEYCODE_BACK -> if (up) menu.value = null
                event.keyCode == KeyEvent.KEYCODE_DPAD_UP -> if (!up) menuIndex.value = (menuIndex.value - 1).coerceAtLeast(0)
                event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN ->
                    if (!up) menuIndex.value = (menuIndex.value + 1).coerceAtMost(open.actions.lastIndex)
                // Volume, media keys and the like.
                event.keyCode !in ARROWS -> return super.dispatchKeyEvent(event)
            }
            return true
        }
        if (ok && okHeld) { // the menu was closed with OK still down
            if (up) okHeld = false
            return true
        }
        // On a list item OK's press is kept back until it's known to be a
        // tap: the item acts on release, and must see neither half of a hold.
        if (ok && !up && event.repeatCount == 0) {
            val level = stack.lastOrNull()
            if (level != null && !level.isDetail && menuFor(level) != null) {
                okDown = event
                return true
            }
            okDown = null
        }
        val held = okDown
        if (ok && held != null) {
            okDown = null
            if (up) {
                super.dispatchKeyEvent(held)
                return super.dispatchKeyEvent(event)
            }
            // First repeat: a hold.
            okHeld = true
            stack.lastOrNull()?.let(::menuFor)?.let(::openMenu)
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onPause() {
        super.onPause()
        okDown = null
        okHeld = false
        menuKeyDown = false
    }

    private fun switchView(view: String) {
        val level = stack.lastOrNull()?.takeIf { it.isLibrary && it.view != view } ?: return
        level.view = view
        level.items = null
        level.focus = 0
        level.grabFocus = false
        reload(level)
    }

    private fun search(query: String) {
        val level = stack.lastOrNull()?.takeIf { it.isSearch } ?: return
        level.query = query.trim()
        level.items = null
        reload(level)
    }

    /** Containers and Search open a list; a movie or episode opens its details page. */
    private fun open(node: PlexNode, index: Int) {
        stack.lastOrNull()?.focus = index
        push(Level(node, node.title))
    }

    companion object {
        private const val EXTRA_SERVER = "server"
        private const val EXTRA_NAME = "name"
        private const val SEARCH = "search"
        private val MARKABLE = setOf("movie", "episode", "season")
        private val OK_KEYS = intArrayOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)
        private val ARROWS = intArrayOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
        )

        /** A tile at the top of the libraries, not a Plex node. */
        private val searchNode = PlexNode(
            ratingKey = SEARCH, title = "Search", kind = SEARCH, container = true,
            subtitle = "Movies, shows and episodes", thumb = null, watched = false, progress = null,
            year = null, seriesTitle = null, seasonThumb = null, json = "{}",
        )

        fun intent(context: Context, server: PlexServer): Intent =
            Intent(context, PlexActivity::class.java)
                .putExtra(EXTRA_SERVER, server.index)
                .putExtra(EXTRA_NAME, server.name)
    }

    @Composable
    private fun Browser(
        path: List<String>,
        level: Level,
        onOpen: (PlexNode, Int) -> Unit,
        onSearch: (String) -> Unit,
        onView: (String) -> Unit,
    ) {
        var lastKey by remember(level, level.view) { mutableStateOf<String?>(null) }
        // By key, so a reload (watched state moved on) shows here too.
        val focused = level.items?.find { it.key == lastKey }
        val onFocus = { node: PlexNode, has: Boolean ->
            if (has) {
                lastKey = node.key
                focusedKey.value = node.key
            } else if (focusedKey.value == node.key) {
                focusedKey.value = null
            }
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Plex", color = Palette.accent, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(14.dp))
                Text(
                    path.joinToString("  ›  "),
                    color = Palette.text, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(clockText(rememberNow()), color = Palette.text, fontSize = 20.sp)
            }
            Spacer(Modifier.height(10.dp))
            if (level.isSearch) {
                SearchBox(level.query, onSearch)
                Spacer(Modifier.height(8.dp))
            }
            FocusedSummary(focused, focused?.kind in MARKABLE, Modifier.fillMaxWidth().height(78.dp))
            if (level.isLibrary) {
                ViewTabs(level.view, onView)
                Spacer(Modifier.height(10.dp))
            }
            Spacer(Modifier.height(8.dp))
            val items = level.items
            when {
                level.isSearch && level.query.isBlank() -> Message("Type a title, then press Search on the keyboard")
                level.isSearch && items != null && items.isEmpty() -> Message("Nothing found for \u201c${level.query}\u201d")
                level.error != null && items == null -> Message("Couldn't load: ${level.error}")
                items == null -> Message("Loading…")
                items.isEmpty() -> Message("Nothing here")
                level.node == null -> Tiles(items, level.focus, onFocus, onOpen)
                level.node.kind == "season" -> key(level.generation) { Episodes(items, level.focus, onFocus, onOpen) }
                else -> key(level.generation) { Posters(items, level.focus, level.grabFocus, onFocus, onOpen) }
            }
        }
    }
}

/** All · Recently Added · Recently Released. Like the channel groups, focusing a tab selects it. */
@Composable
private fun ViewTabs(current: String, onView: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for ((view, label) in listOf("all" to "All", "recently_added" to "Recently Added", "recently_released" to "Recently Released")) {
            var hasFocus by remember { mutableStateOf(false) }
            val selected = view == current
            Text(
                label,
                color = if (selected || hasFocus) Palette.text else Palette.dim,
                fontSize = 15.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        when {
                            hasFocus -> Palette.focus
                            selected -> Color(0x1AFFFFFF)
                            else -> Color.Transparent
                        },
                    )
                    .border(2.dp, if (hasFocus) Palette.text else Color.Transparent, RoundedCornerShape(18.dp))
                    .onFocusChanged { hasFocus = it.isFocused; if (it.isFocused) onView(view) }
                    .clickable { onView(view) }
                    .padding(horizontal = 16.dp, vertical = 7.dp),
            )
        }
    }
}

/**
 * The one place focus may start on a text field: here typing is the
 * point. OK opens the keyboard; its Search key runs the search.
 */
@Composable
private fun SearchBox(initial: String, onSearch: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val requester = remember { FocusRequester() }
    androidx.compose.material3.OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        label = { Text("Search") },
        singleLine = true,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { if (text.isNotBlank()) onSearch(text) }),
        modifier = Modifier.width(600.dp).focusRequester(requester),
    )
    LaunchedEffect(Unit) { if (initial.isBlank()) runCatching { requester.requestFocus() } }
}

@Composable
private fun Message(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(text, color = Palette.dim, fontSize = 18.sp) }
}

@Composable
private fun FocusedSummary(node: PlexNode?, hasMenu: Boolean, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        node ?: return@Column
        // An episode's subtitle already names the show ("Show · S01E04 · …").
        Text(
            node.title,
            color = Palette.text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            node.subtitle?.let { Text(it, color = Palette.dim, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            if (node.watched) Text("   ✓ watched", color = Palette.accent, fontSize = 15.sp)
            if (hasMenu) Text("   Hold OK or ☰ for options", color = Palette.dim, fontSize = 13.sp, maxLines = 1)
        }
        node.progress?.let { ProgressBar(it, Modifier.width(240.dp)) }
    }
}

/** Display only: PlexActivity moves [selected] and acts on it. */
@Composable
private fun ActionMenu(title: String, labels: List<String>, selected: Int) {
    Box(Modifier.fillMaxSize().background(Color(0xB3000000)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(380.dp).clip(RoundedCornerShape(12.dp)).background(Palette.surface).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, color = Palette.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            labels.forEachIndexed { i, label ->
                Text(
                    label,
                    color = Palette.text, fontSize = 17.sp,
                    modifier = Modifier.fillMaxWidth().card(i == selected)
                        .background(if (i == selected) Palette.focus else Color.Transparent)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
            Text("OK  choose      Back  cancel", color = Palette.dim, fontSize = 13.sp)
        }
    }
}

/** Focus goes to `index` once that item is laid out (first visit: 0; coming back up: where you were). */
@Composable
private fun rememberRestoredFocus(index: Int, enabled: Boolean = true): FocusRequester {
    val requester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (!enabled) return@LaunchedEffect
        repeat(60) {
            if (runCatching { requester.requestFocus() }.isSuccess) return@LaunchedEffect
            delay(30)
        }
    }
    return requester
}

@Composable
private fun Modifier.card(focused: Boolean): Modifier =
    this
        .clip(RoundedCornerShape(8.dp))
        .border(3.dp, if (focused) Palette.text else Color.Transparent, RoundedCornerShape(8.dp))

@Composable
private fun Tiles(items: List<PlexNode>, focus: Int, onFocus: (PlexNode, Boolean) -> Unit, onOpen: (PlexNode, Int) -> Unit) {
    val state = rememberLazyGridState(initialFirstVisibleItemIndex = focus)
    val requester = rememberRestoredFocus(focus)
    LazyVerticalGrid(
        columns = GridCells.Fixed(4), state = state,
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(4.dp),
    ) {
        itemsIndexed(items, key = { _, n -> n.kind + n.ratingKey }) { i, node ->
            var hasFocus by remember { mutableStateOf(false) }
            Box(
                Modifier
                    .height(72.dp)
                    .then(if (i == focus) Modifier.focusRequester(requester) else Modifier)
                    .card(hasFocus)
                    .background(if (hasFocus) Palette.focus else Palette.surface)
                    .onFocusChanged { hasFocus = it.isFocused; onFocus(node, it.isFocused) }
                    .clickable { onOpen(node, i) }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Column {
                    Text(node.title, color = Palette.text, fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    node.subtitle?.let { Text(it, color = Palette.dim, fontSize = 12.sp, maxLines = 1) }
                }
            }
        }
    }
}

@Composable
private fun Posters(items: List<PlexNode>, focus: Int, grabFocus: Boolean, onFocus: (PlexNode, Boolean) -> Unit, onOpen: (PlexNode, Int) -> Unit) {
    val state = rememberLazyGridState(initialFirstVisibleItemIndex = focus)
    val requester = rememberRestoredFocus(focus, enabled = grabFocus)
    LazyVerticalGrid(
        columns = GridCells.Fixed(7), state = state,
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(4.dp),
    ) {
        itemsIndexed(items, key = { _, n -> n.kind + n.ratingKey }) { i, node ->
            var hasFocus by remember { mutableStateOf(false) }
            Column(
                Modifier
                    .then(if (i == focus) Modifier.focusRequester(requester) else Modifier)
                    .onFocusChanged { hasFocus = it.isFocused; onFocus(node, it.isFocused) }
                    .clickable { onOpen(node, i) },
            ) {
                Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).card(hasFocus).background(Palette.surface)) {
                    val image = if (node.isEpisode) node.seasonThumb ?: node.thumb else node.thumb
                    if (image != null) {
                        AsyncImage(model = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        Text(node.title, color = Palette.dim, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
                    }
                    if (node.watched) {
                        Text(
                            "✓", color = Color.White, fontSize = 13.sp,
                            modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).clip(RoundedCornerShape(10.dp))
                                .background(Palette.accent).padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                    node.progress?.let {
                        ProgressBar(it, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(6.dp))
                    }
                }
                Text(
                    // An episode's own title ("Episode 7") means little under a
                    // poster; the show's name says what it is.
                    (if (node.isEpisode) node.seriesTitle else null) ?: node.title,
                    color = if (hasFocus) Palette.text else Palette.dim, fontSize = 12.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun Episodes(items: List<PlexNode>, focus: Int, onFocus: (PlexNode, Boolean) -> Unit, onOpen: (PlexNode, Int) -> Unit) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = focus)
    val requester = rememberRestoredFocus(focus)
    LazyColumn(state = state, verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(4.dp)) {
        itemsIndexed(items, key = { _, n -> n.ratingKey }) { i, node ->
            var hasFocus by remember { mutableStateOf(false) }
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(if (i == focus) Modifier.focusRequester(requester) else Modifier)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (hasFocus) Palette.focus else Color.Transparent)
                    .onFocusChanged { hasFocus = it.isFocused; onFocus(node, it.isFocused) }
                    .clickable { onOpen(node, i) }
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(Modifier.size(160.dp, 90.dp).clip(RoundedCornerShape(6.dp)).background(Palette.surface)) {
                    node.thumb?.let { AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                    node.progress?.let { ProgressBar(it, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(5.dp)) }
                }
                Column(Modifier.weight(1f)) {
                    Text(node.title, color = Palette.text, fontSize = 18.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    node.subtitle?.let { Text(it, color = Palette.dim, fontSize = 14.sp, maxLines = 1) }
                }
                if (node.watched) Text("✓", color = Palette.accent, fontSize = 18.sp)
            }
        }
    }
}
