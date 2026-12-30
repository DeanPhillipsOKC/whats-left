package dev.whatsleft.engine.indoors

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.fight.holding
import dev.whatsleft.engine.walking.Ground
import dev.whatsleft.engine.walking.squaredTo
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

    /** The dead who have hold of somebody, and of whom. */
    val holding: Map<EnemyId, SurvivorId> = crowd.holding(ground)

    /**
     * What has happened since [before] that somebody has to know. How much that is depends on what they are doing. When it [goesOn], nobody may have hold of
     * anybody, because then the next bite would come before the next choice.
     */
    fun stopSince(before: Look, heed: Heed, goesOn: Boolean): IndoorEvent.Stopped? {
        /** It sees whoever it is after. */
        fun Dead?.finds() = this != null && mood == Mood.HUNTING && lost == 0
        fun first(why: Interruption, isSo: (Dead) -> Boolean) = dead.values.firstOrNull(isSo)?.let { IndoorEvent.Stopped(why, it.id, turnsLeft = 0) }
        return IndoorEvent.Stopped(Interruption.HURT, by = null, turnsLeft = 0).takeIf { health.any { (who, now) -> now < (before.health[who] ?: 0) } }
            ?: first(Interruption.CAME_INTO_VIEW) { heed != Heed.HIDING && it.id !in before.dead && it.id !in met }
            ?: first(Interruption.CAUGHT) { it.id in holding && (goesOn || before.holding[it.id] != holding[it.id]) }
            ?: first(Interruption.FOUND) { heed == Heed.HIDING && it.finds() && !before.dead[it.id].finds() }
            // One that stands or lies still is only news once.
            ?: first(Interruption.CAME_INTO_VIEW) { heed == Heed.WORKING && it.id !in before.dead && it.mood == Mood.HUNTING }
            ?: if (heed == Heed.AIMED || heed == Heed.HIDING) null else first(Interruption.WOKE) { it.mood != Mood.ASLEEP && before.dead[it.id]?.mood == Mood.ASLEEP }
                ?: first(Interruption.COMES) { it.id in coming && it.id !in before.coming && it.id in before.dead }
    }
}

/** What somebody is busy with. */
internal enum class Heed {
    /** They have their eyes on one of the dead, and don't mind that others notice them. */
    AIMED,

    /** On the way to a place. Those who are after them anyway don't stop them. */
    WALKING,

    /** They lie low, and only mind whoever finds them. */
    HIDING,

    /** Both hands are full. */
    WORKING,
}

internal fun Crowd.inView(ground: Ground): List<Dead> = dead.filter { one -> !one.isHidden && people.values.any { ground.canSee(it.at, one.at) } }

private fun Crowd.comingFrom(seen: Collection<Dead>, ground: Ground): Set<EnemyId> =
    // Whoever it was after can be gone. Then it comes for somebody else.
    seen.filter { dead -> dead.mood == Mood.HUNTING && (people[dead.after] ?: people.values.firstOrNull()).let { it != null && ground.connects(it.at, dead.at) } }.map { it.id }.toSet()

/** One of the dead who is after somebody, and can get there, is in view. Then everything goes one turn at a time. */
internal fun isFight(state: GameState, content: GameContent): Boolean = state.raid.crowd?.let { crowd ->
    val coming = Look(state, content.groundOf(state.raid)).coming
    val you = crowd.people[state.you]?.at
    // What somebody else has to do with far away is not your fight.
    crowd.dead.any { it.id in coming && (it.after == state.you || you != null && it.at.squaredTo(you) <= FIGHTS_FROM) }
} ?: false

/** Eight steps, squared, in points. */
private const val FIGHTS_FROM = 1024
