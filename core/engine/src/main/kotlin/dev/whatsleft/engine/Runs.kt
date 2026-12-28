package dev.whatsleft.engine

import dev.whatsleft.content.GameContent
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.NextBuildings
import dev.whatsleft.model.Survivor

/** What can be learned comes before where to go. After that there is time to eat, to see to wounds and to sleep. */
internal fun runActions(state: GameState, content: GameContent): List<GameAction> =
    lessons(state, content).map(GameAction::Learn).ifEmpty {
        state.run.ahead.map { GameAction.GoOn(it.building.id) } + sleepActions(state, content) + itemActions(state, content)
    }

/** Once before each building, and only while it does more good than harm. */
private fun sleepActions(state: GameState, content: GameContent): List<GameAction> {
    val survivor = state.survivor
    val price = content.priceOf(GameAction.Sleep, survivor)
    val rested = (survivor.health - price.health + content.sleepHealth(survivor)).coerceAtMost(content.limitsOf(survivor).health)
    return if (!state.run.slept && canPay(content.rules.energyCosts.sleep, survivor) && rested > survivor.health) listOf(GameAction.Sleep) else emptyList()
}

internal fun GameContent.sleepHealth(survivor: Survivor): Int = rules.run.sleepHealth + skill(survivor) { sleep }

internal fun Draft.sleep(content: GameContent) {
    changeRun { it.copy(slept = true) }
    restore(content.sleepHealth(state.survivor), energy = 0, content)
}

/** The survivor is carried over, and everything about the last building stays behind. */
internal fun Draft.goOn(action: GameAction.GoOn, buildings: NextBuildings) {
    val next = state.run.ahead.first { it.building.id == action.building }.copy(startedAt = state.turn)
    val left = raid.building.type
    // One that was left behind is no longer the one that turns up later.
    changeSurvivor { it.copy(honed = it.honed.filter { weapon -> it.pack.any { stack -> stack.item == weapon } }.toSet()) }
    changeRaid { next }
    changeRun { it.copy(behind = it.behind + left, slept = false) }
    changeRun { it.copy(ahead = buildings.after(it, place = it.behind.size + 1, next.building.type)) }
    record(GameEvent.BuildingEntered(next.building.id))
}
