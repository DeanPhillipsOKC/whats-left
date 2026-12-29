package dev.whatsleft.engine.home

import dev.whatsleft.model.BookId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.SkillId
import dev.whatsleft.model.Way
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What can be done at home. */
@Serializable
sealed interface HomeAction : GameAction {
    /** Until the next morning. */
    @Serializable
    @SerialName("sleep")
    data object Sleep : HomeAction

    /** A rest that doesn't last until the morning. */
    @Serializable
    @SerialName("nap")
    data object Nap : HomeAction

    @Serializable
    @SerialName("read")
    data class Read(val book: BookId) : HomeAction

    /** Helps the garden to grow, by hand or with the pump. */
    @Serializable
    @SerialName("tend")
    data class Tend(val way: Way) : HomeAction

    @Serializable
    @SerialName("harvest")
    data object Harvest : HomeAction

    /** A hot meal, on the best stove there is. */
    @Serializable
    @SerialName("cook")
    data class Cook(val item: ItemTypeId) : HomeAction

    /** Turns something into scrap. */
    @Serializable
    @SerialName("break_up")
    data class BreakUp(val item: ItemTypeId) : HomeAction

    @Serializable
    @SerialName("build_bench")
    data class BuildBench(val way: Way) : HomeAction

    /** Makes a weapon hit harder. */
    @Serializable
    @SerialName("improve")
    data class Improve(val item: ItemTypeId, val way: Way) : HomeAction

    /** Makes something new at the bench. */
    @Serializable
    @SerialName("make")
    data class Make(val item: ItemTypeId, val way: Way) : HomeAction

    /** Puts boards on every side of the fence. */
    @Serializable
    @SerialName("fortify")
    data class Fortify(val way: Way) : HomeAction

    /** A stranger finds the home after a death. */
    @Serializable
    @SerialName("move_in")
    data object MoveIn : HomeAction

    /** Gets better at something after a prize. */
    @Serializable
    @SerialName("learn")
    data class Learn(val skill: SkillId) : HomeAction
}
