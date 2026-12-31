package dev.whatsleft.app

import android.content.ClipData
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
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import dev.whatsleft.app.home.HomeScreen
import dev.whatsleft.app.journal.Told
import dev.whatsleft.app.raid.JournalScreen
import dev.whatsleft.app.raid.MoreScreen
import dev.whatsleft.app.raid.RaidScreen
import dev.whatsleft.app.raid.RaidViewModel
import dev.whatsleft.app.raid.TitleScreen
import dev.whatsleft.app.who.WhoScreen
import java.io.File
import kotlin.random.Random

class MainActivity : ComponentActivity() {
    private val raid: RaidViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The clock is on the dark of the map, and the bar at the bottom on the paper of the dock.
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT))
        volumeControlStream = AudioManager.STREAM_MUSIC
        setContent {
            var open by rememberSaveable { mutableStateOf("title") }
            var back by rememberSaveable { mutableStateOf("") }
            // These two are paper from top to bottom.
            LaunchedEffect(open) { WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = open == "journal" || open == "more" }
            // What a screen has open closes first. After that the title says where the game was left, and only from there it closes.
            BackHandler(open != "title") { open = if (open == "") "title" else back }
            fun show(page: String) {
                back = open
                open = page
            }
            // Nobody is left where they lived, so somebody else begins somewhere else.
            fun orBegin(goOn: () -> Unit) = if (raid.isLost) show("who") else goOn()
            // Reading something else is not thinking about the next move.
            LaunchedEffect(open) { if (open == "") raid.look() }
            when (open) {
                "journal" -> {
                    var moves by remember { mutableStateOf<List<Told>?>(null) }
                    LaunchedEffect(Unit) { raid.readJournal { moves = it } }
                    JournalScreen(moves, remember { raid.pastRuns() }, onShare = { raid.shareJournal(::share) }, onClose = { open = back })
                }
                "more" -> MoreScreen(remember { raid.soundLicenses() }, raid.speaker.on, raid.speaker::turn, raid.falls, raid::choose, onClose = { open = back })
                "who" -> WhoScreen(raid.content, Random::nextLong, onBack = { open = back }) {
                    raid.newHome(it)
                    open = ""
                }
                "title" -> TitleScreen(
                    raid.unfinished, raid.longestLife,
                    onContinue = { open = "" },
                    onNewHome = { show("who") },
                    onOpenJournal = { show("journal") }, onOpenMore = { show("more") },
                )
                else -> {
                    val inside = raid.raid
                    if (inside == null) {
                        HomeScreen(raid.home, raid::choose, raid::goOut, { orBegin(raid::goOn) }, onOpenJournal = { show("journal") }, onOpenMore = { show("more") })
                    } else {
                        RaidScreen(inside, raid::goIn, { raid.choose(it.action) }, { orBegin(raid::goHome) }, onOpenJournal = { show("journal") }, onOpenMore = { show("more") }, raid.speaker)
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        raid.look()
    }

    override fun onStop() {
        super.onStop()
        raid.speaker.hush()
    }

    /** Nothing leaves the phone unless Dean picks where to send it. */
    private fun share(journal: File) {
        val file = FileProvider.getUriForFile(this, "$packageName.shared", journal)
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, file).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // The list of apps shows its name, and is allowed to read it.
        send.clipData = ClipData.newRawUri(journal.name, file)
        startActivity(Intent.createChooser(send, null))
    }
}
