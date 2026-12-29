package dev.whatsleft.content

import dev.whatsleft.model.BookId
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.JobId
import dev.whatsleft.model.SkillId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Something to do at home, by you or by anybody else who lives there. */
@Serializable
data class Job(
    val id: JobId,
    /** On its button. */
    val name: String,
    val hours: Int,
    val noise: Int = 0,
    /** Gone once it is done. */
    val uses: List<ItemCount> = emptyList(),
    /** Has to be at home for it, like a workbench. */
    val at: ItemTypeId? = null,
    /** Only somebody who has learned this can do it. */
    val skill: SkillId? = null,
    val easier: Easier? = null,
    val result: Outcome,
)

/** Once this is at home, the job has another [name], and takes these [hours] and makes this [noise]. */
@Serializable
data class Easier(val with: ItemTypeId, val name: String, val hours: Int, val noise: Int = 0)

/** What comes of a job. Each kind has its own rules in the engine, which also know when there is no use for it. */
@Serializable
sealed interface Outcome {
    /** Gives back [health]. */
    @Serializable
    @SerialName("rest")
    data class Rest(val health: Int) : Outcome

    /** One sitting with the [book]. */
    @Serializable
    @SerialName("study")
    data class Study(val book: BookId) : Outcome

    /** The garden is so many [steps] further. */
    @Serializable
    @SerialName("grow")
    data class Grow(val steps: Int) : Outcome

    /** A garden that is ready gives so many of these. */
    @Serializable
    @SerialName("harvest")
    data class Harvest(val item: ItemTypeId, val count: Int) : Outcome

    /** Some food gives back [health], and [energy] more than it does cold. The best stove at home has its own noise. */
    @Serializable
    @SerialName("meal")
    data class Meal(val health: Int, val energy: Int) : Outcome

    /** The home has this [thing] from now on. */
    @Serializable
    @SerialName("build")
    data class Build(val thing: ItemTypeId) : Outcome

    /** A weapon hits harder. */
    @Serializable
    @SerialName("improve")
    data object Improve : Outcome

    /** So many of these go in the stash. */
    @Serializable
    @SerialName("make")
    data class Make(val item: ItemTypeId, val count: Int) : Outcome

    /** So many [boards] go on every side of the fence. */
    @Serializable
    @SerialName("strengthen")
    data class Strengthen(val boards: Int) : Outcome

    /** Something becomes the scrap that is in it. */
    @Serializable
    @SerialName("break_up")
    data object BreakUp : Outcome
}
