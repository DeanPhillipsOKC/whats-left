package dev.whatsleft.app.raid

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import dev.whatsleft.app.home.FallOption
import dev.whatsleft.app.home.HomeGame
import dev.whatsleft.app.home.openHome
import dev.whatsleft.app.home.saved
import dev.whatsleft.app.journal.Journal
import dev.whatsleft.app.journal.Told
import dev.whatsleft.app.journal.scene
import dev.whatsleft.app.who.Newcomer
import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.town.TownAction
import dev.whatsleft.journal.Rerun
import dev.whatsleft.model.GameAction
import dev.whatsleft.storage.BestScore
import dev.whatsleft.storage.HomeFile
import dev.whatsleft.storage.JournalFiles
import dev.whatsleft.storage.RaidLog
import dev.whatsleft.storage.RunFile
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors
import kotlin.random.Random

private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

/** Keeps the home and the building the survivor is in, also when Android closes the app. */
class RaidViewModel(private val app: Application) : AndroidViewModel(app) {
    internal val content = loadContent()
    private val log = RaidLog(File(app.filesDir, "raids.txt"))
    private val longest = BestScore(File(app.filesDir, "days.txt"))
    private val run = RunFile(File(app.filesDir, "run.txt"))
    private val homeFile = HomeFile(File(app.filesDir, "home.txt"))

    private val behind = Executors.newSingleThreadExecutor { work -> Thread(work, "journal").apply { priority = Thread.MIN_PRIORITY } }
    private val journal = Journal(JournalFiles(File(app.filesDir, "journal")), app.packageManager.getPackageInfo(app.packageName, 0).versionName.orEmpty(), behind)

    val speaker = PhoneSpeaker(app)

    private var begun = false

    /** Null while the survivor is at home. */
    var raid by mutableStateOf(resume(run.read(), content)?.also(::rewind))
        private set

    /** While they are out, this is how it was before they left. */
    var home by mutableStateOf(openHome())
        private set

    /** Where it was left, unless it is over or never really began. */
    val unfinished: Unfinished? get() = when (val raid = raid) {
        null -> if (begun && home.summary?.home == null) Unfinished(home.view.day, home.view.town.at?.let { "in front of ${it.name}" } ?: "at home") else null
        else -> if (raid.summary?.home == null) Unfinished(raid.view.day, raid.view.building) else null
    }

    val longestLife: Int get() = longest.read()

    /** Something at home, or in the building. */
    fun choose(action: GameAction) {
        val inside = raid
        if (inside == null) {
            val next = home.after(action)
            if (next === home) return
            home.let { before -> journal.add(before::scene, action, { Rerun.atHome(next.state) }, next.news) }
            // A life can also end at home. It is logged once, when it does.
            if (home.summary == null) next.summary?.let { log(it.record + " · seed ${next.state.home.seed}", it.days) }
            keep(next)
            return
        }
        val next = inside.after(action)
        // A second tap gives the same game back, so a death is never logged twice.
        if (next === inside) return
        journal.add(inside::scene, action, next::snapshot, next.news + next.notes)
        raid = next
        run.add(next.lineAfter(action))
        next.record?.let { log(it, checkNotNull(next.summary).days) }
    }

    private fun log(life: String, days: Int) {
        log.add("${LocalDateTime.now().format(TIME)} · $life")
        longest.keep(days)
    }

    /** After a death: the next morning with somebody else in the house. */
    fun goOn() {
        // In a home that is lost there is no morning. Then somebody is chosen for a new one.
        val action = home.morning ?: return
        val next = home.after(action)
        home.let { before -> journal.add(before::scene, action, { Rerun.atHome(next.state) }, next.news) }
        keep(next)
    }

    fun goOut(action: TownAction.GoOut) {
        if (raid != null) return
        val next = home.goOut(action) ?: return
        home.let { before -> journal.add(before::scene, action, next::snapshot, listOfNotNull(next.opening)) }
        raid = next
        run.begin(next.lineAfter(null))
    }

    fun goIn() {
        val inside = raid ?: return
        val next = inside.goIn()
        if (next === inside) return
        raid = next
        run.add(next.lineAfter(null))
        journal.look()
    }

    /** Out of a building. After a fall that is the next morning, and after a death somebody else goes on. */
    fun goHome() {
        val inside = raid ?: return
        if (inside.summary != null || inside.fall != null) {
            val action = inside.morning ?: return
            val next = HomeGame.nextMorning(inside, action, content)
            journal.add(inside::scene, action, { Rerun.atHome(next.state) }, next.news)
            keep(next)
            return leave()
        }
        if (!inside.isOut) return
        // The building is only forgotten once everything from it is kept.
        keep(HomeGame.back(inside, content))
        leave()
        journal.look()
    }

    /** Somebody new in a new home. The one before is given up only now. */
    fun newHome(who: Newcomer) {
        val empty = HomeGame.start(content, seed = Random.nextLong(), who, home.state.home.falls)
        val next = empty.after(HomeAction.Settle(who.background)).run { saying(empty.news.first()) }
        journal.add(empty::scene, HomeAction.Settle(who.background), { Rerun.atHome(next.state) }, next.news)
        keep(next)
        leave()
        journal.look()
    }

    /** How many falls somebody gets through, for the options. It is only chosen at home. */
    val falls: List<FallOption>? get() = if (raid == null) home.falls else null

    /** Nobody can go on here. */
    val isLost: Boolean get() = (raid?.summary ?: home.summary)?.home != null

    /** Every life that ended on this phone, oldest first. */
    fun pastRuns(): List<String> = log.read()

    /** The game can be seen again, so the time to think starts now. */
    fun look() = journal.look()

    /** The newest moves, once everything that was done is written down. */
    internal fun readJournal(show: (List<Told>) -> Unit) = journal.behind {
        val moves = journal.newest(MOST_SHOWN)
        app.mainExecutor.execute { show(moves) }
    }

    /** One file with the journal of the last 30 days, and every life that ended. */
    fun shareJournal(done: (File) -> Unit) =
        journal.share(File(app.cacheDir, "journal/whats-left-journal.txt"), pastRuns()) { file -> app.mainExecutor.execute { done(file) } }

    /** Where every sound in the app is from, and under which license. */
    fun soundLicenses(): List<String> = getApplication<Application>().assets.open("licenses/sounds.txt").bufferedReader().use { it.readLines() }

    override fun onCleared() {
        speaker.release()
        // What was given to it before is still written.
        behind.shutdown()
    }

    private fun keep(next: HomeGame) {
        home = next
        begun = true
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

/** More than anybody scrolls through. The shared file has all of them. */
private const val MOST_SHOWN = 500

private const val BACK_HOME = "The game has changed since you last played, so you are back home, as you were before you went out. The raid is kept on the phone."
private const val UNREAD = "Your home could not be opened after a change to the game. It is kept on the phone, and this is a new one."
