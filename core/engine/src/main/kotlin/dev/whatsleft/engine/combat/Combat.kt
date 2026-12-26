package dev.whatsleft.engine.combat

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.AttackRules
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemTag
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.movement.goThrough
import dev.whatsleft.engine.movement.isOpen
import dev.whatsleft.engine.passage
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.Survivor

/** Everything aimed at the dead in the survivor's room, and every way past them. */
internal fun combatActions(state: GameState, content: GameContent): List<GameAction> {
    val raid = state.raid
    val inTheWay = raid.enemiesInTheWay()
    val canShove = state.survivor.stamina >= content.rules.staminaCosts.shove
    val canShoot = content.loadedAmmo(state.survivor) != null
    return buildList {
        for (enemy in raid.enemies.filter { it.room == raid.room }) {
            add(GameAction.Strike(enemy.id))
            if (canShove && enemy in inTheWay) add(GameAction.Shove(enemy.id))
            if (canShoot) add(GameAction.Shoot(enemy.id))
        }
        raid.building.passages
            .filter { (it.from == raid.room || it.to == raid.room) && it.isOpen() }
            .filter { inTheWay.isNotEmpty() || (it.to == null && state.isContested(it.id)) }
            .forEach { add(GameAction.SlipPast(it.id)) }
    }
}

/** The chance of [action] working, as a percentage, or null when it always works. */
internal fun chanceOf(action: GameAction, state: GameState, content: GameContent): Int? {
    val combat = content.rules.combat
    return when (action) {
        is GameAction.Strike -> content.strikeRules(state.survivor).chance
        is GameAction.Shoot -> combat.shoot.chance
        is GameAction.Shove -> combat.shove.chance
        is GameAction.SlipPast -> {
            val outside = if (state.isContested(action.through)) content.rules.noise.swarm.holdEachExit else 0
            val extra = state.raid.enemiesInTheWay().size + outside - 1
            (combat.slipPast.chance - extra * combat.slipPast.lessPerExtraEnemy)
                .coerceIn(combat.slipPast.lowestChance, combat.slipPast.chance)
        }
        is GameAction.Move, is GameAction.Search, is GameAction.UnlockDoor, is GameAction.ForceDoor,
        is GameAction.BreakWindow, is GameAction.Leave,
        -> null
    }
}

internal fun Draft.strike(action: GameAction.Strike, content: GameContent, random: RandomStream): ActionCost {
    attack(action, action.enemy, content.strikeRules(state.survivor), content, random)
    return content.rules.actions.strike
}

internal fun Draft.shoot(action: GameAction.Shoot, content: GameContent, random: RandomStream): ActionCost {
    val ammo = checkNotNull(content.loadedAmmo(state.survivor))
    attack(action, action.enemy, content.rules.combat.shoot, content, random)
    changeSurvivor { survivor ->
        survivor.copy(
            pack = survivor.pack.mapNotNull {
                if (it.item != ammo) it else if (it.count > 1) it.copy(count = it.count - 1) else null
            },
        )
    }
    record(GameEvent.ItemUsed(ammo))
    return content.rules.actions.shoot
}

private fun Draft.attack(
    action: GameAction,
    target: EnemyId,
    attack: AttackRules,
    content: GameContent,
    random: RandomStream,
) {
    if (roll(action, content, random)) {
        val damage = attack.damage.coerceAtMost(raid.enemy(target).health)
        changeEnemy(target) { it.copy(health = it.health - damage) }
        record(GameEvent.EnemyHurt(target, damage))
        if (raid.enemy(target).health == 0) {
            changeRaid { raid -> raid.copy(enemies = raid.enemies.filter { it.id != target }) }
            record(GameEvent.EnemyDied(target))
        }
    }
    // Hit or miss, a sleeper does not sleep through it.
    wakeSleepers { it.id == target }
}

internal fun Draft.shove(action: GameAction.Shove, content: GameContent, random: RandomStream): ActionCost {
    val rules = content.rules
    changeSurvivor { it.copy(stamina = it.stamina - rules.staminaCosts.shove) }
    if (roll(action, content, random)) {
        changeEnemy(action.enemy) { it.copy(staggered = true, waits = rules.combat.shove.staggersTurns) }
        record(GameEvent.EnemyStaggered(action.enemy))
    }
    return rules.actions.shove
}

/** Failing leaves the survivor where they are. At a contested exit, it also lets one of the swarm in. */
internal fun Draft.slipPast(action: GameAction.SlipPast, content: GameContent, random: RandomStream): ActionCost {
    val rules = content.rules
    val exit = action.through
    if (roll(action, content, random)) {
        goThrough(raid.passage(exit), rules)
    } else if (state.isContested(exit)) {
        comeIn(exit, rules, random)
    }
    return rules.actions.slipPast
}

private fun Draft.roll(action: GameAction, content: GameContent, random: RandomStream): Boolean {
    val chance = checkNotNull(chanceOf(action, state, content))
    val success = random.nextInt(100) < chance
    record(GameEvent.OddsRolled(action, chance, success))
    return success
}

private fun GameContent.strikeRules(survivor: Survivor): AttackRules {
    val armed = survivor.pack.any { ItemTag.MELEE in items.getValue(it.item).tags }
    return if (armed) rules.combat.strikeArmed else rules.combat.strikeUnarmed
}

/** What the next shot uses up, or null without a gun and something it fires. */
private fun GameContent.loadedAmmo(survivor: Survivor): ItemTypeId? =
    survivor.pack.mapNotNull { items.getValue(it.item).ammo }.firstOrNull { ammo -> survivor.pack.any { it.item == ammo } }
