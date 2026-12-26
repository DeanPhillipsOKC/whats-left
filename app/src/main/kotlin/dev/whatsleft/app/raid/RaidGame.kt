package dev.whatsleft.app.raid

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.model.BuildingTypeId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.model.Snapshot
import dev.whatsleft.worldgen.RaidGenerator

/** One moment of a raid, ready to show. Playing an action gives the next one. */
class RaidGame private constructor(
    private val content: GameContent,
    private val engine: Engine,
    private val snapshot: Snapshot,
    /** What the last action led to. */
    val news: List<String>,
) {
    val view: RaidView = raidView(snapshot.state, engine, content)

    /** A second tap can land before the buttons change. An action that is no longer possible does nothing. */
    fun after(action: GameAction): RaidGame {
        val state = snapshot.state
        if (action !in engine.legalActions(state)) return this
        val random = RandomStreams(snapshot.random)
        val step = engine.reduce(state, action, random)
        return RaidGame(content, engine, Snapshot(step.state, random.positions()), describe(state, step, content))
    }

    companion object {
        fun start(content: GameContent, seed: Long, type: BuildingTypeId) =
            RaidGame(content, Engine(content), RaidGenerator(content).start(seed, type), news = emptyList())
    }
}
