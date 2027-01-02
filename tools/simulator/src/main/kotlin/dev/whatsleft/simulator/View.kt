package dev.whatsleft.simulator

import dev.whatsleft.content.FeatureType
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.Limits
import dev.whatsleft.engine.Price
import dev.whatsleft.engine.distancesFrom
import dev.whatsleft.engine.fight.Blow
import dev.whatsleft.engine.fight.DeadMove
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.movement.isOpen
import dev.whatsleft.engine.town.TownAction
import dev.whatsleft.engine.walking.Ground
import dev.whatsleft.model.BuildingId
import dev.whatsleft.model.Dead
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.Mood
import dev.whatsleft.model.Passage
import dev.whatsleft.model.Place
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.SearchState
import dev.whatsleft.model.Stand
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.SurvivorId
import kotlin.math.hypot

/**
 * What a player could know: the rooms seen so far, with their doors and windows and the dead in them.
 * A bot is only ever given this, so it cannot win by looking through walls.
 */
class View(private val state: GameState, private val engine: Engine) {
    val you: SurvivorId = state.you
    val legal: List<GameAction> = engine.legalActions(state)
    val survivor: Survivor get() = state.survivor

    /** What takes up the slots. */
    val stowed: List<ItemStack> get() = engine.stowed(state.survivor)

    /** Another number for each home. It says nothing of what is in it. */
    val homeNumber: Long = state.home.seed
    /** A group is on its way. */
    val isDrawn: Boolean = state.raid.arrivals.any { it.turn > state.turn }
    val noise: Int get() = state.raid.noise

    val isHome: Boolean = state.isAtHome
    val stash: List<ItemStack> get() = state.home.stash
    val lightLeft: Int = engine.lightLeft(state)

    /** In front of a building, on the way. */
    val isOutside: Boolean = state.isOutside

    /** The building they stand in front of, which they have just come out of. */
    val outOf: BuildingId? = state.at.takeIf { isOutside }

    /** Where to go today, and how dangerous each is. Empty inside a building and after dark. */
    val places: Map<TownAction.GoOut, Int> = legal.filterIsInstance<TownAction.GoOut>().associateWith { engine.dangerOf(it.to) }

    /** The hours that are left of the day after going there and straight home. */
    fun hoursLeftAfter(action: TownAction.GoOut): Int = engine.hoursLeftAfter(state, action.to)

    /** Another number each day. */
    val day: Int get() = state.home.day

    /** Of those, where a pack lies. */
    val left: List<TownAction.GoOut> = state.home.left.map { TownAction.GoOut(it.place) }.filter { it in places }

    /** Where to go for a pack that lies in here. */
    val packs: List<Pair<Int, RoomId>> = state.raid.packs.withIndex().filter { it.value.pack.isNotEmpty() }.map { it.index to it.value.room }

    private val stand: Stand? = state.raid.crowd?.people?.get(you).takeIf { state.isInside }
    val ground: Ground by lazy { engine.ground(state) }
    val at: Place get() = checkNotNull(stand).at
    val isFight: Boolean = stand != null && engine.isFight(state)

    /** Null in a doorway. */
    val here: RoomId? = stand?.let { ground.roomAt(it.at)?.id }

    /** The last one that you were in. */
    val raidRoom: RoomId get() = state.raid.room

    /** Everybody who is with you, and those of them who are down. */
    val others: Map<SurvivorId, Stand> = if (stand == null) emptyMap() else checkNotNull(state.raid.crowd).people - you
    val fallen: Set<SurvivorId> = if (stand == null) emptySet() else checkNotNull(state.raid.crowd).fallen.keys
    val turn: Int get() = state.turn

    fun healthOf(who: SurvivorId): Int = state.people.getValue(who).health

    fun staysBehind(leave: IndoorAction.Leave): Boolean = engine.leftBehind(state, leave.door).isNotEmpty()

    /** All that a player sees of the dead. */
    val deadSeen: List<Dead> = if (stand == null) emptyList() else engine.deadInView(state)

    /** Those of them who bite you if nobody does anything, as the mark at their feet says. */
    val bites: Set<EnemyId> by lazy { biting.keys }

    private val biting: Map<EnemyId, Int> by lazy {
        val moves = engine.deadMoves(state)
        deadSeen.mapNotNull { dead -> (moves[dead.id] as? DeadMove.Bite)?.takeIf { it.who == you && it.damage > 0 }?.let { dead.id to it.damage } }.toMap()
    }

    private val ways by lazy { engine.ways(state, you) }

    /** Every place that they get to in this turn. */
    val near: List<Place> by lazy { if (stand == null || state.isOver || state.hasFallen) emptyList() else engine.reach(state, you).let { reach -> ways.places.filter { place -> place != at && checkNotNull(ways.lengthTo(place)) <= reach } } }

    /** The nearest place that [isGood], however far away it is, when there is one that isn't right here. */
    fun walkWhere(isGood: (Place) -> Boolean): GameAction? =
        if (stand == null || state.isOver || state.hasFallen) null else ways.nearest { it != at && isGood(it) }?.let { FightAction.Walk(you, it) }?.takeIf { engine.isLegal(state, it) }

    fun walkTo(room: RoomId): GameAction? = walkWhere { ground.roomAt(it)?.id == room }

    fun strike(dead: Dead): FightAction.Strike? = FightAction.Strike(you, dead.id).takeIf { it in legal }

    fun shot(dead: Dead): FightAction.Shoot? = FightAction.Shoot(you, dead.id).takeIf { it in legal }

    /** What a legal [strike] does, as its button shows it. */
    fun hit(strike: FightAction.Strike): Blow.Hit = engine.blow(state, strike) as Blow.Hit

    fun blow(action: FightAction): Blow? = engine.blow(state, action)

    /** How many of them it kills if it works. */
    fun kills(action: FightAction): Int = when (val blow = blow(action)) {
        is Blow.Hit -> if (blow.healthLeft == 0) 1 else 0
        is Blow.Many -> blow.done.count { it.healthLeft == 0 }
        else -> 0
    }

    /** The turns that it takes with the way there. */
    fun turns(action: GameAction): Int = engine.cost(state, action).turns

    /** The health that the dead take if this [action] is chosen, at worst. */
    fun risk(action: GameAction): Int = engine.bitesAfter(state, action).values.filter { it.who == you }.sumOf { it.damage }

    /** Everybody who comes is on the other side of this door. */
    fun endsTheFight(shut: IndoorAction.Shut): Boolean {
        val door = passages.first { it.id == shut.door }
        val other = if (door.from == here) door.to else if (door.to == here) door.from else null
        return other != null && deadSeen.filter { it.mood == Mood.HUNTING }.all { ground.roomAt(it.at)?.id == other }
    }

    /** The energy and health that a legal [action] takes, as its button shows them. */
    fun price(action: GameAction): Price = engine.price(state, action)

    val limits: Limits = engine.limits(state)

    private val seenRooms = state.raid.building.rooms.filter { it.seen }.associateBy { it.id }

    /** Every door and window of the rooms seen so far. */
    val passages: List<Passage> =
        state.raid.building.passages.filter { it.from in seenRooms || it.to in seenRooms }.sortedBy { it.id.value }

    /** The ways out of the building, shut or not. */
    val exits: List<Passage> get() = passages.filter { it.to == null }

    /** How many rooms have been searched, well or badly. */
    val roomsSearched: Int = seenRooms.values.count { it.search != SearchState.UNTOUCHED }

    val turnsToHour: Int = engine.nextHour(state) - state.turn


    val hasPrize: Boolean = state.raid.building.prize.opened

    /** The room with the prize, once it has been seen. */
    val prizeRoom: RoomId? = state.raid.building.prize.room.takeIf { it in seenRooms }

    /** How far this door or window is from where the prize is said to be, in squares. */
    fun awayFromPrize(passage: Passage): Double {
        val areas = state.raid.building.rooms.map { it.area }
        val rough = engine.roughSpot(state.raid.building)
        return hypot(
            passage.spot.x + 0.5 - (rough.column + 0.5) * areas.maxOf { it.x + it.width } / 3,
            passage.spot.y + 0.5 - (rough.row + 0.5) * areas.maxOf { it.y + it.height } / 3,
        )
    }

    /** What only this kind of building has and still works, once its room has been seen. */
    val feature: FeatureType? = engine.feature(state)?.takeIf { state.raid.building.feature?.room in seenRooms }
    val featureRoom: RoomId? = state.raid.building.feature?.room?.takeIf { feature != null }

    /** The hatch looks like nothing else, so nobody takes it for the way to the prize. */
    fun goesDown(way: Passage): Boolean = state.raid.building.rooms.first { it.id == way.to }.under != null

    fun isSeen(room: RoomId): Boolean = room in seenRooms

    /** How well a room has been searched, or null for one not seen yet. */
    fun search(room: RoomId): SearchState? = seenRooms[room]?.search

    /** Rooms to walk through from here to every room that can be reached through known, open ways. */
    val distances: Map<RoomId, Int> by lazy {
        val known = passages.map { it.id }.toSet()
        distancesFrom(here ?: raidRoom, state.raid.building) { it.id in known && it.isOpen() }
    }

    /** The nearest room with an open way out. */
    fun nearestExit(): RoomId? = exits.filter { it.isOpen() && it.from in distances }.minWithOrNull(compareBy({ distances.getValue(it.from) }, { it.from.value }))?.from
}
