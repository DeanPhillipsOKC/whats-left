package dev.whatsleft.app

import android.content.Intent
import android.graphics.Color
import android.media.AudioManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import dev.whatsleft.app.raid.JournalScreen
import dev.whatsleft.app.raid.MoreScreen
import dev.whatsleft.app.raid.RaidScreen
import dev.whatsleft.app.raid.RaidViewModel

/** Android refuses to pass on more than about a megabyte. */
private const val MOST_SHARED = 500

class MainActivity : ComponentActivity() {
    private val raid: RaidViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The clock is on the dark of the map, and the bar at the bottom on the paper of the dock.
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT))
        volumeControlStream = AudioManager.STREAM_MUSIC
        setContent {
            var open by rememberSaveable { mutableStateOf("") }
            // These two are paper from top to bottom.
            LaunchedEffect(open) { WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = open.isNotEmpty() }
            BackHandler(open.isNotEmpty()) { open = "" }
            when (open) {
                "journal" -> {
                    val runs = remember { raid.pastRuns() }
                    JournalScreen(runs, onShare = { share(runs) }, onClose = { open = "" })
                }
                "more" -> MoreScreen(remember { raid.soundLicenses() }, raid.speaker.on, raid.speaker::turn, onClose = { open = "" })
                else -> RaidScreen(raid.game, raid::goIn, raid::choose, raid::newRun, onOpenJournal = { open = "journal" }, onOpenMore = { open = "more" }, raid.speaker)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        raid.speaker.hush()
    }

    /** Nothing leaves the phone unless Dean picks where to send it. */
    private fun share(runs: List<String>) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, runs.takeLast(MOST_SHARED).joinToString("\n"))
        startActivity(Intent.createChooser(send, null))
    }
}
