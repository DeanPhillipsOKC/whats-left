package dev.whatsleft.engine

import dev.whatsleft.model.Enemy
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Passage
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.Raid
import dev.whatsleft.model.Room
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.Run
import dev.whatsleft.model.Survivor

/** The next state while one action is being worked out. It never leaves `reduce`. */
internal class Draft(state: GameState) {
    var state: GameState = state
        private set

    private val happened = mutableListOf<GameEvent>()
    val events: List<GameEvent> get() = happened.toList()

    val raid: Raid get() = state.raid

    fun record(event: GameEvent) {
        happened += event
    }

    fun setTurn(turn: Int) {
        state = state.copy(turn = turn)
    }

    fun changeSurvivor(change: (Survivor) -> Survivor) {
        state = state.copy(survivor = change(state.survivor))
    }

    fun changeRaid(change: (Raid) -> Raid) {
        state = state.copy(raid = change(raid))
    }

    fun changeRun(change: (Run) -> Run) {
        state = state.copy(run = change(state.run))
    }

    fun changeRoom(id: RoomId, change: (Room) -> Room) = changeRaid { raid ->
        val rooms = raid.building.rooms.map { if (it.id == id) change(it) else it }
        raid.copy(building = raid.building.copy(rooms = rooms))
    }

    fun changePassage(id: PassageId, change: (Passage) -> Passage) = changeRaid { raid ->
        val passages = raid.building.passages.map { if (it.id == id) change(it) else it }
        raid.copy(building = raid.building.copy(passages = passages))
    }

    fun wakeSleepers(where: (Enemy) -> Boolean) {
        val waking = raid.enemies.filter { it.kind == EnemyKind.SLEEPER && !it.awake && where(it) }
        changeRaid { raid -> raid.copy(enemies = raid.enemies.map { if (it in waking) it.copy(awake = true) else it }) }
        waking.forEach { record(GameEvent.EnemyWoke(it.id)) }
    }
}

internal fun Raid.room(id: RoomId): Room = building.rooms.first { it.id == id }

internal fun Raid.passage(id: PassageId): Passage = building.passages.first { it.id == id }
