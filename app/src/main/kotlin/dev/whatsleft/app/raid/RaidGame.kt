package dev.whatsleft.app.raid

import dev.whatsleft.content.DOOR_SLOT
import dev.whatsleft.content.GameContent
import dev.whatsleft.director.BuildingStory
import dev.whatsleft.director.StoryTeller
import dev.whatsleft.engine.Engine
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.Raid
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.model.RoomId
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
    /** For saving. Only the first moment in a building has one. */
    val door: Door? = null,
) {
    /** The whole run, or null while it goes on. */
    val summary: RunSummary? = if (snapshot.state.isOver) summaryOf(snapshot.state, tally, best, content) else null

    /** The buildings that count so far. */
    val score: Int get() = snapshot.state.run.score

    /** A line for the raid log, or null while the run goes on. */
    val record: String? get() = summary?.let { "${it.record} · seed $seed" }

    /** The same for the same moment only. */
    internal val mark: String
        get() = with(snapshot) { "${state.turn} ${state.raid.room.value} ${state.survivor.health} ${state.survivor.energy} ${state.raid.noise} ${random.loot} ${random.combat} ${random.stories} ${opening != null}" }

    fun goIn() = if (opening == null) this else changed(opening = null)

    /** The same moment, once everything has stopped moving. */
    internal fun still() = changed()

    /** The same moment, with [line] in front of the news. */
    internal fun saying(line: String) = RaidGame(content, engine, view, snapshot, story, opening, listOf(line) + news, seed, tally, best, traces, motion = null, door)

    private fun changed(opening: String? = this.opening) =
        RaidGame(content, engine, view, snapshot, story, opening, news, seed, tally, best, traces, motion = null)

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
        val firstVisit = entered || raid.room !in traces.visited
        val active = raid.status == RaidStatus.ACTIVE
        val noticed = if (active && moved) StoryTeller(content).notice(raid, random) else null
        val hungry = if (active && step.starves() && !tally.hungry) "You are running on nothing. Eat." else null
        val news = listOfNotNull(hungry) + describe(state, step, content) + listOfNotNull(noticed)
        // The room's own line comes last, so it never pushes out something that matters more.
        val line = if (active && (firstVisit || news.isEmpty())) story.rooms.getValue(raid.room) else null
        val moment = Snapshot(step.state, random.positions())
        val tally = this.tally.after(state, step)
        if (entered) return at(doorOf(seed, best, moment, story, news + listOfNotNull(line), tally), content)
        val next = raidView(step.state, engine, content)
        val (advice, met) = next.introduce(tally, content)
        return RaidGame(
            content, engine, next, moment, story, opening = null,
            advice + news + listOfNotNull(line), seed, met, best,
            traces.after(state, step, view.plan, next.plan), motionOf(state, view.plan, traces, action, engine.cost(state, action).noise, step, content.buildings.getValue(raid.building.type).feature, content::nameOf),
        )
    }

    companion object {
        fun start(content: GameContent, seed: Long, best: Int = 0): RaidGame {
            val start = RaidGenerator(content).startRun(seed)
            val random = RandomStreams(start.random)
            val teller = StoryTeller(content)
            val raid = start.state.raid
            val story = teller.tell(raid.building, random.stories)
            val news = listOfNotNull(teller.notice(raid, random), story.rooms.getValue(raid.room))
            return at(doorOf(seed, best, Snapshot(start.state, random.positions()), story, news, Tally()), content)
        }

        private fun doorOf(seed: Long, best: Int, snapshot: Snapshot, story: BuildingStory, news: List<String>, tally: Tally) =
            Door(seed, best, snapshot, story.opening, story.rooms.mapKeys { it.key.value }, news, tally)

        /** At the door of a building, with nothing done in it yet. */
        internal fun at(door: Door, content: GameContent): RaidGame {
            val engine = Engine(content, RaidGenerator(content))
            val building = door.snapshot.state.raid.building
            val story = BuildingStory(door.opening, door.rooms.mapKeys { RoomId(it.key) })
            val view = raidView(door.snapshot.state, engine, content)
            // The door is saved without the advice, so it is given again after a restart.
            val (advice, met) = view.introduce(door.tally, content)
            return RaidGame(
                content, engine, view, door.snapshot, story, door.opening, advice + door.news, door.seed, met, door.best,
                Traces(building.passages.first { it.id == building.frontDoor }.spot, visited = setOf(door.snapshot.state.raid.room)), motion = null, door,
            )
        }

        /** A line for each new kind of the dead that can be seen, and the tally with all of them in it. */
        private fun RaidView.introduce(tally: Tally, content: GameContent): Pair<List<String>, Tally> {
            val kinds = plan.enemies.map { it.kind }.toSet()
            return (kinds - tally.met).mapNotNull(content.rules.enemies::advice) to tally.copy(met = tally.met + kinds)
        }

        /** What the survivor notices, with the door named as the screen labels it. */
        private fun StoryTeller.notice(raid: Raid, random: RandomStreams): String? =
            sense(raid, random.stories)?.let { sense ->
                sense.door?.let { sense.text.replace(DOOR_SLOT, "door ${wayLetters(raid).getValue(it)}") } ?: sense.text
            }
    }
}
