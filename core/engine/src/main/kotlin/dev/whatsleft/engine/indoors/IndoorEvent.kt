package dev.whatsleft.engine.indoors

import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.Order
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.Place
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.SurvivorId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What time brings in a building with places. */
@Serializable
sealed interface IndoorEvent : GameEvent {
    /** Something that takes more than one turn stops here, and has so many [turnsLeft]. With 0 it was just done. [by] is the one of the dead who caused it. */
    @Serializable
    @SerialName("stopped")
    data class Stopped(val why: Interruption, val by: EnemyId?, val turnsLeft: Int) : IndoorEvent

    /** Whoever searches walked along this [path], if any, and worked on something at the point [what]. What is found there comes right after. */
    @Serializable
    @SerialName("searched_at")
    data class SearchedAt(val who: SurvivorId, val path: List<Place>, val what: Place) : IndoorEvent

    /** One of the dead heard something, or was woken by it. */
    @Serializable
    @SerialName("dead_heard")
    data class DeadHeard(val target: EnemyId) : IndoorEvent

    /** It heard a body fall, and sleeps on, but not for long. */
    @Serializable
    @SerialName("dead_stirred")
    data class DeadStirred(val target: EnemyId) : IndoorEvent

    /** On every turn that it sees somebody. */
    @Serializable
    @SerialName("dead_screamed")
    data class DeadScreamed(val target: EnemyId) : IndoorEvent

    /** Its cell is open, but it is still asleep. */
    @Serializable
    @SerialName("dead_freed")
    data class DeadFreed(val target: EnemyId, val kind: EnemyKind, val at: Place) : IndoorEvent

    /** Something tall in this [room] lies on the floor now. */
    @Serializable
    @SerialName("pulled_over")
    data class PulledOver(val who: SurvivorId, val room: RoomId, val index: Int) : IndoorEvent

    /** [half] of the boards are up now, or all of them. */
    @Serializable
    @SerialName("boards_put_up")
    data class BoardsPutUp(val door: PassageId, val half: Boolean) : IndoorEvent

    @Serializable
    @SerialName("person_left")
    data class PersonLeft(val who: SurvivorId, val through: PassageId) : IndoorEvent

    /** Somebody else is in this room, alive. */
    @Serializable
    @SerialName("person_found")
    data class PersonFound(val name: String, val room: RoomId) : IndoorEvent

    /** From now on they are with you. */
    @Serializable
    @SerialName("person_joined")
    data class PersonJoined(val who: SurvivorId) : IndoorEvent

    /** You shouted this, [to] one of them or to everybody. */
    @Serializable
    @SerialName("shouted")
    data class Shouted(val order: Order, val to: SurvivorId? = null) : IndoorEvent

    @Serializable
    @SerialName("said")
    data class Said(val who: SurvivorId, val line: Line) : IndoorEvent

    /** What they found is yours now. */
    @Serializable
    @SerialName("person_gave")
    data class PersonGave(val who: SurvivorId, val given: List<ItemStack>) : IndoorEvent

    /** Out of the pack that somebody of this [name] lost. */
    @Serializable
    @SerialName("pack_taken")
    data class PackTaken(val who: SurvivorId, val name: String, val taken: List<ItemStack>, val left: List<ItemStack>) : IndoorEvent

    /** Somebody was helped up. */
    @Serializable
    @SerialName("person_stands")
    data class PersonStands(val who: SurvivorId, val at: Place) : IndoorEvent

    /** You left, and they are still in there. Nobody sees them again. */
    @Serializable
    @SerialName("person_lost")
    data class PersonLost(val name: String, val wasDown: Boolean) : IndoorEvent

    @Serializable
    @SerialName("person_left_behind")
    data class PersonLeftBehind(val name: String) : IndoorEvent

    /** From the hayloft, which costs this much health and never the last of it. */
    @Serializable
    @SerialName("person_jumped")
    data class PersonJumped(val who: SurvivorId, val damage: Int) : IndoorEvent

    /** Outside, whoever came along goes their own way. What they found in there is [given] to you. */
    @Serializable
    @SerialName("said_goodbye")
    data class SaidGoodbye(val name: String, val given: List<ItemStack>) : IndoorEvent

    /** One of the dead came in from the street. */
    @Serializable
    @SerialName("dead_came_in")
    data class DeadCameIn(val target: EnemyId, val kind: EnemyKind, val at: Place, val through: PassageId) : IndoorEvent
}

/** Why nobody goes on with what they were doing. */
@Serializable
enum class Interruption {
    /** One of the dead came into view. */
    @SerialName("came_into_view") CAME_INTO_VIEW,

    /** One that was in view already woke up. */
    @SerialName("woke") WOKE,

    /** One that was in view already comes for somebody now. */
    @SerialName("comes") COMES,

    /** One of the dead sees them, although they lie low. */
    @SerialName("found") FOUND,

    @SerialName("hurt") HURT,

    /** One of the dead has hold of somebody. */
    @SerialName("caught") CAUGHT,

    /** There is no way there any more. */
    @SerialName("blocked") BLOCKED,

    /** The way there has become a good deal longer. */
    @SerialName("detour") DETOUR,
}

/** What somebody who is with you calls out. */
@Serializable
enum class Line {
    @SerialName("with_you") WITH_YOU,
    @SerialName("will_look") WILL_LOOK,
    @SerialName("right_here") RIGHT_HERE,
    @SerialName("to_the_door") TO_THE_DOOR,

    /** They won't do that, as hurt as they are. */
    @SerialName("too_hurt") TOO_HURT,

    /** They come back on their own. */
    @SerialName("hurt") HURT,
    @SerialName("too_many") TOO_MANY,
    @SerialName("hands_full") HANDS_FULL,
    @SerialName("all_done") ALL_DONE,
}
