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
        if (action !in engine.legalActions(state)) return this
        // Nothing at home is left to chance.
        val step = engine.reduce(state, action, RandomStreams.fromSeed(state.home.seed))
        return HomeGame(content, step.state, if (action is HomeAction.MoveIn) Tally() else tally, homeNews(state, action, step, content))
    }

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
        fun start(content: GameContent, seed: Long, who: Newcomer? = null): HomeGame =
            HomeGame(content, RaidGenerator(content).startHome(seed, who?.name, who?.features), Tally(), listOf("Day 1. This house is still standing. Quiet work is on the left, and loud work on the right."))

        /** The morning after a death in a building, or null when the home is lost. */
        fun afterDeath(raid: RaidGame, content: GameContent): HomeGame? {
            val state = raid.snapshot.state
            val engine = Engine(content, RaidGenerator(content))
            if (HomeAction.MoveIn !in engine.legalActions(state)) return null
            val step = engine.reduce(state, HomeAction.MoveIn, RandomStreams.fromSeed(state.home.seed))
            return HomeGame(content, step.state, Tally(), homeNews(state, HomeAction.MoveIn, step, content))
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

internal fun hours(count: Int) = if (count == 1) "1 hour" else "$count hours"
