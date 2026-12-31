package dev.whatsleft.engine.indoors

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemTag
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.counts
import dev.whatsleft.engine.fight.changeCrowd
import dev.whatsleft.engine.fight.crowd
import dev.whatsleft.engine.fight.facingTo
import dev.whatsleft.engine.home.fallsLeft
import dev.whatsleft.engine.plusStack
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.model.Facing
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.Stand
import dev.whatsleft.model.SurvivorId

/** Somebody who is found in a building, and comes along until everybody is out. */

/** Somebody has just looked into this [room] for the first time. */
internal fun Draft.meet(room: RoomId) {
    val meeting = raid.meeting?.takeIf { it.room == room && !it.isKnown } ?: return
    changeRaid { it.copy(meeting = meeting.copy(isKnown = true)) }
    record(IndoorEvent.PersonFound(meeting.person.name, room))
}

/** The dead only notice them when this turn is over. */
internal fun Draft.bringAlong() {
    val at = checkNotNull(crowd.waiting)
    val new = checkNotNull(raid.meeting).person.copy(id = SurvivorId(state.people.keys.maxOf { it.value } + 1))
    val near = crowd.people.values.first()
    join(new)
    changeRaid { it.copy(meeting = null, companion = new) }
    changeCrowd { it.copy(waiting = null, people = it.people + (new.id to Stand(at, at.facingTo(near.at, Facing(0, 1))))) }
    record(IndoorEvent.PersonJoined(new.id))
}

internal fun Draft.leaveBehind() {
    val name = checkNotNull(raid.meeting).person.name
    changeRaid { it.copy(meeting = null) }
    changeCrowd { it.copy(waiting = null) }
    record(IndoorEvent.PersonLeftBehind(name))
}

/** The raid is over when you are out, or have fallen. Then somebody who still stands gets you out, and if nobody does you are left for dead. */
internal fun Draft.end(content: GameContent, through: PassageId = raid.building.frontDoor) {
    if (state.survivor.health > 0) {
        for (who in crowd.fallen.keys + crowd.people.keys - state.you) if (content.staysBehind(who, state.you, through, raid)) lose(who)
        changeCrowd { it.copy(people = emptyMap()) }
        if (raid.building.prize.opened) changeSurvivor { it.copy(prizes = it.prizes + 1) }
        endRaid()
        return record(RaidEvent.SurvivorLeft(through))
    }
    val lives = content.fallsLeft(state) > 0
    val by = (raid.team - state.you).filter { it !in crowd.fallen }.map(state.people::getValue).firstOrNull { it.health > 0 }?.name.takeIf { lives }
    val given = sayGoodbye(content, isCarried = by != null)
    if (lives) {
        changeHome { it.copy(stash = given.fold(it.stash) { stash, stack -> stash.plusStack(stack) }) }
        changeRaid { it.copy(status = RaidStatus.FELL, broughtBy = by) }
        return record(RaidEvent.SurvivorFell(state.you, raid.room, by))
    }
    changeRaid { it.copy(status = RaidStatus.DIED) }
    record(RaidEvent.SurvivorDied(state.you, raid.room))
}

/** They are still in there, and you are not. */
private fun Draft.lose(who: SurvivorId) {
    val name = state.people.getValue(who).name
    val wasDown = who in crowd.fallen
    changeCrowd { it.copy(fallen = it.fallen - who, people = it.people - who) }
    val companion = raid.companion.takeIf { it?.id != who }
    part(who)
    changeRaid { it.copy(companion = companion) }
    record(IndoorEvent.PersonLost(name, wasDown))
}

/** Whoever came along goes. What they have now and didn't have before is for you, but for keys that fit nothing at home. */
internal fun Draft.sayGoodbye(content: GameContent, isCarried: Boolean = false): List<ItemStack> {
    val before = raid.companion ?: return emptyList()
    val person = state.people.getValue(before.id)
    part(before.id)
    if (person.health == 0) return emptyList()
    val had = before.pack.counts()
    val given = if (state.survivor.health == 0 && !isCarried) emptyList() else person.pack.filter { ItemTag.KEY !in content.items.getValue(it.item).tags }
        .mapNotNull { stack -> (stack.count - (had[stack.item.value] ?: 0)).takeIf { it > 0 }?.let { stack.copy(count = it) } }
    record(IndoorEvent.SaidGoodbye(person.name, given))
    return given
}
