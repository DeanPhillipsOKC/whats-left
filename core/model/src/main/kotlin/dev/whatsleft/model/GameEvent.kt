package dev.whatsleft.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Something an action caused. Events are added to the log and never changed. */
@Serializable
sealed interface GameEvent {
    /** The clock moves to [turn]. Everything up to the next one of these happened on it. What comes before the first happened at once. */
    @Serializable
    @SerialName("turn_passed")
    data class TurnPassed(val turn: Int) : GameEvent

    @Serializable
    @SerialName("survivor_moved")
    data class SurvivorMoved(val from: RoomId, val to: RoomId, val through: PassageId) : GameEvent

    @Serializable
    @SerialName("room_seen")
    data class RoomSeen(val room: RoomId) : GameEvent

    @Serializable
    @SerialName("room_searched")
    data class RoomSearched(val room: RoomId, val care: SearchCare) : GameEvent

    @Serializable
    @SerialName("prize_opened")
    data class PrizeOpened(val room: RoomId) : GameEvent

    @Serializable
    @SerialName("feature_used")
    data class FeatureUsed(val room: RoomId) : GameEvent

    /** Rings on every turn until somebody stops it. */
    @Serializable
    @SerialName("alarm_rang")
    data class AlarmRang(val room: RoomId) : GameEvent

    /** Everybody in this [room] dies. */
    @Serializable
    @SerialName("room_burned")
    data class RoomBurned(val room: RoomId) : GameEvent

    /** Let out of a cell, and awake. */
    @Serializable
    @SerialName("enemy_freed")
    data class EnemyFreed(val enemy: EnemyId, val kind: EnemyKind, val room: RoomId) : GameEvent

    @Serializable
    @SerialName("item_found")
    data class ItemFound(val room: RoomId, val found: ItemStack) : GameEvent

    /** The survivor saw this but had no room for it, so it lies on the floor of the room. */
    @Serializable
    @SerialName("item_left_behind")
    data class ItemLeftBehind(val room: RoomId, val left: ItemStack) : GameEvent

    @Serializable
    @SerialName("item_dropped")
    data class ItemDropped(val room: RoomId, val item: ItemTypeId) : GameEvent

    /** Picked up from the floor, where it was already seen. It was found or left behind before that. */
    @Serializable
    @SerialName("item_taken")
    data class ItemTaken(val room: RoomId, val item: ItemTypeId) : GameEvent

    @Serializable
    @SerialName("door_changed")
    data class DoorChanged(val door: PassageId, val to: DoorState) : GameEvent

    /** The parts are gone, each with an [ItemUsed] of its own. */
    @Serializable
    @SerialName("crafted")
    data class Crafted(val recipe: RecipeId, val room: RoomId, val door: PassageId?) : GameEvent

    @Serializable
    @SerialName("boards_taken_down")
    data class BoardsTakenDown(val door: PassageId) : GameEvent

    /** Somebody was shoved out by it, and now it holds. */
    @Serializable
    @SerialName("door_shut")
    data class DoorShut(val door: PassageId) : GameEvent

    /** One of the dead struck the door or its boards, which can take [left] more. At 0 the way is open, and the door is broken. */
    @Serializable
    @SerialName("boards_struck")
    data class BoardsStruck(val door: PassageId, val by: EnemyId, val left: Int) : GameEvent

    @Serializable
    @SerialName("lure_went_off")
    data class LureWentOff(val room: RoomId) : GameEvent

    @Serializable
    @SerialName("window_broken")
    data class WindowBroken(val window: PassageId) : GameEvent

    @Serializable
    @SerialName("noise_changed")
    data class NoiseChanged(val from: Int, val to: Int) : GameEvent

    /** Noise rose past one of the thresholds in the content files. */
    @Serializable
    @SerialName("noise_threshold_crossed")
    data class NoiseThresholdCrossed(val threshold: Int) : GameEvent

    /** Noise or time has drawn the dead, who will reach an exit later. */
    @Serializable
    @SerialName("arrival_expected")
    data class ArrivalExpected(val arrival: Arrival) : GameEvent

    @Serializable
    @SerialName("arrival_reached")
    data class ArrivalReached(val arrival: Arrival) : GameEvent

    /** They were here, and found nobody. */
    @Serializable
    @SerialName("arrival_passed")
    data class ArrivalPassed(val arrival: Arrival) : GameEvent

    @Serializable
    @SerialName("enemy_appeared")
    data class EnemyAppeared(val enemy: EnemyId, val kind: EnemyKind, val room: RoomId, val through: PassageId) : GameEvent

    @Serializable
    @SerialName("enemy_woke")
    data class EnemyWoke(val enemy: EnemyId) : GameEvent

    @Serializable
    @SerialName("enemy_moved")
    data class EnemyMoved(val enemy: EnemyId, val from: RoomId, val to: RoomId, val through: PassageId) : GameEvent

    /** The survivor tried [action], shown at [chance] percent. */
    @Serializable
    @SerialName("odds_rolled")
    data class OddsRolled(val action: GameAction, val chance: Int, val success: Boolean) : GameEvent

    /** What an item or sleep gave back, after the limits. */
    @Serializable
    @SerialName("survivor_restored")
    data class SurvivorRestored(val health: Int, val energy: Int) : GameEvent

    /** Fired or otherwise gone from the pack. */
    @Serializable
    @SerialName("item_used")
    data class ItemUsed(val item: ItemTypeId) : GameEvent

    /** Now the weapon in hand, by choice or because the hands were empty when it was found. */
    @Serializable
    @SerialName("item_held")
    data class ItemHeld(val item: ItemTypeId) : GameEvent

    @Serializable
    @SerialName("item_worn")
    data class ItemWorn(val item: ItemTypeId) : GameEvent

    @Serializable
    @SerialName("item_taken_off")
    data class ItemTakenOff(val item: ItemTypeId) : GameEvent

    @Serializable
    @SerialName("enemy_staggered")
    data class EnemyStaggered(val enemy: EnemyId) : GameEvent

    @Serializable
    @SerialName("enemy_recovered")
    data class EnemyRecovered(val enemy: EnemyId) : GameEvent

    @Serializable
    @SerialName("enemy_hurt")
    data class EnemyHurt(val enemy: EnemyId, val damage: Int) : GameEvent

    @Serializable
    @SerialName("enemy_died")
    data class EnemyDied(val enemy: EnemyId) : GameEvent

    /** A screamer saw the survivor on this turn. */
    @Serializable
    @SerialName("enemy_screamed")
    data class EnemyScreamed(val enemy: EnemyId) : GameEvent

    /** It was killed up close. The harm it does follows as [SurvivorHurt]. */
    @Serializable
    @SerialName("enemy_burst")
    data class EnemyBurst(val enemy: EnemyId) : GameEvent

    @Serializable
    @SerialName("survivor_hurt")
    data class SurvivorHurt(val by: EnemyId, val damage: Int, /** What armor took off it. */ val blocked: Int = 0) : GameEvent

    @Serializable
    @SerialName("enemy_missed")
    data class EnemyMissed(val by: EnemyId) : GameEvent

    /** The survivor sneaked in on it. If not [caught], it saw them coming. */
    @Serializable
    @SerialName("sneaked_up_on")
    data class SneakedUpOn(val enemy: EnemyId, val caught: Boolean) : GameEvent

    @Serializable
    @SerialName("skill_learned")
    data class SkillLearned(val skill: SkillId) : GameEvent

    @Serializable
    @SerialName("survivor_died")
    data class SurvivorDied(val survivor: SurvivorId, val room: RoomId) : GameEvent

    @Serializable
    @SerialName("survivor_left")
    data class SurvivorLeft(val through: PassageId) : GameEvent

    /** Rooms, passages and enemies in later events are those of this building. */
    @Serializable
    @SerialName("building_entered")
    data class BuildingEntered(val building: BuildingId) : GameEvent

    /** So much of the day is over. */
    @Serializable
    @SerialName("hours_passed")
    data class HoursPassed(val hours: Int) : GameEvent

    @Serializable
    @SerialName("day_began")
    data class DayBegan(val day: Int) : GameEvent

    @Serializable
    @SerialName("home_noise_changed")
    data class HomeNoiseChanged(val from: Int, val to: Int) : GameEvent

    /** Those who came to the fence while the survivor slept. The first [boards] of them took a board each, and the others [gotIn]. */
    @Serializable
    @SerialName("night_visit")
    data class NightVisit(val boards: Int, val gotIn: Int) : GameEvent

    /** One more sitting. The book is [finished] or not. */
    @Serializable
    @SerialName("book_read")
    data class BookRead(val book: BookId, val finished: Boolean) : GameEvent

    @Serializable
    @SerialName("garden_grew")
    data class GardenGrew(val to: Int) : GameEvent

    @Serializable
    @SerialName("garden_harvested")
    data class GardenHarvested(val stack: ItemStack) : GameEvent

    @Serializable
    @SerialName("meal_cooked")
    data class MealCooked(val item: ItemTypeId) : GameEvent

    /** Paid for work, or got out of something. */
    @Serializable
    @SerialName("scrap_changed")
    data class ScrapChanged(val by: Int) : GameEvent

    @Serializable
    @SerialName("weapon_improved")
    data class WeaponImproved(val item: ItemTypeId) : GameEvent

    @Serializable
    @SerialName("item_made")
    data class ItemMade(val item: ItemTypeId) : GameEvent

    /** On every side, as far as there was room for them. */
    @Serializable
    @SerialName("fence_built")
    data class FenceBuilt(val boards: Int) : GameEvent

    /** Something for the home came with the survivor and has its place now, or was built there. */
    @Serializable
    @SerialName("thing_added")
    data class ThingAdded(val item: ItemTypeId) : GameEvent

    @Serializable
    @SerialName("intruder_struck")
    data class IntruderStruck(val damage: Int, val died: Boolean) : GameEvent

    /** By the dead who are in the yard. */
    @Serializable
    @SerialName("hurt_at_home")
    data class HurtAtHome(val damage: Int) : GameEvent

    /** So many are on their way. */
    @Serializable
    @SerialName("herd_came")
    data class HerdCame(val dead: Int) : GameEvent

    /** The last board of a side is gone. */
    @Serializable
    @SerialName("side_down")
    data class SideDown(val side: FenceSide) : GameEvent

    /** They broke so many boards in one turn. */
    @Serializable
    @SerialName("boards_broken")
    data class BoardsBroken(val boards: Int) : GameEvent

    @Serializable
    @SerialName("side_nailed")
    data class SideNailed(val side: FenceSide, val boards: Int) : GameEvent

    @Serializable
    @SerialName("side_cleared")
    data class SideCleared(val side: FenceSide, val dead: Int) : GameEvent

    @Serializable
    @SerialName("side_lured")
    data class SideLured(val side: FenceSide) : GameEvent

    /** At dawn, and one of them had this on. */
    @Serializable
    @SerialName("herd_left")
    data class HerdLeft(val left: ItemTypeId) : GameEvent

    /** All boards are gone, and so is the newest thing. */
    @Serializable
    @SerialName("home_damaged")
    data class HomeDamaged(val lost: ItemTypeId?) : GameEvent

    @Serializable
    @SerialName("home_lost")
    data object HomeLost : GameEvent

    @Serializable
    @SerialName("moved_in")
    data class MovedIn(val name: String) : GameEvent

    @Serializable
    @SerialName("item_put_away")
    data class ItemPutAway(val stack: ItemStack) : GameEvent

    @Serializable
    @SerialName("item_taken_along")
    data class ItemTakenAlong(val item: ItemTypeId) : GameEvent

    /** What [toll] took: [energy] first, and [health] for whatever was missing. */
    @Serializable
    @SerialName("energy_spent")
    data class EnergySpent(val energy: Int, val health: Int, val toll: Toll) : GameEvent
}

/** What the survivor pays energy for. */
@Serializable
enum class Toll {
    /** Something the player chose to do. */
    @SerialName("deed") DEED,

    /** The time in a building. */
    @SerialName("clock") CLOCK,

    /** A night without anything to eat. */
    @SerialName("night") NIGHT,
}
