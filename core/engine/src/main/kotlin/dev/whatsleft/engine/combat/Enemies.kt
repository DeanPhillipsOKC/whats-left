package dev.whatsleft.engine.combat

import dev.whatsleft.content.EnemyRules
import dev.whatsleft.content.WalkerRules
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.distancesFrom
import dev.whatsleft.engine.movement.isOpen
import dev.whatsleft.model.Enemy
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.Raid
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RoomId

/** What an enemy does next if the survivor stays put. [inTurns] is how many turns pass until it happens. */
sealed interface EnemyMove {
    /** Not awake yet. */
    data object LieStill : EnemyMove

    /** Awake, but every way to the survivor is shut. */
    data object Wait : EnemyMove

    data class Recover(val inTurns: Int) : EnemyMove

    data class Walk(val through: PassageId, val to: RoomId, val inTurns: Int) : EnemyMove

    /** A hit always lands, unless the enemy is stopped or the survivor gets away first. */
    data class Hit(val damage: Int, val inTurns: Int) : EnemyMove
}

/** The dead always know where the survivor is, and take the shortest open way there. */
internal fun nextMove(enemy: Enemy, raid: Raid, rules: EnemyRules): EnemyMove {
    if (!enemy.awake) return EnemyMove.LieStill
    if (enemy.staggered) return EnemyMove.Recover(enemy.waits)
    if (enemy.room == raid.room) return EnemyMove.Hit(rules.of(enemy.kind).hit, enemy.waits)

    val distances = distancesFrom(raid.room, raid.building) { it.isOpen() }
    val here = distances[enemy.room] ?: return EnemyMove.Wait
    return raid.building.passages.filter { it.isOpen() }.sortedBy { it.id.value }.firstNotNullOf { passage ->
        val to = when (enemy.room) {
            passage.from -> passage.to
            passage.to -> passage.from
            else -> null
        }
        if (to != null && distances[to] == here - 1) EnemyMove.Walk(passage.id, to, enemy.waits) else null
    }
}

/** Awake, steady and in the survivor's room, so it has to be dealt with before anything else. */
internal fun Raid.enemiesInTheWay(): List<Enemy> = enemies.filter { it.room == room && it.awake && !it.staggered }

/** One turn passes for every enemy that is awake. */
internal fun Draft.enemiesAct(rules: EnemyRules) {
    for (id in raid.enemies.filter { it.awake }.map { it.id }) {
        if (raid.status != RaidStatus.ACTIVE) return
        val enemy = raid.enemy(id)
        val pace = rules.of(enemy.kind).turnsPerMove
        val move = nextMove(enemy, raid, rules)
        if (move != EnemyMove.Wait && enemy.waits > 1) {
            changeEnemy(id) { it.copy(waits = it.waits - 1) }
            continue
        }
        changeEnemy(id) { it.copy(waits = pace) }
        when (move) {
            EnemyMove.LieStill, EnemyMove.Wait -> Unit
            is EnemyMove.Recover -> {
                changeEnemy(id) { it.copy(staggered = false) }
                record(GameEvent.EnemyRecovered(id))
            }
            is EnemyMove.Walk -> {
                changeEnemy(id) { it.copy(room = move.to) }
                record(GameEvent.EnemyMoved(id, enemy.room, move.to))
            }
            is EnemyMove.Hit -> hurtSurvivor(id, move.damage)
        }
    }
}

private fun Draft.hurtSurvivor(by: EnemyId, hit: Int) {
    val damage = hit.coerceAtMost(state.survivor.health)
    changeSurvivor { it.copy(health = it.health - damage) }
    record(GameEvent.SurvivorHurt(by, damage))
    if (state.survivor.health == 0) {
        changeRaid { it.copy(status = RaidStatus.DIED) }
        record(GameEvent.SurvivorDied(state.survivor.id, raid.room))
    }
}

/**
 * The survivor went between these rooms, which changes what the enemies in them were about to do.
 * They start a new move, so walking in on one never brings a hit sooner than its pace allows.
 */
internal fun Draft.startMovesAfresh(rooms: Set<RoomId>, rules: EnemyRules) = changeRaid { raid ->
    raid.copy(
        enemies = raid.enemies.map {
            if (it.room in rooms && !it.staggered) it.copy(waits = rules.of(it.kind).turnsPerMove) else it
        },
    )
}

internal fun Draft.changeEnemy(id: EnemyId, change: (Enemy) -> Enemy) =
    changeRaid { raid -> raid.copy(enemies = raid.enemies.map { if (it.id == id) change(it) else it }) }

internal fun Raid.enemy(id: EnemyId): Enemy = enemies.first { it.id == id }

internal fun EnemyRules.of(kind: EnemyKind): WalkerRules = when (kind) {
    EnemyKind.SHAMBLER -> shambler
    EnemyKind.SLEEPER -> sleeper
    EnemyKind.RUNNER -> WalkerRules(runner.health, runner.hit, runner.turnsPerMove)
}
