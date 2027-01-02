package dev.whatsleft.engine.gear

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.Moment
import dev.whatsleft.engine.Part
import dev.whatsleft.engine.Turn
import dev.whatsleft.engine.jsonFor
import dev.whatsleft.model.GameState

/** What somebody carries, holds, wears, and keeps in the stash. */
internal object GearPart : Part<GearAction>(GearAction::class) {
    override val written = jsonFor<GearAction, GearEvent>()

    override fun offers(moment: Moment, state: GameState, content: GameContent): List<GearAction> =
        if (moment == Moment.HOME) itemActions(state, content) + holdActions(state, content) + wearActions(state, content) + stashActions(state, content) else emptyList()

    override fun Draft.perform(action: GearAction, turn: Turn) {
        val content = turn.content
        when (action) {
            is GearAction.UseItem -> useItem(action, content)
            is GearAction.HoldItem -> change(action.item, content)
            is GearAction.WearItem -> change(action.item, content)
            is GearAction.TakeOffItem -> undress(action.item, content)
            is GearAction.PutAway -> putAway(action)
            is GearAction.TakeAlong -> takeAlong(action, content)
        }
    }
}
