package dev.whatsleft.engine.raid

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.NoiseRules
import dev.whatsleft.content.Rules
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.combat.CombatEvent
import dev.whatsleft.engine.combat.arrive
import dev.whatsleft.engine.combat.enemiesAct
import dev.whatsleft.engine.combat.enemiesInTheWay
import dev.whatsleft.engine.combat.of
import dev.whatsleft.engine.distancesFrom
import dev.whatsleft.engine.gear.armorOf
import dev.whatsleft.engine.passage
import dev.whatsleft.engine.town.lightLeft
import dev.whatsleft.model.Arrival
import dev.whatsleft.model.ArrivalKind
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Lure
import dev.whatsleft.model.Passage
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.Raid
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.RoomId

/** The time that [action] takes in the building passes, for the dead as well. [before] is the state before it. */
internal fun Draft.passTurns(action: GameAction, cost: ActionCost, before: GameState, content: GameContent, random: RandomStream) = spend(
    cost, content.rules, random, armor = content.armorOf(state.survivor)?.blocks ?: 0, content.alarmDuring(before.raid, action), content.hush(action),
    hides = action is RaidAction.LieLow && content.hides(before),
)

/** Until the hour strikes. */
internal fun GameContent.lyingLow(state: GameState) = ActionCost(state.nextHour(rules.hour) - state.turn, noise = 0)

/** Whoever lies low now is not found before the hour strikes. */
internal fun GameContent.hides(state: GameState): Boolean = noiseAhead(state, RaidAction.LieLow, lyingLow(state), through = null).to < rules.hour.hidesUnder

/** How much more the noise falls on each turn of this [action]. */
private fun GameContent.hush(action: GameAction): Int = if (action is RaidAction.LieLow) rules.noise.fallsLyingLow else 0

/**
 * Moves the clock and changes the noise. On each turn the enemies act, time takes its toll, and then whatever is due comes in.
 * The building quietens while the turns pass, and the action's own noise lands at the end.
 *
 * Nobody finds a survivor who [hides]: the dead stay where they are, and those outside go past. One who lies low without
 * being hidden stops as soon as one of the dead stands in the room.
 */
private fun Draft.spend(cost: ActionCost, allRules: Rules, random: RandomStream, armor: Int, alarm: Int, hush: Int, hides: Boolean) {
    val rules = allRules.noise
    val before = state.turn
    var passed = 0
    for (turn in before + 1..before + cost.turns) {
        passed++
        setTurn(turn)
        record(RaidEvent.TurnPassed(turn))
        raid.lures.filter { it.from == turn }.forEach { goOff(it, rules) }
        if (!hides) enemiesAct(allRules.enemies, random, armor)
        feelTheHour(allRules.hour)
        if (raid.status == RaidStatus.DIED) return
        for (enemy in raid.watchers()) allRules.enemies.of(enemy.kind).screams.takeIf { it > 0 }?.let { screams ->
            record(CombatEvent.EnemyScreamed(enemy.id))
            changeNoise((raid.noise + screams).coerceAtMost(rules.max), raid.room, rules)
        }
        if (alarm > 0 && raid.status == RaidStatus.ACTIVE) {
            val room = checkNotNull(raid.building.feature).room
            record(RaidEvent.AlarmRang(room))
            changeNoise((raid.noise + alarm).coerceAtMost(rules.max), room, rules)
        }
        raid.arrivals.filter { it.turn == turn }.forEach { if (hides) record(RaidEvent.ArrivalPassed(it)) else arrive(it, allRules, random) }
        if (raid.status == RaidStatus.ACTIVE) expectTheHour(allRules)
        if (hush > 0 && !hides && raid.enemiesInTheWay().isNotEmpty()) break
    }

    changeNoise(rules.after(raid.noise, before, cost.copy(turns = passed), hush), raid.room, rules)
}

/** The dead who look right at the survivor. */
private fun Raid.watchers() = enemiesInTheWay()

/** The noise once an action that starts on turn [before] is over. */
private fun NoiseRules.after(noise: Int, before: Int, cost: ActionCost, hush: Int): Int {
    // Counted on the game's clock, so ten short actions quieten the building as much as one long one.
    val falls = (before + cost.turns) / fallsEveryTurns - before / fallsEveryTurns
    return ((noise - falls * fallsBy - hush * cost.turns).coerceAtLeast(0) + cost.noise).coerceAtMost(max)
}

/** What an action does to the noise. [passes] is the highest mark it sets off, or null for none. */
data class NoiseAhead(val to: Int, val passes: Int?)

/** What [action] does to the noise, when it leads [through] a door or window. */
internal fun GameContent.noiseAhead(state: GameState, action: GameAction, cost: ActionCost, through: PassageId?): NoiseAhead =
    noiseAhead(state, through, cost, rules, alarmDuring(state.raid, action), hush(action))

/**
 * The same sums as [spend], without doing anything. Screamers in the room where the action ends make themselves heard,
 * even the one it is aimed at, because that might fail. One in a room not seen yet is left out, or this would give it away.
 */
private fun noiseAhead(state: GameState, through: PassageId?, cost: ActionCost, all: Rules, alarm: Int, hush: Int): NoiseAhead {
    val rules = all.noise
    val room = if (through == null) state.raid.room else state.raid.beyond(through)
    val isSeen = state.raid.building.rooms.any { it.id == room && it.seen }
    val screams = if (isSeen) state.raid.enemies.filter { it.room == room && it.awake && !it.staggered }.sumOf { all.enemies.of(it.kind).screams } else 0
    val louder = (state.turn + 1..state.turn + cost.turns).flatMap { turn -> state.raid.lures.filter { it.from == turn }.map { it.noise } + screams + alarm }
    val levels = louder.runningFold(state.raid.noise) { noise, more -> (noise + more).coerceAtMost(rules.max) }
    val to = rules.after(levels.last(), state.turn, cost, hush)
    val marks = listOf(rules.wakeSleepers.at, rules.drawRunner.at, rules.drawGroup.at, rules.swarm.at)
    val passed = (levels + to).zipWithNext().flatMap { (from, next) -> marks.filter { it in from + 1..next } }
    return NoiseAhead(to, passed.maxOrNull())
}

/** The room on the other side, or null for the street. */
private fun Raid.beyond(way: PassageId): RoomId? = passage(way).let { if (it.from == room) it.to else it.from }

private fun Draft.goOff(lure: Lure, rules: NoiseRules) {
    // A bell has been heard already, by whoever rang it.
    if (lure.noise == 0) return
    record(RaidEvent.LureWentOff(lure.room))
    changeNoise((raid.noise + lure.noise).coerceAtMost(rules.max), lure.room, rules)
}

/** Sets off each threshold that noise rises past, lowest first. The noise comes from room [source]. */
private fun Draft.changeNoise(to: Int, source: RoomId, rules: NoiseRules) {
    val from = raid.noise
    if (to == from) return
    changeRaid { it.copy(noise = to, loudest = maxOf(it.loudest, to)) }
    record(RaidEvent.NoiseChanged(from, to))

    // Compared across the whole action: noise that holds at a threshold has not crossed it again.
    fun crossed(threshold: Int) = (threshold in from + 1..to).also {
        if (it) record(RaidEvent.NoiseThresholdCrossed(threshold))
    }

    // Noise carries through shut doors.
    val distances = distancesFrom(source, raid.building) { true }
    val exits = raid.building.passages.filter { it.to == null }
    if (crossed(rules.wakeSleepers.at)) {
        wake { enemy -> enemy.kind == EnemyKind.SLEEPER && distances[enemy.room].let { it != null && it <= rules.wakeSleepers.withinRooms } }
    }
    if (crossed(rules.drawRunner.at)) {
        raid.nearestExit(source)?.let { expect(Arrival(ArrivalKind.RUNNER, it.id, state.turn + rules.drawRunner.arrivesInTurns)) }
    }
    if (crossed(rules.drawGroup.at)) {
        raid.nearestExit(source)?.let { expect(Arrival(ArrivalKind.GROUP, it.id, state.turn + rules.drawGroup.arrivesInTurns)) }
    }
    if (crossed(rules.swarm.at) && raid.arrivals.none { it.kind == ArrivalKind.SWARM }) {
        exits.forEach { expect(Arrival(ArrivalKind.SWARM, it.id, state.turn + rules.swarm.arrivesInTurns)) }
    }
}

/** The nearest to [room] as sound travels, open or not. */
internal fun Raid.nearestExit(room: RoomId): Passage? {
    val distances = distancesFrom(room, building) { true }
    return building.passages.filter { it.to == null && it.from in distances }
        .minWithOrNull(compareBy({ distances.getValue(it.from) }, { it.id.value }))
}

/** The dead who come with the hour are on their way a little before it. */
internal fun Draft.expectTheHour(rules: Rules) {
    val strikes = state.nextHour(rules.hour)
    if (strikes - state.turn != rules.hour.noticedTurnsAhead) return
    val dead = state.deadWithTheHour(rules)
    raid.nearestExit(raid.room)?.let { exit -> repeat(dead) { expect(Arrival(ArrivalKind.WANDERER, exit.id, strikes)) } }
}

/** How many of the dead walk in when the hour strikes next, unless they find nobody. */
internal fun GameState.deadWithTheHour(rules: Rules): Int = when {
    hoursInside(rules.hour) + 1 < rules.hour.deadFrom -> 0
    lightLeft(rules.day, rules.hour) == 0 -> rules.day.deadAfterDark
    else -> rules.hour.dead
}

internal fun Draft.expect(arrival: Arrival) {
    changeRaid { it.copy(arrivals = it.arrivals + arrival) }
    record(RaidEvent.ArrivalExpected(arrival))
}
