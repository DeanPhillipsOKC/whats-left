package dev.whatsleft.engine.indoors

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemTag
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.counts
import dev.whatsleft.engine.fight.Scene
import dev.whatsleft.engine.fight.changeCrowd
import dev.whatsleft.engine.fight.crowd
import dev.whatsleft.engine.fight.facingTo
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.walking.Ground
import dev.whatsleft.model.Crowd
import dev.whatsleft.model.Facing
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.Place
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.Stand
import dev.whatsleft.model.SurvivorId

/** Somebody who is found in a building, and comes along until everybody is out. */

/** Where to stand to talk to whoever waits here. Null when there is nobody, or nobody gets there in time. */
internal fun Scene.standToTalk(crowd: Crowd, ground: Ground): Place? =
    crowd.waiting?.takeIf { ground.canSee(stand.at, it) }?.let { waiting -> standWhere { ground.canTouch(it, waiting) } }

/** Somebody has just looked into this [room] for the first time. */
internal fun Draft.meet(room: RoomId) {
    val meeting = raid.meeting?.takeIf { it.room == room && !it.isKnown } ?: return
    changeRaid { it.copy(meeting = meeting.copy(isKnown = true)) }
    record(IndoorEvent.PersonFound(meeting.person.name, room))
}

/** They can do something at once, also in a fight. The dead only notice them when this turn is over. */
internal fun Draft.bringAlong(content: GameContent) {
    val at = checkNotNull(crowd.waiting)
    val new = checkNotNull(raid.meeting).person.copy(id = SurvivorId(state.people.keys.maxOf { it.value } + 1))
    val near = crowd.people.values.first()
    join(new)
    changeRaid { it.copy(meeting = null, companion = new) }
    changeCrowd { it.copy(waiting = null, people = it.people + (new.id to Stand(at, at.facingTo(near.at, Facing(0, 1)), content.rules.fight.actions))) }
    record(IndoorEvent.PersonJoined(new.id))
}

internal fun Draft.leaveBehind() {
    val name = checkNotNull(raid.meeting).person.name
    changeRaid { it.copy(meeting = null) }
    changeCrowd { it.copy(waiting = null) }
    record(IndoorEvent.PersonLeftBehind(name))
}

/**
 * The raid is over when nobody is left inside. What counts then is only how it went for you: you can be out already when
 * whoever was with you falls, or have fallen when they get out.
 */
internal fun Draft.endWhenEmpty(content: GameContent, through: PassageId = raid.building.frontDoor) {
    if (crowd.people.isNotEmpty()) return
    if (state.survivor.health > 0) {
        if (raid.building.prize.opened) changeSurvivor { it.copy(prizes = it.prizes + 1) }
        endRaid()
        return record(RaidEvent.SurvivorLeft(through))
    }
    sayGoodbye(content)
    changeRaid { it.copy(status = RaidStatus.DIED) }
    record(RaidEvent.SurvivorDied(state.you, raid.room))
}

/** Whoever came along goes. What they have now and didn't have before is for you, but for keys that fit nothing at home. */
internal fun Draft.sayGoodbye(content: GameContent): List<ItemStack> {
    val before = raid.companion ?: return emptyList()
    val person = state.people.getValue(before.id)
    part(before.id)
    if (person.health == 0) return emptyList()
    val had = before.pack.counts()
    val given = if (state.survivor.health == 0) emptyList() else person.pack.filter { ItemTag.KEY !in content.items.getValue(it.item).tags }
        .mapNotNull { stack -> (stack.count - (had[stack.item.value] ?: 0)).takeIf { it > 0 }?.let { stack.copy(count = it) } }
    record(IndoorEvent.SaidGoodbye(person.name, given))
    return given
}
