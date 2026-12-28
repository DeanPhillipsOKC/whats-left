package dev.whatsleft.engine

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemTag
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.NextBuildings
import dev.whatsleft.model.Survivor

/** What can be learned comes before where to go. */
internal fun runActions(state: GameState, content: GameContent): List<GameAction> =
    lessons(state, content).map(GameAction::Learn).ifEmpty { state.run.ahead.map { GameAction.GoOn(it.building.id) } }

/** The food that restores the least stamina goes first, because the rest is worth more during a raid. */
internal fun GameContent.mealOf(survivor: Survivor): ItemTypeId? =
    survivor.pack.map { items.getValue(it.item) }.filter { ItemTag.FOOD in it.tags }
        .minWithOrNull(compareBy({ it.use?.stamina ?: 0 }, { it.id.value }))?.id

internal fun GameContent.mealHealth(survivor: Survivor): Int = rules.run.mealHealth + skill(survivor) { meal }

/** The survivor is carried over, and everything about the last building stays behind. */
internal fun Draft.goOn(action: GameAction.GoOn, content: GameContent, buildings: NextBuildings) {
    eat(content)
    val next = state.run.ahead.first { it.building.id == action.building }.copy(startedAt = state.turn)
    val left = raid.building.type
    // One that was left behind is no longer the one that turns up later.
    changeSurvivor { it.copy(honed = it.honed.filter { weapon -> it.pack.any { stack -> stack.item == weapon } }.toSet()) }
    changeRaid { next }
    changeRun { it.copy(behind = it.behind + left) }
    changeRun { it.copy(ahead = buildings.after(it, place = it.behind.size + 1, next.building.type)) }
    record(GameEvent.BuildingEntered(next.building.id))
}

/** Hunger weakens, but never kills: a run ends in a room. */
private fun Draft.eat(content: GameContent) {
    val rules = content.rules.run
    val meal = content.mealOf(state.survivor)
    if (meal == null) {
        val damage = minOf(rules.hungryDamage, state.survivor.health - 1)
        changeSurvivor { it.copy(health = it.health - damage) }
        return record(GameEvent.SurvivorWentHungry(damage))
    }
    takeOneFromPack(meal)
    restore(content.mealHealth(state.survivor), rules.mealStamina, content)
}
