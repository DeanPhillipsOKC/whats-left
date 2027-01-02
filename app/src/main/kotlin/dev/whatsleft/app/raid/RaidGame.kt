package dev.whatsleft.app.raid

import dev.whatsleft.app.home.morning
import dev.whatsleft.app.people.Figure
import dev.whatsleft.app.people.Mood
import dev.whatsleft.content.DOOR_SLOT
import dev.whatsleft.content.GameContent
import dev.whatsleft.director.BuildingStory
import dev.whatsleft.director.StoryTeller
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.engine.home.HomeEvent
import dev.whatsleft.engine.indoors.IndoorEvent
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.MoveId
import dev.whatsleft.model.Place
import dev.whatsleft.model.Raid
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.Snapshot
import dev.whatsleft.model.SurvivorId
import dev.whatsleft.worldgen.RaidGenerator

/** A technique that somebody knows from now on. */
data class Lesson(val name: String, val line: String, val picture: Int)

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
    /** Only for the journal. */
    internal val notes: List<String> = emptyList(),
    /** Something broke off what was going on, and nobody should choose by accident what comes now. */
    val isStopped: Boolean = false,
    /** How whoever came along went their own way, once everybody is out. */
    val farewell: String? = null,
    /** What was called out just now, by whom. It stays over their heads until the next choice. */
    val calls: Map<SurvivorId, String> = emptyMap(),
    /** What was learned just now. */
    val lesson: Lesson? = null,
    /** Who carries them home after a fall. By then they have gone their own way. */
    private val helper: Figure? = null,
) {
    internal val state: GameState = snapshot.state
    private val you: SurvivorId = state.you

    /** How it ended, or null while they live. */
    val summary: RunSummary? = if (snapshot.state.isOver) summaryOf(snapshot.state, tally, content, engine.isLost(snapshot.state), engine.lightInside(snapshot.state)) else null

    /** They went down and live, or null. */
    val fall: Fall? = if (snapshot.state.hasFallen) fallOf(snapshot.state, content, engine.fallsLeft(snapshot.state), helper) else null

    /** Every other place that they get to in this turn. */
    val near: Set<Place> by lazy {
        if (view.status == RaidStatus.ACTIVE) engine.ways(state, you).let { ways -> engine.reach(state, you).let { reach -> ways.places.filterTo(mutableSetOf()) { checkNotNull(ways.lengthTo(it)) in 1..reach } } } else emptySet()
    }

    /** What the buttons do with this chosen. Null when it is not there any more. */
    fun offerFor(pick: Pick): Offer? = if (pick is Pick.Throw) offers.throwing(pick) else view.offerFor(pick) ?: far.getOrPut(pick) { offers.far(pick) }

    /** For what isn't in this room. It is only worked out when somebody asks for it. */
    private val far = mutableMapOf<Pick, Offer?>()

    /** Everywhere on the floor that can be walked to, however long it takes. */
    val floor: Set<Place> by lazy { if (view.status == RaidStatus.ACTIVE) engine.ways(state, you).places.filterTo(mutableSetOf()) { it != view.plan.you.at } else emptySet() }

    /** What every room of this building has to tell. */
    internal val stories: Collection<String> get() = story.rooms.values

    private val offers by lazy { OfferMaker(state, engine, content, engine.legalActions(state).toSet(), view.fighting, engine.deadInView(state), view.risks) }

    /** The five buttons that are always there, about the one that is chosen, or in a fight about the nearest. */
    fun row(pick: Pick): List<Deed> {
        val chosen = pick as? Pick.Dead ?: if (view.fighting) view.startPick(null) as? Pick.Dead else null
        val id = chosen?.id?.takeIf { one -> view.subjects.any { it.foe?.id == one } }
        return rows.getOrPut(id) { if (id == null) offers.calm() else offers.against(id) }
    }

    private val rows = mutableMapOf<EnemyId?, List<Deed>>()

    /** Every place where this can be made to break. */
    fun throws(item: ItemTypeId): Set<Place> = thrown.getOrPut(item) { engine.throwsTo(state, you, item).toSet() }

    private val thrown = mutableMapOf<ItemTypeId, Set<Place>>()

    /** Aims at whatever was tapped, as far as it can be hit. */
    fun aim(from: Pick.Throw, at: Pick): Pick.Throw {
        val id = (at as? Pick.Dead)?.id ?: return from
        if (content.items.getValue(from.item).throws?.draws != true) return if (id in offers.targets(from.item)) from.copy(target = id) else from
        val place = state.raid.crowd?.dead?.firstOrNull { it.id == id }?.at ?: return from
        return if (engine.isLegal(state, FightAction.ThrowTo(you, from.item, place))) from.copy(to = place) else from
    }

    /** Everything that can be done to one of the dead, with its odds. A gun and a full pack can do more than there are buttons for. */
    internal val blows: List<Pair<FightAction, Int?>> get() = if (view.status != RaidStatus.ACTIVE) emptyList() else
        engine.legalActions(state).filter { it is FightAction && engine.blow(state, it) != null }.map { it as FightAction to engine.chance(state, it) }

    internal fun nameOf(move: MoveId) = content.moves.getValue(move).name
    internal fun nameOf(item: ItemTypeId) = content.items.getValue(item).name.lowercase()

    /** It is thrown to a place, and not at somebody. */
    fun draws(item: ItemTypeId) = content.items.getValue(item).throws?.draws == true

    /** All the way, however many turns that takes. */
    fun walk(to: Place): GameAction = FightAction.Walk(you, to)

    /** A tap on the floor is enough for this. When somebody would be bitten for it, the button has to say so first. */
    fun isHarmless(action: GameAction) = engine.isLegal(state, action) && (!view.fighting || engine.bitesAfter(state, action).values.none { it.damage > 0 })

    /** What comes after a fall or a death, or null when nobody can go on. */
    internal val morning: GameAction? get() = if (summary != null || fall != null) engine.morning(state) else null

    /** The survivor got out, and stands in front of it. */
    val isOut: Boolean get() = snapshot.state.isOutside

    /** A line for the raid log, or null while they live. */
    val record: String? get() = summary?.let { "${it.record} · seed ${snapshot.state.home.seed}" }

    /** The same for the same moment only. */
    internal val mark: String
        get() = with(snapshot) { "${state.turn} ${state.raid.room.value} ${state.raid.crowd?.people?.get(state.you)?.run { "${at.x} ${at.y}" }} ${state.survivor.health} ${state.survivor.energy} ${state.raid.noise} ${random.loot} ${random.combat} ${random.stories} ${opening != null}" + state.raid.crowd?.people.orEmpty().filterKeys { it != state.you }.map { (id, stand) -> " ${stand.at.x} ${stand.at.y} ${state.people.getValue(id).run { "$health $energy" }}" }.joinToString("") }

    fun goIn() = if (opening == null) this else changed(opening = null)

    /** The same moment, once everything has stopped moving. */
    internal fun still() = changed()

    /** The same moment, with [line] in front of the news. */
    internal fun saying(line: String) = RaidGame(content, engine, view, snapshot, story, opening, listOf(line) + news, tally, traces, motion = null, door)

    private fun changed(opening: String? = this.opening) =
        RaidGame(content, engine, view, snapshot, story, opening, news, tally, traces, motion = null, farewell = farewell, calls = calls, lesson = lesson, helper = helper)

    /** A second tap can land before the buttons change. An action that is no longer possible does nothing. */
    fun after(action: GameAction): RaidGame {
        if (!engine.isLegal(snapshot.state, action)) return this
        val random = RandomStreams(snapshot.random)
        val step = engine.reduce(state, action, random)
        val raid = step.state.raid
        val moved = raid.room != state.raid.room
        val firstVisit = raid.room !in traces.visited
        val active = raid.status == RaidStatus.ACTIVE
        val noticed = if (active && moved) StoryTeller(content).notice(raid, random) else null
        val hungry = if (active && step.starves(you) && !tally.hungry) "You are running on nothing. Eat." else null
        // Whoever falls lies where they went, and not where they came from.
        val fellAt = step.events.mapNotNull { event ->
            when (event) {
                is FightEvent.PersonWalked -> event.path.takeIf { event.who == you }?.lastOrNull()
                is IndoorEvent.SearchedAt -> event.path.takeIf { event.who == you }?.lastOrNull()
                else -> null
            }
        }.lastOrNull()
        val next = raidView(step.state, engine, content, last = view.plan.you.let { if (fellAt == null) it else it.copy(at = fellAt) }, fell = step.events.any { it is FightEvent.PersonFell && it.who == you })
        val inView = (view.plan.enemies + next.plan.enemies).map { it.id }.toSet()
        val news = describe(state, step, content, inView) + listOfNotNull(hungry, noticed)
        // The room's own line comes last, so it never pushes out something that matters more. In a fight nobody looks around.
        val line = if (active && !next.fighting && (firstVisit || news.isEmpty())) story.rooms.getValue(raid.room) else null
        val moment = Snapshot(step.state, random.positions())
        val tally = this.tally.after(state, step)
        val (advice, met) = next.introduce(tally, content)
        return RaidGame(
            content, engine, next, moment, story, opening = null,
            // What stopped it comes before anything else that is new.
            news.take(1) + advice + news.drop(1) + listOfNotNull(line), met,
            traces.after(state, step, inView, view.plan.you),
            motionOf(state, view.plan, next.plan, traces, action, engine.cost(state, action).noise, shoots = { who -> state.people[who]?.inHand?.let { content.items.getValue(it).ammo } != null }, step, content.buildings.getValue(raid.building.type).feature, content::nameOf),
            notes = notes(step), isStopped = step.events.any { it is IndoorEvent.Stopped },
            farewell = farewell(state, step, content), calls = calls(state, step),
            helper = raid.broughtBy?.let { by -> state.people.values.firstOrNull { it.name == by && it.id != you }?.run { figure(Mood.WARY, content, blood) } },
            lesson = step.events.filterIsInstance<FightEvent.TechniqueLearned>().firstOrNull()?.let { learned -> content.moves.getValue(learned.move).let { Lesson(it.name, it.line, Art.of(FightAction.Special(you, it.id, EnemyId(0)), learned.by)) } },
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

        private const val FIRST_DAY = "The ring at the top is the hour. When it is full, you lose 1 energy. They come when it is loud."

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
