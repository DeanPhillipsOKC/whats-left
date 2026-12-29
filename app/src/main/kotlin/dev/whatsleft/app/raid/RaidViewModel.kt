package dev.whatsleft.app.raid

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import dev.whatsleft.app.home.HomeGame
import dev.whatsleft.app.home.openHome
import dev.whatsleft.app.home.saved
import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.town.TownAction
import dev.whatsleft.model.GameAction
import dev.whatsleft.storage.BestScore
import dev.whatsleft.storage.HomeFile
import dev.whatsleft.storage.RaidLog
import dev.whatsleft.storage.RunFile
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.random.Random

private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

/** Keeps the home and the building the survivor is in, also when Android closes the app. */
class RaidViewModel(app: Application) : AndroidViewModel(app) {
    private val content = loadContent()
    private val log = RaidLog(File(app.filesDir, "raids.txt"))
    private val longest = BestScore(File(app.filesDir, "days.txt"))
    private val run = RunFile(File(app.filesDir, "run.txt"))
    private val homeFile = HomeFile(File(app.filesDir, "home.txt"))

    val speaker = PhoneSpeaker(app)

    private var begun = false

    /** Null while the survivor is at home. */
    var raid by mutableStateOf(resume(run.read(), content)?.also(::rewind))
        private set

    /** While they are out, this is how it was before they left. */
    var home by mutableStateOf(openHome())
        private set

    /** Where it was left, unless it is over or never really began. */
    val unfinished: Unfinished? = when (val raid = raid) {
        null -> if (begun && home.summary?.home == null) Unfinished(home.view.day, "at home") else null
        else -> if (raid.summary?.home == null) Unfinished(raid.view.day, raid.view.building) else null
    }

    val longestLife: Int get() = longest.read()

    /** Something at home, or in the building. */
    fun choose(action: GameAction) {
        val inside = raid
        if (inside == null) {
            val next = home.after(action)
            if (next === home) return
            // A life can also end at home. It is logged once, when it does.
            if (home.summary == null) next.summary?.let { log(it.record + " · seed ${next.state.home.seed}", it.days) }
            keep(next)
            return
        }
        val next = inside.after(action)
        // A second tap gives the same game back, so a death is never logged twice.
        if (next === inside) return
        raid = next
        run.add(next.lineAfter(action))
        next.record?.let { log(it, checkNotNull(next.summary).days) }
    }

    private fun log(life: String, days: Int) {
        log.add("${LocalDateTime.now().format(TIME)} · $life")
        longest.keep(days)
    }

    /** After a death: the next morning with somebody else in the house, or a new one when it is lost. */
    fun goOn() {
        val next = home.after(HomeAction.MoveIn)
        if (next === home) newHome() else keep(next)
    }

    fun goOut(action: TownAction.GoOut) {
        if (raid == null) raid = home.goOut(action)?.also { run.begin(it.lineAfter(null)) }
    }

    fun goIn() {
        val inside = raid ?: return
        val next = inside.goIn()
        if (next === inside) return
        raid = next
        run.add(next.lineAfter(null))
    }

    /** From a building. After a death a stranger moves in, or there is a new home. */
    fun goHome() {
        val inside = raid ?: return
        if (inside.summary != null) {
            val next = HomeGame.afterDeath(inside, content) ?: return newHome()
            keep(next)
            return leave()
        }
        if (!inside.isOut) return
        // The building is only forgotten once everything from it is at home.
        keep(HomeGame.back(inside, content))
        leave()
    }

    fun newHome() {
        keep(freshHome())
        leave()
    }

    /** Every life that ended on this phone, oldest first. */
    fun pastRuns(): List<String> = log.read()

    /** Where every sound in the app is from, and under which license. */
    fun soundLicenses(): List<String> = getApplication<Application>().assets.open("licenses/sounds.txt").bufferedReader().use { it.readLines() }

    override fun onCleared() = speaker.release()

    private fun keep(next: HomeGame) {
        home = next
        homeFile.keep(next.saved())
    }

    private fun leave() {
        raid = null
        run.clear()
    }

    private fun openHome(): HomeGame {
        // A building that can't be opened any more is said once, and then kept aside.
        val lost = raid == null && run.read().isNotEmpty()
        if (lost) run.setAside()
        val text = homeFile.read() ?: return freshHome()
        val opened = openHome(text, content)
        begun = opened != null
        if (opened == null) {
            homeFile.setAside()
            return freshHome().saying(UNREAD)
        }
        return if (lost) opened.saying(BACK_HOME) else opened
    }

    /** Back at a door means that the actions after it no longer hold. */
    private fun rewind(game: RaidGame) {
        if (game.door == null) return
        if (run.read().size > 1) run.setAside()
        run.begin(game.lineAfter(null))
    }

    // Only the seed comes from outside. Everything after it is repeatable.
    private fun freshHome() = HomeGame.start(content, seed = Random.nextLong())
}

private const val BACK_HOME = "The game has changed since you last played, so you are back home, as you were before you went out. The raid is kept on the phone."
private const val UNREAD = "Your home could not be opened after a change to the game. It is kept on the phone, and this is a new one."
