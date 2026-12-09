package com.issinoho.radiotimes

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.tvprovider.media.tv.TvContractCompat
import androidx.tvprovider.media.tv.WatchNextProgram
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Plex's On Deck in Android TV / Google TV's "Continue watching" row
 * (the TvProvider's Watch Next table). Not on Fire TV: its home screen
 * only takes that row from Amazon catalog partners, so nothing is done
 * there at all, not even the On Deck fetch.
 *
 * Each card is keyed `plex/<server id>/<rating key>`; the server id is a
 * hash of the server's base URL, so relinking or reordering servers
 * doesn't point a card at the wrong one. Artwork URLs carry the Plex
 * token, so the launcher is never given one: the image is downloaded here
 * and served back by [WatchNextArt]. Selecting a card opens
 * [WatchNextActivity], which resumes it.
 */
object WatchNext {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val requests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private const val PREFIX = "plex/"
    private const val ART_DIR = "watchnext"

    fun supported(context: Context): Boolean {
        val pm = context.packageManager
        return !pm.hasSystemFeature("amazon.hardware.fire_tv") &&
            pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) &&
            pm.resolveContentProvider(TvContractCompat.AUTHORITY, 0) != null
    }

    /** Keep the row in step from launch on: whenever the servers change, and on [requestSync]. */
    @OptIn(FlowPreview::class)
    fun start(context: Context) {
        val app = context.applicationContext
        if (!supported(app)) return
        // Bursts (several servers coming up, a player stopping and its
        // screen reloading) settle into one pass; passes never overlap.
        scope.launch { requests.debounce(3_000).collect { sync(app) } }
        scope.launch { Plex.servers.collect { requestSync() } }
    }

    /** Something may have moved On Deck: a play stopped, an item was marked or removed. */
    fun requestSync() {
        requests.tryEmit(Unit)
    }

    /** A Plex server's stable id for cards and deep links. */
    fun serverId(server: PlexServer): String? = server.baseUrl?.let { sha1(it).take(16) }

    private suspend fun sync(context: Context) {
        val links = Prefs.plexLinks(context)
        val servers = Plex.servers.value
        // Not configured yet this launch: leave the row as it was.
        if (links.isNotEmpty() && servers.isEmpty()) return
        val existing = try {
            withContext(Dispatchers.IO) { ours(context) }
        } catch (e: Exception) {
            Log.w(TAG, "watch next | can't read the row: ${e.javaClass.simpleName}")
            return
        }
        val keep = mutableSetOf<String>()
        for (server in servers.filter { it.usable }) {
            val sid = serverId(server) ?: continue
            val json = if (server.reachable) Engine.callPlex("plex_watch_next", server.index) else null
            val error = json?.let(::bridgeError)
            if (json == null || error != null) {
                // Down for now: its cards stay as they were.
                error?.let { Log.w(TAG, "watch next | ${server.label}: ${redactTokens(it)}") }
                keep += existing.keys.filter { it.startsWith("$PREFIX$sid/") }
                continue
            }
            val items = JSONArray(json)
            for (i in 0 until items.length()) {
                val item = items.getJSONObject(i)
                val id = PREFIX + sid + "/" + item.getJSONObject("node").getString("rating_key")
                keep += id
                withContext(Dispatchers.IO) {
                    try {
                        put(context, id, sid, item, existing[id])
                    } catch (e: Exception) {
                        Log.w(TAG, "watch next | couldn't add ${item.optString("title")}: ${e.javaClass.simpleName}")
                    }
                }
            }
        }
        withContext(Dispatchers.IO) {
            for ((id, program) in existing) {
                if (id in keep) continue
                runCatching { context.contentResolver.delete(TvContractCompat.buildWatchNextProgramUri(program.id), null, null) }
            }
            val wanted = keep.map { artName(it) }.toSet()
            artDir(context).listFiles()?.filter { it.name !in wanted }?.forEach { it.delete() }
        }
        Log.i(TAG, "watch next | ${keep.size} in the row (${existing.size} were there)")
    }

    /** This app's own cards, by internal id (the provider only returns ours). */
    private fun ours(context: Context): Map<String, WatchNextProgram> {
        val out = mutableMapOf<String, WatchNextProgram>()
        context.contentResolver.query(
            TvContractCompat.WatchNextPrograms.CONTENT_URI, WatchNextProgram.PROJECTION, null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                val p = WatchNextProgram.fromCursor(c)
                val id = p.internalProviderId
                if (id == null || !id.startsWith(PREFIX)) {
                    continue
                }
                // A duplicate (shouldn't happen): drop it.
                if (out.put(id, p) != null) context.contentResolver.delete(TvContractCompat.buildWatchNextProgramUri(p.id), null, null)
            }
        }
        return out
    }

    private fun put(context: Context, id: String, sid: String, item: JSONObject, old: WatchNextProgram?) {
        val node = item.getJSONObject("node")
        val episode = node.getString("kind") == "episode"
        val position = item.int("position_ms")?.takeIf { it > 0 }
        val type = if (position == null && episode) {
            TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_NEXT
        } else {
            TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE
        }
        // Taken out of the row on the TV: stays out until it's watched further.
        if (old != null && !old.isBrowsable &&
            old.lastPlaybackPositionMillis.takeIf { it > 0 } == position &&
            old.watchNextType == type
        ) {
            return
        }
        val art = artFile(context, id)
        if (!art.exists()) item.str("image")?.let { download(it, art) }
        val title = item.optString("title")
        val b = WatchNextProgram.Builder()
            .setWatchNextType(type)
            .setType(if (episode) TvContractCompat.PreviewPrograms.TYPE_TV_EPISODE else TvContractCompat.PreviewPrograms.TYPE_MOVIE)
            .setLastEngagementTimeUtcMillis(
                item.long("last_viewed_ms") ?: old?.lastEngagementTimeUtcMillis?.takeIf { it > 0 } ?: System.currentTimeMillis(),
            )
            .setTitle(if (episode) item.str("series_title") ?: title else title)
            .setDescription(item.str("summary"))
            .setPosterArtAspectRatio(TvContractCompat.PreviewPrograms.ASPECT_RATIO_16_9)
            .setPosterArtUri(
                if (art.exists()) {
                    Uri.parse("content://${context.packageName}.watchnext/${art.name}")
                } else {
                    Uri.parse("android.resource://${context.packageName}/drawable/banner")
                },
            )
            .setInternalProviderId(id)
            .setContentId(id)
            .setIntent(WatchNextActivity.intent(context, sid, node))
        if (episode) {
            b.setEpisodeTitle(title)
            item.int("season")?.let { b.setSeasonNumber(it) }
            item.int("episode")?.let { b.setEpisodeNumber(it) }
        }
        item.str("year")?.let { b.setReleaseDate(it) }
        item.int("duration_ms")?.let { b.setDurationMillis(it) }
        position?.let { b.setLastPlaybackPositionMillis(it) }
        val values: ContentValues = b.build().toContentValues()
        val resolver = context.contentResolver
        when {
            old == null -> resolver.insert(TvContractCompat.WatchNextPrograms.CONTENT_URI, values)
            // An app can't make a card browsable again, so a removed one
            // that's been watched further is put back as a new card.
            !old.isBrowsable -> {
                resolver.delete(TvContractCompat.buildWatchNextProgramUri(old.id), null, null)
                resolver.insert(TvContractCompat.WatchNextPrograms.CONTENT_URI, values)
            }
            else -> resolver.update(TvContractCompat.buildWatchNextProgramUri(old.id), values, null, null)
        }
    }

    /** Never logs the URL: it carries the Plex token. */
    private fun download(url: String, to: File) {
        try {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 10_000
            conn.readTimeout = 15_000
            try {
                if (conn.responseCode != 200) {
                    Log.w(TAG, "watch next | artwork: HTTP ${conn.responseCode}")
                    return
                }
                to.parentFile?.mkdirs()
                val tmp = File(to.path + ".tmp")
                conn.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
                tmp.renameTo(to)
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            Log.w(TAG, "watch next | artwork: ${e.javaClass.simpleName}")
        }
    }

    fun artDir(context: Context) = File(context.filesDir, ART_DIR)
    private fun artName(id: String) = sha1(id) + ".jpg"
    private fun artFile(context: Context, id: String) = File(artDir(context), artName(id))

    private fun sha1(text: String) =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun JSONObject.str(key: String): String? = if (isNull(key)) null else optString(key).ifEmpty { null }
    private fun JSONObject.long(key: String): Long? = if (isNull(key) || !has(key)) null else optLong(key)
    private fun JSONObject.int(key: String): Int? = long(key)?.coerceIn(0, Int.MAX_VALUE.toLong())?.toInt()
}

/**
 * The Watch Next cards' artwork, for the launcher. Read-only, and only the
 * downloaded images: names are hashes, and anything else is refused. The
 * images themselves are just posters; it's their Plex URLs that are
 * private, and those never leave the app.
 */
class WatchNextArt : ContentProvider() {
    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        if (mode != "r") throw SecurityException("read-only")
        val name = uri.lastPathSegment?.takeIf { uri.pathSegments.size == 1 && NAME.matches(it) }
            ?: throw java.io.FileNotFoundException()
        val file = File(WatchNext.artDir(context!!), name)
        if (!file.isFile) throw java.io.FileNotFoundException()
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri) = "image/jpeg"
    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0

    private companion object {
        val NAME = Regex("[0-9a-f]{40}\\.jpg")
    }
}

/** Not an Intent extra the outside world can steer beyond "this movie or episode, on this server". */
internal fun watchNextNode(ratingKey: String?, kind: String?, title: String?): String? {
    if (ratingKey == null || !ratingKey.matches(Regex("[0-9]{1,12}")) || kind !in setOf("movie", "episode")) return null
    return JSONObject().put("rating_key", ratingKey).put("kind", kind).put("title", title.orEmpty()).toString()
}
