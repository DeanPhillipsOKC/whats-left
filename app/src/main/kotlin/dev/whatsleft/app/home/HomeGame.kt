package dev.whatsleft.app.home

import dev.whatsleft.app.raid.RaidGame
import dev.whatsleft.app.raid.RunSummary
import dev.whatsleft.app.raid.Tally
import dev.whatsleft.app.raid.summaryOf
import dev.whatsleft.app.who.Newcomer
import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.town.TownAction
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameState
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.worldgen.RaidGenerator

/** One moment at home, ready to show. Doing something gives the next one, and going out gives a [RaidGame]. */
class HomeGame internal constructor(
    private val content: GameContent,
    internal val state: GameState,
    /** What happened to this survivor outside. */
    internal val tally: Tally,
    /** What the last thing done led to. */
    val news: List<String>,
) {
    private val generator = RaidGenerator(content)
    private val engine = Engine(content, generator)

    val view = homeView(state, tally, engine, content)

    /** How a life ended here, or null while the survivor is alive and has a home. */
    val summary: RunSummary? = if (state.isOver) summaryOf(state, tally, content, engine.isLost(state)) else null

    /** A second tap can land before the buttons change. An action that is no longer possible does nothing. */
    fun after(action: GameAction): HomeGame {
        require(action !is TownAction.GoOut) { "Going out leads to a raid" }
        if (!engine.isLegal(state, action)) return this
        // Nothing at home is left to chance.
        val step = engine.reduce(state, action, RandomStreams.fromSeed(state.home.seed))
        return HomeGame(content, step.state, tally.after(action), if (action is HomeAction.AllowFalls) news else homeNews(state, action, step, content))
    }

    /** Who goes on when this life is over, or null when nobody can. */
    internal val morning: GameAction? get() = engine.morning(state)

    /** What can be chosen for how many falls somebody gets through. */
    internal val falls: List<FallOption>
        get() = content.rules.falls.choices.map { FallOption(it.name, it.line, isOn = it.survives == (state.home.falls ?: content.rules.falls.survives), HomeAction.AllowFalls(it.survives)) }

    /** Null when that place is not there any more, or it is too late. */
    fun goOut(action: TownAction.GoOut): RaidGame? {
        if (action !in engine.legalActions(state)) return null
        val random = generator.randomFor(state.home, action.to)
        return RaidGame.enter(engine.reduce(state, action, random).state, random, tally.copy(buildings = tally.buildings + 1), content)
    }

    /** The same moment, with other news. */
    internal fun saying(line: String) = HomeGame(content, state, tally, listOf(line))

    companion object {
        /** The first morning in a new home. Without a [who] it is not known yet what they were. */
        fun start(content: GameContent, seed: Long, who: Newcomer? = null, falls: Int? = null): HomeGame =
            HomeGame(content, RaidGenerator(content).startHome(seed, who?.name, who?.features, falls), Tally(), listOf("Day 1. This house is still standing. Quiet work is on the left, and loud work on the right."))

        /** The morning after a fall or a death in a building, by [action]. */
        fun nextMorning(raid: RaidGame, action: GameAction, content: GameContent): HomeGame {
            val state = raid.snapshot.state
            val step = Engine(content, RaidGenerator(content)).reduce(state, action, RandomStreams.fromSeed(state.home.seed))
            return HomeGame(content, step.state, raid.tally.after(action), homeNews(state, action, step, content))
        }

        /** Back from a building, with everything that was found. */
        fun back(raid: RaidGame, content: GameContent): HomeGame {
            check(raid.isOut) { "Still in the building" }
            val state = raid.snapshot.state
            val noise = content.rules.home.noise
            val left = content.rules.day.light - state.home.hour
            val news = listOfNotNull(
                if (left > 0) "Home, with ${hours(left)} of light left." else if (left == 0) "Home, with the last of the light." else "Home after dark. Something heard you come in.",
                if (state.raid.loudest >= noise.loudFrom && state.home.loudRaids == 1) "The noise of the raid followed you." else null,
            ) + listOfNotNull(raid.farewell) + raid.brought.map { "The ${content.items.getValue(it).name.lowercase()} has its place now." }
            return HomeGame(content, state, raid.tally, news)
        }
    }
}

/** One choice in the options, and [choose] for whoever takes it. */
data class FallOption(val name: String, val line: String, val isOn: Boolean, val choose: GameAction)

/** The way on when you are down or dead: your own next morning, somebody from here, or a stranger. */
internal fun Engine.morning(state: GameState): GameAction? = legalActions(state).firstOrNull { it is HomeAction.WakeUp || it is HomeAction.GoOnAs || it is HomeAction.MoveIn }

/** Somebody else starts from nothing. */
private fun Tally.after(action: GameAction): Tally = when (action) {
    is HomeAction.MoveIn, is HomeAction.GoOnAs -> Tally()
    is HomeAction.WakeUp -> copy(fellIn = null)
    else -> this
}

internal fun hours(count: Int) = if (count == 1) "1 hour" else "$count hours"
