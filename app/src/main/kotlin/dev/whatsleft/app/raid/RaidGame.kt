package dev.whatsleft.app.raid

import dev.whatsleft.content.DOOR_SLOT
import dev.whatsleft.content.GameContent
import dev.whatsleft.director.BuildingStory
import dev.whatsleft.director.StoryTeller
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.home.HomeEvent
import dev.whatsleft.engine.indoors.IndoorEvent
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Pace
import dev.whatsleft.model.Place
import dev.whatsleft.model.Raid
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.Snapshot
import dev.whatsleft.worldgen.RaidGenerator

/** One moment in a building, ready to show. Playing an action gives the next one. */
class RaidGame private constructor(
    private val content: GameContent,
    private val engine: Engine,
    val view: RaidView,
    internal val snapshot: Snapshot,
    /** For the building the survivor is in, written before they go in. */
    private val story: BuildingStory,
    /** Who was in this building and what happened. Null once the player has read it and gone in. */
    val opening: String?,
    /** What the last action led to, and what the survivor notices in a room they have just entered. */
    val news: List<String>,
    internal val tally: Tally,
    /** What earlier actions left on the floor plan. */
    val traces: Traces,
    /** How the last action looked, or null when nothing moved. The moment itself is the same without it. */
    val motion: Motion?,
    /** For saving. Only the first moment in a building has one. */
    val door: Door? = null,
    /** What the survivor just got home with, for the home. */
    internal val brought: List<ItemTypeId> = emptyList(),
    /** Only for the journal. */
    internal val notes: List<String> = emptyList(),
    /** Something broke off what was going on, and nobody should choose by accident what comes now. */
    val isStopped: Boolean = false,
) {
    /** How it ended, or null while they live. */
    val summary: RunSummary? = if (snapshot.state.isOver) summaryOf(snapshot.state, tally, content, engine.isLost(snapshot.state)) else null

    private val reaches = arrayOfNulls<Map<Place, Int>>(Pace.entries.size)

    /** Every place to walk to at this [pace], and the actions it takes. */
    fun reach(pace: Pace): Map<Place, Int> = reaches[pace.ordinal]
        ?: (if (view.status == RaidStatus.ACTIVE) engine.reach(snapshot.state, snapshot.state.you, pace) else emptyMap()).also { reaches[pace.ordinal] = it }

    fun walk(to: Place, pace: Pace): GameAction = FightAction.Walk(snapshot.state.you, to, pace)

    /** The survivor got out, and there is only the way home. */
    val isOut: Boolean get() = snapshot.state.isAtHome

    /** A line for the raid log, or null while they live. */
    val record: String? get() = summary?.let { "${it.record} · seed ${snapshot.state.home.seed}" }

    /** The same for the same moment only. */
    internal val mark: String
        get() = with(snapshot) { "${state.turn} ${state.raid.room.value} ${state.raid.crowd?.people?.get(state.you)?.run { "${at.x} ${at.y} $actions" }} ${state.survivor.health} ${state.survivor.energy} ${state.raid.noise} ${random.loot} ${random.combat} ${random.stories} ${opening != null}" }

    fun goIn() = if (opening == null) this else changed(opening = null)

    /** The same moment, once everything has stopped moving. */
    internal fun still() = changed()

    /** The same moment, with [line] in front of the news. */
    internal fun saying(line: String) = RaidGame(content, engine, view, snapshot, story, opening, listOf(line) + news, tally, traces, motion = null, door)

    private fun changed(opening: String? = this.opening) =
        RaidGame(content, engine, view, snapshot, story, opening, news, tally, traces, motion = null)

    /** A second tap can land before the buttons change. An action that is no longer possible does nothing. */
    fun after(action: GameAction): RaidGame {
        val state = snapshot.state
        if (!engine.isLegal(state, action)) return this
        val random = RandomStreams(snapshot.random)
        val step = engine.reduce(state, action, random)
        val raid = step.state.raid
        val moved = raid.room != state.raid.room
        val firstVisit = raid.room !in traces.visited
        val active = raid.status == RaidStatus.ACTIVE
        val noticed = if (active && moved) StoryTeller(content).notice(raid, random) else null
        val hungry = if (active && step.starves() && !tally.hungry) "You are running on nothing. Eat." else null
        val next = raidView(step.state, engine, content, last = view.plan.you)
        val inView = (view.plan.enemies + next.plan.enemies).map { it.id }.toSet()
        val news = describe(state, step, content, inView) + listOfNotNull(hungry, noticed)
        // The room's own line comes last, so it never pushes out something that matters more.
        val line = if (active && (firstVisit || news.isEmpty())) story.rooms.getValue(raid.room) else null
        val moment = Snapshot(step.state, random.positions())
        val tally = this.tally.after(state, step)
        val (advice, met) = next.introduce(tally, content)
        return RaidGame(
            content, engine, next, moment, story, opening = null,
            // What stopped it comes before anything else that is new.
            news.take(1) + advice + news.drop(1) + listOfNotNull(line), met,
            traces.after(state, step, inView, view.plan.you),
            motionOf(state, view.plan, next.plan, traces, action, engine.cost(state, action).noise, step, content.buildings.getValue(raid.building.type).feature, content::nameOf),
            brought = step.events.filterIsInstance<HomeEvent.ThingAdded>().map { it.item }, notes = notes(step), isStopped = step.events.any { it is IndoorEvent.Stopped },
        )
    }

    companion object {
        /** Right after the road to a building, with [random] for all that happens in it. */
        internal fun enter(state: GameState, random: RandomStreams, tally: Tally, content: GameContent): RaidGame {
            val teller = StoryTeller(content)
            val raid = state.raid
            val story = teller.tell(raid.building, random.stories)
            val news = listOfNotNull(teller.notice(raid, random), story.rooms.getValue(raid.room))
            return at(Door(Snapshot(state, random.positions()), story.opening, story.rooms.mapKeys { it.key.value }, news, tally), content)
        }

        /** At the door of a building, with nothing done in it yet. */
        internal fun at(door: Door, content: GameContent): RaidGame {
            val engine = Engine(content, RaidGenerator(content))
            val building = door.snapshot.state.raid.building
            val story = BuildingStory(door.opening, door.rooms.mapKeys { RoomId(it.key) })
            val view = raidView(door.snapshot.state, engine, content)
            // The door is saved without the advice, so it is given again after a restart.
            val (advice, met) = view.introduce(door.tally, content)
            val isFirst = door.snapshot.state.home.run { day == 1 && former.isEmpty() }
            return RaidGame(
                content, engine, view, door.snapshot, story, door.opening, listOfNotNull(FIRST_DAY.takeIf { isFirst }) + advice + door.news, met,
                Traces(visited = setOf(door.snapshot.state.raid.room)), motion = null, door,
            )
        }

        private const val FIRST_DAY = "The ring at the top is the hour. When it is full, you lose 1 energy, and more of them may come in."

        /** A line for each new kind of the dead that can be seen, and the tally with all of them in it. */
        private fun RaidView.introduce(tally: Tally, content: GameContent): Pair<List<String>, Tally> {
            val kinds = plan.enemies.map { it.kind }.toSet()
            return (kinds - tally.met).mapNotNull(content.rules.fight::about) to tally.copy(met = tally.met + kinds)
        }

        /** What the survivor notices, with the door named as the screen labels it. */
        private fun StoryTeller.notice(raid: Raid, random: RandomStreams): String? =
            sense(raid, random.stories)?.let { sense ->
                sense.door?.let { sense.text.replace(DOOR_SLOT, "door ${wayLetters(raid).getValue(it)}") } ?: sense.text
            }
    }
}
