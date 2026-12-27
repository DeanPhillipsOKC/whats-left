package dev.whatsleft.app.raid

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import dev.whatsleft.content.loadContent
import dev.whatsleft.storage.RaidLog
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.random.Random

private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

/** Keeps the raid while the screen turns or the app is in the background. Saving it for good comes with milestone 2. */
class RaidViewModel(app: Application) : AndroidViewModel(app) {
    private val content = loadContent()
    private val log = RaidLog(File(app.filesDir, "raids.txt"))

    var game by mutableStateOf(newGame())
        private set

    fun choose(choice: Choice) {
        val next = game.after(choice.action)
        // A second tap gives the same game back, so a raid is never logged twice.
        if (next === game) return
        game = next
        next.record?.let { log.add("${LocalDateTime.now().format(TIME)} · $it") }
    }

    fun goIn() {
        game = game.goIn()
    }

    fun newRaid() {
        game = newGame()
    }

    /** Every raid that ended on this phone, oldest first. */
    fun pastRaids(): List<String> = log.read()

    // Only the seed comes from outside. Everything after it is repeatable.
    private fun newGame() = RaidGame.start(content, seed = Random.nextLong(), content.buildings.keys.random())
}
