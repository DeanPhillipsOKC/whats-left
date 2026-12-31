package dev.whatsleft.engine.fight

import dev.whatsleft.content.Also
import dev.whatsleft.content.AttackRules
import dev.whatsleft.content.FightRules
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Move
import dev.whatsleft.content.Reach
import dev.whatsleft.content.ThrowRules
import dev.whatsleft.engine.gear.adjusted
import dev.whatsleft.engine.gear.aimOf
import dev.whatsleft.engine.gear.attackWith
import dev.whatsleft.engine.gear.strikeOf
import dev.whatsleft.engine.walking.Ground
import dev.whatsleft.engine.walking.squaredTo
import dev.whatsleft.model.Crowd
import dev.whatsleft.model.Dead
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.Facing
import dev.whatsleft.model.Mood
import dev.whatsleft.model.Place
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.SurvivorId

/** Why a blow can't miss. */
enum class Opening { ON_THE_FLOOR, ASLEEP, UNAWARE, SURPRISED }

/** What a strike or a shove does if it works. It is never a matter of chance how much. */
sealed interface Blow {
    /** The percentage of the time that it works. */
    val chance: Int

    /** When it dies of a strike and [bursts], everybody within its reach loses so much, less their armor. */
    data class Hit(override val chance: Int, val damage: Int, val healthLeft: Int, val opening: Opening?, val bursts: Int = 0) : Blow

    /** It ends up at [to]. [falls] is everybody who is on the floor afterwards, which can be another one behind it. */
    data class Push(override val chance: Int, val to: Place, val falls: List<EnemyId>) : Blow

    /** A move of its own kind, or something thrown. The first of [done] is the one that it was meant for. */
    data class Many(override val chance: Int, val done: List<Done>) : Blow
}

/** What happens to one of them. [to] is where it ends up when that is somewhere else, and [bursts] is as for a strike. */
data class Done(val target: EnemyId, val damage: Int, val healthLeft: Int, val falls: Boolean = false, val to: Place? = null, val bursts: Int = 0)

internal fun FightRules.of(dead: Dead) = kinds.getValue(dead.kind)

/** Why a blow can't miss it, or null when it can. */
internal fun openingOf(dead: Dead): Opening? = when {
    dead.isDown -> Opening.ON_THE_FLOOR
    dead.mood == Mood.ASLEEP -> Opening.ASLEEP
    dead.isSurprised -> Opening.SURPRISED
    dead.mood == Mood.IDLE -> Opening.UNAWARE
    else -> null
}

/** A strike by [person]. */
internal fun GameContent.hit(person: Survivor, dead: Dead): Blow.Hit =
    hitWith(strikeOf(person), dead).let { if (it.healthLeft == 0) it.copy(bursts = rules.fight.of(dead).bursts) else it }

/** A shot by [person] with the gun in hand. */
internal fun GameContent.shot(person: Survivor, dead: Dead): Blow.Hit = hitWith(attackWith(person.inHand, person), dead)

private fun GameContent.hitWith(strike: AttackRules, dead: Dead, pierces: Boolean = false): Blow.Hit {
    val fight = rules.fight
    val opening = openingOf(dead)
    val usual = strike.hits
    val damage = throughArmor(if (opening == null) usual else maxOf(usual, fight.hitsOpen), if (pierces) 0 else fight.of(dead).blocks).coerceAtMost(dead.health)
    return Blow.Hit(if (opening == null) strike.chance else SURE, damage, dead.health - damage, opening)
}

/** A shove by somebody at [from]. Null when it is too heavy or on the floor already. */
internal fun FightRules.push(who: SurvivorId, from: Place, dead: Dead, crowd: Crowd, ground: Ground): Blow.Push? {
    if (of(dead).isHeavy || dead.isDown) return null
    val (to, others) = goesBack(who, from, dead, shoves, crowd, ground, plows = false)
    return Blow.Push(if (openingOf(dead) == null) shoveChance else SURE, to, listOf(dead.id) + others)
}

/**
 * Where it ends up when it is sent so [far], and who else falls because it runs into them. It stops at the first of them, unless it [plows] through. Nobody
 * alive is ever hit by it, because it stops before them.
 */
private fun FightRules.goesBack(who: SurvivorId, from: Place, dead: Dead, far: Int, crowd: Crowd, ground: Ground, plows: Boolean): Pair<Place, List<EnemyId>> {
    val others = crowd.dead.filter { it.id != dead.id && !it.isHidden }
    val (dx, dy) = dead.at.x - from.x to dead.at.y - from.y
    // A hundred times the distance, rounded down.
    val length = rootOf(10_000L * (dx * dx + dy * dy)).coerceAtLeast(1)
    var last = dead.at
    val hit = mutableListOf<Dead>()
    for (point in 1..far) {
        val next = dead.at.copy(x = dead.at.x + rounded(100L * dx * point, length), y = dead.at.y + rounded(100L * dy * point, length))
        if (!ground.fits(next) || crowd.livingBut(who).any { it.squaredTo(next) < Ground.CLOSEST && it.squaredTo(next) < it.squaredTo(dead.at) }) break
        val now = others.filter { it !in hit && it.at.squaredTo(next) <= RUNS_INTO && it.at.squaredTo(next) <= it.at.squaredTo(dead.at) }
        hit += now
        if (now.isNotEmpty() && !plows) break
        if (others.none { it.at.squaredTo(next) < Ground.CLOSEST }) last = next
    }
    return last to hit.filter { !it.isDown && !of(it).isHeavy }.map { it.id }
}

/** Not quite a step, squared, in points. Whoever is so close to one that is sent flying goes down with it. */
private const val RUNS_INTO = 12

/** The technique of the weapon in the hand of [person], whether or not they know it. */
internal fun GameContent.techniqueOf(person: Survivor): Move? = person.inHand?.let { items.getValue(it).move }?.let(moves::getValue)

/** The moves of [person] now. */
internal fun GameContent.movesOf(person: Survivor): List<Move> = listOfNotNull(techniqueOf(person)?.takeIf { it.id in person.techniques })

/** The first time costs nothing. */
internal fun Move.energyFor(person: Survivor): Int = if (id in person.untried) 0 else energy

/** The [move] as it is for this [person], with everything that makes them better. */
internal fun GameContent.asDoneBy(person: Survivor, move: Move): AttackRules = adjusted(AttackRules(move.noise, move.chance, move.hits, move.energy), person.inHand, person)

/** A [move] by [person], who stands at [from]. Null when it would do nothing, or get one of the living. */
internal fun GameContent.special(move: Move, person: Survivor, from: Place, dead: Dead, crowd: Crowd, ground: Ground): Blow.Many? {
    val fight = rules.fight
    val attack = asDoneBy(person, move)
    val rest = crowd.dead.filter { it.id != dead.id && !it.isHidden }
    fun Place.isAround() = squaredTo(dead.at) <= move.around * move.around && ground.canSee(dead.at, this)
    fun Place.isInLine() = isBehind(dead.at, from) && ground.canSee(from, this)
    // Only what is shot gets the living too.
    if (move.reach == Reach.SIGHT && crowd.livingBut(person.id).any { move.also == Also.AROUND && it.isAround() || move.also == Also.IN_LINE && it.isInLine() }) return null
    val others = when (move.also) {
        Also.NOBODY -> emptyList()
        Also.NEXT -> rest.filter { ground.canTouch(from, it.at) }.sortedWith(compareBy({ it.at.squaredTo(dead.at) }, { it.id.value })).take(1)
        Also.IN_REACH -> rest.filter { ground.canTouch(from, it.at) }
        Also.AROUND -> rest.filter { it.at.isAround() }
        Also.IN_LINE -> rest.filter { it.at.isInLine() }
    }
    val back = if (move.pushes > 0 && !dead.isDown && !fight.of(dead).isHeavy) fight.goesBack(person.id, from, dead, move.pushes, crowd, ground, plows = true) else null
    val inTheWay = back?.second.orEmpty().map { id -> rest.first { it.id == id } } - others.toSet()
    val done = (listOf(dead) + others + inTheWay).map { one ->
        val isOther = one.id != dead.id
        val with = if (isOther && move.others != null) attack.copy(hits = checkNotNull(move.others)) else attack
        val hit = if (with.hits == 0) null else hitWith(with, one, move.pierces).let { if (isOther && move.others != null) it.copy(damage = minOf(it.damage, with.hits), healthLeft = one.health - minOf(it.damage, with.hits)) else it }
        val left = hit?.healthLeft ?: one.health
        val falls = !one.isDown && (move.trips || one in inTheWay || !isOther && back != null) && (!fight.of(one).isHeavy || move.pushes == 0)
        Done(one.id, hit?.damage ?: 0, left, falls, back?.first?.takeIf { !isOther && it != one.at }, bursts = if (left == 0) fight.of(one).bursts else 0)
    }
    if (done.none { it.damage > 0 || it.falls || it.to != null }) return null
    return Blow.Many(if (openingOf(dead) == null) attack.chance else SURE, done)
}

/** On the line that goes on from [from] through [first], and farther away than that. */
private fun Place.isBehind(first: Place, from: Place): Boolean {
    if (below != first.below) return false
    val (dx, dy) = first.x - from.x to first.y - from.y
    val (x, y) = this.x - from.x to this.y - from.y
    val length = dx * dx + dy * dy
    val beside = (dx * y - dy * x).toLong()
    return dx * x + dy * y > length && beside * beside <= WIDE.toLong() * WIDE * length
}

/** Half of how wide somebody is for a bullet, in points. */
private const val WIDE = 3

/** Something hard, thrown by [person]. */
internal fun GameContent.thrown(throws: ThrowRules, person: Survivor, dead: Dead): Blow.Many? {
    val chance = if (openingOf(dead) == null) (throws.chance + aimOf(person)).coerceIn(1, SURE) else SURE
    val damage = throughArmor(throws.hits, rules.fight.of(dead).blocks).coerceAtMost(dead.health)
    val left = dead.health - damage
    if (dead.isDown && damage == 0) return null
    return Blow.Many(chance, listOf(Done(dead.id, damage, left, falls = !dead.isDown, bursts = if (left == 0) rules.fight.of(dead).bursts else 0)))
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

/** What hits does something, however thick the armor. */
internal fun throughArmor(hits: Int, blocks: Int): Int = if (hits == 0) 0 else (hits - blocks).coerceAtLeast(1)
