package dev.whatsleft.engine.raid

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.Moment
import dev.whatsleft.engine.Part
import dev.whatsleft.engine.Price
import dev.whatsleft.engine.Turn
import dev.whatsleft.engine.combat.of
import dev.whatsleft.engine.combat.sneakUp
import dev.whatsleft.engine.combat.surpriseChance
import dev.whatsleft.engine.gear.moving
import dev.whatsleft.engine.gear.quietened
import dev.whatsleft.engine.jsonFor
import dev.whatsleft.engine.movement.breakWindow
import dev.whatsleft.engine.movement.forceDoor
import dev.whatsleft.engine.movement.hasKeyTo
import dev.whatsleft.engine.movement.leave
import dev.whatsleft.engine.movement.move
import dev.whatsleft.engine.movement.movementActions
import dev.whatsleft.engine.movement.takeDownBoards
import dev.whatsleft.engine.movement.unlockDoor
import dev.whatsleft.engine.passage
import dev.whatsleft.engine.priceOf
import dev.whatsleft.engine.skill
import dev.whatsleft.model.Door
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Pace
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.SearchCare

/** Going through a building: doors, rooms, what is in them, and the noise. */
internal object RaidPart : Part<RaidAction>(RaidAction::class) {
    override val written = jsonFor<RaidAction, RaidEvent>()

    override fun offers(moment: Moment, state: GameState, content: GameContent): List<RaidAction> =
        if (moment == Moment.RAID) movementActions(state, content) + searchActions(state) + lieLowActions(state) + prizeActions(state) + featureActions(state, content) else emptyList()

    override fun cost(action: RaidAction, state: GameState, content: GameContent): ActionCost {
        val costs = content.rules.actions
        val survivor = state.survivor
        return when (action) {
            is RaidAction.Move -> content.moving(if (action.pace == Pace.SNEAK) costs.sneak else costs.walk, survivor)
            is RaidAction.Leave -> content.moving(costs.leave, survivor)
            is RaidAction.Search -> {
                val quicker = if (action.care == SearchCare.CAREFUL) content.skill(survivor) { quickerSearch } else 0
                content.quietened(costs.of(action.care).let { ActionCost((it.turns - quicker).coerceAtLeast(1), it.noise) }, survivor)
            }
            is RaidAction.OpenPrize -> content.quietened(content.forcedPrize(state.raid) ?: costs.openPrize, survivor)
            is RaidAction.LieLow -> content.lyingLow(state)
            is RaidAction.UseFeature -> content.featureCost(state)
            is RaidAction.UnlockDoor -> content.quietened(if (state.hasKeyTo(state.raid.passage(action.door) as Door)) costs.unlockDoor else costs.pickLock, survivor)
            is RaidAction.ForceDoor -> content.quietened(costs.forceDoor, survivor)
            is RaidAction.BreakWindow -> content.quietened(costs.breakWindow, survivor)
            is RaidAction.TakeDownBoards -> content.quietened(if ((state.raid.passage(action.door) as Door).shut) costs.openDoor else costs.takeDownBoards, survivor)
        }
    }

    override fun price(action: RaidAction, state: GameState, content: GameContent): Price =
        priceOf(if (action is RaidAction.ForceDoor) content.rules.energyCosts.forceDoor else 0, state.survivor)

    override fun through(action: RaidAction): PassageId? = when (action) {
        is RaidAction.Move -> action.through
        is RaidAction.Leave -> action.through
        else -> null
    }

    override fun Draft.perform(action: RaidAction, turn: Turn) {
        val content = turn.content
        when (action) {
            is RaidAction.Move -> {
                val chance = surpriseChance(action, state, content)
                move(action, content.rules)
                if (chance != null) sneakUp(chance, content, turn.random.combat)
            }
            is RaidAction.Leave -> leave(action, content.rules)
            is RaidAction.Search -> search(action, content, turn.random.loot)
            is RaidAction.OpenPrize -> openPrize(content)
            // All it does is let the time pass.
            is RaidAction.LieLow -> Unit
            is RaidAction.UseFeature -> useFeature(content)
            is RaidAction.UnlockDoor -> unlockDoor(action)
            is RaidAction.ForceDoor -> forceDoor(action)
            is RaidAction.BreakWindow -> breakWindow(action)
            is RaidAction.TakeDownBoards -> takeDownBoards(action)
        }
    }
}
