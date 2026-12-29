package dev.whatsleft.engine.raid

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.Alarm
import dev.whatsleft.content.Bell
import dev.whatsleft.content.Bench
import dev.whatsleft.content.Cellar
import dev.whatsleft.content.FeatureType
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Gas
import dev.whatsleft.content.Lever
import dev.whatsleft.content.SleepingWard
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.combat.CombatEvent
import dev.whatsleft.engine.combat.loadedAmmo
import dev.whatsleft.engine.combat.of
import dev.whatsleft.engine.gear.attackWith
import dev.whatsleft.engine.gear.takeOneFromPack
import dev.whatsleft.engine.home.canImprove
import dev.whatsleft.engine.home.improve
import dev.whatsleft.engine.movement.isOpen
import dev.whatsleft.engine.room
import dev.whatsleft.model.Enemy
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Lure
import dev.whatsleft.model.Raid
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.RoomTypeId

/** What only this kind of building has, until it is used up. */
internal fun GameContent.featureOf(raid: Raid): FeatureType? = raid.building.feature?.takeIf { !it.used }?.let { buildings.getValue(raid.building.type).feature }

internal fun featureActions(state: GameState, content: GameContent): List<RaidAction> = if (canUse(state, content)) listOf(RaidAction.UseFeature) else emptyList()

private fun canUse(state: GameState, content: GameContent): Boolean {
    val raid = state.raid
    val here = raid.building.feature?.room == raid.room
    return when (content.featureOf(raid)) {
        is Bell, is Lever -> here
        is Alarm -> here && raid.building.prize.opened
        is Bench -> here && state.survivor.inHand.let { it != null && content.canImprove(state.survivor, it) }
        is Gas -> state.canShootIn() && content.loadedAmmo(state.survivor) != null
        is SleepingWard, is Cellar, null -> false
    }
}

/** The room full of gas is right behind an open door or window, and the survivor knows it. */
internal fun GameState.canShootIn(): Boolean {
    val gas = checkNotNull(raid.building.feature).room
    return raid.room(gas).seen && raid.building.passages.any { it.isOpen() && (it.from == gas && it.to == raid.room || it.from == raid.room && it.to == gas) }
}

internal fun GameContent.featureCost(state: GameState): ActionCost = when (val feature = checkNotNull(featureOf(state.raid))) {
    is Bell -> feature.use
    is Lever -> feature.use
    is Alarm -> feature.use
    is Bench -> feature.use
    is Gas -> ActionCost(attackWith(state.survivor.inHand, state.survivor).turns, feature.noise)
    is SleepingWard, is Cellar -> error("There is nothing to use")
}

/** What the prize takes to open while it is still locked, or null when it is not. */
internal fun GameContent.forcedPrize(raid: Raid): ActionCost? = (featureOf(raid) as? Lever)?.forced

/** The noise an alarm adds on each turn of this [action]. */
internal fun GameContent.alarmDuring(raid: Raid, action: GameAction): Int {
    val alarm = featureOf(raid) as? Alarm ?: return 0
    return if (action !is RaidAction.UseFeature && (raid.building.prize.opened || action is RaidAction.OpenPrize)) alarm.noise else 0
}

internal fun Draft.useFeature(content: GameContent) {
    val room = checkNotNull(raid.building.feature).room
    val feature = content.featureOf(raid)
    changeRaid { it.copy(building = it.building.copy(feature = it.building.feature?.copy(used = true))) }
    record(RaidEvent.FeatureUsed(room))
    when (feature) {
        is Bell -> {
            // Its noise is that of the action itself.
            val from = state.turn + feature.use.turns
            changeRaid { it.copy(lures = it.lures + Lure(it.roomOf(feature.to), noise = 0, from, from + feature.lastsTurns)) }
            wake { !it.isHidden }
        }
        is Lever -> repeat(feature.cells) { free(content, raid.roomOf(feature.frees)) }
        is Bench -> improve(checkNotNull(state.survivor.inHand))
        is Gas -> {
            takeOneFromPack(checkNotNull(content.loadedAmmo(state.survivor)))
            burn(room)
        }
        is Alarm, is SleepingWard, is Cellar, null -> Unit
    }
}

internal fun Raid.roomOf(type: RoomTypeId) = building.rooms.first { it.type == type }.id

/** The cell opens, but whoever is in it is still asleep. */
private fun Draft.free(content: GameContent, room: RoomId) {
    val id = raid.nextEnemy
    val stats = content.rules.enemies.of(EnemyKind.SLEEPER)
    val enemy = Enemy(id, EnemyKind.SLEEPER, room, stats.health, awake = false, waits = stats.turnsPerMove, staggered = false)
    changeRaid { it.copy(enemies = it.enemies + enemy, nextEnemy = EnemyId(id.value + 1)) }
    record(CombatEvent.EnemyFreed(id, enemy.kind, room))
}

/** A shot was fired in the survivor's room. With gas in it, that is the end of everybody there. */
internal fun Draft.shotInHere(content: GameContent) {
    val gas = raid.building.feature?.room
    if (content.featureOf(raid) !is Gas || gas != raid.room) return
    changeRaid { it.copy(building = it.building.copy(feature = it.building.feature?.copy(used = true))) }
    burn(gas)
}

private fun Draft.burn(room: RoomId) {
    record(RaidEvent.RoomBurned(room))
    val dead = raid.enemies.filter { it.room == room }
    changeRaid { raid -> raid.copy(enemies = raid.enemies - dead.toSet()) }
    dead.forEach { record(CombatEvent.EnemyDied(it.id)) }
    if (room != raid.room) return
    changeSurvivor { it.copy(health = 0) }
    die()
}
