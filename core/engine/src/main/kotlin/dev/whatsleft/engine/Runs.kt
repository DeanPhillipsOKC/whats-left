package dev.whatsleft.engine

import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent

internal val runActions: List<GameAction> = listOf(GameAction.GoOn, GameAction.Stop)

/** The survivor is carried over as they are. Everything about the last building stays behind. */
internal fun Draft.goOn() {
    val next = state.run.ahead.first().copy(startedAt = state.turn)
    val left = raid.building.type
    changeRaid { next }
    changeRun { it.copy(behind = it.behind + left, ahead = it.ahead.drop(1)) }
    record(GameEvent.BuildingEntered(next.building.id))
}

internal fun Draft.stop() {
    changeRun { it.copy(stopped = true) }
    record(GameEvent.RunStopped)
}
