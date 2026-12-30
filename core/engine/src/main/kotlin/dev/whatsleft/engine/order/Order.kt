package dev.whatsleft.engine.order

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.crowd
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.fight.reachOf
import dev.whatsleft.engine.fight.walk
import dev.whatsleft.engine.indoors.Heed
import dev.whatsleft.engine.indoors.IndoorEvent
import dev.whatsleft.engine.indoors.Interruption
import dev.whatsleft.engine.indoors.Look
import dev.whatsleft.engine.indoors.passTurn
import dev.whatsleft.engine.walking.steps
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.SurvivorId

/**
 * One choice, turn after turn until it is done or something stops it. [who] walks to where [what] can be done first, and does the first [part][work] of it in
 * the turn in which they get there. [work] is told how far they have walked in this turn, and says whether that was the last part.
 */
internal fun Draft.follow(what: GameAction, who: SurvivorId?, heed: Heed, content: GameContent, random: RandomStream, rest: Rest = Rest.NONE, work: Draft.(part: Int, walked: Int) -> Boolean) {
    var part = 0
    // The way that it would be by now, had nothing changed.
    var most = Int.MAX_VALUE
    while (true) {
        val before = Look(state, content.groundOf(raid))
        var walked = 0
        var isThere = true
        if (who != null && part == 0) {
            val way = Toward(state, content, what, who)
            val reach = content.reachOf(who, crowd, content.groundOf(raid), state)
            // Somebody else was faster.
            if (what is FightAction.Blow && crowd.dead.none { it.id == what.target }) return
            val length = way.length?.takeIf { way.isPossible } ?: return record(IndoorEvent.Stopped(Interruption.BLOCKED, by = null, turnsLeft = 0))
            // Nobody runs around the whole building by themselves.
            if (length > most) return record(IndoorEvent.Stopped(Interruption.DETOUR, by = null, way.cost(content).turns))
            val to = checkNotNull(way.place)
            val next = if (length <= reach) to else way.ways.along(to, reach)
            walked = checkNotNull(way.ways.lengthTo(next))
            if (walked > 0) walk(who, way.ways.pathTo(next), content)
            isThere = next == to
            if (most == Int.MAX_VALUE) most = length + steps(MOST_LONGER)
            most -= walked
        }
        val isDone = isThere && work(part++, walked)
        if (raid.status != RaidStatus.ACTIVE) return
        val stop = passTurn(content, random, before, heed, goesOn = !isDone, rest)
        if (raid.status != RaidStatus.ACTIVE) return
        if (stop != null) return record(stop.copy(turnsLeft = if (isDone) 0 else who?.let { Toward(state, content, what, it).cost(content).turns } ?: 0))
        if (isDone) return
    }
}

/** Whether they lie low while the time passes. */
internal enum class Rest { NONE, HUSH, HIDDEN }

/** In steps. */
private const val MOST_LONGER = 6
