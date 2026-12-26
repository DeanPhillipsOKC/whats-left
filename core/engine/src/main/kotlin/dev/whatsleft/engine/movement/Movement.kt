package dev.whatsleft.engine.movement

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.Rules
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.combat.isContested
import dev.whatsleft.engine.combat.startMovesAfresh
import dev.whatsleft.engine.passage
import dev.whatsleft.engine.room
import dev.whatsleft.model.Door
import dev.whatsleft.model.DoorState
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Pace
import dev.whatsleft.model.Passage
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.Window

/** Every way through, or of opening a way through, from the survivor's room. */
internal fun movementActions(state: GameState, rules: Rules): List<GameAction> {
    val here = state.raid.room
    return state.raid.building.passages.filter { it.from == here || it.to == here }.flatMap { passage ->
        buildList {
            if (passage.isOpen()) {
                if (passage.to == null) {
                    if (!state.isContested(passage.id)) add(GameAction.Leave(passage.id))
                } else {
                    Pace.entries.forEach { add(GameAction.Move(passage.id, it)) }
                }
            }
            when (passage) {
                is Door -> {
                    val hasKey = state.survivor.pack.any { it.item == passage.key }
                    if (passage.state == DoorState.LOCKED && hasKey) add(GameAction.UnlockDoor(passage.id))
                    val shut = passage.state == DoorState.LOCKED || passage.state == DoorState.BRACED
                    if (shut && state.survivor.stamina >= rules.staminaCosts.forceDoor) {
                        add(GameAction.ForceDoor(passage.id))
                    }
                }
                is Window -> if (!passage.broken) add(GameAction.BreakWindow(passage.id))
            }
        }
    }
}

/** Anyone can go through, living or dead. */
internal fun Passage.isOpen(): Boolean = when (this) {
    is Door -> state == DoorState.UNLOCKED || state == DoorState.BROKEN
    is Window -> broken
}

internal fun Draft.move(action: GameAction.Move, rules: Rules): ActionCost {
    goThrough(raid.passage(action.through), rules)
    return when (action.pace) {
        Pace.SNEAK -> rules.actions.sneak
        Pace.WALK -> rules.actions.walk
    }
}

/** Takes the survivor into the next room, or out of the building. */
internal fun Draft.goThrough(passage: Passage, rules: Rules) {
    val from = raid.room
    val to = if (passage.from == from) passage.to else passage.from
    if (to == null) {
        changeRaid { it.copy(status = RaidStatus.LEFT) }
        record(GameEvent.SurvivorLeft(passage.id))
        return
    }
    changeRaid { it.copy(room = to) }
    record(GameEvent.SurvivorMoved(from, to))
    if (!raid.room(to).seen) {
        changeRoom(to) { it.copy(seen = true) }
        record(GameEvent.RoomSeen(to))
    }
    startMovesAfresh(setOf(from, to), rules.enemies)
}

internal fun Draft.unlockDoor(action: GameAction.UnlockDoor, rules: Rules): ActionCost {
    changeDoor(action.door, DoorState.UNLOCKED)
    return rules.actions.unlockDoor
}

internal fun Draft.forceDoor(action: GameAction.ForceDoor, rules: Rules): ActionCost {
    changeSurvivor { it.copy(stamina = it.stamina - rules.staminaCosts.forceDoor) }
    breakOpen(action.door)
    return rules.actions.forceDoor
}

internal fun Draft.breakWindow(action: GameAction.BreakWindow, rules: Rules): ActionCost {
    breakOpen(action.window)
    return rules.actions.breakWindow
}

internal fun Draft.leave(action: GameAction.Leave, rules: Rules): ActionCost {
    goThrough(raid.passage(action.through), rules)
    return rules.actions.leave
}

/** Leaves a door or window open for good. */
internal fun Draft.breakOpen(id: PassageId) = when (raid.passage(id)) {
    is Door -> changeDoor(id, DoorState.BROKEN)
    is Window -> {
        changePassage(id) { (it as Window).copy(broken = true) }
        record(GameEvent.WindowBroken(id))
    }
}

private fun Draft.changeDoor(id: PassageId, to: DoorState) {
    changePassage(id) { (it as Door).copy(state = to) }
    record(GameEvent.DoorChanged(id, to))
}
