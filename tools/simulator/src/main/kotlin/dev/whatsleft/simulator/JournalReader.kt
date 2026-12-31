package dev.whatsleft.simulator

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.SharedEvent
import dev.whatsleft.journal.Begin
import dev.whatsleft.journal.Move
import dev.whatsleft.journal.Played
import dev.whatsleft.journal.Rerun
import dev.whatsleft.journal.Stretch
import dev.whatsleft.journal.entryOf
import dev.whatsleft.model.GameState
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.model.Snapshot
import java.util.stream.IntStream
import kotlin.math.roundToInt

/** How a good bot does from some moment on: how often it gets home, in percent, and with how much health on average. */
data class Prospect(val home: Int, val health: Double)

/** Everything that was done from one [turn] to the next, with how good things looked before and [after]. */
data class TurnReport(val turn: Int, val room: String, val before: Prospect, val after: Prospect, val moves: List<Played>, val misses: Int)

/** One building, as somebody played it. */
class RaidReport(val moves: List<Played>, val turns: List<TurnReport>) {
    val end: GameState = moves.last().after.state

    /** Every roll of the dice that the player saw the odds of. */
    val rolls: List<SharedEvent.OddsRolled> = moves.flatMap { it.rolls() }
    val misses = rolls.count { !it.success }
    val normalMisses = rolls.sumOf { 1 - it.chance / 100.0 }
    val used: List<Pair<String, Int>> = moves.groupingBy { it.move.action::class.simpleName!! }.eachCount().toList().sortedByDescending { it.second }
}

private fun Played.rolls() = step.events.filterIsInstance<SharedEvent.OddsRolled>()

/** Tells three things apart: a raid that is too hard, bad luck, and choices that cost something. Always the same for the same journal. */
class JournalReader(private val content: GameContent, private val tries: Int = 100) {
    private val rerun = Rerun(content)
    private val engine = rerun.engine

    fun read(lines: List<String>): List<Stretch> = rerun.play(lines.mapNotNull(::entryOf))

    fun raids(stretch: Stretch): List<RaidReport> {
        val raids = mutableListOf<MutableList<Played>>()
        for (played in stretch.played) {
            if (played.before.state.isAtHome || played.before.state.isLost) continue
            val isNew = raids.lastOrNull()?.last()?.let { it.after.state.isAtHome || it.after.state.isLost } ?: true
            if (isNew) raids += mutableListOf(played) else raids.last() += played
        }
        return raids.map(::report)
    }

    private fun report(moves: List<Played>): RaidReport {
        val turns = moves.groupBy { it.before.state.turn }.values.toList()
        val looks = turns.map { prospect(it.first().before) } + prospect(moves.last().after)
        return RaidReport(moves, turns.mapIndexed { index, done ->
            val before = done.first().before.state
            TurnReport(before.turn - before.raid.startedAt, nameOfRoom(before), looks[index], looks[index + 1], done, done.sumOf { played -> played.rolls().count { !it.success } })
        })
    }

    /** Dead or left for dead. Either way nobody got home on their own feet. */
    private val GameState.isLost get() = isOver || hasFallen

    private fun nameOfRoom(state: GameState) = content.rooms.getValue(state.raid.building.rooms.first { it.id == state.raid.room }.type).name

    /** The bot only knows what the player could know, and every try has other luck. */
    fun prospect(moment: Snapshot): Prospect {
        if (moment.state.isLost) return Prospect(0, 0.0)
        if (moment.state.isAtHome) return Prospect(100, moment.state.survivor.health.toDouble())
        val ends = IntStream.range(0, tries).parallel().map { finish(moment.state, it) }.toArray()
        return Prospect((100.0 * ends.count { it > 0 } / tries).roundToInt(), ends.average())
    }

    /** The health it gets home with, or 0. */
    private fun finish(from: GameState, luck: Int): Int {
        val bot = Bot(GOOD, content)
        val random = RandomStreams.fromSeed(LUCK + luck)
        var state = from
        repeat(MOST_MOVES) {
            if (state.isLost) return 0
            if (state.isAtHome) return state.survivor.health
            state = engine.reduce(state, bot.choose(View(state, engine)), random).state
        }
        error("The bot never got out")
    }

    fun report(lines: List<String>): String = buildString {
        val entries = lines.mapNotNull(::entryOf)
        val stretches = rerun.play(entries)
        if (stretches.isEmpty()) return "There is no journal in this file."
        val moves = entries.filterIsInstance<Move>()
        appendLine("Build ${entries.filterIsInstance<Begin>().map { it.build }.distinct().joinToString(", ")}. ${moves.size} moves from ${entries.first().at} to ${entries.last().at}, ${stretches.sumOf { it.played.size }} of them played again.")
        val unread = lines.count { it.startsWith("{") && entryOf(it) == null }
        if (unread > 0) appendLine("$unread lines can't be read by this build, or were cut off.")
        for (stretch in stretches) {
            for (raid in raids(stretch)) append(text(raid))
            stretch.stopped?.let {
                appendLine("\nFrom ${it.at} on, day ${it.day}, turn ${it.turn}, this build plays it another way: ${it.name}.")
                appendLine("To see it exactly, check out the commit in the build number, ${stretch.begin.build}, and run this again.")
            }
        }
    }.trimEnd()

    private fun text(raid: RaidReport) = buildString {
        val first = raid.moves.first()
        val state = first.before.state
        val start = raid.turns.first().before
        val outcome = if (raid.end.isOver) "died" else if (raid.end.hasFallen) "fell" else if (raid.end.isAtHome) "got home with ${raid.end.survivor.health} health" else "not finished"
        appendLine("\nDay ${state.home.day}, ${content.buildings.getValue(state.raid.building.type).name}${if (state.raid.risky) " (risky)" else ""}, ${first.move.at}: ${state.survivor.name} $outcome after ${raid.end.turn - state.raid.startedAt} turns.")
        appendLine("  A good bot gets home from here ${start.home}% of the time, with ${"%.1f".format(start.health)} health.")
        appendLine("  Luck: ${raid.misses} misses in ${raid.rolls.size} tries, ${"%.1f".format(raid.normalMisses)} is normal.")
        appendLine("  Moves: ${raid.used.joinToString { (name, count) -> "$name $count" }}.")
        val worst = raid.turns.filter { it.misses == 0 }.maxByOrNull { it.before.home - it.after.home }?.takeIf { it.before.home - it.after.home >= COSTLY }
        if (worst != null) appendLine("  The most costly turn without bad luck: ${worst.turn}, ${worst.moves.joinToString { it.move.name }}. It took ${worst.before.home - worst.after.home} points off.")
        appendLine("  Turn  Gets home     Health       Where | What was done")
        for (turn in raid.turns) {
            val done = turn.moves.joinToString("; ") { played -> played.move.run { name + (odds?.let { " $it%" } ?: "") + (if (played.rolls().any { !it.success }) " (missed)" else "") + if (seconds >= SLOW) " (${seconds}s)" else "" } }
            appendLine("  %4d  %3d%% -> %3d%%  %4.1f -> %4.1f  %s | %s".format(turn.turn, turn.before.home, turn.after.home, turn.before.health, turn.after.health, turn.room, done))
        }
    }

    private companion object {
        /** The one that lives longest. */
        val GOOD = Style.CAREFUL
        const val LUCK = 9_000_000L
        const val MOST_MOVES = 5_000

        /** In points of the chance to get home. Less can be chance. */
        const val COSTLY = 15

        /** Worth a word when somebody thought about it this long, in seconds. */
        const val SLOW = 20
    }
}
