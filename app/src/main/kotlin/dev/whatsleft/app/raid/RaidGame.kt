package dev.whatsleft.app.raid

import dev.whatsleft.content.DOOR_SLOT
import dev.whatsleft.content.GameContent
import dev.whatsleft.director.BuildingStory
import dev.whatsleft.director.StoryTeller
import dev.whatsleft.engine.Engine
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.Raid
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.model.Snapshot
import dev.whatsleft.worldgen.RaidGenerator

/** One moment of a run, ready to show. Playing an action gives the next one. */
class RaidGame private constructor(
    private val content: GameContent,
    private val engine: Engine,
    val view: RaidView,
    private val snapshot: Snapshot,
    /** For the building the survivor is in, written before they go in. */
    private val story: BuildingStory,
    /** Who was in this building and what happened. Null once the player has read it and gone in. */
    val opening: String?,
    /** What the last action led to, and what the survivor notices in a room they have just entered. */
    val news: List<String>,
    private val seed: Long,
    private val tally: Tally,
    /** The best score of the runs before this one. */
    private val best: Int,
    /** What earlier actions left on the floor plan. */
    val traces: Traces,
    /** How the last action looked, or null when nothing moved. The moment itself is the same without it. */
    val motion: Motion?,
) {
    /** The whole run, or null while it goes on. */
    val summary: RunSummary? = if (snapshot.state.isOver) summaryOf(snapshot.state, tally, best, content) else null

    /** The buildings that count so far. */
    val score: Int get() = snapshot.state.run.score

    /** A line for the raid log, or null while the run goes on. */
    val record: String? get() = summary?.let { "${it.record} · seed $seed" }

    fun goIn() = if (opening == null) this else RaidGame(content, engine, view, snapshot, story, opening = null, news, seed, tally, best, traces, motion = null)

    /** A second tap can land before the buttons change. An action that is no longer possible does nothing. */
    fun after(action: GameAction): RaidGame {
        val state = snapshot.state
        if (action !in engine.legalActions(state)) return this
        val random = RandomStreams(snapshot.random)
        val step = engine.reduce(state, action, random)
        val raid = step.state.raid
        val entered = raid.building.id != state.raid.building.id
        val story = if (entered) StoryTeller(content).tell(raid.building, random.stories) else story
        val moved = entered || raid.room != state.raid.room
        val firstVisit = entered || step.events.any { it is GameEvent.RoomSeen }
        val active = raid.status == RaidStatus.ACTIVE
        val noticed = if (active && moved) StoryTeller(content).notice(raid, random) else null
        val news = describe(state, step, content) + listOfNotNull(noticed)
        // The room's own line comes last, so it never pushes out something that matters more.
        val line = if (active && (firstVisit || news.isEmpty())) story.rooms.getValue(raid.room) else null
        val next = raidView(step.state, engine, content)
        return RaidGame(
            content, engine, next, Snapshot(step.state, random.positions()), story, if (entered) story.opening else null,
            news + listOfNotNull(line), seed, tally.after(state, step), best,
            traces.after(state, step, view.plan, next.plan), motionOf(state, view.plan, traces, action, engine.cost(state, action).noise, step, content::nameOf),
        )
    }

    companion object {
        fun start(content: GameContent, seed: Long, best: Int = 0): RaidGame {
            val generator = RaidGenerator(content)
            val start = generator.startRun(seed)
            val random = RandomStreams(start.random)
            val teller = StoryTeller(content)
            val raid = start.state.raid
            val story = teller.tell(raid.building, random.stories)
            val news = listOfNotNull(teller.notice(raid, random), story.rooms.getValue(raid.room))
            val engine = Engine(content, generator)
            return RaidGame(
                content, engine, raidView(start.state, engine, content), Snapshot(start.state, random.positions()), story, story.opening, news, seed, Tally(), best,
                Traces(raid.building.passages.first { it.id == raid.building.frontDoor }.spot), motion = null,
            )
        }

        /** What the survivor notices, with the door named as the screen labels it. */
        private fun StoryTeller.notice(raid: Raid, random: RandomStreams): String? =
            sense(raid, random.stories)?.let { sense ->
                sense.door?.let { sense.text.replace(DOOR_SLOT, "door ${wayLetters(raid).getValue(it)}") } ?: sense.text
            }
    }
}
