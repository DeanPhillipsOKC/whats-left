package dev.whatsleft.simulator

import dev.whatsleft.content.FeatureType
import dev.whatsleft.content.Gas
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.Limits
import dev.whatsleft.engine.Price
import dev.whatsleft.engine.combat.EnemyMove
import dev.whatsleft.engine.distancesFrom
import dev.whatsleft.engine.movement.isOpen
import dev.whatsleft.model.Enemy
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Herd
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.Passage
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.SearchState
import dev.whatsleft.model.Survivor
import kotlin.math.hypot

/**
 * What a player could know: the rooms seen so far, with their doors and windows and the dead in them.
 * A bot is only ever given this, so it cannot win by looking through walls.
 */
class View(private val state: GameState, private val engine: Engine) {
    val survivor: Survivor get() = state.survivor
    val noise: Int get() = state.raid.noise
    val here: RoomId get() = state.raid.room

    val legal: List<GameAction> = engine.legalActions(state)

    val deadHere: List<Enemy> = state.raid.enemies.filter { it.room == here && !it.isHidden }

    val isHome: Boolean = state.isAtHome
    val stash: List<ItemStack> get() = state.home.stash
    val lightLeft: Int = engine.lightLeft(state)

    /** The night of the herd, with only those who are there and those who come next. */
    val herd: Herd? = state.home.herd?.let { herd -> herd.copy(coming = herd.coming.filter { it.turn == herd.turn + 1 }) }
    val boards: Map<FenceSide, Int> get() = state.home.boards

    /** Where to go today, with whether each is the risky one. Empty inside a building and after dark. */
    val places: Map<GameAction, Boolean> =
        if (isHome) state.home.places.associate { GameAction.GoOut(it.building.id) to it.risky }.filterKeys { it in legal } else emptyMap()

    /** The dead who will land a hit on the next turn unless something is done about it. */
    val aboutToHit: List<Enemy> = engine.nextMoves(state).let { moves ->
        deadHere.filter { enemy -> (moves[enemy.id] as? EnemyMove.Hit)?.inTurns == 1 }
    }

    /** The energy and health that a legal [action] takes, as its button shows them. */
    fun price(action: GameAction): Price = engine.price(state, action)

    val limits: Limits = engine.limits(state)

    /** The odds of a legal [action], as its button shows them. */
    fun chance(action: GameAction): Int = engine.chance(state, action) ?: 100

    /** The most that a legal strike or shot can do, as its button shows it. */
    fun mostDamage(action: GameAction): Int = checkNotNull(engine.damage(state, action)).max

    private val seenRooms = state.raid.building.rooms.filter { it.seen }.associateBy { it.id }

    /** The dead in every room seen so far, as the map shows them. */
    val deadSeen: List<Enemy> = state.raid.enemies.filter { it.room in seenRooms && !it.isHidden }

    /** Every door and window of the rooms seen so far. */
    val passages: List<Passage> =
        state.raid.building.passages.filter { it.from in seenRooms || it.to in seenRooms }.sortedBy { it.id.value }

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

    /** The room full of gas is next to this one, with nothing shut in between. */
    val canShootIn: Boolean = feature is Gas && engine.canShootIn(state)

    /** The hatch looks like nothing else, so nobody takes it for the way to the prize. */
    fun goesDown(way: Passage): Boolean = state.raid.building.rooms.first { it.id == way.to }.under != null

    fun isSeen(room: RoomId): Boolean = room in seenRooms

    /** How well a room has been searched, or null for one not seen yet. */
    fun search(room: RoomId): SearchState? = seenRooms[room]?.search

    /** Rooms to walk through from here to every room that can be reached through known, open ways. */
    val distances: Map<RoomId, Int> = distancesTo(here)

    private fun distancesTo(room: RoomId): Map<RoomId, Int> {
        val known = passages.map { it.id }.toSet()
        return distancesFrom(room, state.raid.building) { it.id in known && it.isOpen() }
    }

    /** The first door on the shortest known way to [room], which has to be in [distances] and not here. */
    fun firstStepTo(room: RoomId): PassageId {
        val left = distancesTo(room)
        return passages.first { passage ->
            val next = when (here) {
                passage.from -> passage.to
                passage.to -> passage.from
                else -> null
            }
            passage.isOpen() && next != null && left[next] == distances.getValue(room) - 1
        }.id
    }
}
