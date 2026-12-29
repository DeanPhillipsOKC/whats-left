package dev.whatsleft.engine.indoors

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.walking.Ground
import dev.whatsleft.engine.walking.waysFrom
import dev.whatsleft.model.Crowd
import dev.whatsleft.model.Dead
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Mood
import dev.whatsleft.model.SurvivorId

/** What everybody in the building sees between them at one moment, and how they are. */
internal class Look(state: GameState, ground: Ground) {
    private val crowd = checkNotNull(state.raid.crowd)
    private val met = crowd.met
    private val health: Map<SurvivorId, Int> = state.raid.team.associateWith { state.people.getValue(it).health }

    /** The dead in view, by id. */
    val dead: Map<EnemyId, Dead> = crowd.inView(ground).associateBy { it.id }

    /** Those in view who are after somebody and can get there. As long as there is one, it is a fight. */
    val coming: Set<EnemyId> = crowd.comingFrom(dead.values, ground)

    /** What has happened since [before] that nobody goes on working through. */
    fun stopSince(before: Look): IndoorEvent.Stopped? {
        fun first(why: Interruption, isSo: (Dead) -> Boolean) = dead.values.firstOrNull(isSo)?.let { IndoorEvent.Stopped(why, it.id, turnsLeft = 0) }
        // One that stands or lies still is only news once.
        return first(Interruption.CAME_INTO_VIEW) { it.id !in before.dead && (it.mood == Mood.HUNTING || it.id !in met) }
            ?: first(Interruption.COMES) { it.id in coming && it.id !in before.coming && before.dead[it.id]?.mood != Mood.ASLEEP }
            ?: first(Interruption.WOKE) { it.mood != Mood.ASLEEP && before.dead[it.id]?.mood == Mood.ASLEEP }
            ?: IndoorEvent.Stopped(Interruption.HURT, by = null, turnsLeft = 0).takeIf { health.any { (who, now) -> now < (before.health[who] ?: 0) } }
            ?: first(Interruption.COMES) { it.id in coming }
    }
}

internal fun Crowd.inView(ground: Ground): List<Dead> = dead.filter { one -> !one.isHidden && people.values.any { ground.canSee(it.at, one.at) } }

private fun Crowd.comingFrom(seen: Collection<Dead>, ground: Ground): Set<EnemyId> {
    val hunting = seen.filter { it.mood == Mood.HUNTING }
    val ways = hunting.mapNotNull { it.after }.distinct().filter { it in people }.associateWith { ground.waysFrom(people.getValue(it).at) }
    return hunting.filter { ways[it.after]?.contains(it.at) == true }.map { it.id }.toSet()
}

/** One of the dead who is after somebody, and can get there, is in view. Then everything goes one turn at a time. */
internal fun isFight(state: GameState, content: GameContent): Boolean = state.raid.crowd != null && Look(state, content.groundOf(state.raid)).coming.isNotEmpty()
