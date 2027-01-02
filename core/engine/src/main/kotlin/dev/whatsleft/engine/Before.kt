package dev.whatsleft.engine

import dev.whatsleft.content.Background
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.ItemUse
import dev.whatsleft.engine.gear.roomFor
import dev.whatsleft.engine.gear.useAtOnce
import dev.whatsleft.model.BackgroundId
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.Survivor

/** What somebody was before all this, and what they are still good at. */
internal fun GameContent.before(survivor: Survivor): Background? = survivor.background?.let(backgrounds::getValue)

private fun GameContent.goodAt(survivor: Survivor, what: Background.() -> Int): Int = before(survivor)?.what() ?: 0

internal fun GameContent.guardEnergy(survivor: Survivor): Int = (rules.fight.guardEnergy - goodAt(survivor) { guard }).coerceAtLeast(0)

/** How many turns this [survivor] needs beside somebody who is down. */
internal fun GameContent.helpTurns(survivor: Survivor): Int = (rules.company.helpTurns - goodAt(survivor) { helpTurns }).coerceAtLeast(1)

/** So much [scrap] less, down to nothing. */
internal fun GameContent.scrapFor(scrap: Int, survivor: Survivor): Int = (scrap - goodAt(survivor) { this.scrap }).coerceAtLeast(0)

/** What this [item] does for the [survivor] who uses it. */
internal fun GameContent.useBy(survivor: Survivor, item: ItemTypeId): ItemUse {
    val type = items.getValue(item)
    val use = checkNotNull(type.use) { "Nobody can use ${item.value}" }
    return if (ItemTag.FOOD in type.tags) use.copy(energy = use.energy + goodAt(survivor) { meals }) else if (use.health > 0) use.copy(health = use.health + goodAt(survivor) { heals }) else use
}

/** Which one somebody who moves in was. The [number] of them says it, together with the home. */
internal fun GameContent.backgroundOf(number: Int, seed: Long): BackgroundId =
    RandomStream(seed xor RandomStream(BACKGROUNDS + number).nextLong()).let { dice -> backgrounds.keys.toList()[dice.nextInt(backgrounds.size)] }

/** Keeps them apart from everything else that a seed decides. */
private const val BACKGROUNDS = 5_000_000L

/** From now on you were this. What it starts you with goes into the pack, or into the stash when there is no room. */
internal fun Draft.become(id: BackgroundId, content: GameContent) {
    val background = content.backgrounds.getValue(id)
    changeSurvivor { it.copy(background = id, techniques = (it.techniques + listOfNotNull(background.knows)).distinct()) }
    for (part in background.starts) {
        val stack = ItemStack(part.item, part.count)
        if (content.roomFor(state.survivor, part.item) >= part.count) {
            changeSurvivor { it.copy(pack = it.pack.plusStack(stack)) }
            useAtOnce(part.item, content)
        } else changeHome { it.copy(stash = it.stash.plusStack(stack)) }
    }
    changeSurvivor { it.copy(inHand = it.inHand ?: background.inHand?.takeIf { item -> it.pack.any { stack -> stack.item == item } }, practice = it.practice.filterKeys { weapon -> content.items.getValue(weapon).move !in it.techniques }) }
}

/** What the one who lives here now says about who they were. It is always the same. */
fun GameContent.lineOf(survivor: Survivor, state: GameState): String? =
    before(survivor)?.lines?.let { it[RandomStream(state.home.seed xor survivor.id.value.toLong()).nextInt(it.size)] }
