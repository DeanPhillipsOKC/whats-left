package dev.whatsleft.engine.movement

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemHelp
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.passage
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.room
import dev.whatsleft.model.Door
import dev.whatsleft.model.DoorState
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.Passage
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.Window

internal fun GameContent.carriesHelp(survivor: Survivor, help: ItemHelp) = survivor.pack.any { items.getValue(it.item).help == help }

/** With a light, every room behind an open door or window of this one is seen before anyone goes in. */
internal fun Draft.lightUp(content: GameContent) {
    if (raid.status != RaidStatus.ACTIVE || !content.carriesHelp(state.survivor, ItemHelp.LIGHT)) return
    val here = raid.room
    for (way in raid.building.passages.filter { it.isOpen() }) {
        if (way.from == here) way.to?.let { see(it) } else if (way.to == here) see(way.from)
    }
}

private fun Draft.see(room: RoomId) {
    if (raid.room(room).seen) return
    changeRoom(room) { it.copy(seen = true) }
    record(RaidEvent.RoomSeen(room))
}

/** Anyone can go through, living or dead. */
fun Passage.isOpen(): Boolean = when (this) {
    is Door -> isUnbarred() && boards == 0
    is Window -> broken
}

private fun Door.isUnbarred() = state == DoorState.UNLOCKED || state == DoorState.BROKEN

/** Only boards or a shut door are in the way, and the dead can get through those. */
internal fun Passage.isBoarded(): Boolean = this is Door && boards > 0

/** Boards go across an open door between two rooms. Those who come in from the street break through anything. */
internal fun Passage.canBeBoarded(): Boolean = this is Door && to != null && isOpen()

/** It holds for so many [blows]. */
internal fun Draft.shut(door: PassageId, blows: Int) {
    changePassage(door) { (it as Door).copy(boards = blows, shut = true) }
    record(RaidEvent.DoorShut(door))
}

/** The last blow takes the door with it. */
internal fun Draft.strikeBoards(id: PassageId, by: EnemyId) {
    val left = (raid.passage(id) as Door).boards - 1
    changePassage(id) { (it as Door).copy(boards = left, state = if (left == 0) DoorState.BROKEN else it.state, shut = it.shut && left > 0, halfBoarded = it.halfBoarded && left > 0) }
    record(RaidEvent.BoardsStruck(id, by, left))
}

/** Leaves a door or window open for good. */
internal fun Draft.breakOpen(id: PassageId) = when (raid.passage(id)) {
    is Door -> changeDoor(id, DoorState.BROKEN)
    is Window -> {
        changePassage(id) { (it as Window).copy(broken = true) }
        record(RaidEvent.WindowBroken(id))
    }
}

internal fun Draft.changeDoor(id: PassageId, to: DoorState) {
    changePassage(id) { (it as Door).copy(state = to) }
    record(RaidEvent.DoorChanged(id, to))
}
