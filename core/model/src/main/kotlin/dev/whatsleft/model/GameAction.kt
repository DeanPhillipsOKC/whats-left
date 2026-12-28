package dev.whatsleft.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Something the player chose. The saved list of these replays the game. */
@Serializable
sealed interface GameAction {
    @Serializable
    @SerialName("move")
    data class Move(val through: PassageId, val pace: Pace) : GameAction

    @Serializable
    @SerialName("search")
    data class Search(val care: SearchCare) : GameAction

    /** Takes everything out of the prize of this building. */
    @Serializable
    @SerialName("open_prize")
    data object OpenPrize : GameAction

    /** Keeps still in a room that was searched, so that the noise dies down sooner. */
    @Serializable
    @SerialName("lie_low")
    data object LieLow : GameAction

    /** Uses what only this kind of building has. */
    @Serializable
    @SerialName("use_feature")
    data object UseFeature : GameAction

    @Serializable
    @SerialName("unlock_door")
    data class UnlockDoor(val door: PassageId) : GameAction

    @Serializable
    @SerialName("force_door")
    data class ForceDoor(val door: PassageId) : GameAction

    @Serializable
    @SerialName("break_window")
    data class BreakWindow(val window: PassageId) : GameAction

    /** Gets out of the building through a passage to the street. */
    @Serializable
    @SerialName("leave")
    data class Leave(val through: PassageId) : GameAction

    /** One that is [sure] always hits as hard as it can, and takes more energy. */
    @Serializable
    @SerialName("strike")
    data class Strike(val enemy: EnemyId, val sure: Boolean = false) : GameAction

    /** Pushes it out by the door [through] and shuts that behind it, or only off balance when that is null. */
    @Serializable
    @SerialName("shove")
    data class Shove(val enemy: EnemyId, val through: PassageId? = null) : GameAction

    @Serializable
    @SerialName("shoot")
    data class Shoot(val enemy: EnemyId) : GameAction

    @Serializable
    @SerialName("slip_past")
    data class SlipPast(val through: PassageId) : GameAction

    /** Gets past everything in the way for certain, at a price in energy. */
    @Serializable
    @SerialName("sprint_past")
    data class SprintPast(val through: PassageId) : GameAction

    /** Eats, drinks or applies one from the pack, or at home from the stash. */
    @Serializable
    @SerialName("use_item")
    data class UseItem(val item: ItemTypeId) : GameAction

    /** Takes a weapon from the pack in hand, in place of the one there now. */
    @Serializable
    @SerialName("hold_item")
    data class HoldItem(val item: ItemTypeId) : GameAction

    @Serializable
    @SerialName("wear_item")
    data class WearItem(val item: ItemTypeId) : GameAction

    /** Only for armor, because nothing else worn has a drawback. */
    @Serializable
    @SerialName("take_off")
    data class TakeOffItem(val item: ItemTypeId) : GameAction

    /** Puts one from the pack on the floor of this room. Also takes it out of hand or off if it was the last one. */
    @Serializable
    @SerialName("drop_item")
    data class DropItem(val item: ItemTypeId) : GameAction

    /** Puts one from the floor of this room in the pack. */
    @Serializable
    @SerialName("take_item")
    data class TakeItem(val item: ItemTypeId) : GameAction

    /** Makes something from the pack. [door] is what it goes on, and null for what is made in the room itself. */
    @Serializable
    @SerialName("craft")
    data class Craft(val recipe: RecipeId, val door: PassageId?) : GameAction

    /** Also opens a door again that was only shut. */
    @Serializable
    @SerialName("take_down_boards")
    data class TakeDownBoards(val door: PassageId) : GameAction

    /** Until the next morning. */
    @Serializable
    @SerialName("sleep")
    data object Sleep : GameAction

    /** A rest that doesn't last until the morning. */
    @Serializable
    @SerialName("nap")
    data object Nap : GameAction

    @Serializable
    @SerialName("read")
    data class Read(val book: BookId) : GameAction

    /** Helps the garden to grow, by hand or with the pump. */
    @Serializable
    @SerialName("tend")
    data class Tend(val way: Way) : GameAction

    @Serializable
    @SerialName("harvest")
    data object Harvest : GameAction

    /** A hot meal, on the best stove there is. */
    @Serializable
    @SerialName("cook")
    data class Cook(val item: ItemTypeId) : GameAction

    /** Turns something into scrap. */
    @Serializable
    @SerialName("break_up")
    data class BreakUp(val item: ItemTypeId) : GameAction

    @Serializable
    @SerialName("build_bench")
    data class BuildBench(val way: Way) : GameAction

    /** Makes a weapon hit harder. */
    @Serializable
    @SerialName("improve")
    data class Improve(val item: ItemTypeId, val way: Way) : GameAction

    /** Makes something new at the bench. */
    @Serializable
    @SerialName("make")
    data class Make(val item: ItemTypeId, val way: Way) : GameAction

    /** Puts boards on every side of the fence. */
    @Serializable
    @SerialName("fortify")
    data class Fortify(val way: Way) : GameAction

    /** Waits for the herd, in the evening of its day. */
    @Serializable
    @SerialName("face_herd")
    data object FaceHerd : GameAction

    /** Goes to one side of the fence, and does this there. */
    @Serializable
    @SerialName("hold_fence")
    data class HoldFence(val side: FenceSide, val how: Hold) : GameAction

    /** Out at the back door, while the herd takes the home. */
    @Serializable
    @SerialName("flee")
    data object Flee : GameAction

    /** A stranger finds the home after a death. */
    @Serializable
    @SerialName("move_in")
    data object MoveIn : GameAction

    /** Against the dead at home. */
    @Serializable
    @SerialName("defend")
    data class Defend(val how: Defense) : GameAction

    /** Takes the road to one of today's places, and goes in. */
    @Serializable
    @SerialName("go_out")
    data class GoOut(val to: BuildingId) : GameAction

    /** Puts all of it from the pack in the stash. */
    @Serializable
    @SerialName("put_away")
    data class PutAway(val item: ItemTypeId) : GameAction

    /** Puts one from the stash in the pack. */
    @Serializable
    @SerialName("take_along")
    data class TakeAlong(val item: ItemTypeId) : GameAction

    /** Gets better at something after a prize. */
    @Serializable
    @SerialName("learn")
    data class Learn(val skill: SkillId) : GameAction
}

/** The two ways to work at home. */
@Serializable
enum class Way {
    @SerialName("quiet") QUIET,
    @SerialName("loud") LOUD,
}

@Serializable
enum class Defense {
    @SerialName("strike") STRIKE,
    @SerialName("breathe") BREATHE,
}

@Serializable
enum class Pace {
    @SerialName("sneak") SNEAK,
    @SerialName("walk") WALK,
}

@Serializable
enum class SearchCare {
    @SerialName("careful") CAREFUL,
    @SerialName("fast") FAST,
}

/** What can be done at a side of the fence. */
@Serializable
enum class Hold {
    @SerialName("strike") STRIKE,
    /** Scrap, nailed over the holes. */
    @SerialName("nail") NAIL,
    @SerialName("breathe") BREATHE,
    /** A whole stack of boards. */
    @SerialName("boards") BOARDS,
    /** Something that blows up. */
    @SerialName("tank") TANK,
    @SerialName("lure") LURE,
}
