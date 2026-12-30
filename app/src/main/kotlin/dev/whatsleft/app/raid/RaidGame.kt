package dev.whatsleft.app.raid

import dev.whatsleft.content.DOOR_SLOT
import dev.whatsleft.content.GameContent
import dev.whatsleft.director.BuildingStory
import dev.whatsleft.director.StoryTeller
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.engine.goal.GoalAction
import dev.whatsleft.engine.goal.doneBy
import dev.whatsleft.engine.home.HomeEvent
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.indoors.IndoorEvent
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.MoveId
import dev.whatsleft.model.Pace
import dev.whatsleft.model.Place
import dev.whatsleft.model.Raid
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.Snapshot
import dev.whatsleft.model.SurvivorId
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
    /** Whoever the player moves now. */
    private val played: SurvivorId = snapshot.state.you,
    /** How whoever came along went their own way, once everybody is out. */
    val farewell: String? = null,
    /** The line in the news that names a door of the room somebody is in. */
    private val notice: String? = null,
) {
    /** The moment as it is for whoever is played. The rules only ever see the real one. */
    internal val state: GameState = snapshot.state.playing(played, engine)

    /** How it ended, or null while they live. */
    val summary: RunSummary? = if (snapshot.state.isOver) summaryOf(snapshot.state, tally, content, engine.isLost(snapshot.state)) else null

    private val reaches = arrayOfNulls<Map<Place, Int>>(Pace.entries.size)

    /** Every place to walk to at this [pace], and the actions it takes. */
    fun reach(pace: Pace): Map<Place, Int> = reaches[pace.ordinal]
        ?: (if (view.status == RaidStatus.ACTIVE) engine.reach(state, played, pace) else emptyMap()).also { reaches[pace.ordinal] = it }

    /** What the buttons do with this chosen. Null when it is not there any more. */
    fun offerFor(pick: Pick): Offer? = if (pick is Pick.Throw) offers.throwing(pick) else view.offerFor(pick) ?: far.getOrPut(pick) { offers.far(pick) }

    /** For what isn't in this room. It is only worked out when somebody asks for it. */
    private val far = mutableMapOf<Pick, Offer?>()

    /** Everywhere on the floor that can be walked to, however long it takes. */
    val floor: Set<Place> by lazy { if (view.status == RaidStatus.ACTIVE) engine.ways(state, played).places.toSet() else emptySet() }

    /** What every room of this building has to tell. */
    internal val stories: Collection<String> get() = story.rooms.values

    private val offers by lazy { OfferMaker(state, engine, content, engine.legalActions(state).toSet(), view.fighting, engine.deadInView(state), snapshot.state.you) }

    /** Every place where this can be made to break. */
    fun throws(item: ItemTypeId): Map<Place, Int> = thrown.getOrPut(item) { engine.throwsTo(state, played, item).associateWith { 1 } }

    private val thrown = mutableMapOf<ItemTypeId, Map<Place, Int>>()

    /** Aims at whatever was tapped, as far as it can be hit. */
    fun aim(from: Pick.Throw, at: Pick): Pick.Throw {
        val id = (at as? Pick.Dead)?.id ?: return from
        if (content.items.getValue(from.item).throws?.draws != true) return if (id in offers.targets(from.item)) from.copy(target = id) else from
        val place = state.raid.crowd?.dead?.firstOrNull { it.id == id }?.at ?: return from
        return if (engine.isLegal(state, FightAction.ThrowTo(played, from.item, place))) from.copy(to = place) else from
    }

    /** Everything that can be done to one of the dead, with its odds. A gun and a full pack can do more than there are buttons for. */
    internal val blows: List<Pair<FightAction, Int?>> get() = if (view.status != RaidStatus.ACTIVE) emptyList() else
        engine.legalActions(state).filter { it is FightAction && it.doneBy == played && engine.blow(state, it) != null }.map { it as FightAction to engine.chance(state, it) }

    internal fun nameOf(move: MoveId) = content.moves.getValue(move).name
    internal fun nameOf(item: ItemTypeId) = content.items.getValue(item).name.lowercase()

    /** It is thrown to a place, and not at somebody. */
    fun draws(item: ItemTypeId) = content.items.getValue(item).throws?.draws == true

    /** As far as they get in this turn when it is a fight, and else all the way. */
    fun walk(to: Place, pace: Pace): GameAction = FightAction.Walk(played, to, pace).let { walk -> if (engine.isLegal(state, walk)) walk else GoalAction.GoFor(played, walk, pace) }

    /** A tap on the floor is enough for this. When somebody would be bitten for it, the button has to say so first. */
    fun isHarmless(action: GameAction) = engine.isLegal(state, action) && (!view.fighting || engine.bitesAfter(state, action).values.none { it.damage > 0 })

    /** They don't want to go there any more. Null when they weren't on their way. */
    fun givingUp(): GameAction? = GoalAction.GiveUp(played).takeIf { engine.isLegal(state, it) }

    /** The survivor got out, and there is only the way home. */
    val isOut: Boolean get() = snapshot.state.isAtHome

    /** A line for the raid log, or null while they live. */
    val record: String? get() = summary?.let { "${it.record} · seed ${snapshot.state.home.seed}" }

    /** The same for the same moment only. */
    internal val mark: String
        get() = with(snapshot) { "${state.turn} ${state.raid.room.value} ${state.raid.crowd?.people?.get(state.you)?.run { "${at.x} ${at.y} $actions" }} ${state.survivor.health} ${state.survivor.energy} ${state.raid.noise} ${random.loot} ${random.combat} ${random.stories} ${opening != null}" + state.raid.crowd?.people.orEmpty().filterKeys { it != state.you }.map { (id, stand) -> " ${stand.at.x} ${stand.at.y} ${stand.actions} ${state.people.getValue(id).run { "$health $energy" }}" }.joinToString("") }

    fun goIn() = if (opening == null) this else changed(opening = null)

    /** The same moment, once everything has stopped moving. */
    internal fun still() = changed()

    /** The same moment, with [line] in front of the news. */
    internal fun saying(line: String) = RaidGame(content, engine, view, snapshot, story, opening, listOf(line) + news, tally, traces, motion = null, door, played = played, notice = notice)

    private fun changed(opening: String? = this.opening) =
        RaidGame(content, engine, view, snapshot, story, opening, news, tally, traces, motion = null, played = played, farewell = farewell, notice = notice)

    /** From now on the player moves [who]. No time passes, and the rules never hear of it. */
    fun turnTo(who: SurvivorId): RaidGame {
        if (who == played || view.people.none { it.id == who }) return this
        val next = raidView(snapshot.state.playing(who, engine), engine, content, yours = snapshot.state.you)
        val kinds = snapshot.state.raid.crowd?.dead.orEmpty().associate { it.id to it.kind }
        // The letter of a door only means something in its own room.
        val left = if (next.plan.rooms.firstOrNull { it.here }?.id == view.plan.rooms.firstOrNull { it.here }?.id) news else news.filter { it != notice }
        return RaidGame(content, engine, next, snapshot, story, opening, left, tally, traces, turning(view.plan, traces, kinds), played = who, notice = notice)
    }

    /** The same moment, with whoever does [action] played. A game that is played again from its actions only knows by them who that was. */
    internal fun playing(action: GameAction): RaidGame = action.doneBy?.let(::turnTo) ?: this

    /** The same moment for everybody who can be played, for the journal. */
    internal fun forEverybody(): List<RaidGame> = listOf(this) + view.people.filter { it.id != played }.map { turnTo(it.id) }

    /** Whoever still has something to do in this turn, and [who] when that says nothing. */
    private fun nextAfter(who: SurvivorId, state: GameState): SurvivorId {
        val people = state.raid.crowd?.people.orEmpty()
        if (state.raid.status != RaidStatus.ACTIVE || people.isEmpty()) return state.you
        val stand = people[who] ?: return people.keys.first()
        return if (stand.actions == 0 && engine.isFight(state)) people.entries.firstOrNull { it.value.actions > 0 }?.key ?: who else who
    }

    /** A second tap can land before the buttons change. An action that is no longer possible does nothing. */
    fun after(action: GameAction): RaidGame {
        if (!engine.isLegal(snapshot.state, action)) return this
        playing(action).let { if (it !== this) return it.after(action) }
        val random = RandomStreams(snapshot.random)
        val real = engine.reduce(snapshot.state, action, random)
        val step = if (played in real.state.people) real.copy(state = real.state.playing(played, engine)) else real
        val raid = step.state.raid
        val moved = raid.room != state.raid.room
        val firstVisit = raid.room !in traces.visited
        val active = raid.status == RaidStatus.ACTIVE
        val noticed = if (active && moved) StoryTeller(content).notice(raid, random) else null
        // Whoever comes into a new room can look around first.
        val then = if (played in real.state.raid.crowd?.people.orEmpty() && (noticed != null || firstVisit)) played else nextAfter(played, real.state)
        val hungry = if (active && step.starves(played) && !tally.hungry) (if (view.people.isEmpty()) "You are" else "${state.survivor.name} is") + " running on nothing. Eat." else null
        // Whoever falls lies where they went, and not where they came from.
        val fellAt = step.events.filterIsInstance<FightEvent.PersonWalked>().lastOrNull { it.who == played }?.path?.last()
        val next = raidView(real.state.playing(then, engine), engine, content, last = view.plan.you.let { if (fellAt == null) it else it.copy(at = fellAt) }, yours = real.state.you, fell = step.events.any { it is FightEvent.PersonFell && it.who == played })
        val inView = (view.plan.enemies + next.plan.enemies).map { it.id }.toSet()
        val news = describe(state, step, content, inView, named = view.people.isNotEmpty() || next.people.isNotEmpty()) + listOfNotNull(hungry, noticed)
        // The room's own line comes last, so it never pushes out something that matters more. In a fight nobody looks around.
        val line = if (active && !next.fighting && (firstVisit || news.isEmpty())) story.rooms.getValue(raid.room) else null
        val moment = Snapshot(real.state, random.positions())
        val tally = this.tally.after(snapshot.state, real)
        val (advice, met) = next.introduce(tally, content)
        return RaidGame(
            content, engine, next, moment, story, opening = null,
            // What stopped it comes before anything else that is new.
            news.take(1) + advice + news.drop(1) + listOfNotNull(line), met,
            traces.after(state, step, inView, view.plan.you),
            motionOf(state, view.plan, next.plan, traces, seenAs(action, real.state), engine.cost(state, action).noise, shoots = action is FightAction.Shoot || action is FightAction.Special && state.survivor.inHand?.let { content.items.getValue(it).ammo } != null, step, content.buildings.getValue(raid.building.type).feature, content::nameOf),
            brought = step.events.filterIsInstance<HomeEvent.ThingAdded>().map { it.item }, notes = notes(step), isStopped = step.events.any { it is IndoorEvent.Stopped },
            played = then, farewell = farewell(snapshot.state, real, content), notice = noticed,
        )
    }

    /** Whoever is still on the way has done nothing but walk. */
    private fun seenAs(action: GameAction, after: GameState): GameAction {
        if (action !is GoalAction.GoFor) return action
        val stand = after.raid.crowd?.people?.get(action.who)
        return if (stand != null && (stand.goal == action.what || view.fighting)) FightAction.Walk(action.who, stand.at, action.pace) else action.what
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
