package dev.whatsleft.app.raid

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import dev.whatsleft.content.loadContent
import dev.whatsleft.storage.BestScore
import dev.whatsleft.storage.RaidLog
import dev.whatsleft.storage.RunFile
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.random.Random

private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

/** Keeps the run, also when Android closes the app. */
class RaidViewModel(app: Application) : AndroidViewModel(app) {
    private val content = loadContent()
    private val log = RaidLog(File(app.filesDir, "raids.txt"))
    private val best = BestScore(File(app.filesDir, "best.txt"))
    private val run = RunFile(File(app.filesDir, "run.txt"))

    val speaker = PhoneSpeaker(app)

    private val saved = resume(run.read(), content, ::newGame)?.also(::rewind)

    var game by mutableStateOf(saved ?: newGame().also(::keep))
        private set

    /** The run from last time, unless it is over or never really began. */
    val unfinished = saved?.takeIf { it.summary == null && (it.view.place > 1 || it.opening == null) }?.run { Unfinished(view.building) }

    val bestScore: Int get() = best.read()

    fun choose(choice: Choice) {
        val next = game.after(choice.action)
        // A second tap gives the same game back, so a run is never logged twice.
        if (next === game) return
        game = next
        if (next.door != null) keep(next) else run.add(next.lineAfter(choice.action))
        if (next.summary != null) best.keep(next.score)
        next.record?.let { log.add("${LocalDateTime.now().format(TIME)} · $it") }
    }

    fun goIn() {
        val next = game.goIn()
        if (next === game) return
        game = next
        run.add(next.lineAfter(null))
    }

    fun newRun() {
        game = newGame().also(::keep)
    }

    /** Every run that ended on this phone, oldest first. */
    fun pastRuns(): List<String> = log.read()

    /** Where every sound in the app is from, and under which license. */
    fun soundLicenses(): List<String> = getApplication<Application>().assets.open("licenses/sounds.txt").bufferedReader().use { it.readLines() }

    override fun onCleared() = speaker.release()

    /** The whole moment takes the place of everything before it. */
    private fun keep(game: RaidGame) = run.begin(game.lineAfter(null))

    /** Back at a door means that the actions after it no longer hold. */
    private fun rewind(game: RaidGame) {
        if (game.door != null) keep(game)
    }

    // Only the seed comes from outside. Everything after it is repeatable.
    private fun newGame() = RaidGame.start(content, seed = Random.nextLong(), best.read())
}
