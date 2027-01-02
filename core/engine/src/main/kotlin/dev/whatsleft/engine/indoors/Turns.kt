package dev.whatsleft.engine.indoors

import dev.whatsleft.content.Draws
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ThickWalls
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
import dev.whatsleft.engine.fight.fidget
import dev.whatsleft.engine.fight.goDown
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.fight.hearThuds
import dev.whatsleft.engine.fight.nearest
import dev.whatsleft.engine.fight.others
import dev.whatsleft.engine.fight.thudAt
import dev.whatsleft.engine.fight.unhurt
import dev.whatsleft.engine.movement.breakOpen
import dev.whatsleft.engine.movement.isOpen
import dev.whatsleft.engine.passage
import dev.whatsleft.engine.pay
import dev.whatsleft.engine.priceOf
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.raid.expect
import dev.whatsleft.engine.room
import dev.whatsleft.engine.walking.Ground
import dev.whatsleft.engine.walking.isFree
import dev.whatsleft.engine.walking.squaredTo
import dev.whatsleft.engine.walking.stepsOf
import dev.whatsleft.engine.walking.waysFrom
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.model.Arrival
import dev.whatsleft.model.Dead
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.Facing
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.Mood
import dev.whatsleft.model.Noise
import dev.whatsleft.model.POINTS_PER_STEP
import dev.whatsleft.model.Passage
import dev.whatsleft.model.Place
import dev.whatsleft.model.Raid
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.Sound
import dev.whatsleft.model.SurvivorId
import dev.whatsleft.model.doorstep

/**
 * One turn on the clock, for everything that you did since [before]: whoever is with you does something too, and then all the dead. The hour takes its toll,
 * everybody hears what was done in this turn, and whatever is due comes in. Those who are [hidden] are only found from close by.
 *
 * Whoever only hears or sees somebody now has its next turn for that. So nothing that happens here hurts anybody before
 * they have chosen again.
 */
internal fun Draft.passTurn(content: GameContent, streams: RandomStreams, before: Look, heed: Heed, goesOn: Boolean = false, hidden: Boolean = false, doing: GameAction? = null): IndoorEvent.Stopped? {
    val random = streams.combat
    val low = if (hidden) resting(state) else emptySet()
    if (trial != null) {
        // Nobody falls, so that all of the bites are in it.
        Draft(state.copy(turn = state.turn + 1).unhurt()).apply { deadTurn(content, content.groundOf(raid), before.holding) }.events.forEach(::record)
        throw TurnEnds
    }
    val turn = state.turn + 1
    setTurn(turn)
    record(RaidEvent.TurnPassed(turn))
    companyActs(content, streams, doing, resting = low)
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
    deadTurn(content, content.groundOf(raid), before.holding, low)
    if (raid.status == RaidStatus.ACTIVE) feelTheHour(content)
    if (raid.status != RaidStatus.ACTIVE) return null
    val screams = screams(upright, content)
    val alarm = ring(content)
    val heard = done + screams + listOfNotNull(alarm)
    // The last thing that somebody did, unless something else was louder than all of that. What they threw is a lure in the sums.
    val thrown = raid.lures.filter { it.from == turn && it.isSudden }.sumOf { it.noise }
    val others = listOf(Sound.LURE to loud - thrown, Sound.ALARM to (alarm?.second ?: 0), Sound.SCREAM to screams.sumOf { it.second })
    val by = others.maxBy { it.second }.takeIf { it.second > done.sumOf { one -> one.second } + thrown }?.let { Noise(it.first) } ?: last
    val rules = content.rules.noise
    val made = heard.sumOf { it.second } + loud
    // Where the loudest of it was.
    val where = (heard + raid.lures.filter { it.from == turn }.map { (it.at ?: content.groundOf(raid).middleOf(raid.room(it.room))) to it.noise }).maxByOrNull { it.second }?.first
    changeNoise(if (made > 0) raid.noise + made else (raid.noise - if (hidden) rules.fallsLyingLow else rules.falls).coerceAtLeast(0), by, where, content)
    listen(heard, content)
    for (arrival in raid.arrivals.filter { it.turn == turn }) arrive(arrival, content, random)
    fidget(content, random)
    hearThuds(content)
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

/** It wears everybody down. You can die of it, but nobody who is with you does. */
private fun Draft.feelTheHour(content: GameContent) {
    val rules = content.rules
    if ((state.turn - raid.startedAt) % rules.hour.turns != 0) return
    for (who in crowd.people.keys) {
        // Without you it is over for everybody.
        if (raid.status != RaidStatus.ACTIVE) return
        val person = state.people.getValue(who)
        val most = if (who == state.you) person.health else person.health - 1
        asSomebody(who) { pay(priceOf(rules.hour.energy, person).let { it.copy(health = it.health.coerceAtMost(most)) }, Toll.CLOCK) }
        if (state.people.getValue(who).health == 0) goDown(who, content)
    }
}

/** Sets off each mark that the noise rises past, the lowest first. The dead go to [where] the loudest of it was. */
private fun Draft.changeNoise(level: Int, by: Noise?, where: Place?, content: GameContent) {
    val rules = content.rules.noise
    val (from, to) = raid.noise to level.coerceAtMost(rules.max)
    if (to == from) return
    changeRaid { it.copy(noise = to, loudest = maxOf(it.loudest, to)) }
    record(RaidEvent.NoiseChanged(from, to))
    fun crossed(mark: Int) = (mark in from + 1..to).also { if (it) record(RaidEvent.NoiseThresholdCrossed(mark, by)) }
    if (crossed(rules.wakeSleepers.at)) {
        val ground = content.groundOf(raid)
        val distances = distancesFrom(raid.room, raid.building) { true }
        hear(content, where) { dead -> dead.mood == Mood.ASLEEP && dead.kind == EnemyKind.SLEEPER && ground.roomAt(dead.at)?.let { distances[it.id] }.let { it != null && it <= if (content.hasThickWalls(raid)) 0 else rules.wakeSleepers.withinRooms } }
    }
    if (crossed(rules.draws.at)) {
        exitFor(where, rules.draws)?.let { expect(Arrival(it.id, state.turn + rules.draws.arrivesInTurns, where)) }
        // It has been heard. The same noise never draws anybody twice.
        changeRaid { it.copy(noise = rules.draws.dropsTo) }
        record(RaidEvent.NoiseChanged(to, rules.draws.dropsTo))
    }
}

/** The way in that is nearest to [where], and that nobody of you stands close to. */
private fun Draft.exitFor(where: Place?, draws: Draws): Passage? {
    val far = (draws.awaySteps * POINTS_PER_STEP).let { it * it }
    fun Passage.fromYou() = spot.doorstep().let { door -> crowd.people.values.minOf { it.at.squaredTo(door) } }
    val exits = raid.building.passages.filter { it.to == null }
    return exits.filter { it.fromYou() > far }.minByOrNull { it.spot.doorstep().squaredTo(where ?: return@minByOrNull 0) } ?: exits.maxByOrNull { it.fromYou() }
}

/** Whoever stands around hears what is done near them, also behind a shut door. The louder it is, the farther it carries, and twice as far to whoever sees where it is. */
private fun Draft.listen(heard: List<Pair<Place, Int>>, content: GameContent) {
    if (heard.isEmpty() || crowd.dead.none { it.mood == Mood.IDLE }) return
    val open = content.groundOf(raid) { true }
    val ground = content.groundOf(raid)
    // The loudest last, so that they go there.
    for ((at, noise) in heard.sortedBy { it.second }) {
        val length = stepsOf(noise * content.rules.fight.hearsPoints)
        val ways = open.waysFrom(at, atMost = 2 * length)
        val room = if (content.hasThickWalls(raid)) ground.roomAt(at)?.id else null
        hear(content, at) { dead -> dead.mood == Mood.IDLE && dead.drawn == 0 && (room == null || ground.roomAt(dead.at)?.id == room || ground.canSee(dead.at, at)) && ways.lengthTo(dead.at).let { it != null && (it <= length || ground.canSee(dead.at, at)) } }
    }
}

private fun GameContent.hasThickWalls(raid: Raid) = buildings.getValue(raid.building.type).feature is ThickWalls

/** Everyone [who] is so goes to look [there], or to the nearest person. Whoever slept is awake. */
internal fun Draft.hear(content: GameContent, there: Place? = null, who: (Dead) -> Boolean) {
    val open by lazy { content.groundOf(raid) { true } }
    for (dead in crowd.dead.filter(who)) {
        val who = nearest(dead, crowd.people, open)
        val to = there ?: who?.let { crowd.people.getValue(it).at } ?: continue
        // It crawls out from under something, right next to whoever stands there.
        val at = if (dead.isHidden) open.waysFrom(dead.at).nearest { open.isFree(it, crowd.others(dead)) } ?: dead.at else dead.at
        changeDead(dead.id) { it.copy(at = at, mood = if (dead.isHidden) Mood.HUNTING else Mood.IDLE, after = who.takeIf { _ -> dead.isHidden }, goes = to, roams = false, facing = at.facingTo(to, it.facing)) }
        if (dead.mood == Mood.ASLEEP || dead.goes == null || dead.roams) record(IndoorEvent.DeadHeard(dead.id))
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
    repeat(content.rules.noise.draws.size) { comeIn(arrival, content, random) }
}

/** Through a shut door or window if it has to. It goes to where the noise was. When they stand packed right up to the door, it stays outside. */
private fun Draft.comeIn(arrival: Arrival, content: GameContent, random: RandomStream) {
    val exit = arrival.at
    if (!raid.passage(exit).isOpen()) {
        breakOpen(exit)
        thudAt(exit, content)
    }
    val kind = if (random.nextInt(100) < content.rules.danger.groups.runnerPercent) EnemyKind.RUNNER else EnemyKind.SHAMBLER
    val ground: Ground = content.groundOf(raid)
    val taken = crowd.everybody()
    val door = raid.passage(exit).spot.doorstep()
    val at = ground.waysFrom(door).nearest { ground.isFree(it, taken) } ?: return
    val id = raid.nextEnemy
    val new = Dead(id, kind, at, Facing(0, 1), content.rules.fight.kinds.getValue(kind).health, Mood.IDLE)
    val goes = arrival.to ?: crowd.people.getValue(nearest(new, crowd.people, ground) ?: crowd.people.keys.first()).at
    changeRaid { it.copy(nextEnemy = EnemyId(id.value + 1)) }
    changeCrowd { it.copy(dead = it.dead + new.copy(goes = goes, facing = at.facingTo(goes, new.facing))) }
    record(IndoorEvent.DeadCameIn(id, kind, at, exit))
}
