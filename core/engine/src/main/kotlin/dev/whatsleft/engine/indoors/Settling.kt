package dev.whatsleft.engine.indoors

import dev.whatsleft.content.GameContent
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
        all + (who to Stand(at, Facing(0, 1), rules.fight.actions))
    }
    val dead = raid.enemies.fold(emptyList<Dead>()) { all, enemy ->
        val taken = people.map { it.second.at } + all.map { it.at }
        all + listOfNotNull(settle(enemy.kind, enemy.id, raid.room(enemy.room), if (enemy.awake) Mood.IDLE else Mood.ASLEEP, this, ground, taken, random))
    }
    val waiting = raid.meeting?.let { meeting ->
        // As far from the walls as it gets, so that they are easy to see and in nobody's way.
        val room = raid.room(meeting.room)
        val middle = ground.middleOf(room)
        ground.placesIn(room).filter { place -> ground.isFree(place, people.map { it.second.at } + dead.map { it.at }) }.minByOrNull { it.squaredTo(middle) }
    }
    val crowd = Crowd(people.toMap(), dead, waiting = waiting)
    val seen = crowd.inView(ground).map { it.id }.toSet()
    return state.copy(raid = raid.copy(enemies = emptyList(), crowd = crowd.copy(known = seen, met = seen), meeting = raid.meeting?.takeIf { waiting != null }))
}
