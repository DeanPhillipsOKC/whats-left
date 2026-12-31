package dev.whatsleft.engine.home

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.Effort
import dev.whatsleft.engine.Moment
import dev.whatsleft.engine.Part
import dev.whatsleft.engine.Price
import dev.whatsleft.engine.Toll
import dev.whatsleft.engine.Turn
import dev.whatsleft.engine.become
import dev.whatsleft.engine.jsonFor
import dev.whatsleft.engine.town.lightLeft
import dev.whatsleft.model.GameState

/** Living at home: work, sleep, what is learned there, and who moves in. */
internal object HomePart : Part<HomeAction>(HomeAction::class) {
    override val written = jsonFor<HomeAction, HomeEvent>()
    override val saved = listOf(HomePiece)

    override fun offers(moment: Moment, state: GameState, content: GameContent): List<HomeAction> = when (moment) {
        Moment.HOME -> (if (state.survivor.background == null) content.backgrounds.keys.map(HomeAction::Settle) else emptyList()) + lessons(state, content).map(HomeAction::Learn) + HomeAction.Sleep + workActions(state, content, state.lightLeft(content.rules.day, content.rules.hour))
        // Somebody from here goes on. If nobody is left a stranger moves in, or nobody when there is nothing left to live in.
        Moment.OVER -> heirs(state).map(HomeAction::GoOnAs).ifEmpty { if (state.home.isBare()) emptyList() else listOf(HomeAction.MoveIn) }
        Moment.FALLEN -> listOf(HomeAction.WakeUp)
        Moment.RAID, Moment.FIGHT -> emptyList()
    }

    /** How many falls somebody gets through is chosen in the options, so it isn't one of the things to do at home. */
    override fun allows(action: HomeAction, moment: Moment, state: GameState, content: GameContent): Boolean =
        if (action is HomeAction.AllowFalls) moment == Moment.HOME && content.rules.falls.choices.any { it.survives == action.survives } else super.allows(action, moment, state, content)

    override fun effort(action: HomeAction, state: GameState, content: GameContent): Effort =
        if (action is HomeAction.Work) content.effortOf(action, state) else super.effort(action, state, content)

    /** Everybody has to be able to sleep, so a night leaves the last health alone. */
    override fun price(action: HomeAction, state: GameState, content: GameContent): Price =
        if (action is HomeAction.Sleep) content.nightPrice(state.survivor) else super.price(action, state, content)

    /** A night is paid for by everybody at home, when it is time to eat. */
    override fun toll(action: HomeAction): Toll? = if (action is HomeAction.Sleep) null else super.toll(action)

    override fun Draft.perform(action: HomeAction, turn: Turn) = when (action) {
        is HomeAction.Sleep -> endDay(turn.content, turn.neighborhood)
        is HomeAction.MoveIn -> moveIn(turn.content, turn.neighborhood)
        is HomeAction.GoOnAs -> goOnAs(action, turn.content, turn.neighborhood)
        is HomeAction.WakeUp -> wakeUp(turn.content, turn.neighborhood)
        is HomeAction.AllowFalls -> changeHome { it.copy(falls = action.survives) }
        is HomeAction.Settle -> {
            become(action.background, turn.content)
            record(HomeEvent.Settled(state.you, action.background))
        }
        is HomeAction.Learn -> learn(action, turn.content)
        is HomeAction.Work -> doWork(action, turn.content)
    }
}
