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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import dev.whatsleft.app.raid.AboutScreen
import dev.whatsleft.app.raid.MoreScreen
import dev.whatsleft.app.raid.RaidScreen
import dev.whatsleft.app.raid.RaidViewModel

/** Android refuses to pass on more than about a megabyte. */
private const val MOST_SHARED = 500

class MainActivity : ComponentActivity() {
    private val raid: RaidViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The clock and battery are dark on light paper, and light at night.
        val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        volumeControlStream = AudioManager.STREAM_MUSIC
        setContent {
            var moreOpen by rememberSaveable { mutableStateOf(false) }
            var aboutOpen by rememberSaveable { mutableStateOf(false) }
            if (aboutOpen) {
                BackHandler { aboutOpen = false }
                AboutScreen(remember { raid.soundLicenses() }, onClose = { aboutOpen = false })
            } else if (moreOpen) {
                val runs = remember { raid.pastRuns() }
                val speaker = raid.speaker
                BackHandler { moreOpen = false }
                MoreScreen(runs, speaker.on, speaker::turn, onAbout = { aboutOpen = true }, onShare = { share(runs) }, onClose = { moreOpen = false })
            } else {
                RaidScreen(raid.game, raid::goIn, raid::choose, raid::newRun, onOpenMore = { moreOpen = true }, raid.speaker)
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
