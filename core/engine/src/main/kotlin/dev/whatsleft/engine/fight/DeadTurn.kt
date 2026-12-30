package dev.whatsleft.engine.fight

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.gear.armorOf
import dev.whatsleft.engine.indoors.endWhenEmpty
import dev.whatsleft.engine.movement.isBoarded
import dev.whatsleft.engine.movement.isOpen
import dev.whatsleft.engine.movement.strikeBoards
import dev.whatsleft.engine.plusStack
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.room
import dev.whatsleft.engine.walking.Ground
import dev.whatsleft.engine.walking.Ways
import dev.whatsleft.engine.walking.squaredTo
import dev.whatsleft.engine.walking.steps
import dev.whatsleft.engine.walking.waysFrom
import dev.whatsleft.engine.walking.waysToTouch
import dev.whatsleft.model.Crowd
import dev.whatsleft.model.Dead
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Mood
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.Place
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.Stand
import dev.whatsleft.model.SurvivorId
import kotlin.math.abs

/** What one of the dead does if the turn ends now. */
sealed interface DeadMove {
    /** [damage] is what armor leaves of it. It is 0 when a guard throws it off. */
    data class Bite(val who: SurvivorId, val damage: Int) : DeadMove

    data class Walk(val path: List<Place>) : DeadMove

    data object GetUp : DeadMove

    /** Boards or a shut door are in its way. */
    data class StrikeDoor(val door: PassageId) : DeadMove

    /** It sees somebody, and that is all it does. */
    data class Notice(val who: SurvivorId) : DeadMove
}

/**
 * What each of the dead does if the turn ends now. Whoever does nothing is left out. None of it is a matter of chance, so it is exactly
 * what happens. A bite is also in here when an earlier one is enough, because somebody could still eat something before the turn ends.
 */
internal fun deadMoves(state: GameState, content: GameContent, ground: Ground): Map<EnemyId, DeadMove> {
    // What is loud in that turn counts, and not what is loud now. Nobody says goodbye when it ends the raid, so it is the same for whoever is you.
    val then = state.copy(turn = state.turn + 1, raid = state.raid.copy(companion = null))
    return movesIn(then, content, ground) + bitesOf(state, content, ground)
}

/** Only the bites, with all of their damage and not only the health that was left. */
internal fun bitesOf(state: GameState, content: GameContent, ground: Ground): Map<EnemyId, DeadMove.Bite> {
    val tough = state.copy(turn = state.turn + 1, raid = state.raid.copy(companion = null), people = state.people.mapValues { (_, person) -> person.copy(health = person.health + UNHURT) })
    return movesIn(tough, content, ground).mapNotNull { (id, move) -> (move as? DeadMove.Bite)?.let { id to it } }.toMap()
}

private fun movesIn(state: GameState, content: GameContent, ground: Ground): Map<EnemyId, DeadMove> {
    val moves = mutableMapOf<EnemyId, DeadMove>()
    for (event in Draft(state).apply { deadTurn(content, ground) }.events) when (event) {
        is FightEvent.PersonBitten -> moves[event.by] = DeadMove.Bite(event.who, event.damage)
        is FightEvent.BiteStopped -> moves[event.by] = DeadMove.Bite(event.who, damage = 0)
        is FightEvent.DeadWalked -> moves[event.target] = DeadMove.Walk(event.path)
        is FightEvent.DeadGotUp -> moves[event.target] = DeadMove.GetUp
        is RaidEvent.BoardsStruck -> moves[event.by] = DeadMove.StrikeDoor(event.door)
        is FightEvent.DeadNoticed -> moves[event.target] = DeadMove.Notice(event.who)
        else -> Unit
    }
    return moves
}

/** More than all the bites of one turn. */
private const val UNHURT = 10_000

/**
 * The dead take their turn, one after the other. Each does one thing: it gets up, notices somebody, bites, or walks. So whoever
 * has just come close never bites in the same turn, and every bite could be seen coming before the turn ended.
 */
internal fun Draft.deadTurn(content: GameContent, ground: Ground) {
    // Whoever is thrown off in this turn stays on the floor for the next one.
    changeCrowd { crowd -> if (crowd.dead.none { it.isSurprised }) crowd else crowd.copy(dead = crowd.dead.map { it.copy(isSurprised = false) }) }
    val held = crowd.dead.filter { it.heldBy != null }.map { it.id }.toSet()
    val wasDown = crowd.dead.filter { it.isDown }.map { it.id }.toSet()
    for (id in crowd.dead.map { it.id }) {
        if (crowd.people.isEmpty()) break
        val dead = crowd.dead.first { it.id == id }
        val target = dead.after?.let(crowd.people::get)
        when {
            id in held -> Unit
            dead.isDown -> if (id in wasDown) {
                changeDead(id) { it.copy(isDown = false) }
                record(FightEvent.DeadGotUp(id))
            }
            dead.mood == Mood.ASLEEP -> Unit
            dead.mood == Mood.IDLE -> if (!notice(dead, ground)) loudFor(dead, content, ground)?.let { comeCloser(dead, it, content, ground) }
            target != null && ground.canTouch(dead.at, target.at) -> {
                val who = checkNotNull(dead.after)
                // Nobody has seen this one coming, so all it does is stand there.
                if (id in crowd.known) bite(dead, who, content) else record(FightEvent.DeadNoticed(id, who))
            }
            target != null -> {
                // Only something sudden draws it away from somebody in the same room.
                val loud = loudFor(dead, content, ground, onlySudden = ground.roomAt(dead.at)?.id == ground.roomAt(target.at)?.id)
                if (!comeCloser(dead, loud ?: target.at, content, ground)) breakThrough(dead, target.at, content, ground)
            }
        }
    }
    if (crowd.people.isEmpty()) return
    if (held.isNotEmpty()) changeCrowd { crowd -> crowd.copy(dead = crowd.dead.map { it.copy(heldBy = null) }) }
    chooseWhomToFollow(ground)
    changeCrowd { crowd -> crowd.copy(people = crowd.people.mapValues { (_, stand) -> stand.copy(actions = content.rules.fight.actions, guards = false, noise = 0, hasWalked = false) }) }
}

/** The nearest that it sees. Nobody notices somebody behind them who is quiet. */
private fun Draft.notice(dead: Dead, ground: Ground): Boolean {
    val seen = crowd.people.filterValues { ground.canSee(dead.at, it.at) && !(it.noise == 0 && isBehind(it.at, dead)) }
    val who = nearest(dead, seen, ground) ?: return false
    changeDead(dead.id) { it.copy(mood = Mood.HUNTING, after = who, facing = it.at.facingTo(seen.getValue(who).at, it.facing)) }
    record(FightEvent.DeadNoticed(dead.id, who))
    return true
}

private fun Draft.bite(dead: Dead, who: SurvivorId, content: GameContent) {
    val rules = content.rules.fight.of(dead)
    val stand = crowd.people.getValue(who)
    changeDead(dead.id) { it.copy(facing = it.at.facingTo(stand.at, it.facing)) }
    if (stand.guards) {
        changeStand(who) { it.copy(guards = false, facing = it.at.facingTo(dead.at, it.facing)) }
        record(FightEvent.BiteStopped(who, dead.id))
        if (!rules.isHeavy) fall(dead.id)
        return
    }
    hurt(who, rules.bite, content) { damage, blocked -> FightEvent.PersonBitten(who, dead.id, damage, blocked) }
}

/** Armor takes something off it, but never all of it. */
internal fun Draft.hurt(who: SurvivorId, amount: Int, content: GameContent, event: (damage: Int, blocked: Int) -> FightEvent) {
    val person = state.people.getValue(who)
    val left = (amount - (content.armorOf(person)?.blocks ?: 0)).coerceAtLeast(1)
    val damage = left.coerceAtMost(person.health)
    changePerson(who) { it.copy(health = it.health - damage) }
    record(event(damage, amount - left))
    if (person.health == damage) goDown(who, content)
}

/** Nothing is left of them. When nobody else stands, that is the end of the raid. If not, what they had lies on the floor. */
internal fun Draft.goDown(who: SurvivorId, content: GameContent) {
    val room = content.groundOf(raid).roomAt(crowd.people.getValue(who).at)?.id ?: raid.room
    letGo(who)
    changeCrowd { it.copy(people = it.people - who) }
    record(FightEvent.PersonFell(who))
    if (crowd.people.isNotEmpty()) {
        val pack = state.people.getValue(who).pack
        changePerson(who) { it.copy(pack = emptyList(), inHand = null, worn = emptySet()) }
        changeRoom(room) { it.copy(floor = pack.fold(it.floor) { floor, stack -> floor.plusStack(stack) }) }
    }
    endWhenEmpty(content)
}

/** Whoever has a hold of one of them needs both hands for anything else. */
internal fun Draft.letGo(who: SurvivorId) {
    if (crowd.dead.any { it.heldBy == who }) changeCrowd { crowd -> crowd.copy(dead = crowd.dead.map { if (it.heldBy == who) it.copy(heldBy = null) else it }) }
}

/** Where the nearest loud thing is that it can walk to. */
private fun Draft.loudFor(dead: Dead, content: GameContent, ground: Ground, onlySudden: Boolean = false): Place? {
    val loud = raid.lures.filter { it.isLoudAt(state.turn) && (it.isSudden || !onlySudden) }.ifEmpty { return null }.map { it.at ?: ground.middleOf(raid.room(it.room)) }
    val ways = ground.waysFrom(dead.at)
    return loud.filter { it in ways }.minByOrNull { ways.lengthTo(it)!! }
}

/** As near as it gets to [goal]. When others stand in the way, it goes along behind them. False when there is no way there. */
private fun Draft.comeCloser(dead: Dead, goal: Place, content: GameContent, ground: Ground): Boolean {
    if (!ground.connects(dead.at, goal)) return false
    val length = steps(content.rules.fight.of(dead).steps)
    val around = ground.waysToTouch(goal, dead.at, crowd.others(dead))
    val to = around.nearest { ground.canTouch(it, goal) }
        ?: ground.waysToTouch(goal, dead.at).run { nearest { ground.canTouch(it, goal) }?.let { near -> pathTo(near).lastOrNull { it in around } ?: dead.at } }
        ?: return false
    val near = around.along(to, length)
    if (near == dead.at) return true
    val (end, path) = if (ground.canTouch(near, goal)) roomiest(dead, goal, ground.waysFrom(dead.at, crowd.others(dead), atMost = length), ground) else near to around.pathTo(near)
    changeDead(dead.id) { it.copy(at = end, facing = end.facingTo(goal, it.facing)) }
    record(FightEvent.DeadWalked(dead.id, path))
    return true
}

/** Of everywhere that it can touch [goal] from in this turn, where the others are farthest away. So those who come from one side still stand around somebody. */
private fun Draft.roomiest(dead: Dead, goal: Place, ways: Ways, ground: Ground): Pair<Place, List<Place>> {
    val others = crowd.dead.filter { it.id != dead.id && !it.isHidden }.map { it.at }
    val around = (-TOUCH..TOUCH).flatMap { y -> (-TOUCH..TOUCH).map { x -> goal.copy(x = goal.x + x, y = goal.y + y) } }.filter { it in ways && ground.canTouch(it, goal) }
    val end = around.maxWith(compareBy({ place -> others.minOfOrNull { it.squaredTo(place) }?.coerceAtMost(ROOMY) ?: ROOMY }, { it.squaredTo(goal).coerceAtMost(STEP_AWAY) }, { abs(it.x - goal.x).coerceAtMost(BESIDE) }, { -ways.lengthTo(it)!! }))
    return end to ways.pathTo(end)
}

/** Nobody touches anything from farther away than this along one side, in points. */
private const val TOUCH = 5

/** A step and a half, and one step. From there on, more room makes no difference. Both are squares of the distance in points. */
private const val ROOMY = 36
private const val STEP_AWAY = 16

/** Beside somebody it hides less of them than in front of them or behind them. In points. */
private const val BESIDE = 3

/** Only boards or a shut door are between it and [goal], so it goes there and strikes at them. */
private fun Draft.breakThrough(dead: Dead, goal: Place, content: GameContent, ground: Ground) {
    val barred = raid.building.passages.filter { it.isBoarded() }.ifEmpty { return }
    val through = content.groundOf(raid) { it.isOpen() || it.isBoarded() }
    if (!through.connects(dead.at, goal)) return
    val ways = through.waysFrom(dead.at)
    val path = listOf(dead.at) + ways.pathTo(goal)
    // The first of them on its way.
    val (before, door) = path.zipWithNext().firstNotNullOfOrNull { (from, to) ->
        barred.firstOrNull { if (from.below == to.below) ground.isInDoorway(to, it) else ground.doorsteps(it).contains(from) }?.let { from to it }
    } ?: return
    if (ground.canTouch(dead.at, before)) strikeBoards(door.id, dead.id) else comeCloser(dead, before, content, ground)
}

/** Everybody hunts the nearest or whoever has called, and stays with the same one when two are as near. */
private fun Draft.chooseWhomToFollow(ground: Ground) {
    if (crowd.people.size == 1) {
        val only = crowd.people.keys.single()
        return changeCrowd { crowd -> crowd.copy(dead = crowd.dead.map { if (it.mood == Mood.HUNTING) it.copy(after = only, isCalled = false) else it }) }
    }
    for (dead in crowd.dead.filter { it.mood == Mood.HUNTING }) {
        val who = dead.after?.takeIf { dead.isCalled && it in crowd.people } ?: nearest(dead, crowd.people, ground) ?: dead.after?.takeIf { it in crowd.people } ?: crowd.people.keys.first()
        changeDead(dead.id) { it.copy(after = who, isCalled = false, facing = it.at.facingTo(crowd.people.getValue(who).at, it.facing)) }
    }
}

/** Whoever has the shortest way to it. */
internal fun nearest(dead: Dead, people: Map<SurvivorId, Stand>, ground: Ground): SurvivorId? {
    val near = people.keys.filter { ground.connects(dead.at, people.getValue(it).at) }
    if (near.size < 2) return near.firstOrNull()
    val ways = ground.waysFrom(dead.at)
    return near.minWithOrNull(compareBy({ ways.lengthTo(people.getValue(it).at) }, { it != dead.after }, { it.value }))
}

/** Where everybody else is. */
internal fun Crowd.others(dead: Dead): List<Place> = this.dead.filter { it.id != dead.id && !it.isHidden }.map { it.at } + people.values.map { it.at } + listOfNotNull(waiting)

internal fun Crowd.others(who: SurvivorId): List<Place> = dead.filter { !it.isHidden }.map { it.at } + livingBut(who)

/** Where everybody alive is, but for [who]. */
internal fun Crowd.livingBut(who: SurvivorId): List<Place> = people.filterKeys { it != who }.values.map { it.at } + listOfNotNull(waiting)

/** Every place that is taken. */
internal fun Crowd.everybody(): List<Place> = dead.map { it.at } + people.values.map { it.at } + listOfNotNull(waiting)

internal val Draft.crowd: Crowd get() = checkNotNull(raid.crowd)

internal fun Draft.changeCrowd(change: (Crowd) -> Crowd) = changeRaid { it.copy(crowd = change(checkNotNull(it.crowd))) }

internal fun Draft.changeStand(who: SurvivorId, change: (Stand) -> Stand) = changeCrowd { it.copy(people = it.people + (who to change(it.people.getValue(who)))) }

internal fun Draft.changeDead(id: EnemyId, change: (Dead) -> Dead) = changeCrowd { crowd -> crowd.copy(dead = crowd.dead.map { if (it.id == id) change(it) else it }) }

/** Whoever slept is awake after that. */
internal fun Draft.fall(id: EnemyId) {
    changeDead(id) { it.copy(isDown = true, heldBy = null, mood = if (it.mood == Mood.ASLEEP) Mood.IDLE else it.mood) }
    record(FightEvent.DeadFell(id))
}
