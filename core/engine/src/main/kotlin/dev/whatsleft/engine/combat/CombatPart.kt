package dev.whatsleft.engine.combat

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Span
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.Moment
import dev.whatsleft.engine.Part
import dev.whatsleft.engine.Price
import dev.whatsleft.engine.Turn
import dev.whatsleft.engine.gear.attackWith
import dev.whatsleft.engine.gear.moving
import dev.whatsleft.engine.gear.quietened
import dev.whatsleft.engine.gear.shotAt
import dev.whatsleft.engine.gear.strikeOf
import dev.whatsleft.engine.jsonFor
import dev.whatsleft.engine.priceOf
import dev.whatsleft.model.GameState
import dev.whatsleft.model.PassageId

/** Fighting the dead. Its rules are only used from here, by the raid that asks what the dead do, and by the queries in the engine, so that others can take their place. */
internal object CombatPart : Part<CombatAction>(CombatAction::class) {
    override val written = jsonFor<CombatAction, CombatEvent>()

    override fun offers(moment: Moment, state: GameState, content: GameContent): List<CombatAction> =
        if (moment == Moment.RAID || moment == Moment.FIGHT) combatActions(state, content) else emptyList()

    override fun cost(action: CombatAction, state: GameState, content: GameContent): ActionCost {
        val costs = content.rules.actions
        val survivor = state.survivor
        return when (action) {
            is CombatAction.Strike -> content.strikeOf(survivor).let { ActionCost(it.turns, it.noise) }
            is CombatAction.Shoot -> content.attackWith(survivor.inHand, survivor).let { ActionCost(it.turns, it.noise) }
            is CombatAction.Shove -> content.quietened(costs.shove, survivor)
            is CombatAction.SlipPast -> content.moving(costs.slipPast, survivor)
            is CombatAction.SprintPast -> content.moving(costs.sprintPast, survivor)
        }
    }

    override fun price(action: CombatAction, state: GameState, content: GameContent): Price {
        val costs = content.rules.energyCosts
        val energy = when (action) {
            is CombatAction.Strike -> content.strikeOf(state.survivor).energy + if (action.sure) costs.sureStrike else 0
            is CombatAction.SprintPast -> costs.sprintPast
            is CombatAction.Shove -> costs.shove
            is CombatAction.Shoot, is CombatAction.SlipPast -> 0
        }
        return priceOf(energy, state.survivor)
    }

    override fun chance(action: CombatAction, state: GameState, content: GameContent): Int? = chanceOf(action, state, content)

    override fun damage(action: CombatAction, state: GameState, content: GameContent): Span? = when (action) {
        is CombatAction.Strike -> content.damageOf(action, state)
        is CombatAction.Shoot -> content.shotAt(state.raid.enemy(action.enemy), state.survivor).damage
        else -> null
    }

    override fun through(action: CombatAction): PassageId? = when (action) {
        is CombatAction.SlipPast -> action.through
        is CombatAction.SprintPast -> action.through
        else -> null
    }

    override fun Draft.perform(action: CombatAction, turn: Turn) {
        val content = turn.content
        val random = turn.random.combat
        when (action) {
            is CombatAction.Strike -> strike(action, turn.before, content, random)
            is CombatAction.Shove -> shove(action, content, random)
            is CombatAction.Shoot -> shoot(action, content, random)
            is CombatAction.SlipPast -> slipPast(action, content, random)
            is CombatAction.SprintPast -> sprintPast(action, content.rules)
        }
    }
}
