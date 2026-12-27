package dev.whatsleft.app.raid

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import dev.whatsleft.content.loadContent
import dev.whatsleft.storage.BestScore
import dev.whatsleft.storage.RaidLog
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.random.Random

private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

/** Keeps the run while the screen turns or the app is in the background. Saving it for good comes with milestone 2. */
class RaidViewModel(app: Application) : AndroidViewModel(app) {
    private val content = loadContent()
    private val log = RaidLog(File(app.filesDir, "raids.txt"))
    private val best = BestScore(File(app.filesDir, "best.txt"))

    val speaker = PhoneSpeaker(app)

    var game by mutableStateOf(newGame())
        private set

    fun choose(choice: Choice) {
        val next = game.after(choice.action)
        // A second tap gives the same game back, so a run is never logged twice.
        if (next === game) return
        game = next
        if (next.summary != null) best.keep(next.score)
        next.record?.let { log.add("${LocalDateTime.now().format(TIME)} · $it") }
    }

    fun goIn() {
        game = game.goIn()
    }

    fun newRun() {
        game = newGame()
    }

    /** Every run that ended on this phone, oldest first. */
    fun pastRuns(): List<String> = log.read()

    /** Where every sound in the app is from, and under which license. */
    fun soundLicenses(): List<String> = getApplication<Application>().assets.open("licenses/sounds.txt").bufferedReader().use { it.readLines() }

    override fun onCleared() = speaker.release()

    // Only the seed comes from outside. Everything after it is repeatable.
    private fun newGame() = RaidGame.start(content, seed = Random.nextLong(), best.read())
}
