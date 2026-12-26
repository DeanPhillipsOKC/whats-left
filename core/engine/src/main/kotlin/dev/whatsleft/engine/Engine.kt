package dev.whatsleft.engine

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.combat.EnemyMove
import dev.whatsleft.engine.combat.chanceOf
import dev.whatsleft.engine.combat.combatActions
import dev.whatsleft.engine.combat.enemiesInTheWay
import dev.whatsleft.engine.combat.nextMove
import dev.whatsleft.engine.combat.shoot
import dev.whatsleft.engine.combat.shove
import dev.whatsleft.engine.combat.slipPast
import dev.whatsleft.engine.combat.strike
import dev.whatsleft.engine.movement.breakWindow
import dev.whatsleft.engine.movement.forceDoor
import dev.whatsleft.engine.movement.leave
import dev.whatsleft.engine.movement.move
import dev.whatsleft.engine.movement.movementActions
import dev.whatsleft.engine.movement.unlockDoor
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStreams

/** What one action led to. [events] are in the order they happened. */
data class Step(val state: GameState, val events: List<GameEvent>)

/** The rules of the game, using the numbers in [content]. It holds no state of its own. */
class Engine(private val content: GameContent) {
    /** Everything the survivor can do now. Empty once the raid is over. */
    fun legalActions(state: GameState): List<GameAction> = when {
        state.raid.status != RaidStatus.ACTIVE -> emptyList()
        state.raid.enemiesInTheWay().isNotEmpty() -> combatActions(state, content)
        else -> movementActions(state, content.rules) + searchActions(state) + combatActions(state, content)
    }

    /** The chance of a legal [action] working, as a percentage. Null means it always works. */
    fun chance(state: GameState, action: GameAction): Int? {
        require(action in legalActions(state)) { "$action is not possible now" }
        return chanceOf(action, state, content)
    }

    /**
     * What each enemy does next if the survivor stays in this room. It covers every enemy,
     * so a screen has to leave out the ones the survivor cannot see.
     */
    fun nextMoves(state: GameState): Map<EnemyId, EnemyMove> =
        state.raid.enemies.associate { it.id to nextMove(it, state.raid, content.rules.enemies) }

    /**
     * The only way the game changes. [random] moves as it is drawn from.
     * An action outside [legalActions] throws, and leaves [random] where it was.
     */
    fun reduce(state: GameState, action: GameAction, random: RandomStreams): Step {
        require(action in legalActions(state)) { "$action is not possible now" }
        val draft = Draft(state)
        val cost = draft.perform(action, random)
        draft.spend(cost, content.rules, random.combat)
        return Step(draft.state, draft.events)
    }

    private fun Draft.perform(action: GameAction, random: RandomStreams): ActionCost {
        val rules = content.rules
        return when (action) {
            is GameAction.Move -> move(action, rules)
            is GameAction.Search -> search(action, content, random.loot)
            is GameAction.UnlockDoor -> unlockDoor(action, rules)
            is GameAction.ForceDoor -> forceDoor(action, rules)
            is GameAction.BreakWindow -> breakWindow(action, rules)
            is GameAction.Leave -> leave(action, rules)
            is GameAction.Strike -> strike(action, content, random.combat)
            is GameAction.Shove -> shove(action, content, random.combat)
            is GameAction.Shoot -> shoot(action, content, random.combat)
            is GameAction.SlipPast -> slipPast(action, content, random.combat)
        }
    }
}
