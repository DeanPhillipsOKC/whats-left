package dev.whatsleft.engine.gear

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.Armor
import dev.whatsleft.content.AttackRules
import dev.whatsleft.content.Bench
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.Rules
import dev.whatsleft.content.Span
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.canPay
import dev.whatsleft.engine.combat.of
import dev.whatsleft.engine.raid.of
import dev.whatsleft.model.Enemy
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Stats
import dev.whatsleft.model.Survivor

/** Every other weapon in the pack. Possible in a fight too, at the price of a turn. */
internal fun holdActions(state: GameState, content: GameContent): List<GearAction> =
    state.survivor.pack.map { it.item }
        .filter { content.items.getValue(it).attack != null && it != state.survivor.inHand }
        .map(GearAction::HoldItem)

internal fun wearActions(state: GameState, content: GameContent): List<GearAction> =
    state.survivor.pack.map { it.item }
        .filter { ItemTag.CLOTHING in content.items.getValue(it).tags && it !in state.survivor.worn }
        .map(GearAction::WearItem) +
        state.survivor.worn.filter { content.items.getValue(it).armor != null }.map(GearAction::TakeOffItem)

/** Any weapon beats bare hands, so the first one to come along needs no choice. */
internal fun Draft.fillEmptyHands(content: GameContent) {
    if (state.survivor.inHand != null) return
    state.survivor.pack.firstOrNull { content.items.getValue(it.item).attack != null }?.let { hold(it.item) }
}

internal fun Draft.hold(item: ItemTypeId) {
    changeSurvivor { it.copy(inHand = item) }
    record(GearEvent.ItemHeld(item))
}

/** Armor takes the place of the armor worn before. */
internal fun Draft.wear(item: ItemTypeId, content: GameContent) {
    fun isArmor(id: ItemTypeId) = content.items.getValue(id).armor != null
    if (isArmor(item)) state.survivor.worn.filter(::isArmor).forEach { takeOff(it) }
    changeSurvivor { it.copy(worn = it.worn + item) }
    record(GearEvent.ItemWorn(item))
}

internal fun Draft.takeOff(item: ItemTypeId) {
    changeSurvivor { it.copy(worn = it.worn - item) }
    record(GearEvent.ItemTakenOff(item))
}

internal fun GameContent.armorOf(survivor: Survivor): Armor? = survivor.worn.firstNotNullOfOrNull { items.getValue(it).armor }

/** The survivor's own stats, everything worn and everything learned. */
internal fun GameContent.statsOf(survivor: Survivor): Stats =
    survivor.worn.mapNotNull { items.getValue(it).wear }.fold(survivor.stats, Stats::plus).let { survivor.skills.map { id -> skills.getValue(id).stats }.fold(it, Stats::plus) }

/** Attacking with [weapon], or bare hands for null, with stats counted in. Strength does nothing for a bullet. */
internal fun GameContent.attackWith(weapon: ItemTypeId?, survivor: Survivor): AttackRules {
    val item = weapon?.let(items::getValue)
    val attack = if (item == null) rules.combat.strikeUnarmed else checkNotNull(item.attack) { "$weapon is no weapon" }
    val stats = statsOf(survivor)
    val usual = rules.survivor.stats
    val stronger = if (item != null && ItemTag.GUN in item.tags) 0 else stats.strength - usual.strength
    val honed = survivor.honed[weapon]?.let { it * buildings.values.firstNotNullOf { type -> type.feature as? Bench }.moreDamage } ?: 0
    return attack.copy(
        noise = quietened(attack.noise, survivor),
        chance = (attack.chance + (stats.aim - usual.aim) * rules.stats.chancePerAim).coerceIn(1, 100),
        hits = (attack.hits + stronger * rules.stats.damagePerStrength + honed).coerceAtLeast(1),
        damage = (stronger * rules.stats.damagePerStrength + honed).let { Span((attack.damage.min + it).coerceAtLeast(1), (attack.damage.max + it).coerceAtLeast(1)) },
    )
}

/** A gun in hand is no better than a fist to strike with, and neither is a weapon that takes more than the survivor has left to give. */
internal fun GameContent.weaponFor(survivor: Survivor): ItemTypeId? =
    survivor.inHand?.takeIf { ItemTag.MELEE in items.getValue(it).tags && !isTooHeavy(it, survivor) }

internal fun GameContent.strikeOf(survivor: Survivor): AttackRules = attackWith(weaponFor(survivor), survivor)

/** Striking with it would take the last health. */
internal fun GameContent.isTooHeavy(weapon: ItemTypeId, survivor: Survivor): Boolean =
    !canPay(items.getValue(weapon).attack?.energy ?: 0, survivor)

/** The same, with what it adds that [enemy] does not see it coming. */
internal fun GameContent.strikeAt(enemy: Enemy, survivor: Survivor): AttackRules {
    val strike = strikeOf(survivor)
    if (enemy.awake && !enemy.offGuard) return strike.against(enemy, rules)
    val more = rules.combat.ambush.moreDamage
    return strike.copy(damage = Span(strike.damage.min + more, strike.damage.max + more)).against(enemy, rules)
}

/** A shot at [enemy] with the gun in hand. */
internal fun GameContent.shotAt(enemy: Enemy, survivor: Survivor): AttackRules = attackWith(survivor.inHand, survivor).against(enemy, rules)

/** What is left of it once the armor of the dead has taken its part, which can be nothing. */
private fun AttackRules.against(enemy: Enemy, rules: Rules): AttackRules {
    val blocks = rules.enemies.of(enemy.kind).blocks
    return copy(damage = Span((damage.min - blocks).coerceAtLeast(0), (damage.max - blocks).coerceAtLeast(0)))
}

/** Moving about in armor makes more noise. */
internal fun GameContent.moving(cost: ActionCost, survivor: Survivor): ActionCost =
    quietened(cost.copy(noise = cost.noise + (armorOf(survivor)?.moreNoise ?: 0)), survivor)

internal fun GameContent.quietened(cost: ActionCost, survivor: Survivor): ActionCost =
    cost.copy(noise = quietened(cost.noise, survivor))

/** Rounded to the nearest whole number. */
private fun GameContent.quietened(noise: Int, survivor: Survivor): Int {
    val points = statsOf(survivor).stealth - rules.survivor.stats.stealth
    val percent = (100 - points * rules.stats.quieterPercentPerStealth).coerceAtLeast(0)
    return (noise * percent + 50) / 100
}
