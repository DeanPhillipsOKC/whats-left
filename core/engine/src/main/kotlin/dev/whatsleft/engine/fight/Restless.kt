package dev.whatsleft.engine.fight

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.indoors.IndoorEvent
import dev.whatsleft.engine.indoors.hear
import dev.whatsleft.engine.movement.isOpen
import dev.whatsleft.engine.passage
import dev.whatsleft.engine.room
import dev.whatsleft.model.Dead
import dev.whatsleft.model.Facing
import dev.whatsleft.model.Mood
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.Place
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.RoomId

/** A body falls [at] this place, or something breaks there. However quiet it is for the building, nobody in the room misses it. */
internal fun Draft.thudAt(at: Place) = changeCrowd { it.copy(thuds = it.thuds + at) }

/** What gives way there is heard on both sides of it. */
internal fun Draft.thudAt(passage: PassageId, content: GameContent) = content.groundOf(raid).doorsteps(raid.passage(passage)).forEach(::thudAt)

/**
 * Once for each turn, however many fell in it. Whoever stands around in the room turns to it and goes to look. Whoever sleeps there stirs, and the time after
 * that it is up and after somebody. All of it can be seen for a whole turn before it hurts anybody.
 */
internal fun Draft.hearThuds(content: GameContent) {
    val thuds = crowd.thuds.ifEmpty { return }
    changeCrowd { it.copy(thuds = emptyList()) }
    val ground = content.groundOf(raid)
    val rooms: Map<RoomId, Place> = thuds.mapNotNull { at -> ground.roomAt(at)?.let { it.id to at } }.toMap()
    fun Dead.hears() = ground.roomAt(at)?.id?.let(rooms::get)
    for (dead in crowd.dead.filter { it.mood == Mood.ASLEEP && !it.isHidden && it.hears() != null }) {
        val who = nearest(dead, crowd.people, ground)
        if (dead.stirred + 1 < content.rules.fight.restless.wakesAfter || who == null) {
            changeDead(dead.id) { it.copy(stirred = it.stirred + 1) }
            record(IndoorEvent.DeadStirred(dead.id))
        } else {
            val at = crowd.people.getValue(who).at
            changeDead(dead.id) { it.copy(mood = Mood.HUNTING, after = who, goes = at, facing = it.at.facingTo(at, it.facing)) }
            record(FightEvent.DeadNoticed(dead.id, who))
        }
    }
    for ((room, at) in rooms) hear(content, at) { it.mood == Mood.IDLE && !it.isDown && it.drawn == 0 && ground.roomAt(it.at)?.id == room }
}

/** Nobody stands still forever: now and then somebody looks another way, or goes to another room. */
internal fun Draft.fidget(content: GameContent, random: RandomStream) {
    val rules = content.rules.fight.restless
    val ground = content.groundOf(raid)
    for (dead in crowd.dead.filter { it.mood == Mood.IDLE && !it.isDown && it.drawn == 0 && it.goes == null }) {
        val dice = random.nextInt(100)
        if (dice < rules.roamsPercent) {
            val here = ground.roomAt(dead.at)?.id ?: continue
            val next = raid.building.passages.filter { it.isOpen() && it.to != null && (it.from == here || it.to == here) }.map { if (it.from == here) checkNotNull(it.to) else it.from }.ifEmpty { continue }
            val to = ground.placesIn(raid.room(next[random.nextInt(next.size)])).filter { ground.connects(dead.at, it) }.ifEmpty { continue }
            changeDead(dead.id) { it.copy(goes = to[random.nextInt(to.size)], roams = true) }
        } else if (dice < rules.roamsPercent + rules.looksPercent) {
            // To one side, and never right around.
            val side = if (random.nextInt(2) == 0) 1 else -1
            changeDead(dead.id) { it.copy(facing = Facing(-side * it.facing.dy, side * it.facing.dx)) }
        }
    }
}
