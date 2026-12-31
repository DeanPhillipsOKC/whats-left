package dev.whatsleft.journal

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.GameJson
import dev.whatsleft.engine.Step
import dev.whatsleft.engine.openGame
import dev.whatsleft.engine.town.TownAction
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameState
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.model.Snapshot
import dev.whatsleft.worldgen.RaidGenerator
import kotlinx.serialization.json.JsonObject

/** A [move] that was played again. */
class Played(val move: Move, val before: Snapshot, val step: Step, val after: Snapshot) {
    /** It went exactly as it did the first time. */
    val same: Boolean get() = markOf(after) == move.mark
}

/** [stopped] is the first move that can't be played, or that went another way. Nothing after it can be trusted. */
class Stretch(val begin: Begin, val played: List<Played>, val stopped: Move?)

/** Plays a journal again, as the app played it the first time. */
class Rerun(private val content: GameContent) {
    private val generator = RaidGenerator(content)
    val engine = Engine(content, generator)

    /** A home as it was saved. The places around it follow from its seed and the day. */
    fun home(seed: Long, saved: JsonObject): GameState {
        val state = openGame(saved, generator.startHome(seed), content)
        return generator.atHome(state.home, state.survivor, state.turn).copy(people = state.people, you = state.you)
    }

    fun start(begin: Begin): Snapshot = begin.inside ?: home(begin.seed, checkNotNull(begin.home)).let { atHome(it) }

    /** Each trip has chances of its own, and nothing at home is left to chance. */
    fun after(moment: Snapshot, action: GameAction): Pair<Step, Snapshot> {
        val state = moment.state
        val random = when {
            action is TownAction.GoOut -> generator.randomFor(state.home, action.to)
            state.isAtHome || state.isOver || state.hasFallen -> RandomStreams.fromSeed(state.home.seed)
            else -> RandomStreams(moment.random)
        }
        val step = engine.reduce(state, action, random)
        return step to Snapshot(step.state, random.positions())
    }

    fun play(entries: List<Entry>): List<Stretch> {
        val stretches = mutableListOf<Stretch>()
        for (part in entries.dropWhile { it !is Begin }.cutAt { it is Begin }) {
            val begin = part.first() as Begin
            var moment = start(begin)
            val played = mutableListOf<Played>()
            var stopped: Move? = null
            for (move in part.drop(1).filterIsInstance<Move>()) {
                val again = if (engine.isLegal(moment.state, move.action)) after(moment, move.action).let { (step, next) -> Played(move, moment, step, next) } else null
                if (again?.same != true) {
                    stopped = move
                    break
                }
                played += again
                moment = again.after
            }
            stretches += Stretch(begin, played, stopped)
        }
        return stretches
    }

    companion object {
        /** A moment at home, where no chance is waiting. */
        fun atHome(state: GameState) = Snapshot(state, RandomStreams.fromSeed(state.home.seed).positions())
    }
}

/** Short, and the same for the same moment only. The places around a home follow from the rest, and the texts have chances of their own. */
fun markOf(moment: Snapshot): String {
    val state = moment.state
    val everything = with(GameJson) {
        listOf(state.turn.toString(), state.you.toString(), encodeToString(state.people.values.toList()), encodeToString(state.home.copy(places = emptyList()))) +
            // At home, the last building is only behind you.
            if (state.isAtHome) emptyList() else listOf(encodeToString(state.raid), moment.random.run { "$city $loot $combat" })
    }
    return "%08x".format(everything.joinToString("\n").hashCode())
}

/** Splits before every element that [starts] a new part. */
private fun <T> List<T>.cutAt(starts: (T) -> Boolean): List<List<T>> =
    fold(mutableListOf<MutableList<T>>()) { parts, next -> parts.apply { if (isEmpty() || starts(next)) add(mutableListOf(next)) else last() += next } }
