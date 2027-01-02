package dev.whatsleft.engine.fight

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.SenseRules
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.gear.armorOf
import dev.whatsleft.engine.indoors.end
import dev.whatsleft.engine.movement.isBoarded
import dev.whatsleft.engine.movement.isOpen
import dev.whatsleft.engine.movement.strikeBoards
import dev.whatsleft.engine.passage
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.room
import dev.whatsleft.engine.walking.Ground
import dev.whatsleft.engine.walking.Ways
import dev.whatsleft.engine.walking.squaredTo
import dev.whatsleft.engine.walking.stepsOf
import dev.whatsleft.engine.walking.waysFrom
import dev.whatsleft.engine.walking.waysToTouch
import dev.whatsleft.model.Crowd
import dev.whatsleft.model.Dead
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.Facing
import dev.whatsleft.model.Fallen
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Mood
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.Place
import dev.whatsleft.model.Stand
import dev.whatsleft.model.Survivor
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

    /** It sees somebody for the first time, and does nothing else. */
    data class Notice(val who: SurvivorId) : DeadMove
}

/**
 * What each of the dead does if nobody does anything in this turn. Whoever does nothing is left out. None of it is a matter of chance, so it is exactly
 * what happens. A bite is also in here when an earlier one is enough.
 */
internal fun deadMoves(state: GameState, content: GameContent, ground: Ground): Map<EnemyId, DeadMove> {
    // What is loud in that turn counts, and not what is loud now. Nobody says goodbye when it ends the raid, so it is the same for whoever is you.
    val then = state.copy(turn = state.turn + 1, raid = state.raid.copy(companion = null))
    return movesIn(then, content, ground) + movesIn(then.unhurt(), content, ground).filterValues { it is DeadMove.Bite }
}

/** Nobody can fall, so all of the bites are in what happens. */
internal fun GameState.unhurt() = copy(raid = raid.copy(companion = null), people = people.mapValues { (_, person) -> person.copy(health = person.health + UNHURT) })

private fun movesIn(state: GameState, content: GameContent, ground: Ground): Map<EnemyId, DeadMove> =
    Draft(state).apply { deadTurn(content, ground, crowd.holding(ground)) }.events.moves()

internal fun List<GameEvent>.moves(): Map<EnemyId, DeadMove> {
    val moves = mutableMapOf<EnemyId, DeadMove>()
    for (event in this) when (event) {
        is FightEvent.PersonBitten -> moves[event.by] = DeadMove.Bite(event.who, event.damage)
        is FightEvent.BiteStopped -> moves[event.by] = DeadMove.Bite(event.who, damage = 0)
        is FightEvent.DeadWalked -> moves[event.target] = DeadMove.Walk(event.path)
        is FightEvent.DeadGotUp -> moves[event.target] = DeadMove.GetUp
        is RaidEvent.BoardsStruck -> moves[event.by] = DeadMove.StrikeDoor(event.door)
        is FightEvent.DeadNoticed -> moves.putIfAbsent(event.target, DeadMove.Notice(event.who))
        else -> Unit
    }
    return moves
}

/** More than all the bites of one turn. */
private const val UNHURT = 10_000

/**
 * All the dead take their turn, the nearest first. Each does one thing: it gets up, bites, or walks. Only those who were [holding] somebody when the turn
 * began bite in it, so every bite could be seen before the choice that let it happen. Then they look around, and find whoever is [hidden] only from close by.
 */
internal fun Draft.deadTurn(content: GameContent, ground: Ground, holding: Map<EnemyId, SurvivorId>, hidden: Set<SurvivorId> = emptySet()) {
    if (crowd.dead.any { it.isSurprised }) changeCrowd { crowd -> crowd.copy(dead = crowd.dead.map { it.copy(isSurprised = false) }) }
    val senses = content.rules.fight.senses
    val thrown = mutableSetOf<SurvivorId>()
    for (id in crowd.dead.sortedWith(compareBy({ dead -> crowd.people.values.minOf { it.at.squaredTo(dead.at) } }, { it.id.value })).map { it.id }) {
        if (crowd.people.isEmpty()) break
        val dead = crowd.dead.first { it.id == id }
        val target = dead.after?.let(crowd.people::get)?.at
        when {
            dead.isDown -> {
                changeDead(id) { it.copy(down = it.down - 1) }
                if (dead.down == 1) record(FightEvent.DeadGotUp(id))
            }
            dead.mood == Mood.ASLEEP -> Unit
            dead.drawn > 0 -> {
                dead.goes?.let { comeCloser(dead, it, content, ground) }
                changeDead(id) { it.copy(drawn = it.drawn - 1, goes = it.goes.takeIf { _ -> dead.drawn > 1 }) }
            }
            dead.mood == Mood.IDLE -> {
                val to = dead.goes?.takeIf { !dead.roams } ?: loudFor(dead, content, ground) ?: dead.goes ?: continue
                // Whoever gets there and finds nobody turns around once, and stands there.
                if (!comeCloser(dead, to, content, ground) || crowd.dead.first { it.id == id }.at == dead.at) {
                    val finds = crowd.people.any { (who, stand) -> ground.notices(dead, stand.at, senses.against(who in hidden)) }
                    changeDead(id) { it.copy(goes = null, roams = false, facing = if (finds) it.facing else Facing(-it.facing.dx, -it.facing.dy)) }
                }
            }
            // It has only just come this far.
            target != null && ground.canTouch(dead.at, target) -> if (holding[id] == dead.after) bite(dead, checkNotNull(dead.after), thrown, content)
            else -> {
                val seen = target?.takeIf { ground.sees(dead, it, if (dead.after in hidden) senses.hidden else senses.hunts) }
                val to = (if (seen == null) loudFor(dead, content, ground) else null) ?: seen ?: dead.goes ?: target ?: continue
                if (!comeCloser(dead, to, content, ground)) breakThrough(dead, to, content, ground)
            }
        }
    }
    if (crowd.people.isEmpty()) return
    lookOut(senses, ground, hidden)
    freshTurn()
}

/** Nobody is on guard any more, and what was loud has been heard. */
internal fun Draft.freshTurn() = changeCrowd { crowd -> crowd.copy(people = crowd.people.mapValues { (_, stand) -> stand.copy(guards = false, noise = 0) }) }

/** Not farther away than so many [points], and with nothing in between. */
private fun Ground.sees(dead: Dead, at: Place, points: Int) = dead.at.squaredTo(at) <= points * points && canSee(dead.at, at)

/** How far they can be seen. */
private fun SenseRules.against(isHidden: Boolean) = if (isHidden) copy(sees = minOf(sees, hidden), hunts = hidden) else this

/** Whether it would see somebody there. */
internal fun Ground.notices(dead: Dead, at: Place, senses: SenseRules) = when (dead.mood) {
    Mood.HUNTING -> sees(dead, at, senses.hunts)
    Mood.IDLE -> dead.drawn == 0 && (sees(dead, at, senses.feels) || sees(dead, at, senses.sees) && dead.isFacing(at))
    Mood.ASLEEP -> false
}

/** Whether it is in front of it, up to about 66 degrees to each side. */
private fun Dead.isFacing(place: Place): Boolean {
    val (dx, dy) = place.x - at.x to place.y - at.y
    val along = (dx * facing.dx + dy * facing.dy).toLong()
    // The cosine is above 0.4, in whole numbers.
    return along > 0 && 100 * along * along > 16L * (dx * dx + dy * dy) * (facing.dx * facing.dx + facing.dy * facing.dy)
}

/** Those who are after somebody follow the nearest that they see, and forget them after a while. Then the others notice who is in front of them. */
private fun Draft.lookOut(usual: SenseRules, ground: Ground, hidden: Set<SurvivorId>) {
    fun sensesFor(who: SurvivorId) = usual.against(who in hidden)
    for (dead in crowd.dead.filter { it.mood == Mood.HUNTING }) {
        val called = dead.after?.takeIf { dead.isCalled && it in crowd.people }
        val who = called ?: nearest(dead, crowd.people.filter { (id, stand) -> ground.sees(dead, stand.at, sensesFor(id).hunts) }, ground)
        if (who != null) {
            val at = crowd.people.getValue(who).at
            changeDead(dead.id) { it.copy(after = who, isCalled = false, goes = at, lost = 0, facing = it.at.facingTo(at, it.facing)) }
        } else if (dead.lost + 1 < usual.forgets) {
            changeDead(dead.id) { it.copy(lost = it.lost + 1, isCalled = false) }
        } else {
            changeDead(dead.id) { it.copy(mood = Mood.IDLE, after = null, goes = null, lost = 0, isCalled = false) }
            record(FightEvent.DeadLost(dead.id))
        }
    }
    val hunters = crowd.dead.filter { it.mood == Mood.HUNTING && it.lost == 0 && !it.isDown }
    for (dead in crowd.dead.filter { it.mood == Mood.IDLE && !it.isDown && it.drawn == 0 }) {
        val who = nearest(dead, crowd.people.filter { (id, stand) -> ground.notices(dead, stand.at, sensesFor(id)) }, ground)
        if (who != null) {
            val at = crowd.people.getValue(who).at
            changeDead(dead.id) { it.copy(mood = Mood.HUNTING, after = who, goes = at, roams = false, facing = it.at.facingTo(at, it.facing)) }
            record(FightEvent.DeadNoticed(dead.id, who))
        } else if (dead.goes == null) {
            // It goes along with the one beside it, without knowing why.
            val leader = hunters.firstOrNull { it.at.squaredTo(dead.at) <= usual.alerts * usual.alerts && ground.canSee(it.at, dead.at) } ?: continue
            changeDead(dead.id) { it.copy(goes = leader.goes) }
        }
    }
}

/** Whoever is on guard has nobody bite them, and the first one that tries is [thrown] off. */
private fun Draft.bite(dead: Dead, who: SurvivorId, thrown: MutableSet<SurvivorId>, content: GameContent) {
    val rules = content.rules.fight.of(dead)
    val stand = crowd.people.getValue(who)
    changeDead(dead.id) { it.copy(facing = it.at.facingTo(stand.at, it.facing)) }
    if (stand.guards) {
        record(FightEvent.BiteStopped(who, dead.id))
        if (thrown.add(who)) {
            changeStand(who) { it.copy(facing = it.at.facingTo(dead.at, it.facing)) }
            if (!rules.isHeavy) fall(dead.id, turns = 1)
        }
        return
    }
    hurt(who, rules.bite, content) { damage, blocked -> FightEvent.PersonBitten(who, dead.id, damage, blocked) }
}

/** What armor can still stop comes off it first. */
internal fun Draft.hurt(who: SurvivorId, amount: Int, content: GameContent, event: (damage: Int, blocked: Int) -> FightEvent) {
    val person = state.people.getValue(who)
    val blocked = armorLeft(person, crowd, content).coerceAtMost(amount)
    if (blocked > 0) changeStand(who) { it.copy(stopped = it.stopped + blocked) }
    val damage = (amount - blocked).coerceAtMost(person.health)
    changePerson(who) { it.copy(health = it.health - damage) }
    record(event(damage, blocked))
    if (person.health == damage) goDown(who, content)
}

/** How much more the armor of this [person] stops in this building. */
internal fun armorLeft(person: Survivor, crowd: Crowd?, content: GameContent): Int =
    ((content.armorOf(person)?.blocks ?: 0) - (crowd?.people?.get(person.id)?.stopped ?: 0)).coerceAtLeast(0)

/** Nothing is left of them. When it is you, that is the end of the raid. If not, they lie there until somebody helps them up. */
internal fun Draft.goDown(who: SurvivorId, content: GameContent) {
    val stand = crowd.people.getValue(who)
    changeCrowd { it.copy(people = if (who == state.you) emptyMap() else it.people - who, fallen = if (who == state.you) it.fallen else it.fallen + (who to Fallen(stand.at, stand.facing, stopped = stand.stopped, found = stand.job.found))) }
    record(FightEvent.PersonFell(who))
    if (who == state.you) changeRaid { it.copy(fellAt = stand.at) }
    if (who == state.you) end(content)
}

/** Where the nearest loud thing is that it can walk to. */
private fun Draft.loudFor(dead: Dead, content: GameContent, ground: Ground): Place? {
    val loud = raid.lures.filter { it.isLoudAt(state.turn) && !it.isSudden }.ifEmpty { return null }.map { it.at ?: ground.middleOf(raid.room(it.room)) }
    val ways = ground.waysFrom(dead.at)
    return loud.filter { it in ways }.minByOrNull { ways.lengthTo(it)!! }
}

/** As near as it gets to [goal]. When others stand in the way, it goes along behind them. False when there is no way there. */
private fun Draft.comeCloser(dead: Dead, goal: Place, content: GameContent, ground: Ground): Boolean {
    if (!ground.connects(dead.at, goal)) return false
    val length = stepsOf(content.rules.fight.of(dead).points)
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
    if (!ground.canTouch(dead.at, before)) {
        comeCloser(dead, before, content, ground)
        return
    }
    strikeBoards(door.id, dead.id)
    if (raid.passage(door.id).isOpen()) thudAt(door.id, content)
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

/** Around the dead, and past everybody alive, also in a doorway. */
internal fun Ground.waysOf(who: SurvivorId, crowd: Crowd): Ways =
    waysFrom(crowd.people.getValue(who).at, crowd.dead.filter { !it.isHidden }.map { it.at }, past = crowd.livingBut(who) + crowd.fallen.values.map { it.at })

/** Right [here], or as near as there is space. */
internal fun Ground.placeBeside(here: Place, crowd: Crowd): Place = waysFrom(here, past = crowd.everybody()).nearest { true } ?: here

/** Where everybody alive is, but for [who]. */
internal fun Crowd.livingBut(who: SurvivorId): List<Place> = people.filterKeys { it != who }.values.map { it.at } + listOfNotNull(waiting)

/** Those of the dead who have hold of somebody, and of whom. Nobody else bites in this turn. */
internal fun Crowd.holding(ground: Ground): Map<EnemyId, SurvivorId> = people.keys.flatMap { who -> bitersOf(who, ground).map { it.id to who } }.toMap()

/** Every place that is taken. */
internal fun Crowd.everybody(): List<Place> = dead.map { it.at } + people.values.map { it.at } + listOfNotNull(waiting)

internal val Draft.crowd: Crowd get() = checkNotNull(raid.crowd)

internal fun Draft.changeCrowd(change: (Crowd) -> Crowd) = changeRaid { it.copy(crowd = change(checkNotNull(it.crowd))) }

internal fun Draft.changeStand(who: SurvivorId, change: (Stand) -> Stand) = changeCrowd { it.copy(people = it.people + (who to change(it.people.getValue(who)))) }

internal fun Draft.changeDead(id: EnemyId, change: (Dead) -> Dead) = changeCrowd { crowd -> crowd.copy(dead = crowd.dead.map { if (it.id == id) change(it) else it }) }

/** Whoever slept is awake after that. */
internal fun Draft.fall(id: EnemyId, turns: Int) {
    changeDead(id) { it.copy(down = maxOf(it.down, turns), mood = if (it.mood == Mood.ASLEEP) Mood.IDLE else it.mood) }
    thudAt(crowd.dead.first { it.id == id }.at)
    record(FightEvent.DeadFell(id))
}
