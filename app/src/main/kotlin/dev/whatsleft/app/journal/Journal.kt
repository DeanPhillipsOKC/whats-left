package dev.whatsleft.app.journal

import dev.whatsleft.engine.SaveJson
import dev.whatsleft.journal.Move
import dev.whatsleft.journal.beginAt
import dev.whatsleft.journal.markOf
import dev.whatsleft.journal.toLine
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.goal.GoalAction
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.Pace
import dev.whatsleft.model.Snapshot
import dev.whatsleft.storage.JournalFiles
import kotlinx.serialization.Serializable
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executor
import kotlin.time.Duration
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Everything that is done, with what was seen, what else was possible and what came of it. It is all worked out and written
 * [behind] the game, which never waits for it. It stays on the phone until somebody shares it.
 */
internal class Journal(
    private val files: JournalFiles,
    private val build: String,
    /** One thing after another, in the order they were given. */
    private val behind: Executor,
    private val now: () -> LocalDateTime = LocalDateTime::now,
    private val time: TimeSource = TimeSource.Monotonic,
) {
    /** Since when the player has been looking at this moment. */
    private var shown: TimeMark = time.markNow()

    /** How the game stood after the last line, so that a gap is noticed. Only used [behind] the game. */
    private var last: String? = null

    /** What is on the screen is new, or can be seen again. */
    fun look() {
        shown = time.markNow()
    }

    /** The player did [action]. What they saw is only put into words later. */
    fun add(before: () -> Scene, action: GameAction, after: () -> Snapshot, news: List<String>) {
        val thought: Duration = shown.elapsedNow()
        val at = now()
        look()
        behind.execute {
            val scene = before()
            val state = scene.moment.state
            val day = at.format(DAY)
            val time = at.format(TIME)
            val lines = mutableListOf<String>()
            // Every file can be played again by itself, and so can everything after the app was opened.
            if (!files.isOpen(day) || last != markOf(scene.moment)) lines += beginAt(scene.moment, time, build).toLine()
            val mark = markOf(after())
            val chosen = scene.options[action]
            lines += Move(
                time, state.home.day, state.home.hour, state.turn, scene.saw, chosen?.name ?: nameOf(action), chosen?.odds, news,
                others = (scene.options - action).values.map(Option::toString), thought.inWholeSeconds.toInt(), action, mark,
            ).toLine()
            files.add(day, lines)
            last = mark
        }
    }

    /** The newest first. Reads files, so it belongs behind the game too. */
    fun newest(most: Int): List<Told> = files.days().flatMap { day -> day.asReversed().asSequence().mapNotNull(::told) }.take(most).toList()

    /** Hands over one file with all of it, and the [lives] that ended. */
    fun share(target: File, lives: List<String>, done: (File) -> Unit) = behind.execute {
        val first = listOf(
            "The journal of What’s Left, build $build, shared ${now().format(TIME)}.",
            "To play it again: ./gradlew :tools:simulator:run --args=\"journal this-file.txt\"",
        )
        files.writeTo(target, first + lives.map { "Life: $it" })
        done(target)
    }

    /** For [newest], after everything that is still being written. */
    fun behind(work: () -> Unit) = behind.execute(work)

    private companion object {
        val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")
    }
}

/** Walking has no button, because the map is what is tapped. */
private fun nameOf(action: GameAction): String = when {
    action is FightAction.Walk -> if (action.pace == Pace.SNEAK) "Sneak" else "Walk"
    action is GoalAction.GiveUp -> "Not there after all"
    // What isn't in this room has a button only while it is chosen.
    action is GoalAction.GoFor -> if (action.what is FightAction.Walk) nameOf(action.what) else "On the way: ${nameOf(action.what)}"
    else -> action::class.java.simpleName
}

/** What the screen shows of a move. An action that this version doesn't know can still be told. */
@Serializable
internal data class Told(val at: String, val day: Int, val name: String, val odds: Int? = null, val came: List<String> = emptyList()) {
    val text: String get() = (listOf(name + (odds?.let { ", $it%" } ?: "")) + came).joinToString(" ") { if (it.last() in ".!?") it else "$it." }
}

private fun told(line: String): Told? = if (!line.startsWith("{\"type\":\"move\"")) null else try {
    SaveJson.decodeFromString<Told>(line)
} catch (_: IllegalArgumentException) {
    null
}
