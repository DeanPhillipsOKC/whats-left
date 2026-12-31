package dev.whatsleft.engine.home

import dev.whatsleft.model.BackgroundId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.JobId
import dev.whatsleft.model.SkillId
import dev.whatsleft.model.SurvivorId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What can be done at home. */
@Serializable
sealed interface HomeAction : GameAction {
    /** Until the next morning. */
    @Serializable
    @SerialName("sleep")
    data object Sleep : HomeAction

    /** Does a [job], [on] something when there is a choice: a weapon, or something to eat. What there is to do is in the content. */
    @Serializable
    @SerialName("work")
    data class Work(val job: JobId, val on: ItemTypeId? = null) : HomeAction

    /** A stranger finds the home after a death. */
    @Serializable
    @SerialName("move_in")
    data object MoveIn : HomeAction

    /** Says what you were before all this. It can be done once. */
    @Serializable
    @SerialName("settle")
    data class Settle(val background: BackgroundId) : HomeAction

    /** Gets better at something after a prize. */
    @Serializable
    @SerialName("learn")
    data class Learn(val skill: SkillId) : HomeAction

    /** The morning after a fall. */
    @Serializable
    @SerialName("wake_up")
    data object WakeUp : HomeAction

    /** After a death, somebody who lives here goes on. */
    @Serializable
    @SerialName("go_on_as")
    data class GoOnAs(val who: SurvivorId) : HomeAction

    /** How many falls in a row anybody gets through from now on. */
    @Serializable
    @SerialName("allow_falls")
    data class AllowFalls(val survives: Int) : HomeAction
}
