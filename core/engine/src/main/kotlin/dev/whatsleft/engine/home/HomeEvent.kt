package dev.whatsleft.engine.home

import dev.whatsleft.model.BackgroundId
import dev.whatsleft.model.BookId
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.JobId
import dev.whatsleft.model.SkillId
import dev.whatsleft.model.SurvivorId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What happens at home, and to the hours of the day. */
@Serializable
sealed interface HomeEvent : GameEvent {
    /** Somebody else did the work they do every day. What came of it was said just before. */
    @Serializable
    @SerialName("work_done")
    data class WorkDone(val who: SurvivorId, val job: JobId) : HomeEvent

    @Serializable
    @SerialName("skill_learned")
    data class SkillLearned(val skill: SkillId) : HomeEvent

    /** So much of the day is over. */
    @Serializable
    @SerialName("hours_passed")
    data class HoursPassed(val hours: Int) : HomeEvent

    @Serializable
    @SerialName("day_began")
    data class DayBegan(val day: Int) : HomeEvent

    @Serializable
    @SerialName("home_noise_changed")
    data class HomeNoiseChanged(val from: Int, val to: Int) : HomeEvent

    /**
     * Those who came to the fence while the survivor slept, side by side in the order of the fence. Where there was nothing left
     * to break, they trampled so much [growth] of the garden and [took] something from the stash.
     */
    @Serializable
    @SerialName("night_visit")
    data class NightVisit(val sides: List<SideVisit>, val growth: Int = 0, val took: List<ItemStack> = emptyList()) : HomeEvent

    /** One more sitting. The book is [finished] or not. */
    @Serializable
    @SerialName("book_read")
    data class BookRead(val book: BookId, val finished: Boolean) : HomeEvent

    @Serializable
    @SerialName("garden_grew")
    data class GardenGrew(val to: Int) : HomeEvent

    @Serializable
    @SerialName("garden_harvested")
    data class GardenHarvested(val stack: ItemStack) : HomeEvent

    @Serializable
    @SerialName("meal_cooked")
    data class MealCooked(val item: ItemTypeId) : HomeEvent

    /** Paid for work, or got out of something. */
    @Serializable
    @SerialName("scrap_changed")
    data class ScrapChanged(val by: Int) : HomeEvent

    @Serializable
    @SerialName("weapon_improved")
    data class WeaponImproved(val item: ItemTypeId) : HomeEvent

    @Serializable
    @SerialName("item_made")
    data class ItemMade(val item: ItemTypeId) : HomeEvent

    /** On every side, as far as there was room for them. */
    @Serializable
    @SerialName("fence_built")
    data class FenceBuilt(val boards: Int) : HomeEvent

    /** Something for the home came with the survivor and has its place now, or was built there. */
    @Serializable
    @SerialName("thing_added")
    data class ThingAdded(val item: ItemTypeId) : HomeEvent

    /** All boards are gone, and so is the newest thing. */
    @Serializable
    @SerialName("home_damaged")
    data class HomeDamaged(val lost: ItemTypeId?) : HomeEvent

    @Serializable
    @SerialName("moved_in")
    data class MovedIn(val name: String) : HomeEvent

    /** Left for dead yesterday, and alive. Somebody brought them, or they came back with nothing. */
    @Serializable
    @SerialName("woke_up")
    data class WokeUp(val who: SurvivorId, val by: String?) : HomeEvent

    /** You are dead, and from now on you are them. */
    @Serializable
    @SerialName("goes_on")
    data class GoesOn(val who: SurvivorId) : HomeEvent

    /** From now on it is known what they were. */
    @Serializable
    @SerialName("settled")
    data class Settled(val who: SurvivorId, val background: BackgroundId) : HomeEvent
}

/** So many of the [dead] stood at this [side], and broke so many [boards]. It was [open] when there were fewer boards than dead. */
@Serializable
data class SideVisit(val side: FenceSide, val dead: Int, val boards: Int) {
    val open: Boolean get() = boards < dead
}
