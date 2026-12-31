package dev.whatsleft.engine.raid

import dev.whatsleft.model.Arrival
import dev.whatsleft.model.DoorState
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.SearchCare
import dev.whatsleft.model.Noise
import dev.whatsleft.model.Sound
import dev.whatsleft.model.SurvivorId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What happens in a building. */
@Serializable
sealed interface RaidEvent : GameEvent {
    /** The clock moves to [turn]. Everything up to the next one of these happened on it. What comes before the first happened at once. */
    @Serializable
    @SerialName("turn_passed")
    data class TurnPassed(val turn: Int) : RaidEvent

    @Serializable
    @SerialName("room_seen")
    data class RoomSeen(val room: RoomId) : RaidEvent

    @Serializable
    @SerialName("room_searched")
    data class RoomSearched(val room: RoomId, val care: SearchCare, val who: SurvivorId? = null) : RaidEvent

    @Serializable
    @SerialName("prize_opened")
    data class PrizeOpened(val room: RoomId) : RaidEvent

    @Serializable
    @SerialName("feature_used")
    data class FeatureUsed(val room: RoomId) : RaidEvent

    /** Rings on every turn until somebody stops it. */
    @Serializable
    @SerialName("alarm_rang")
    data class AlarmRang(val room: RoomId) : RaidEvent

    /** Everybody in this [room] dies. */
    @Serializable
    @SerialName("room_burned")
    data class RoomBurned(val room: RoomId) : RaidEvent

    @Serializable
    @SerialName("item_found")
    data class ItemFound(val room: RoomId, val found: ItemStack, val who: SurvivorId? = null) : RaidEvent

    /** The survivor saw this but had no room for it, so it lies on the floor of the room. */
    @Serializable
    @SerialName("item_left_behind")
    data class ItemLeftBehind(val room: RoomId, val left: ItemStack, val who: SurvivorId? = null) : RaidEvent

    @Serializable
    @SerialName("door_changed")
    data class DoorChanged(val door: PassageId, val to: DoorState) : RaidEvent

    @Serializable
    @SerialName("boards_taken_down")
    data class BoardsTakenDown(val door: PassageId) : RaidEvent

    /** Now the dead have to break it. */
    @Serializable
    @SerialName("door_shut")
    data class DoorShut(val door: PassageId) : RaidEvent

    /** One of the dead struck the door or its boards, which can take [left] more. At 0 the way is open, and the door is broken. */
    @Serializable
    @SerialName("boards_struck")
    data class BoardsStruck(val door: PassageId, val by: EnemyId, val left: Int) : RaidEvent

    @Serializable
    @SerialName("lure_went_off")
    data class LureWentOff(val room: RoomId) : RaidEvent

    @Serializable
    @SerialName("window_broken")
    data class WindowBroken(val window: PassageId) : RaidEvent

    /** Somebody did something that can be heard. The building hears it at the end of the turn. */
    @Serializable
    @SerialName("noise_made")
    data class NoiseMade(val who: SurvivorId, val noise: Int, val what: Sound) : RaidEvent

    @Serializable
    @SerialName("noise_changed")
    data class NoiseChanged(val from: Int, val to: Int) : RaidEvent

    /** Noise rose past one of the thresholds in the content files, and [by] is what was heard. */
    @Serializable
    @SerialName("noise_threshold_crossed")
    data class NoiseThresholdCrossed(val threshold: Int, val by: Noise? = null) : RaidEvent

    /** Noise or time has drawn the dead, who will reach an exit later. */
    @Serializable
    @SerialName("arrival_expected")
    data class ArrivalExpected(val arrival: Arrival) : RaidEvent

    @Serializable
    @SerialName("arrival_reached")
    data class ArrivalReached(val arrival: Arrival) : RaidEvent

    @Serializable
    @SerialName("survivor_died")
    data class SurvivorDied(val survivor: SurvivorId, val room: RoomId) : RaidEvent

    /** Left for dead, and still alive. Whoever was with them and stands brings them home, [by] name. */
    @Serializable
    @SerialName("survivor_fell")
    data class SurvivorFell(val survivor: SurvivorId, val room: RoomId, val by: String?) : RaidEvent

    @Serializable
    @SerialName("survivor_left")
    data class SurvivorLeft(val through: PassageId) : RaidEvent
}
