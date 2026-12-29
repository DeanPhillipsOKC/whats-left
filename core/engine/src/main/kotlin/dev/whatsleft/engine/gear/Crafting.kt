package dev.whatsleft.engine.gear

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Product
import dev.whatsleft.content.Recipe
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.movement.boardUp
import dev.whatsleft.engine.movement.canBeBoarded
import dev.whatsleft.engine.plusStack
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.Lure
import dev.whatsleft.model.Survivor

/** Everything that can be made here from what is in the pack, once for each door it could go on. */
internal fun craftActions(state: GameState, content: GameContent): List<GearAction> {
    val raid = state.raid
    return content.recipes.values.filter { state.survivor.canMake(it) }.flatMap { recipe ->
        when (recipe.makes) {
            is Product.Barricade ->
                raid.building.passages.filter { (it.from == raid.room || it.to == raid.room) && it.canBeBoarded() }
                    .map { GearAction.Craft(recipe.id, it.id) }
            is Product.Lure, is Product.Item -> listOf(GearAction.Craft(recipe.id, door = null))
        }
    }
}

internal fun Survivor.canMake(recipe: Recipe): Boolean =
    recipe.uses.all { part -> pack.any { it.item == part.item && it.count >= part.count } } &&
        (recipe.tools.isEmpty() || pack.any { it.item in recipe.tools })

/** Done at once, before the turns it takes have passed, like using an item. */
internal fun Draft.craft(action: GearAction.Craft, content: GameContent) {
    val recipe = content.recipes.getValue(action.recipe)
    for (part in recipe.uses) repeat(part.count) { takeOneFromPack(part.item) }
    record(GearEvent.Crafted(recipe.id, raid.room, action.door))
    when (val made = recipe.makes) {
        is Product.Barricade -> boardUp(checkNotNull(action.door), made.holdsBlows)
        is Product.Lure -> {
            val from = state.turn + recipe.turns + made.goesOffAfterTurns
            changeRaid { it.copy(lures = it.lures + Lure(it.room, made.noise, from, from + made.lastsTurns)) }
        }
        is Product.Item -> changeSurvivor { it.copy(pack = it.pack.plusStack(ItemStack(made.item, 1))) }
    }
}
