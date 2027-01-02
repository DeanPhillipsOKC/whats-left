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
import dev.whatsleft.engine.raid.of
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Stats
import dev.whatsleft.model.Survivor

/** Every other weapon in the pack. */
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

/** What was in hand goes in the pack, or stays here when there is no room for it. */
internal fun Draft.change(item: ItemTypeId, content: GameContent) {
    val left = content.leftFor(state.survivor, item)
    if (content.items.getValue(item).attack != null) hold(item) else wear(item, content)
    left?.let(::leave)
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

/** It goes in the pack, or stays here when there is no room for it. */
internal fun Draft.undress(item: ItemTypeId, content: GameContent) {
    val left = content.leftWithout(state.survivor, item)
    takeOff(item)
    left?.let(::leave)
}

internal fun GameContent.armorOf(survivor: Survivor): Armor? = survivor.worn.firstNotNullOfOrNull { items.getValue(it).armor }

/** The survivor's own stats, everything worn and everything learned. */
internal fun GameContent.statsOf(survivor: Survivor): Stats =
    survivor.worn.mapNotNull { items.getValue(it).wear }.fold(survivor.stats, Stats::plus).let { survivor.skills.map { id -> skills.getValue(id).stats }.fold(it, Stats::plus) }

/** Attacking with [weapon], or bare hands for null, with stats counted in. Strength does nothing for a bullet. */
internal fun GameContent.attackWith(weapon: ItemTypeId?, survivor: Survivor): AttackRules {
    val item = weapon?.let(items::getValue)
    val attack = if (item == null) rules.fight.strikeUnarmed else checkNotNull(item.attack) { "$weapon is no weapon" }
    return adjusted(attack, weapon, survivor)
}

/** The same [attack] by this [survivor]. One that takes no health still takes none. */
internal fun GameContent.adjusted(attack: AttackRules, weapon: ItemTypeId?, survivor: Survivor): AttackRules {
    val item = weapon?.let(items::getValue)
    val stats = statsOf(survivor)
    val usual = rules.survivor.stats
    val stronger = if (item != null && ItemTag.GUN in item.tags) 0 else stats.strength - usual.strength
    val honed = survivor.honed[weapon]?.let { it * buildings.values.firstNotNullOf { type -> type.feature as? Bench }.moreDamage } ?: 0
    return attack.copy(
        noise = quietened(attack.noise, survivor),
        chance = (attack.chance + aimOf(survivor)).coerceIn(1, 100),
        hits = if (attack.hits == 0) 0 else (attack.hits + stronger * rules.stats.damagePerStrength + honed).coerceAtLeast(1),
    )
}

/** What it adds to every chance. */
internal fun GameContent.aimOf(survivor: Survivor): Int = (statsOf(survivor).aim - rules.survivor.stats.aim) * rules.stats.chancePerAim

/** A gun in hand is no better than a fist to strike with, and neither is a weapon that takes more than the survivor has left to give. */
internal fun GameContent.weaponFor(survivor: Survivor): ItemTypeId? =
    survivor.inHand?.takeIf { ItemTag.MELEE in items.getValue(it).tags && !isTooHeavy(it, survivor) }

internal fun GameContent.strikeOf(survivor: Survivor): AttackRules = attackWith(weaponFor(survivor), survivor)

/** Striking with it would take the last health. */
internal fun GameContent.isTooHeavy(weapon: ItemTypeId, survivor: Survivor): Boolean =
    !canPay(items.getValue(weapon).attack?.energy ?: 0, survivor)

internal fun GameContent.quietened(cost: ActionCost, survivor: Survivor): ActionCost =
    cost.copy(noise = quietened(cost.noise, survivor))

/** Rounded to the nearest whole number. */
private fun GameContent.quietened(noise: Int, survivor: Survivor): Int {
    val points = statsOf(survivor).stealth - rules.survivor.stats.stealth
    val percent = (100 - points * rules.stats.quieterPercentPerStealth).coerceAtLeast(0)
    return (noise * percent + 50) / 100
}

/** What the next shot uses up, or null without a gun in hand and something it fires. */
internal fun GameContent.loadedAmmo(survivor: Survivor, rounds: Int = 1): ItemTypeId? =
    survivor.inHand?.let { items.getValue(it).ammo }?.takeIf { ammo -> survivor.pack.any { it.item == ammo && it.count >= rounds } }
