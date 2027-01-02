package dev.whatsleft.engine.indoors

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.fight.facingTo
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.passage
import dev.whatsleft.engine.room
import dev.whatsleft.engine.walking.isFree
import dev.whatsleft.engine.walking.squaredTo
import dev.whatsleft.engine.walking.waysFrom
import dev.whatsleft.model.Crowd
import dev.whatsleft.model.Dead
import dev.whatsleft.model.Facing
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Mood
import dev.whatsleft.model.Place
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.Stand
import dev.whatsleft.model.SurvivorId
import dev.whatsleft.model.doorstep

/** A raid that begins, with the team at the front door and each of the dead somewhere in its room. Whoever was awake stands around, and has noticed nobody yet. */
internal fun GameContent.withPlaces(state: GameState, random: RandomStream): GameState {
    val raid = state.raid
    val ground = groundOf(raid)
    val ways = ground.waysFrom(raid.passage(raid.building.frontDoor).spot.doorstep())
    val people = raid.team.fold(emptyList<Pair<SurvivorId, Stand>>()) { all, who ->
        val at = checkNotNull(ways.nearest { place -> ground.isFree(place, all.map { it.second.at }) }) { "The way in is blocked" }
        all + (who to Stand(at, Facing(0, 1)))
    }
    val dead = raid.enemies.fold(emptyList<Dead>()) { all, enemy ->
        val taken = people.map { it.second.at } + all.map { it.at }
        val room = raid.room(enemy.room)
        val first = all.firstOrNull { ground.roomAt(it.at)?.id == room.id }?.at
        val door = people.first().second.at
        // Those of one room stand together. In the first room, they have their backs to the door, and are not right behind it.
        val isGood = { place: Place -> if (first != null) place.squaredTo(first) <= TOGETHER else room.id != raid.room || place.squaredTo(door) >= AWAY }
        val one = settle(enemy.kind, enemy.id, room, if (enemy.awake) Mood.IDLE else Mood.ASLEEP, this, ground, taken, random, isGood)
        all + listOfNotNull(if (one != null && room.id == raid.room) one.copy(facing = door.facingTo(one.at, one.facing)) else one)
    }
    val waiting = raid.meeting?.let { meeting ->
        // As far from the walls as it gets, so that they are easy to see and in nobody's way.
        val room = raid.room(meeting.room)
        val middle = ground.middleOf(room)
        // Nobody waits in a doorway or on a ladder.
        val doors = raid.building.passages.flatMap { ground.doorsteps(it) }.toSet()
        val all = ground.placesIn(room)
        all.filter { place -> doors.none { it.below == place.below && it.squaredTo(place) < STEP_ASIDE } }.ifEmpty { all }.filter { place -> ground.isFree(place, people.map { it.second.at } + dead.map { it.at }) }.minByOrNull { it.squaredTo(middle) }
    }
    // A later game may build this place in another way. Then it lies as near to there as it can.
    val packs = raid.packs.map { lost ->
        val room = raid.building.rooms.firstOrNull { it.id == lost.room } ?: raid.building.rooms.last()
        if (ground.fits(lost.at) && ground.roomAt(lost.at).let { it == null || it.id == room.id }) lost else ground.middleOf(room).let { middle -> lost.copy(room = room.id, at = ground.placesIn(room).minByOrNull { it.squaredTo(middle) } ?: middle) }
    }
    val crowd = Crowd(people.toMap(), dead, waiting = waiting)
    val seen = crowd.inView(ground).map { it.id }.toSet()
    return state.copy(raid = raid.copy(enemies = emptyList(), packs = packs, crowd = crowd.copy(met = seen), meeting = raid.meeting?.takeIf { waiting != null }))
}

/** Two and a half steps, and five of them. Both are squares, in points. */
private const val TOGETHER = 100
private const val AWAY = 400

/** A step and a half from a door or a ladder, squared too. */
private const val STEP_ASIDE = 36
