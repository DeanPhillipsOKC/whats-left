package dev.whatsleft.engine.combat

import dev.whatsleft.content.EnemyRules
import dev.whatsleft.content.WalkerRules
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.distancesFrom
import dev.whatsleft.engine.movement.isBoarded
import dev.whatsleft.engine.movement.isOpen
import dev.whatsleft.engine.movement.strikeBoards
import dev.whatsleft.model.Enemy
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.Lure
import dev.whatsleft.model.Passage
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.Raid
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.RoomId

/** What an enemy does next if the survivor stays put. [inTurns] is how many turns pass until it happens. */
sealed interface EnemyMove {
    /** Not awake yet. */
    data object LieStill : EnemyMove

    /** Awake, but every way to the survivor is shut. */
    data object Wait : EnemyMove

    data class Recover(val inTurns: Int) : EnemyMove

    data class Walk(val through: PassageId, val to: RoomId, val inTurns: Int) : EnemyMove

    /** Every way to the survivor is shut, and this boarded door is on the shortest of them. */
    data class StrikeBoards(val door: PassageId, val inTurns: Int) : EnemyMove

    /** In the room with something loud, and staying there. */
    data class Listen(val turnsLeft: Int) : EnemyMove

    /** It may miss, and never comes at all if the enemy is stopped or the survivor gets away first. */
    data class Hit(val inTurns: Int) : EnemyMove
}

/**
 * The dead always know where the survivor is, and take the shortest open way there. Boards only hold them up when
 * there is no open way. Something loud draws them away, unless the survivor is right in front of them.
 * [actsAt] is the turn on which this enemy moves, so a lure that starts or stops before then is counted in.
 */
internal fun nextMove(enemy: Enemy, raid: Raid, rules: EnemyRules, actsAt: Int): EnemyMove {
    if (!enemy.awake) return EnemyMove.LieStill
    if (enemy.staggered) return EnemyMove.Recover(enemy.waits)
    if (enemy.room == raid.room) return EnemyMove.Hit(enemy.waits)

    val lure = raid.nearestLure(enemy.room, actsAt)
    if (lure?.room == enemy.room) return EnemyMove.Listen(turnsLeft = lure.until - (actsAt - enemy.waits))
    return raid.stepTo(lure?.room ?: raid.room, enemy) { it.isOpen() }
        ?: raid.stepTo(raid.room, enemy) { it.isOpen() || it.isBoarded() }
        ?: EnemyMove.Wait
}

/** The nearest loud one that can be walked to. */
private fun Raid.nearestLure(from: RoomId, turn: Int): Lure? {
    val loud = lures.filter { it.isLoudAt(turn) }.ifEmpty { return null }
    val distances = distancesFrom(from, building) { it.isOpen() }
    return loud.filter { it.room in distances }.minWithOrNull(compareBy({ distances.getValue(it.room) }, { -it.until }))
}

/** The first step on the shortest way to [room], or null when [canPass] allows no way at all. */
private fun Raid.stepTo(room: RoomId, enemy: Enemy, canPass: (Passage) -> Boolean): EnemyMove? {
    val distances = distancesFrom(room, building, canPass)
    val here = distances[enemy.room] ?: return null
    return building.passages.filter(canPass).sortedBy { it.id.value }.firstNotNullOf { passage ->
        val to = when (enemy.room) {
            passage.from -> passage.to
            passage.to -> passage.from
            else -> null
        }
        when {
            to == null || distances[to] != here - 1 -> null
            passage.isBoarded() -> EnemyMove.StrikeBoards(passage.id, enemy.waits)
            else -> EnemyMove.Walk(passage.id, to, enemy.waits)
        }
    }
}

/** Awake, steady and in the survivor's room, so it has to be dealt with before anything else. */
internal fun Raid.enemiesInTheWay(): List<Enemy> = enemies.filter { it.room == room && it.awake && !it.staggered }

/** One turn passes for every enemy that is awake. [armor] comes off each hit. */
internal fun Draft.enemiesAct(rules: EnemyRules, random: RandomStream, armor: Int) {
    for (id in raid.enemies.filter { it.awake }.map { it.id }) {
        if (raid.status != RaidStatus.ACTIVE) return
        val enemy = raid.enemy(id)
        val pace = rules.of(enemy.kind).turnsPerMove
        val move = nextMove(enemy, raid, rules, actsAt = state.turn + enemy.waits - 1)
        if (move != EnemyMove.Wait && move !is EnemyMove.Listen && enemy.waits > 1) {
            changeEnemy(id) { it.copy(waits = it.waits - 1) }
            continue
        }
        changeEnemy(id) { it.copy(waits = pace) }
        when (move) {
            EnemyMove.LieStill, EnemyMove.Wait, is EnemyMove.Listen -> Unit
            is EnemyMove.StrikeBoards -> strikeBoards(move.door, id)
            is EnemyMove.Recover -> {
                changeEnemy(id) { it.copy(staggered = false, offGuard = false) }
                record(GameEvent.EnemyRecovered(id))
            }
            is EnemyMove.Walk -> {
                changeEnemy(id) { it.copy(room = move.to) }
                record(GameEvent.EnemyMoved(id, enemy.room, move.to, move.through))
            }
            is EnemyMove.Hit -> {
                val (_, chance, hit) = rules.of(enemy.kind)
                if (random.nextInt(100) < chance) hurtSurvivor(id, random.within(hit), armor) else record(GameEvent.EnemyMissed(id))
            }
        }
    }
}

internal fun Draft.hurtSurvivor(by: EnemyId, hit: Int, armor: Int) {
    val left = (hit - armor).coerceAtLeast(1)
    val damage = left.coerceAtMost(state.survivor.health)
    changeSurvivor { it.copy(health = it.health - damage) }
    record(GameEvent.SurvivorHurt(by, damage, blocked = hit - left))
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
    EnemyKind.SCREAMER -> screamer
    EnemyKind.RIOT_DEAD -> riotDead
    EnemyKind.BLOATER -> bloater
    EnemyKind.CRAWLER -> crawler
    EnemyKind.RUNNER -> WalkerRules(runner.health, runner.chance, runner.hit, runner.turnsPerMove)
}
