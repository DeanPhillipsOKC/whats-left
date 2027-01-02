package dev.whatsleft.engine.indoors

import dev.whatsleft.content.Dominoes
import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.engine.fight.Scene
import dev.whatsleft.engine.fight.changeCrowd
import dev.whatsleft.engine.fight.changeDead
import dev.whatsleft.engine.fight.crowd
import dev.whatsleft.engine.fight.fall
import dev.whatsleft.engine.fight.thudAt
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.fight.livingBut
import dev.whatsleft.engine.fight.of
import dev.whatsleft.engine.fight.throughArmor
import dev.whatsleft.engine.room
import dev.whatsleft.engine.walking.Ground
import dev.whatsleft.model.Box
import dev.whatsleft.model.Crowd
import dev.whatsleft.model.Dead
import dev.whatsleft.model.Furniture
import dev.whatsleft.model.Place
import dev.whatsleft.model.Room
import dev.whatsleft.model.Side
import dev.whatsleft.model.overlaps
import dev.whatsleft.model.SurvivorId

/** Everywhere that somebody can pull it over from. Null when that would hit none of the dead, or one of the living. */
internal fun placesToPull(who: SurvivorId, room: Room, index: Int, crowd: Crowd, content: GameContent, ground: Ground): ((Place) -> Boolean)? {
    val thing = room.furniture.getOrNull(index) ?: return null
    if (thing.fallen || !content.furniture.getValue(thing.type).topples) return null
    val landing = fallingWith(index, room, content).map { room.furniture[it].landing(content) }
    fun isUnder(place: Place) = landing.any { it.has(place) } && ground.roomAt(place)?.id == room.id
    if (crowd.dead.none { !it.isHidden && isUnder(it.at) } || crowd.livingBut(who).any(::isUnder)) return null
    return { ground.roomAt(it)?.id == room.id && thing.box.isBeside(it) && !isUnder(it) }
}

/** It and everything that it takes along, one after the other. Only where the racks stand like dominoes is that more than one. */
private fun fallingWith(index: Int, room: Room, content: GameContent): List<Int> {
    val falling = mutableListOf(index)
    if (content.buildings.values.none { (it.feature as? Dominoes)?.room == room.type }) return falling
    var next = 0
    while (next < falling.size) {
        val landing = room.furniture[falling[next++]].landing(content)
        falling += room.furniture.indices.filter { other -> other !in falling && room.furniture[other].let { !it.fallen && content.furniture.getValue(it.type).topples && it.back == room.furniture[index].back && it.box.overlaps(landing) } }
    }
    return falling
}

/** Everything that it covers when it lies on the floor. */
private fun Furniture.landing(content: GameContent): Box {
    val reach = content.rules.fight.topple.reach
    return when (back) {
        Side.TOP -> Box(box.x, box.bottom, box.width, reach)
        Side.BOTTOM -> Box(box.x, box.y - reach, box.width, reach)
        Side.LEFT -> Box(box.right, box.y, reach, box.height)
        Side.RIGHT -> Box(box.x - reach, box.y, reach, box.height)
    }
}

private fun Box.has(place: Place) = place.x in x..right && place.y in y..bottom

/** Close enough to get a hand on it. */
internal fun Box.isBeside(place: Place): Boolean {
    val dx = maxOf(x - place.x, 0, place.x - right)
    val dy = maxOf(y - place.y, 0, place.y - bottom)
    return dx * dx + dy * dy <= NEAR * NEAR
}

/** In points. */
private const val NEAR = 3

/** Whoever is under it lies on the floor, however heavy they are. Nothing about it can fail. */
internal fun Draft.pullOver(action: IndoorAction.PullOver, content: GameContent) {
    val ground = content.groundOf(raid)
    val falling = fallingWith(action.index, raid.room(action.room), content)
    val landing = falling.map { raid.room(action.room).furniture[it].landing(content) }
    val under: List<Dead> = crowd.dead.filter { !it.isHidden && landing.any { box -> box.has(it.at) } && ground.roomAt(it.at)?.id == action.room }
    changeRoom(action.room) { room -> room.copy(furniture = room.furniture.mapIndexed { index, it -> if (index in falling) it.copy(solid = emptyList(), fallen = true) else it }) }
    thudAt(crowd.people.getValue(action.who).at)
    for (index in falling) record(IndoorEvent.PulledOver(action.who, action.room, index))
    for (dead in under) crush(dead, content.rules.fight.topple.damage, content)
}

/** Something heavy comes down on it. Whatever is left of it lies on the floor. */
internal fun Draft.crush(dead: Dead, force: Int, content: GameContent) {
    val damage = throughArmor(force, content.rules.fight.of(dead).blocks).coerceAtMost(dead.health)
    record(FightEvent.DeadHurt(dead.id, damage, dies = damage == dead.health))
    if (damage == dead.health) {
        changeCrowd { crowd -> crowd.copy(dead = crowd.dead.filter { it.id != dead.id }) }
        thudAt(dead.at)
    } else {
        changeDead(dead.id) { it.copy(health = it.health - damage) }
        fall(dead.id, content.rules.fight.downTurns)
    }
}
