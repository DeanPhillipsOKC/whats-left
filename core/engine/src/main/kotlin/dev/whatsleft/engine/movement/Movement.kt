package dev.whatsleft.engine.movement

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemHelp
import dev.whatsleft.content.Rules
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.canPay
import dev.whatsleft.engine.combat.isContested
import dev.whatsleft.engine.combat.startMovesAfresh
import dev.whatsleft.engine.passage
import dev.whatsleft.engine.raid.RaidAction
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.room
import dev.whatsleft.model.Door
import dev.whatsleft.model.DoorState
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Pace
import dev.whatsleft.model.Passage
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.Window

/** Every way through, or of opening a way through, from the survivor's room. */
internal fun movementActions(state: GameState, content: GameContent): List<RaidAction> {
    val rules = content.rules
    val picksLocks = content.carriesHelp(state.survivor, ItemHelp.PICK_LOCK)
    val here = state.raid.room
    return state.raid.building.passages.filter { it.from == here || it.to == here }.flatMap { passage ->
        buildList {
            if (passage.isOpen()) {
                if (passage.to == null) {
                    if (!state.isContested(passage.id)) add(RaidAction.Leave(passage.id))
                } else {
                    Pace.entries.forEach { add(RaidAction.Move(passage.id, it)) }
                }
            }
            when (passage) {
                is Door -> {
                    if (passage.boards > 0) add(RaidAction.TakeDownBoards(passage.id))
                    if (passage.state == DoorState.LOCKED && (picksLocks || state.hasKeyTo(passage))) add(RaidAction.UnlockDoor(passage.id))
                    val shut = passage.state == DoorState.LOCKED || passage.state == DoorState.BRACED
                    if (shut && canPay(rules.energyCosts.forceDoor, state.survivor)) {
                        add(RaidAction.ForceDoor(passage.id))
                    }
                }
                is Window -> if (!passage.broken) add(RaidAction.BreakWindow(passage.id))
            }
        }
    }
}

internal fun GameState.hasKeyTo(door: Door) = survivor.pack.any { it.item == door.key }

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

internal fun Draft.boardUp(door: PassageId, blows: Int) = changePassage(door) { (it as Door).copy(boards = blows) }

/** Behind somebody who was shoved out. */
internal fun Draft.shut(door: PassageId, blows: Int) {
    changePassage(door) { (it as Door).copy(boards = blows, shut = true) }
    record(RaidEvent.DoorShut(door))
}

/** Takes no energy, so nobody can shut themselves in for good. */
internal fun Draft.takeDownBoards(action: RaidAction.TakeDownBoards) {
    changePassage(action.door) { (it as Door).copy(boards = 0, shut = false) }
    record(RaidEvent.BoardsTakenDown(action.door))
}

/** The last blow takes the door with it. */
internal fun Draft.strikeBoards(id: PassageId, by: EnemyId) {
    val left = (raid.passage(id) as Door).boards - 1
    changePassage(id) { (it as Door).copy(boards = left, state = if (left == 0) DoorState.BROKEN else it.state, shut = it.shut && left > 0, halfBoarded = it.halfBoarded && left > 0) }
    record(RaidEvent.BoardsStruck(id, by, left))
}

internal fun Draft.move(action: RaidAction.Move, rules: Rules) = goThrough(raid.passage(action.through), rules)

/** Takes the survivor into the next room, or out of the building. */
internal fun Draft.goThrough(passage: Passage, rules: Rules) {
    val from = raid.room
    val to = if (passage.from == from) passage.to else passage.from
    if (to == null) {
        endRaid()
        if (raid.building.prize.opened) changeSurvivor { it.copy(prizes = it.prizes + 1) }
        record(RaidEvent.SurvivorLeft(passage.id))
        return
    }
    changeRaid { it.copy(room = to) }
    record(RaidEvent.SurvivorMoved(from, to, passage.id))
    see(to)
    startMovesAfresh(setOf(from, to), rules.enemies)
}

internal fun Draft.unlockDoor(action: RaidAction.UnlockDoor) = changeDoor(action.door, DoorState.UNLOCKED)

internal fun Draft.forceDoor(action: RaidAction.ForceDoor) = breakOpen(action.door)

internal fun Draft.breakWindow(action: RaidAction.BreakWindow) = breakOpen(action.window)

internal fun Draft.leave(action: RaidAction.Leave, rules: Rules) = goThrough(raid.passage(action.through), rules)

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
