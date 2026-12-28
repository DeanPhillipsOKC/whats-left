package dev.whatsleft.engine.combat

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Rules
import dev.whatsleft.content.Span
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.armorOf
import dev.whatsleft.engine.attackWith
import dev.whatsleft.engine.canPay
import dev.whatsleft.engine.distancesFrom
import dev.whatsleft.engine.movement.goThrough
import dev.whatsleft.engine.movement.isOpen
import dev.whatsleft.engine.movement.shut
import dev.whatsleft.engine.passage
import dev.whatsleft.engine.shotAt
import dev.whatsleft.engine.shotInHere
import dev.whatsleft.engine.skill
import dev.whatsleft.engine.statsOf
import dev.whatsleft.engine.strikeAt
import dev.whatsleft.engine.strikeOf
import dev.whatsleft.engine.takeOneFromPack
import dev.whatsleft.model.Door
import dev.whatsleft.model.DoorState
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Pace
import dev.whatsleft.model.Passage
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.Survivor

/** Everything aimed at the dead in the survivor's room, and every way past them. */
internal fun combatActions(state: GameState, content: GameContent): List<GameAction> {
    val raid = state.raid
    val inTheWay = raid.enemiesInTheWay()
    val canShove = canPay(content.rules.energyCosts.shove, state.survivor)
    // Without a door to push them out by, they only lose their balance.
    val doors: List<PassageId?> = state.doorsToShoveThrough().ifEmpty { listOf(null) }
    val canStrikeSurely = canPay(content.strikeOf(state.survivor).energy + content.rules.energyCosts.sureStrike, state.survivor)
    val canShoot = content.loadedAmmo(state.survivor) != null
    return buildList {
        for (enemy in raid.enemies.filter { it.room == raid.room && !it.isHidden }) {
            add(GameAction.Strike(enemy.id))
            if (canStrikeSurely) add(GameAction.Strike(enemy.id, sure = true))
            if (canShove && enemy in inTheWay) doors.forEach { add(GameAction.Shove(enemy.id, it)) }
            if (canShoot) add(GameAction.Shoot(enemy.id))
        }
        raid.building.passages
            .filter { (it.from == raid.room || it.to == raid.room) && it.isOpen() }
            .filter { inTheWay.isNotEmpty() || (it.to == null && state.isContested(it.id)) }
            .forEach {
                add(GameAction.SlipPast(it.id))
                if (canPay(content.rules.energyCosts.sprintPast, state.survivor)) add(GameAction.SprintPast(it.id))
            }
    }
}

/** The chance of [action] working, as a percentage, or null when it always works. */
internal fun chanceOf(action: GameAction, state: GameState, content: GameContent): Int? {
    val combat = content.rules.combat
    return when (action) {
        is GameAction.Strike -> if (action.sure) null else content.strikeOf(state.survivor).chance
        is GameAction.Shoot -> content.attackWith(state.survivor.inHand, state.survivor).chance
        is GameAction.Shove -> combat.shove.chance
        is GameAction.SlipPast -> {
            val outside = if (state.isContested(action.through)) content.rules.noise.swarm.holdEachExit else 0
            val extra = state.raid.enemiesInTheWay().size + outside - 1
            val alone = combat.slipPast.chance + content.skill(state.survivor) { slipPast }
            (alone - extra * combat.slipPast.lessPerExtraEnemy).coerceIn(combat.slipPast.lowestChance, alone.coerceAtMost(100))
        }
        is GameAction.Move, is GameAction.Search, is GameAction.LieLow, is GameAction.OpenPrize, is GameAction.UseFeature, is GameAction.UnlockDoor, is GameAction.ForceDoor,
        is GameAction.BreakWindow, is GameAction.Leave, is GameAction.UseItem,
        is GameAction.HoldItem, is GameAction.WearItem, is GameAction.TakeOffItem, is GameAction.DropItem, is GameAction.TakeItem,
        is GameAction.Craft, is GameAction.TakeDownBoards,
        is GameAction.GoOut, is GameAction.PutAway, is GameAction.TakeAlong, is GameAction.Sleep, is GameAction.Learn, is GameAction.SprintPast,
        is GameAction.Nap, is GameAction.Read, is GameAction.Tend, is GameAction.Harvest, is GameAction.Cook, is GameAction.Defend,
        is GameAction.BreakUp, is GameAction.BuildBench, is GameAction.Improve, is GameAction.Make, is GameAction.Fortify,
        is GameAction.FaceHerd, is GameAction.HoldFence, is GameAction.Flee, is GameAction.MoveIn,
        -> null
    }
}

/** As the survivor was [before] paying for it, because the price may leave them too weak to do the same again. */
internal fun Draft.strike(action: GameAction.Strike, before: GameState, content: GameContent, random: RandomStream) =
    attack(action, action.enemy, content.damageOf(action, before), chanceOf(action, before, content) ?: SURE, content, random)

/** What a strike does if it hits. */
internal fun GameContent.damageOf(action: GameAction.Strike, state: GameState): Span =
    strikeAt(state.raid.enemy(action.enemy), state.survivor).damage.let { if (action.sure) Span(it.max, it.max) else it }

private const val SURE = 100

/**
 * The open doors to another room that can be shut on somebody. One without which there would be no open way to the
 * street is left out, so a door never shuts the survivor in. Only what the survivor has seen
 * counts, because a way out that nobody knows of is no help, and the choice must not give it away.
 */
internal fun GameState.doorsToShoveThrough(): List<PassageId> {
    val building = raid.building
    val seen = building.rooms.filter { it.seen }.map { it.id }.toSet()
    fun isKnown(way: Passage) = way.from in seen || way.to in seen
    val exits = building.passages.filter { it.to == null && it.from in seen && it.isOpen() }.map { it.from }
    return building.passages.filter { it is Door && it.to != null && it.state == DoorState.UNLOCKED && it.isOpen() && (it.from == raid.room || it.to == raid.room) }
        .map { it.id }.filter { door ->
            val distances = distancesFrom(raid.room, building) { it.id != door && isKnown(it) && it.isOpen() }
            exits.any { it in distances }
        }
}

internal fun Draft.shoot(action: GameAction.Shoot, content: GameContent, random: RandomStream) {
    val ammo = checkNotNull(content.loadedAmmo(state.survivor))
    attack(action, action.enemy, content.shotAt(state.raid.enemy(action.enemy), state.survivor).damage, checkNotNull(chanceOf(action, state, content)), content, random)
    takeOneFromPack(ammo)
    shotInHere(content)
}

private fun Draft.attack(
    action: GameAction,
    target: EnemyId,
    span: Span,
    chance: Int,
    content: GameContent,
    random: RandomStream,
) {
    val kind = raid.enemy(target).kind
    if (roll(action, chance, random)) {
        val damage = random.within(span).coerceAtMost(raid.enemy(target).health)
        changeEnemy(target) { it.copy(health = it.health - damage) }
        record(GameEvent.EnemyHurt(target, damage))
        if (raid.enemy(target).health == 0) {
            changeRaid { raid -> raid.copy(enemies = raid.enemies.filter { it.id != target }) }
            record(GameEvent.EnemyDied(target))
            val bursts = content.rules.enemies.of(kind).bursts
            if (bursts > 0 && action is GameAction.Strike) {
                record(GameEvent.EnemyBurst(target))
                hurtSurvivor(target, bursts, content.armorOf(state.survivor)?.blocks ?: 0)
            }
        }
    }
    // Hit or miss, nobody sleeps through it or is caught by it twice.
    wake { it.id == target }
    changeEnemy(target) { it.copy(offGuard = false) }
}

internal fun Draft.shove(action: GameAction.Shove, content: GameContent, random: RandomStream) {
    val rules = content.rules
    if (roll(action, content, random)) {
        val through = action.through
        if (through == null) {
            changeEnemy(action.enemy) { it.copy(staggered = true, waits = rules.combat.shove.staggersTurns) }
            record(GameEvent.EnemyStaggered(action.enemy))
        } else {
            val way = raid.passage(through)
            val out = checkNotNull(if (way.from == raid.room) way.to else way.from)
            changeEnemy(action.enemy) { it.copy(room = out, waits = rules.enemies.of(it.kind).turnsPerMove) }
            record(GameEvent.EnemyMoved(action.enemy, raid.room, out, way.id))
            shut(way.id, rules.combat.shove.doorHoldsBlows)
        }
    }
}

/** The chance that sneaking to the next room catches those awake there off guard. Null when there is nobody to catch. */
internal fun surpriseChance(action: GameAction, state: GameState, content: GameContent): Int? {
    if (action !is GameAction.Move || action.pace != Pace.SNEAK) return null
    val way = state.raid.passage(action.through)
    val to = if (way.from == state.raid.room) way.to else way.from
    if (state.raid.enemies.none { it.room == to && it.awake && !it.staggered }) return null
    val rules = content.rules.combat.ambush
    val stealth = content.statsOf(state.survivor).stealth - content.rules.survivor.stats.stealth
    return (rules.chance + stealth * rules.chancePerStealth).coerceIn(1, 100)
}

/** Those caught do nothing until the survivor is in, and for one turn more. */
internal fun Draft.sneakUp(chance: Int, content: GameContent, random: RandomStream) {
    val caught = random.nextInt(100) < chance
    for (enemy in raid.enemiesInTheWay()) {
        if (caught) changeEnemy(enemy.id) { it.copy(staggered = true, offGuard = true, waits = content.rules.actions.sneak.turns + 1) }
        record(GameEvent.SneakedUpOn(enemy.id, caught))
    }
}

/** Failing leaves the survivor where they are. At a contested exit, it also lets one of the swarm in. */
internal fun Draft.slipPast(action: GameAction.SlipPast, content: GameContent, random: RandomStream) {
    val rules = content.rules
    val exit = action.through
    if (roll(action, content, random)) {
        goThrough(raid.passage(exit), rules)
    } else if (state.isContested(exit)) {
        comeIn(exit, rules, random)
    }
}

internal fun RandomStream.within(span: Span): Int = span.min + nextInt(span.max - span.min + 1)

/** The swarm at an exit has no time to grab at one who runs. */
internal fun Draft.sprintPast(action: GameAction.SprintPast, rules: Rules) = goThrough(raid.passage(action.through), rules)

private fun Draft.roll(action: GameAction, content: GameContent, random: RandomStream): Boolean =
    roll(action, checkNotNull(chanceOf(action, state, content)), random)

private fun Draft.roll(action: GameAction, chance: Int, random: RandomStream): Boolean {
    val success = random.nextInt(100) < chance
    record(GameEvent.OddsRolled(action, chance, success))
    return success
}

/** What the next shot uses up, or null without a gun in hand and something it fires. */
internal fun GameContent.loadedAmmo(survivor: Survivor): ItemTypeId? =
    survivor.inHand?.let { items.getValue(it).ammo }?.takeIf { ammo -> survivor.pack.any { it.item == ammo } }
