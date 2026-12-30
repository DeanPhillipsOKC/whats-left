package dev.whatsleft.engine.indoors

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.NoiseRules
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.Toll
import dev.whatsleft.engine.TurnEnds
import dev.whatsleft.engine.distancesFrom
import dev.whatsleft.engine.fight.changeCrowd
import dev.whatsleft.engine.fight.changeDead
import dev.whatsleft.engine.fight.crowd
import dev.whatsleft.engine.fight.deadTurn
import dev.whatsleft.engine.fight.everybody
import dev.whatsleft.engine.fight.facingTo
import dev.whatsleft.engine.fight.freshTurn
import dev.whatsleft.engine.fight.goDown
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.fight.nearest
import dev.whatsleft.engine.fight.others
import dev.whatsleft.engine.fight.unhurt
import dev.whatsleft.engine.movement.breakOpen
import dev.whatsleft.engine.movement.isOpen
import dev.whatsleft.engine.order.Rest
import dev.whatsleft.engine.passage
import dev.whatsleft.engine.pay
import dev.whatsleft.engine.priceOf
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.raid.expect
import dev.whatsleft.engine.raid.expectTheHour
import dev.whatsleft.engine.raid.nearestExit
import dev.whatsleft.engine.room
import dev.whatsleft.engine.walking.Ground
import dev.whatsleft.engine.walking.isFree
import dev.whatsleft.engine.walking.steps
import dev.whatsleft.engine.walking.waysFrom
import dev.whatsleft.model.Arrival
import dev.whatsleft.model.ArrivalKind
import dev.whatsleft.model.Dead
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.Facing
import dev.whatsleft.model.Mood
import dev.whatsleft.model.Noise
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.Place
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.Sound
import dev.whatsleft.model.SurvivorId
import dev.whatsleft.model.doorstep

/**
 * One turn on the clock, for everything that you did since [before]: whoever is with you does something too, and then all the dead. The hour takes its toll,
 * everybody hears what was done in this turn, and whatever is due comes in. Nobody finds those who are [Rest.HIDDEN].
 *
 * Whoever only hears or sees somebody now has its next turn for that. So nothing that happens here hurts anybody before
 * they have chosen again.
 */
internal fun Draft.passTurn(content: GameContent, random: RandomStream, before: Look, heed: Heed, goesOn: Boolean = false, rest: Rest = Rest.NONE): IndoorEvent.Stopped? {
    val hide = rest == Rest.HIDDEN
    val hush = if (rest == Rest.NONE) 0 else content.rules.noise.fallsLyingLow
    if (trial != null) {
        // Nobody falls, so that all of the bites are in it.
        Draft(state.copy(turn = state.turn + 1).unhurt()).apply { deadTurn(content, content.groundOf(raid), before.holding) }.events.forEach(::record)
        throw TurnEnds
    }
    val turn = state.turn + 1
    setTurn(turn)
    record(RaidEvent.TurnPassed(turn))
    if (!hide) companyActs(content, random)
    // Something that they struck may have burst right beside you.
    if (raid.status != RaidStatus.ACTIVE) return null
    // Everything that was heard in this turn was done before the dead had theirs.
    val done = crowd.people.values.filter { it.noise > 0 }.map { it.at to it.noise }
    val loud = raid.lures.filter { it.from == turn && it.noise > 0 }.onEach { if (!it.isSudden) record(RaidEvent.LureWentOff(it.room)) }.sumOf { it.noise }
    val last = crowd.lastNoise
    changeCrowd { it.copy(lastNoise = null) }
    val quiet = crowd.people.filterValues { it.noise == 0 }.keys
    val hunted = crowd.dead.associate { it.id to (it.mood == Mood.HUNTING) }
    // Whoever gets up in this turn has no breath left for more.
    val upright = crowd.dead.filter { !it.isDown }.map { it.id }
    if (hide) freshTurn() else deadTurn(content, content.groundOf(raid), before.holding)
    if (raid.status == RaidStatus.ACTIVE) feelTheHour(content)
    if (raid.status != RaidStatus.ACTIVE) return null
    val screams = if (hide) emptyList() else screams(upright, content)
    val alarm = ring(content)
    val heard = done + screams + listOfNotNull(alarm)
    // The last thing that somebody did, unless something else was louder than all of that. What they threw is a lure in the sums.
    val thrown = raid.lures.filter { it.from == turn && it.isSudden }.sumOf { it.noise }
    val others = listOf(Sound.LURE to loud - thrown, Sound.ALARM to (alarm?.second ?: 0), Sound.SCREAM to screams.sumOf { it.second })
    val by = others.maxBy { it.second }.takeIf { it.second > done.sumOf { one -> one.second } + thrown }?.let { Noise(it.first) } ?: last
    val rules = content.rules.noise
    val falls = (if (turn % rules.fallsEveryTurns == 0) rules.fallsBy else 0) + hush
    changeNoise((raid.noise - falls).coerceAtLeast(0) + heard.sumOf { it.second } + loud, by, content)
    listen(heard, content)
    for (arrival in raid.arrivals.filter { it.turn == turn }) if (hide) record(RaidEvent.ArrivalPassed(arrival)) else arrive(arrival, content, random)
    expectTheHour(content.rules)
    lookAround(content)
    if (before.coming.isEmpty()) surprise(before, quiet, hunted, content.groundOf(raid))
    val after = Look(state, content.groundOf(raid))
    val stop = after.stopSince(before, heed, goesOn)
    changeCrowd { it.copy(met = it.met + after.dead.keys) }
    return stop
}

/**
 * The first one that comes around a corner and right up to somebody who has kept quiet there hasn't seen them yet. Until its next turn it is open. Everybody
 * who comes after it has seen what happened, and so has whoever could see them before. [hunted] says who was after somebody when the turn began.
 */
private fun Draft.surprise(before: Look, quiet: Set<SurvivorId>, hunted: Map<EnemyId, Boolean>, ground: Ground) {
    val first = crowd.dead.firstOrNull { dead ->
        val at = crowd.people[dead.after]?.at
        // One that has only just heard somebody turns to them.
        dead.mood == Mood.HUNTING && !dead.isDown && dead.id !in before.dead && hunted[dead.id] != false && dead.after in quiet && at != null && ground.canTouch(dead.at, at)
    } ?: return
    changeDead(first.id) { it.copy(isSurprised = true) }
}

/** Where you are now, and what can be seen from there for the first time. */
internal fun Draft.lookAround(content: GameContent) {
    val ground = content.groundOf(raid)
    crowd.people[state.you]?.let { ground.roomAt(it.at) }?.let { room -> changeRaid { it.copy(room = room.id) } }
    for (stand in crowd.people.values) ground.roomAt(stand.at)?.let { room ->
        if (!raid.room(room.id).seen) {
            changeRoom(room.id) { it.copy(seen = true) }
            record(RaidEvent.RoomSeen(room.id))
            meet(room.id)
        }
    }
}

/** It wears everybody down, and whoever has nothing left dies of it. */
private fun Draft.feelTheHour(content: GameContent) {
    val rules = content.rules
    if ((state.turn - raid.startedAt) % rules.hour.turns != 0) return
    for (who in crowd.people.keys) {
        // Without you it is over for everybody.
        if (raid.status != RaidStatus.ACTIVE) return
        val person = state.people.getValue(who)
        asSomebody(who) { pay(priceOf(rules.hour.energy, person).let { it.copy(health = it.health.coerceAtMost(person.health)) }, Toll.CLOCK) }
        if (state.people.getValue(who).health == 0) goDown(who, content)
    }
}

/** Sets off each mark that the noise rises past, the lowest first. */
private fun Draft.changeNoise(level: Int, by: Noise?, content: GameContent) {
    val rules = content.rules.noise
    val (from, to) = raid.noise to level.coerceAtMost(rules.max)
    if (to == from) return
    changeRaid { it.copy(noise = to, loudest = maxOf(it.loudest, to)) }
    record(RaidEvent.NoiseChanged(from, to))
    fun crossed(mark: Int) = (mark in from + 1..to).also { if (it) record(RaidEvent.NoiseThresholdCrossed(mark, by)) }
    if (crossed(rules.wakeSleepers.at)) {
        val ground = content.groundOf(raid)
        val distances = distancesFrom(raid.room, raid.building) { true }
        hear(content) { dead -> dead.mood == Mood.ASLEEP && dead.kind == EnemyKind.SLEEPER && ground.roomAt(dead.at)?.let { distances[it.id] }.let { it != null && it <= rules.wakeSleepers.withinRooms } }
    }
    fun send(kind: ArrivalKind, inTurns: Int) = raid.nearestExit(raid.room)?.let { expect(Arrival(kind, it.id, state.turn + inTurns)) }
    if (crossed(rules.drawRunner.at)) send(ArrivalKind.RUNNER, rules.drawRunner.arrivesInTurns)
    if (crossed(rules.drawGroup.at)) send(ArrivalKind.GROUP, rules.drawGroup.arrivesInTurns)
    if (crossed(rules.swarm.at) && raid.arrivals.none { it.kind == ArrivalKind.SWARM }) {
        raid.building.passages.filter { it.to == null }.forEach { expect(Arrival(ArrivalKind.SWARM, it.id, state.turn + rules.swarm.arrivesInTurns)) }
    }
}

/** Whoever stands around hears what is done near them, also behind a shut door. The louder it is, the farther it carries. */
private fun Draft.listen(heard: List<Pair<Place, Int>>, content: GameContent) {
    if (heard.isEmpty() || crowd.dead.none { it.mood == Mood.IDLE }) return
    val open = content.groundOf(raid) { true }
    // The loudest first.
    val reached = heard.sortedByDescending { it.second }.map { (at, noise) -> at to open.waysFrom(at, atMost = steps(noise * content.rules.fight.hearsSteps)) }
    for ((at, ways) in reached.asReversed()) hear(content, at) { dead -> dead.mood == Mood.IDLE && dead.drawn == 0 && dead.at in ways }
}

/** Everyone [who] is so goes to look [there], or to the nearest person. Whoever slept is awake. */
internal fun Draft.hear(content: GameContent, there: Place? = null, who: (Dead) -> Boolean) {
    val open by lazy { content.groundOf(raid) { true } }
    for (dead in crowd.dead.filter(who)) {
        val who = nearest(dead, crowd.people, open)
        val to = there ?: who?.let { crowd.people.getValue(it).at } ?: continue
        // It crawls out from under something, right next to whoever stands there.
        val at = if (dead.isHidden) open.waysFrom(dead.at).nearest { open.isFree(it, crowd.others(dead)) } ?: dead.at else dead.at
        changeDead(dead.id) { it.copy(at = at, mood = if (dead.isHidden) Mood.HUNTING else Mood.IDLE, after = who.takeIf { _ -> dead.isHidden }, goes = to, facing = at.facingTo(to, it.facing)) }
        if (dead.mood == Mood.ASLEEP || dead.goes == null) record(IndoorEvent.DeadHeard(dead.id))
    }
}

/** Those who see somebody call all the others. */
private fun Draft.screams(upright: List<EnemyId>, content: GameContent): List<Pair<Place, Int>> {
    val kinds = content.rules.fight.kinds
    if (crowd.dead.none { kinds.getValue(it.kind).screams > 0 }) return emptyList()
    val ground = content.groundOf(raid)
    return crowd.dead.filter { dead -> kinds.getValue(dead.kind).screams > 0 && dead.mood == Mood.HUNTING && dead.id in upright && !dead.isDown && crowd.people.values.any { ground.canSee(dead.at, it.at) } }
        .onEach { record(IndoorEvent.DeadScreamed(it.id)) }.map { it.at to kinds.getValue(it.kind).screams }
}

private fun Draft.arrive(arrival: Arrival, content: GameContent, random: RandomStream) {
    record(RaidEvent.ArrivalReached(arrival))
    val count = when (arrival.kind) {
        ArrivalKind.GROUP -> content.rules.noise.drawGroup.size
        ArrivalKind.WANDERER, ArrivalKind.RUNNER -> 1
        ArrivalKind.SWARM -> content.rules.noise.swarm.comeInPerExit
    }
    repeat(count) { comeIn(arrival.at, content, random, certainly = EnemyKind.RUNNER.takeIf { arrival.kind == ArrivalKind.RUNNER }) }
}

/** Through a shut door or window if it has to. It goes to where somebody is. When they stand packed right up to the door, it stays outside. */
private fun Draft.comeIn(exit: PassageId, content: GameContent, random: RandomStream, certainly: EnemyKind?) {
    if (!raid.passage(exit).isOpen()) breakOpen(exit)
    val kind = certainly ?: comingKind(content.rules.noise, random)
    val ground: Ground = content.groundOf(raid)
    val taken = crowd.everybody()
    val door = raid.passage(exit).spot.doorstep()
    val at = ground.waysFrom(door).nearest { ground.isFree(it, taken) } ?: return
    val id = raid.nextEnemy
    val new = Dead(id, kind, at, Facing(0, 1), content.rules.fight.kinds.getValue(kind).health, Mood.IDLE)
    val goes = crowd.people.getValue(nearest(new, crowd.people, ground) ?: crowd.people.keys.first()).at
    changeRaid { it.copy(nextEnemy = EnemyId(id.value + 1)) }
    changeCrowd { it.copy(dead = it.dead + new.copy(goes = goes, facing = at.facingTo(goes, new.facing))) }
    record(IndoorEvent.DeadCameIn(id, kind, at, exit))
}

/** Runners only join when it is loud. */
private fun Draft.comingKind(rules: NoiseRules, random: RandomStream): EnemyKind =
    if (raid.noise >= rules.runners.from && random.nextInt(100) < rules.runners.percent) EnemyKind.RUNNER else EnemyKind.SHAMBLER
