package dev.whatsleft.engine.indoors

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.fight.Scene
import dev.whatsleft.engine.fight.changeStand
import dev.whatsleft.engine.fight.crowd
import dev.whatsleft.engine.fight.facingTo
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.fight.others
import dev.whatsleft.engine.walking.Ground
import dev.whatsleft.engine.walking.squaredTo
import dev.whatsleft.engine.walking.steps
import dev.whatsleft.engine.walking.waysFrom
import dev.whatsleft.model.Box
import dev.whatsleft.model.Place
import dev.whatsleft.model.Room
import dev.whatsleft.model.SearchStop
import dev.whatsleft.model.SurvivorId
import dev.whatsleft.model.box
import kotlin.math.abs

/**
 * Where a search of this [room] goes in each of its [turns]: to one thing after the other, always to the nearest that is left, and to the [first]
 * one before all others. Where little or nothing stands, it goes along the walls. The same room and the same start always give the same round.
 */
internal fun Draft.roundOf(room: Room, who: SurvivorId, turns: Int, first: Int?, content: GameContent, ground: Ground): List<List<SearchStop>> {
    val start = crowd.people.getValue(who).at
    val others = crowd.others(who)
    val inRoom = ground.placesIn(room).toSet()
    val left = room.furniture.filterIndexed { index, it -> index == first || !it.fallen && content.furniture.getValue(it.type).searched }.map { it.box }.toMutableList()
    val least = if (left.isEmpty()) turns * AT_WALLS else turns
    val walls = room.area.box().run { inRoom.filter { minOf(it.x - x, right - it.x, it.y - y, bottom - it.y) <= AT_WALL } }
    while (left.size < least && walls.isNotEmpty()) {
        // A few steps from everywhere else that it goes, and no farther than that.
        val far = walls.minWith(compareBy({ place -> abs((left.map { it.nearestTo(place) } + start).minOf { it.squaredTo(place) } - APART * APART) }, { it.y }, { it.x }))
        left += Box(far.x, far.y, 0, 0)
    }
    val stops = mutableListOf<Pair<SearchStop, Int>>()
    var at = start
    var next = first?.let(room.furniture::getOrNull)?.box
    while (left.isNotEmpty() && stops.size < turns * MOST_STOPS) {
        val ways = ground.waysFrom(at, others)
        fun nearest(boxes: List<Box>) = ways.nearest { place -> place in inRoom && boxes.any { it.isBeside(place) } }
        val to = next?.let { nearest(listOf(it)) } ?: nearest(left) ?: break
        val box = next?.takeIf { it.isBeside(to) } ?: left.first { it.isBeside(to) }
        next = null
        left -= box
        stops += SearchStop(to, box.nearestTo(to)) to checkNotNull(ways.lengthTo(to))
        at = to
    }
    // An equal part for each turn, but not more than somebody can walk in it. What is left over then is not worth the way.
    return List(turns) { turn ->
        val most = (stops.size + turns - turn - 1) / (turns - turn)
        var length = 0
        val part = stops.withIndex().takeWhile { (index, stop) -> length += stop.second; index < most && (index == 0 || length <= steps(MOST_STEPS)) }.map { it.value.first }
        repeat(part.size) { stops.removeAt(0) }
        part
    }
}

/** The same stops, but the one at [box] comes first. */
internal fun List<List<SearchStop>>.from(box: Box): List<List<SearchStop>> = flatten().sortedBy { !box.contains(it.what) }.over(size)

/** An equal part for each turn. */
private fun List<SearchStop>.over(turns: Int): List<List<SearchStop>> = List(turns) { turn -> filterIndexed { index, _ -> index * turns / size == turn } }

/** They go there and work on it. In a fight nobody gets farther than with one action, and whoever has one of the dead on them stays where they are. */
internal fun Draft.workAt(stop: SearchStop, who: SurvivorId, content: GameContent, walked: Int): Int {
    val ground = content.groundOf(raid)
    val stand = crowd.people.getValue(who)
    val ways = ground.waysFrom(stand.at, crowd.others(who))
    val length = ways.lengthTo(stop.at)
    val scene = Scene(state, content, ground, who, isFight(state, content))
    val most = if (!isFight(state, content)) Int.MAX_VALUE else if (scene.isCaught) 0 else steps(content.rules.fight.walkSteps) - walked
    val path = if (length == null || length > most) emptyList() else ways.pathTo(stop.at)
    val at = path.lastOrNull() ?: stand.at
    // Somebody is in the way, or it is too far, so they look around where they are.
    val what = if (at == stop.at) stop.what else at
    changeStand(who) { it.copy(at = at, facing = at.facingTo(what, it.facing)) }
    record(IndoorEvent.SearchedAt(who, path, what))
    if (path.isNotEmpty()) lookAround(content)
    return walked + if (path.isEmpty()) 0 else checkNotNull(length)
}

private fun Box.nearestTo(place: Place) = place.copy(x = place.x.coerceIn(x, x + width), y = place.y.coerceIn(y, y + height))

private fun Box.contains(place: Place) = place.x in x..x + width && place.y in y..y + height

/** In one turn. */
private const val MOST_STOPS = 3
private const val MOST_STEPS = 8

/** In one turn, in a room with nothing in it. */
private const val AT_WALLS = 2

/** Between two stops at the walls, in points. */
private const val APART = 12

/** So close to a wall, in points. */
private const val AT_WALL = 3
