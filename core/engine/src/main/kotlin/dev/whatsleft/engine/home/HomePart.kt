package dev.whatsleft.engine.home

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Job
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.Moment
import dev.whatsleft.engine.Part
import dev.whatsleft.engine.Price
import dev.whatsleft.engine.Toll
import dev.whatsleft.engine.Turn
import dev.whatsleft.engine.jsonFor
import dev.whatsleft.model.GameState

/** Living at home: work, sleep, what is learned there, and who moves in. */
internal object HomePart : Part<HomeAction>(HomeAction::class) {
    override val written = jsonFor<HomeAction, HomeEvent>()

    override fun offers(moment: Moment, state: GameState, content: GameContent): List<HomeAction> = when (moment) {
        Moment.HOME -> lessons(state, content).map(HomeAction::Learn) + HomeAction.Sleep + choreActions(state, content)
        // Only a stranger can move in, or nobody when there is nothing left to live in.
        Moment.OVER -> if (state.home.isBare()) emptyList() else listOf(HomeAction.MoveIn)
        Moment.RAID, Moment.FIGHT -> emptyList()
    }

    override fun job(action: HomeAction, state: GameState, content: GameContent): Job = content.jobOf(state, action)

    /** Everybody has to be able to sleep, so a night leaves the last health alone. */
    override fun price(action: HomeAction, state: GameState, content: GameContent): Price =
        if (action is HomeAction.Sleep) content.nightPrice(state.survivor) else super.price(action, state, content)

    override fun toll(action: HomeAction): Toll = if (action is HomeAction.Sleep) Toll.NIGHT else Toll.DEED

    override fun Draft.perform(action: HomeAction, turn: Turn) = when (action) {
        is HomeAction.Sleep -> sleep(turn.content, turn.neighborhood)
        is HomeAction.MoveIn -> moveIn(turn.content, turn.neighborhood)
        is HomeAction.Learn -> learn(action, turn.content)
        else -> doChore(action, turn.content)
    }
}
