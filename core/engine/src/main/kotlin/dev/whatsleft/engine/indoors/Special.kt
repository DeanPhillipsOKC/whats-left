package dev.whatsleft.engine.indoors

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.Alarm
import dev.whatsleft.content.Bell
import dev.whatsleft.content.Bench
import dev.whatsleft.content.Cellar
import dev.whatsleft.content.Crane
import dev.whatsleft.content.Dominoes
import dev.whatsleft.content.Glass
import dev.whatsleft.content.Loft
import dev.whatsleft.content.ThickWalls
import dev.whatsleft.content.Vault
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Gas
import dev.whatsleft.content.Lever
import dev.whatsleft.content.SleepingWard
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.engine.fight.changeCrowd
import dev.whatsleft.engine.fight.changeDead
import dev.whatsleft.engine.fight.crowd
import dev.whatsleft.engine.fight.everybody
import dev.whatsleft.engine.fight.goDown
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.gear.loadedAmmo
import dev.whatsleft.engine.gear.takeOneFromPack
import dev.whatsleft.engine.home.canImprove
import dev.whatsleft.engine.home.improve
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.raid.featureOf
import dev.whatsleft.engine.raid.forcedPrize
import dev.whatsleft.engine.raid.roomOf
import dev.whatsleft.engine.room
import dev.whatsleft.engine.walking.Ground
import dev.whatsleft.engine.walking.isFree
import dev.whatsleft.engine.walking.squaredTo
import dev.whatsleft.model.Dead
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.Facing
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Lure
import dev.whatsleft.model.Mood
import dev.whatsleft.model.Place
import dev.whatsleft.model.Raid
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.Room
import dev.whatsleft.model.Sound
import dev.whatsleft.model.SurvivorId

/** What only one kind of building has, for whoever is in it with places. */

internal fun GameContent.canUseFeature(state: GameState, who: SurvivorId, ground: Ground): Boolean {
    val raid = state.raid
    val at = checkNotNull(raid.crowd).people.getValue(who).at
    val room = raid.building.feature?.room
    val here = ground.roomAt(at)?.id == room
    val person = state.people.getValue(who)
    return when (val feature = featureOf(raid)) {
        is Bell, is Lever -> here
        is Alarm -> here && raid.building.prize.opened
        is Bench -> here && person.inHand.let { it != null && canImprove(person, it) }
        // They have to know the room, and see into it from outside.
        is Gas -> !here && loadedAmmo(person) != null && raid.room(checkNotNull(room)).seen &&
            raid.building.passages.any { way -> (way.from == room || way.to == room) && ground.doorsteps(way).any { ground.roomAt(it)?.id == room && ground.canSee(at, it) } }
        // They have to have seen where it hangs, and nobody lets go of it over a friend.
        is Crane -> here && raid.building.rooms.any { it.type == feature.over && it.seen } && checkNotNull(raid.crowd).let { crowd ->
            val under = underTheCrane(feature, raid, ground)
            (crowd.people.values.map { it.at } + crowd.fallen.values.map { it.at }).none { it.squaredTo(under) <= feature.reach * feature.reach }
        }
        is Loft -> here
        is SleepingWard, is Cellar, is Glass, is Vault, is ThickWalls, is Dominoes, null -> false
    }
}

/** A shot into the gas is as quick as any other. A bench keeps what was done. */
internal fun GameContent.featureCost(raid: Raid): ActionCost = when (val feature = checkNotNull(featureOf(raid))) {
    is Bell -> feature.use
    is Lever -> feature.use
    is Alarm -> feature.use
    is Bench -> feature.use.less(checkNotNull(raid.building.feature).worked)
    is Gas -> ActionCost(turns = 1, feature.noise)
    is Crane -> feature.use
    is Loft -> feature.use
    is SleepingWard, is Cellar, is Glass, is Vault, is ThickWalls, is Dominoes -> error("There is nothing to use")
}

/** What is heard in another room when it is used, in the same turn. */
internal fun GameContent.crashOf(raid: Raid): Int = (featureOf(raid) as? Crane)?.crash ?: 0

/** What is left of it when so many of its turns are over. */
internal fun ActionCost.less(done: Int) = ActionCost(turns - done, noise - noise * done / turns)

/** Everything but the shot into the gas, once the work is done. */
internal fun Draft.useFeature(who: SurvivorId, content: GameContent, random: RandomStream) {
    val feature = content.featureOf(raid)
    val room = checkNotNull(raid.building.feature).room
    changeRaid { it.copy(building = it.building.copy(feature = it.building.feature?.copy(used = true))) }
    record(RaidEvent.FeatureUsed(room))
    // None of it changes who bites in this turn, and a player doesn't know where all of it leads.
    if (trial != null) return
    when (feature) {
        is Bell -> {
            // Its own noise is that of ringing it. They set out in this very turn.
            val from = state.turn + 1
            changeRaid { it.copy(lures = it.lures + Lure(it.roomOf(feature.to), noise = 0, from, from + feature.lastsTurns)) }
            for (dead in crowd.dead.filter { it.mood == Mood.ASLEEP && !it.isHidden }) {
                changeDead(dead.id) { it.copy(mood = Mood.IDLE) }
                record(IndoorEvent.DeadHeard(dead.id))
            }
        }
        is Lever -> repeat(feature.cells) {
            val free = settle(EnemyKind.SLEEPER, raid.nextEnemy, raid.room(raid.roomOf(feature.frees)), Mood.ASLEEP, content, content.groundOf(raid), crowd.everybody(), random)
                ?: return@repeat
            changeRaid { it.copy(nextEnemy = EnemyId(free.id.value + 1)) }
            changeCrowd { it.copy(dead = it.dead + free) }
            record(IndoorEvent.DeadFreed(free.id, free.kind, free.at))
        }
        is Bench -> asSomebody(who) { improve(checkNotNull(state.survivor.inHand)) }
        is Crane -> {
            val ground = content.groundOf(raid)
            val at = underTheCrane(feature, raid, ground)
            val reach = feature.reach * feature.reach
            changeRaid { it.copy(lures = it.lures + Lure(it.roomOf(feature.over), feature.crash, state.turn + 1, state.turn + 2, at)) }
            for (dead in crowd.dead.filter { !it.isHidden && it.at.squaredTo(at) <= reach && ground.roomAt(it.at)?.id == raid.roomOf(feature.over) }) crush(dead, feature.damage, content)
        }
        is Loft -> {
            val damage = minOf(feature.hurts, state.people.getValue(who).health - 1)
            changePerson(who) { it.copy(health = it.health - damage) }
            record(IndoorEvent.PersonJumped(who, damage))
            goOut(who, raid.building.frontDoor, content)
        }
        is Alarm, is Gas, is SleepingWard, is Cellar, is Glass, is Vault, is ThickWalls, is Dominoes, null -> Unit
    }
}

/** Right under its hook. */
private fun underTheCrane(crane: Crane, raid: Raid, ground: Ground): Place = ground.middleOf(raid.room(raid.roomOf(crane.over)))

/** The gas, when one of these [places] is in the middle of it. */
internal fun GameContent.gasAround(places: List<Place>, raid: Raid, ground: Ground): Gas? =
    (featureOf(raid) as? Gas)?.takeIf { places.any { ground.roomAt(it)?.id == checkNotNull(raid.building.feature).room } }

internal fun Draft.shootIntoTheGas(who: SurvivorId, content: GameContent) {
    asSomebody(who) { takeOneFromPack(checkNotNull(content.loadedAmmo(state.survivor))) }
    makeNoise(who, (content.featureOf(raid) as Gas).noise, Sound.SHOT)
    burn(content, content.groundOf(raid))
}

/** The end of everybody in the room with the gas, alive or not. */
internal fun Draft.burn(content: GameContent, ground: Ground) {
    val room = checkNotNull(raid.building.feature).room
    changeRaid { it.copy(building = it.building.copy(feature = it.building.feature?.copy(used = true))) }
    record(RaidEvent.RoomBurned(room))
    val (gone, left) = crowd.dead.partition { ground.roomAt(it.at)?.id == room }
    changeCrowd { it.copy(dead = left) }
    gone.forEach { record(FightEvent.DeadHurt(it.id, it.health, dies = true)) }
    // With you it is over for everybody, so you come last.
    for (who in crowd.people.filterValues { ground.roomAt(it.at)?.id == room }.keys.sortedBy { it == state.you }) {
        changePerson(who) { it.copy(health = 0) }
        goDown(who, content)
    }
}

/** The noise of the alarm in this turn, from the middle of its room, or null while it is quiet. */
internal fun Draft.ring(content: GameContent): Pair<Place, Int>? {
    val alarm = content.ringing(raid) ?: return null
    val room = checkNotNull(raid.building.feature).room
    record(RaidEvent.AlarmRang(room))
    return content.groundOf(raid).middleOf(raid.room(room)) to alarm.noise
}

internal fun GameContent.ringing(raid: Raid): Alarm? = (featureOf(raid) as? Alarm)?.takeIf { raid.building.prize.opened }

/** Forcing it goes on where it was left. */
internal fun GameContent.prizeCost(raid: Raid): ActionCost = forcedPrize(raid)?.less(raid.building.prize.forced) ?: rules.actions.openPrize

/** Somewhere in this [room], out of the doorways and out of the way of [others]. Null when it is full. */
internal fun settle(kind: EnemyKind, id: EnemyId, room: Room, mood: Mood, content: GameContent, ground: Ground, others: List<Place>, random: RandomStream, isGood: (Place) -> Boolean = { true }): Dead? {
    val free = ground.placesIn(room).filter { ground.isFree(it, others) }.ifEmpty { return null }
    val at = free.filter(isGood).ifEmpty { free }.let { it[random.nextInt(it.size)] }
    val (dx, dy) = AROUND[random.nextInt(AROUND.size)]
    return Dead(id, kind, at, Facing(dx, dy), content.rules.fight.kinds.getValue(kind).health, mood)
}

private val AROUND = listOf(0 to -1, 1 to -1, 1 to 0, 1 to 1, 0 to 1, -1 to 1, -1 to 0, -1 to -1)
