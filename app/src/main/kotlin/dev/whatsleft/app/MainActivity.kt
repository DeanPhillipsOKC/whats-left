package dev.whatsleft.app

import android.content.Intent
import android.graphics.Color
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
import dev.whatsleft.app.raid.LogScreen
import dev.whatsleft.app.raid.RaidScreen
import dev.whatsleft.app.raid.RaidViewModel

/** Android refuses to pass on more than about a megabyte. */
private const val MOST_SHARED = 500

class MainActivity : ComponentActivity() {
    private val raid: RaidViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The paper is light in every theme, so the clock and battery have to stay dark.
        val bars = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        setContent {
            var logOpen by rememberSaveable { mutableStateOf(false) }
            if (logOpen) {
                val raids = remember { raid.pastRaids() }
                BackHandler { logOpen = false }
                LogScreen(raids, onShare = { share(raids) }, onClose = { logOpen = false })
            } else {
                RaidScreen(raid.game, raid::goIn, raid::choose, raid::newRaid, onOpenLog = { logOpen = true })
            }
        }
    }

    /** Nothing leaves the phone unless Dean picks where to send it. */
    private fun share(raids: List<String>) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, raids.takeLast(MOST_SHARED).joinToString("\n"))
        startActivity(Intent.createChooser(send, null))
    }
}
