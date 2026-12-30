package dev.whatsleft.engine.goal

import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.Pace
import dev.whatsleft.model.SurvivorId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Something that is too far away to do it now. */
@Serializable
sealed interface GoalAction : GameAction {
    val who: SurvivorId

    /**
     * On the way to do [what]. In a fight that is as close as they get in this turn, and then they are asked again. Without one
     * they walk all the way and do it. Whoever is [guarded] keeps an action to guard with, if somebody would bite them where they get to.
     */
    @Serializable
    @SerialName("go_for")
    data class GoFor(override val who: SurvivorId, val what: GameAction, val pace: Pace = Pace.WALK, val guarded: Boolean = false) : GoalAction

    /** They have changed their mind. It takes no time. */
    @Serializable
    @SerialName("give_up")
    data class GiveUp(override val who: SurvivorId) : GoalAction
}

/** Nothing happens on the way to something that isn't an event of the walk or of what is done there. */
@Serializable
sealed interface GoalEvent : GameEvent {
    /** It is done or gone, or they did something else. */
    @Serializable
    @SerialName("goal_dropped")
    data class Dropped(val who: SurvivorId) : GoalEvent
}
