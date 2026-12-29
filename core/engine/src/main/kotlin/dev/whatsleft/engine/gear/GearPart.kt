package dev.whatsleft.engine.gear

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.Moment
import dev.whatsleft.engine.Part
import dev.whatsleft.engine.Turn
import dev.whatsleft.engine.jsonFor
import dev.whatsleft.model.GameState

/** What somebody carries, holds, wears, makes on the way, and keeps in the stash. */
internal object GearPart : Part<GearAction>(GearAction::class) {
    override val written = jsonFor<GearAction, GearEvent>()

    override fun offers(moment: Moment, state: GameState, content: GameContent): List<GearAction> = when (moment) {
        Moment.HOME -> itemActions(state, content) + holdActions(state, content) + wearActions(state, content) + stashActions(state, content)
        Moment.RAID -> itemActions(state, content) + holdActions(state, content) + wearActions(state, content) + carryActions(state, content) + craftActions(state, content)
        Moment.FIGHT -> holdActions(state, content)
        Moment.OVER -> emptyList()
    }

    override fun cost(action: GearAction, state: GameState, content: GameContent): ActionCost {
        val costs = content.rules.actions
        val usual = when (action) {
            is GearAction.UseItem -> checkNotNull(content.items.getValue(action.item).use).let { ActionCost(it.turns, it.noise) }
            is GearAction.HoldItem -> costs.hold
            is GearAction.WearItem -> costs.wear
            is GearAction.TakeOffItem -> costs.takeOff
            is GearAction.DropItem -> costs.drop
            is GearAction.TakeItem -> costs.take
            is GearAction.Craft -> content.recipes.getValue(action.recipe).let { ActionCost(it.turns, it.noise) }
            is GearAction.PutAway, is GearAction.TakeAlong -> error("$action is only possible at home")
        }
        return content.quietened(usual, state.survivor)
    }

    override fun Draft.perform(action: GearAction, turn: Turn) {
        val content = turn.content
        when (action) {
            is GearAction.UseItem -> useItem(action, content)
            is GearAction.HoldItem -> hold(action.item)
            is GearAction.WearItem -> wear(action.item, content)
            is GearAction.TakeOffItem -> takeOff(action.item)
            is GearAction.DropItem -> drop(action.item)
            is GearAction.TakeItem -> take(action.item, content)
            is GearAction.Craft -> craft(action, content)
            is GearAction.PutAway -> putAway(action)
            is GearAction.TakeAlong -> takeAlong(action, content)
        }
    }
}
