package dev.whatsleft.engine.combat

import dev.whatsleft.content.Rules
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.movement.breakOpen
import dev.whatsleft.engine.movement.isOpen
import dev.whatsleft.engine.passage
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.raid.of
import dev.whatsleft.model.Arrival
import dev.whatsleft.model.ArrivalKind
import dev.whatsleft.model.Enemy
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.GameState
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.RandomStream

/** Turns an arrival that has reached its exit into enemies inside. */
internal fun Draft.arrive(arrival: Arrival, rules: Rules, random: RandomStream) {
    record(RaidEvent.ArrivalReached(arrival))
    val count = when (arrival.kind) {
        ArrivalKind.GROUP -> rules.noise.drawGroup.size
        ArrivalKind.WANDERER, ArrivalKind.RUNNER -> 1
        ArrivalKind.SWARM -> rules.noise.swarm.comeInPerExit
    }
    repeat(count) { comeIn(arrival.at, rules, random, certainly = EnemyKind.RUNNER.takeIf { arrival.kind == ArrivalKind.RUNNER }) }
}

/** One of the dead comes in from the street, through a shut door or window if it has to. Its kind is a matter of chance unless it is [certainly] one. */
internal fun Draft.comeIn(exit: PassageId, rules: Rules, random: RandomStream, certainly: EnemyKind? = null) {
    if (!raid.passage(exit).isOpen()) breakOpen(exit)
    val kind = certainly ?: comingKind(rules, random)
    val id = raid.nextEnemy
    val room = raid.passage(exit).from
    val stats = rules.enemies.of(kind)
    val enemy = Enemy(id, kind, room, stats.health, awake = true, waits = stats.turnsPerMove, staggered = false)
    changeRaid { it.copy(enemies = it.enemies + enemy, nextEnemy = EnemyId(id.value + 1)) }
    record(CombatEvent.EnemyAppeared(id, kind, room, exit))
}

/** Runners only join when it is loud. */
internal fun Draft.comingKind(rules: Rules, random: RandomStream): EnemyKind {
    val runner = rules.enemies.runner
    return if (raid.noise >= runner.appearsAtNoise && random.nextInt(100) < runner.percentOfArrivals) EnemyKind.RUNNER else EnemyKind.SHAMBLER
}

/** The swarm is outside this exit, so nobody leaves through it without slipping past. */
internal fun GameState.isContested(exit: PassageId): Boolean =
    raid.arrivals.any { it.kind == ArrivalKind.SWARM && it.at == exit && it.turn <= turn }
