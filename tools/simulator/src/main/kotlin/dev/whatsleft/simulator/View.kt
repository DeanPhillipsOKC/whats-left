package dev.whatsleft.simulator

import dev.whatsleft.content.FeatureType
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.Limits
import dev.whatsleft.engine.Price
import dev.whatsleft.engine.distancesFrom
import dev.whatsleft.engine.fight.Blow
import dev.whatsleft.engine.fight.DeadMove
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.doer
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.movement.isOpen
import dev.whatsleft.engine.town.TownAction
import dev.whatsleft.engine.walking.Ground
import dev.whatsleft.model.Dead
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.Mood
import dev.whatsleft.model.Pace
import dev.whatsleft.model.Passage
import dev.whatsleft.model.Place
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.SearchState
import dev.whatsleft.model.Stand
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.SurvivorId
import kotlin.math.hypot

private fun GameState.inside(): Set<SurvivorId> = if (isAtHome) emptySet() else raid.crowd?.people?.keys.orEmpty()

private val GameAction.doer: SurvivorId? get() = when (this) {
    is FightAction -> doer
    is IndoorAction.Deed -> who
    else -> null
}

/**
 * What a player could know: the rooms seen so far, with their doors and windows and the dead in them.
 * A bot is only ever given this, so it cannot win by looking through walls.
 */
class View private constructor(private val real: GameState, private val engine: Engine, val you: SurvivorId, val all: List<GameAction>) {
    /** You, or whoever is still inside when you aren't. */
    constructor(state: GameState, engine: Engine) : this(state, engine, state.inside().let { if (it.isEmpty() || state.you in it) state.you else it.first() }, engine.legalActions(state))

    /** With whoever this is about in your place. */
    private val state: GameState = if (you == real.you) real else real.copy(you = you, raid = real.raid.copy(room = real.raid.crowd?.people?.get(you)?.let { engine.ground(real).roomAt(it.at)?.id } ?: real.raid.room))

    /** The same moment, for everybody else inside. */
    val others: List<View> by lazy { real.inside().filter { it != you }.map { View(real, engine, it, all) } }

    val survivor: Survivor get() = state.survivor
    val noise: Int get() = state.raid.noise

    /** What they can do, or everybody together. */
    val legal: List<GameAction> = all.filter { action -> action.doer.let { it == null || it == you } }

    val isHome: Boolean = real.isAtHome
    val stash: List<ItemStack> get() = state.home.stash
    val lightLeft: Int = engine.lightLeft(state)

    /** Where to go today, with whether each is the risky one. Empty inside a building and after dark. */
    val places: Map<GameAction, Boolean> =
        if (isHome) state.home.places.associate { TownAction.GoOut(it.building.id) to it.risky }.filterKeys { it in legal } else emptyMap()

    private val stand: Stand? = state.raid.crowd?.people?.get(you).takeIf { !isHome }
    val ground: Ground by lazy { engine.ground(state) }
    val at: Place get() = checkNotNull(stand).at
    val actions: Int = stand?.actions ?: 0
    val isFight: Boolean = stand != null && engine.isFight(state)

    /** Null in a doorway. */
    val here: RoomId? = stand?.let { ground.roomAt(it.at)?.id }

    /** The last one that you were in. */
    val raidRoom: RoomId get() = state.raid.room

    /** All that a player sees of the dead. */
    val deadSeen: List<Dead> = if (stand == null) emptyList() else engine.deadInView(state)

    /** Those of them who bite you if the turn ends now, as their arrows say. */
    val bites: Set<EnemyId> by lazy { biting.keys }

    /** The health that they take. */
    val risk: Int get() = biting.values.sum()

    private val biting: Map<EnemyId, Int> by lazy {
        val moves = engine.deadMoves(real)
        deadSeen.mapNotNull { dead -> (moves[dead.id] as? DeadMove.Bite)?.takeIf { it.who == you && it.damage > 0 }?.let { dead.id to it.damage } }.toMap()
    }

    /** Every place to walk to, and the actions it takes. */
    fun reach(pace: Pace): Map<Place, Int> = if (stand == null || real.isOver) emptyMap() else engine.reach(state, you, pace)

    /** The nearest place that [isGood], when there is one that isn't right here. */
    fun walkWhere(pace: Pace, isGood: (Place) -> Boolean): GameAction? =
        reach(pace).entries.filter { it.key != at }.firstOrNull { isGood(it.key) }?.let { FightAction.Walk(you, it.key, pace) }

    fun walkTo(room: RoomId, pace: Pace): GameAction? = walkWhere(pace) { ground.roomAt(it)?.id == room }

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

    /** They walk first. */
    fun goes(action: GameAction): Boolean = engine.placeFor(state, action) != at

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
    val deadWithTheHour: Int = engine.deadWithTheHour(state)

    /** The button says that nobody would come. */
    val hides: Boolean = engine.hides(state)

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
