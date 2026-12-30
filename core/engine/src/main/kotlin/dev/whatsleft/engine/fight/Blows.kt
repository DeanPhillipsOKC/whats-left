package dev.whatsleft.engine.fight

import dev.whatsleft.content.Also
import dev.whatsleft.content.FightRules
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.AttackRules
import dev.whatsleft.content.Move
import dev.whatsleft.content.ThrowRules
import dev.whatsleft.engine.gear.adjusted
import dev.whatsleft.engine.gear.aimOf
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
enum class Opening { ON_THE_FLOOR, ASLEEP, FROM_BEHIND, SURPRISED, HELD }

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

/** Whether a blow by [who], who stands at [from], can't miss it. Whoever it is after can't surprise it. */
internal fun openingOf(dead: Dead, who: SurvivorId, from: Place): Opening? = when {
    dead.isDown -> Opening.ON_THE_FLOOR
    dead.mood == Mood.ASLEEP -> Opening.ASLEEP
    dead.isSurprised -> Opening.SURPRISED
    // Whoever has a hold of it has no hand free.
    dead.heldBy != null && dead.heldBy != who -> Opening.HELD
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

private fun GameContent.hitWith(strike: AttackRules, person: Survivor, from: Place, dead: Dead, pierces: Boolean = false): Blow.Hit {
    val fight = rules.fight
    val opening = openingOf(dead, person.id, from)
    val usual = strike.hits
    val damage = ((if (opening == null) usual else maxOf(usual, fight.hitsOpen)) - if (pierces) 0 else fight.of(dead).blocks).coerceIn(0, dead.health)
    return Blow.Hit(if (opening == null) strike.chance else SURE, damage, dead.health - damage, opening)
}

/** A shove by somebody at [from]. Null when it is too heavy, on the floor already, or one of the living is behind it. */
internal fun FightRules.push(who: SurvivorId, from: Place, dead: Dead, crowd: Crowd, ground: Ground): Blow.Push? {
    if (of(dead).isHeavy || dead.isDown) return null
    val chance = if (openingOf(dead, who, from) == null) shoveChance else SURE
    return goesBack(who, from, dead, SHOVED, crowd, ground)?.let { (to, falls) -> Blow.Push(chance, to, falls) }
}

/** Where it ends up when it is sent so [far], and who falls. Null when one of the living is behind it. */
private fun FightRules.goesBack(who: SurvivorId, from: Place, dead: Dead, far: Int, crowd: Crowd, ground: Ground): Pair<Place, List<EnemyId>>? {
    val others = crowd.dead.filter { it.id != dead.id && !it.isHidden }
    val (dx, dy) = dead.at.x - from.x to dead.at.y - from.y
    // A hundred times the distance, rounded down.
    val length = rootOf(10_000L * (dx * dx + dy * dy)).coerceAtLeast(1)
    var last = dead.at
    for (point in 1..far) {
        val next = dead.at.copy(x = dead.at.x + rounded(100L * dx * point, length), y = dead.at.y + rounded(100L * dy * point, length))
        if (next == last) continue
        if (crowd.livingBut(who).any { it.squaredTo(next) < Ground.CLOSEST }) return null
        val hit = others.filter { it.at.squaredTo(next) < Ground.CLOSEST && it.at.squaredTo(next) <= it.at.squaredTo(dead.at) }
        if (hit.isNotEmpty()) return last to (listOf(dead.id) + hit.filter { !it.isDown && !of(it).isHeavy }.map { it.id })
        if (!ground.fits(next)) return last to listOf(dead.id)
        last = next
    }
    return last to emptyList()
}

/** The moves of [person] now. What they have learned will come on top of what is in their hand. */
internal fun GameContent.movesOf(person: Survivor): List<Move> = listOfNotNull(person.inHand?.let { items.getValue(it).move }?.let(moves::getValue))

/** The [move] as it is for this [person], with everything that makes them better. */
internal fun GameContent.asDoneBy(person: Survivor, move: Move): AttackRules = adjusted(AttackRules(move.noise, move.chance, move.hits, move.energy), person.inHand, person)

/** A [move] by [person], who stands at [from]. Null when it would do nothing, or get one of the living. */
internal fun GameContent.special(move: Move, person: Survivor, from: Place, dead: Dead, crowd: Crowd, ground: Ground): Blow.Many? {
    val fight = rules.fight
    val attack = asDoneBy(person, move)
    val rest = crowd.dead.filter { it.id != dead.id && !it.isHidden }
    fun Place.isAround() = squaredTo(dead.at) <= move.around * move.around && ground.canSee(dead.at, this)
    if (move.also == Also.AROUND && crowd.livingBut(person.id).any { it.isAround() }) return null
    val others = when (move.also) {
        Also.NOBODY -> emptyList()
        Also.NEXT -> rest.filter { ground.canTouch(from, it.at) }.sortedWith(compareBy({ it.at.squaredTo(dead.at) }, { it.id.value })).take(1)
        Also.IN_REACH -> rest.filter { ground.canTouch(from, it.at) }
        Also.AROUND -> rest.filter { it.at.isAround() }
    }
    val done = (listOf(dead) + others).map { one ->
        val hit = if (attack.hits == 0) null else hitWith(attack, person, from, one, move.pierces)
        val left = hit?.healthLeft ?: one.health
        Done(one.id, hit?.damage ?: 0, left, falls = move.trips && !one.isDown && left > 0, bursts = if (left == 0) fight.of(one).bursts else 0)
    }.toMutableList()
    if (move.pushes > 0 && done[0].healthLeft > 0 && !dead.isDown && !fight.of(dead).isHeavy) {
        val (to, falls) = fight.goesBack(person.id, from, dead, move.pushes, crowd, ground) ?: return null
        done[0] = done[0].copy(to = to.takeIf { it != dead.at }, falls = dead.id in falls)
        for (one in rest) if (one.id in falls && !one.isDown) done += Done(one.id, damage = 0, one.health, falls = true)
    }
    if (done.none { it.damage > 0 || it.falls || it.to != null }) return null
    return Blow.Many(if (openingOf(dead, person.id, from) == null) attack.chance else SURE, done)
}

/** Something hard, thrown by [person] at [from]. */
internal fun GameContent.thrown(throws: ThrowRules, person: Survivor, from: Place, dead: Dead): Blow.Many? {
    val chance = if (openingOf(dead, person.id, from) == null) (throws.chance + aimOf(person)).coerceIn(1, SURE) else SURE
    val damage = (throws.hits - rules.fight.of(dead).blocks).coerceIn(0, dead.health)
    val left = dead.health - damage
    if (dead.isDown && damage == 0) return null
    return Blow.Many(chance, listOf(Done(dead.id, damage, left, falls = !dead.isDown && left > 0, bursts = if (left == 0) rules.fight.of(dead).bursts else 0)))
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
