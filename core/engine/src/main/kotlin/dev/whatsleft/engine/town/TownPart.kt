package dev.whatsleft.engine.town

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.Moment
import dev.whatsleft.engine.Part
import dev.whatsleft.engine.Turn
import dev.whatsleft.engine.jsonFor
import dev.whatsleft.model.GameState

/** The way between home and the buildings. */
internal object TownPart : Part<TownAction>(TownAction::class) {
    override val written = jsonFor<TownAction, TownEvent>()
    override val saved = listOf(TownPiece)

    override fun offers(moment: Moment, state: GameState, content: GameContent): List<TownAction> = if (moment == Moment.HOME || moment == Moment.OUTSIDE) outActions(state, content) else emptyList()

    override fun Draft.perform(action: TownAction, turn: Turn) = when (action) {
        is TownAction.GoOut -> goOut(action, turn.content, turn.neighborhood, turn.random.combat)
        is TownAction.GoHome -> goHome(turn.content)
    }
}
