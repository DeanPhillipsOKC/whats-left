package dev.whatsleft.engine.fight

import dev.whatsleft.content.FightRules
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.AttackRules
import dev.whatsleft.engine.gear.attackWith
import dev.whatsleft.engine.gear.strikeOf
import dev.whatsleft.engine.walking.Ground
import dev.whatsleft.engine.walking.isFree
import dev.whatsleft.engine.walking.squaredTo
import dev.whatsleft.model.Crowd
import dev.whatsleft.model.Dead
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.Facing
import dev.whatsleft.model.Mood
import dev.whatsleft.model.Place
import dev.whatsleft.model.POINTS_PER_STEP
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.SurvivorId

/** Why a blow can't miss. */
enum class Opening { ON_THE_FLOOR, ASLEEP, FROM_BEHIND }

/** What a strike or a shove does if it works. It is never a matter of chance how much. */
sealed interface Blow {
    /** The percentage of the time that it works. */
    val chance: Int

    /** When it dies of a strike and [bursts], everybody within its reach loses so much, less their armor. */
    data class Hit(override val chance: Int, val damage: Int, val healthLeft: Int, val opening: Opening?, val bursts: Int = 0) : Blow

    /** It ends up at [to]. [falls] is everybody who is on the floor afterwards, which can be another one behind it. */
    data class Push(override val chance: Int, val to: Place, val falls: List<EnemyId>) : Blow
}

internal fun FightRules.of(dead: Dead) = kinds.getValue(dead.kind)

/** Whether a blow by [who], who stands at [from], can't miss it. Whoever it is after can't surprise it. */
internal fun openingOf(dead: Dead, who: SurvivorId, from: Place): Opening? = when {
    dead.isDown -> Opening.ON_THE_FLOOR
    dead.mood == Mood.ASLEEP -> Opening.ASLEEP
    (dead.mood == Mood.IDLE || dead.after != who) && isBehind(from, dead) -> Opening.FROM_BEHIND
    else -> null
}

/** Whether [place] is behind its back, by about 57 degrees to each side. */
internal fun isBehind(place: Place, dead: Dead): Boolean {
    val (dx, dy) = dead.at.x - place.x to dead.at.y - place.y
    val (fx, fy) = dead.facing
    val along = (dx * fx + dy * fy).toLong()
    // The cosine is above 0.55, in whole numbers.
    return along > 0 && 400 * along * along > 121L * (dx * dx + dy * dy) * (fx * fx + fy * fy)
}

/** A strike by [person], who stands at [from]. */
internal fun GameContent.hit(person: Survivor, from: Place, dead: Dead): Blow.Hit =
    hitWith(strikeOf(person), person, from, dead).let { if (it.healthLeft == 0) it.copy(bursts = rules.fight.of(dead).bursts) else it }

/** A shot by [person] with the gun in hand. */
internal fun GameContent.shot(person: Survivor, from: Place, dead: Dead): Blow.Hit = hitWith(attackWith(person.inHand, person), person, from, dead)

private fun GameContent.hitWith(strike: AttackRules, person: Survivor, from: Place, dead: Dead): Blow.Hit {
    val fight = rules.fight
    val opening = openingOf(dead, person.id, from)
    val usual = strike.hits
    val damage = ((if (opening == null) usual else maxOf(usual, fight.hitsOpen)) - fight.of(dead).blocks).coerceIn(0, dead.health)
    return Blow.Hit(if (opening == null) strike.chance else SURE, damage, dead.health - damage, opening)
}

/** A shove by somebody at [from]. Null when it is too heavy, on the floor already, or one of the living is behind it. */
internal fun FightRules.push(who: SurvivorId, from: Place, dead: Dead, crowd: Crowd, ground: Ground): Blow.Push? {
    if (of(dead).isHeavy || dead.isDown) return null
    val chance = if (openingOf(dead, who, from) == null) shoveChance else SURE
    val others = crowd.dead.filter { it.id != dead.id && !it.isHidden }
    val (dx, dy) = dead.at.x - from.x to dead.at.y - from.y
    // A hundred times the distance, rounded down.
    val length = rootOf(10_000L * (dx * dx + dy * dy)).coerceAtLeast(1)
    var last = dead.at
    for (point in 1..SHOVED) {
        val next = dead.at.copy(x = dead.at.x + rounded(100L * dx * point, length), y = dead.at.y + rounded(100L * dy * point, length))
        if (next == last) continue
        if (crowd.people.any { (id, stand) -> id != who && stand.at.squaredTo(next) < Ground.CLOSEST }) return null
        val hit = others.filter { it.at.squaredTo(next) < Ground.CLOSEST && it.at.squaredTo(next) <= it.at.squaredTo(dead.at) }
        if (hit.isNotEmpty()) return Blow.Push(chance, last, listOf(dead.id) + hit.filter { !it.isDown && !of(it).isHeavy }.map { it.id })
        if (!ground.fits(next)) return Blow.Push(chance, last, listOf(dead.id))
        last = next
    }
    return Blow.Push(chance, last, emptyList())
}

/** The largest whole number whose square is not above [square]. */
private fun rootOf(square: Long): Long {
    var root = 0L
    var bit = 1L shl 30
    while (bit > 0) {
        if ((root + bit) * (root + bit) <= square) root += bit
        bit = bit shr 1
    }
    return root
}

/** To the nearest whole number, and the same to both sides of 0. */
private fun rounded(number: Long, by: Long): Int = (if (number < 0) -((-2 * number + by) / (2 * by)) else (2 * number + by) / (2 * by)).toInt()

/** The dead who bite this person if nothing changes. */
internal fun Crowd.bitersOf(who: SurvivorId, ground: Ground): List<Dead> = people[who]?.let { person -> dead.filter { it.after == who && it.canBite() && ground.canTouch(it.at, person.at) } }.orEmpty()

internal fun Dead.canBite() = mood == Mood.HUNTING && !isDown

internal fun Place.facingTo(other: Place, before: Facing) = if (x == other.x && y == other.y) before else Facing(other.x - x, other.y - y)

internal const val SURE = 100

/** A step and a quarter. */
private const val SHOVED = POINTS_PER_STEP + 1
