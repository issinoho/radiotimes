package com.issinoho.radiotimes

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * Where a "Continue watching" card on the Android TV home screen lands
 * (see [WatchNext]): resolve the movie or episode and play it from where
 * it was left. Exported so the launcher can start it, so it trusts its
 * extras only as far as "this item on this server": the item is rebuilt
 * from a numeric rating key and a kind, and the server must be one the
 * user linked.
 */
class WatchNextActivity : ComponentActivity() {
    private val status = mutableStateOf("Opening…")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            RadiotimesTheme {
                Surface(Modifier.fillMaxSize(), color = Palette.background) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(status.value, color = Palette.text, fontSize = 22.sp)
                    }
                }
            }
        }
        val sid = intent.getStringExtra(EXTRA_SERVER_ID)
        val node = watchNextNode(intent.getStringExtra(EXTRA_RATING_KEY), intent.getStringExtra(EXTRA_KIND), intent.getStringExtra(EXTRA_TITLE))
        if (sid == null || node == null) return fail("That item can't be opened")
        status.value = intent.getStringExtra(EXTRA_TITLE)?.ifBlank { null }?.let { "Opening $it…" } ?: "Opening…"
        lifecycleScope.launch {
            if (Prefs.plexLinks(this@WatchNextActivity).isEmpty()) return@launch fail("Plex isn't set up")
            // Straight from the home screen the process may be new, and the
            // servers still being configured (RadiotimesApp starts that).
            val server = withTimeoutOrNull(20_000) {
                Plex.servers.first { list -> list.any { WatchNext.serverId(it) == sid } }.first { WatchNext.serverId(it) == sid }
            } ?: return@launch fail("That Plex server isn't linked any more")
            val json = Engine.callPlex("plex_resolve", server.index, node)
            val error = bridgeError(json)
            if (error != null) {
                Log.w(TAG, "watch next | couldn't open: ${redactTokens(error)}")
                WatchNext.requestSync()
                return@launch fail("Couldn't open it: ${redactTokens(error)}")
            }
            Log.i(TAG, "watch next | resuming ${JSONObject(node).optString("kind")} on ${server.label}")
            startActivity(VodPlayerActivity.intent(this@WatchNextActivity, server.index, json))
            finish()
        }
    }

    private fun fail(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        finish()
    }

    companion object {
        private const val EXTRA_SERVER_ID = "server_id"
        private const val EXTRA_RATING_KEY = "rating_key"
        private const val EXTRA_KIND = "kind"
        private const val EXTRA_TITLE = "title"

        fun intent(context: Context, serverId: String, node: JSONObject): Intent =
            Intent(context, WatchNextActivity::class.java)
                .putExtra(EXTRA_SERVER_ID, serverId)
                .putExtra(EXTRA_RATING_KEY, node.getString("rating_key"))
                .putExtra(EXTRA_KIND, node.getString("kind"))
                .putExtra(EXTRA_TITLE, node.optString("title"))
    }
}
