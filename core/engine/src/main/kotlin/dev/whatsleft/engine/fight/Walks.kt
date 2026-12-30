package dev.whatsleft.engine.fight

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.gear.moving
import dev.whatsleft.engine.indoors.IndoorEvent
import dev.whatsleft.engine.indoors.Interruption
import dev.whatsleft.engine.indoors.Look
import dev.whatsleft.engine.indoors.lookAround
import dev.whatsleft.engine.indoors.makeNoise
import dev.whatsleft.engine.indoors.passTurn
import dev.whatsleft.engine.walking.steps
import dev.whatsleft.model.Pace
import dev.whatsleft.model.Place
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.Sound
import dev.whatsleft.model.SurvivorId

/**
 * Turn by turn, until they are [where] they want to be or something stops them. It can move while they walk. False when they aren't free to go on.
 * Nobody runs around the whole building by themselves: when the way has become a good deal longer, they stop.
 */
internal fun Draft.goAllTheWay(who: SurvivorId, pace: Pace, content: GameContent, random: RandomStream, where: Draft.() -> Place?): Boolean {
    if (crowd.people.getValue(who).at == where()) return true
    var most = Int.MAX_VALUE
    val each = steps(content.rules.fight.run { if (pace == Pace.SNEAK) sneakSteps else walkSteps })
    while (true) {
        val before = Look(state, content.groundOf(raid))
        val scene = Scene(state, content, content.groundOf(raid), who, fights = false)
        val ways = scene.ways(pace)
        val to = where()
        val whole = to?.let(ways::lengthTo) ?: return stoppedBy(IndoorEvent.Stopped(Interruption.BLOCKED, by = null, turnsLeft = 0))
        if (whole > most) return stoppedBy(IndoorEvent.Stopped(Interruption.DETOUR, by = null, (whole + each * content.rules.fight.actions - 1) / (each * content.rules.fight.actions)))
        val actions = scene.stand.actions
        val next = if (actions == 0) scene.stand.at else ways.along(to, each * actions)
        if (next != scene.stand.at) walk(who, ways.pathTo(next), pace, (checkNotNull(ways.lengthTo(next)) + each - 1) / each, content)
        // Part of a turn is left. What they see from there is news all the same.
        if (next == to && crowd.people.getValue(who).actions > 0) return stoppedBy(Look(state, content.groundOf(raid)).stopSince(before))
        val stop = passTurn(content, random, before)
        val left = whole - checkNotNull(ways.lengthTo(next))
        val turn = each * content.rules.fight.actions
        if (stop != null) return stoppedBy(stop.copy(turnsLeft = (left + turn - 1) / turn))
        if (raid.status != RaidStatus.ACTIVE) return false
        if (next == to) return true
        // The way that it would be by now, had nothing changed.
        if (most == Int.MAX_VALUE) most = whole + steps(MOST_LONGER)
        most -= checkNotNull(ways.lengthTo(next))
    }
}

/** In steps. */
private const val MOST_LONGER = 6

internal fun Draft.walk(who: SurvivorId, path: List<Place>, pace: Pace, actions: Int, content: GameContent) {
    val before = listOf(crowd.people.getValue(who).at) + path
    changeStand(who) {
        it.copy(at = path.last(), facing = before[before.size - 2].facingTo(path.last(), it.facing), actions = it.actions - actions, guards = false)
    }
    if (pace == Pace.WALK && !crowd.people.getValue(who).hasWalked) {
        makeNoise(who, content.moving(ActionCost(turns = 0, content.rules.fight.walkNoise), state.people.getValue(who)).noise, Sound.STEPS)
        changeStand(who) { it.copy(hasWalked = true) }
    }
    record(FightEvent.PersonWalked(who, path, pace))
    lookAround(content)
}

/** Whether nothing is in the way of going on. */
private fun Draft.stoppedBy(stop: IndoorEvent.Stopped?): Boolean {
    if (stop != null) record(stop)
    return stop == null
}
