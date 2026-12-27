package dev.whatsleft.content

import dev.whatsleft.model.BuildingTypeId
import dev.whatsleft.model.RoomTypeId
import kotlinx.serialization.Serializable

/** Stands for a door in a clue. Whoever shows the clue puts the door's name there. */
const val DOOR_SLOT = "{door}"

/** Every hand-written text. The game can be played from start to end with only these. */
@Serializable
data class Stories(
    val clues: ClueLines,
    val here: HereLines,
    /** Words that could promise or deny an item, an enemy or an exit, or pass for a clue. */
    val neverSay: List<String>,
    /** Words that would tell how many of the dead there are. */
    val neverSayInClues: List<String>,
    /** For rooms that a building's own story says nothing about. */
    val rooms: Map<RoomTypeId, List<String>>,
    val buildings: List<StoryTemplate>,
)

/** What gives away the dead behind a door. Each line has a [DOOR_SLOT]. */
@Serializable
data class ClueLines(
    /** How often the survivor notices anything, so hearing nothing never proves a room is clear. */
    val percent: Int,
    val awake: List<String>,
    val asleep: List<String>,
)

/** What gives away the dead in the room itself. */
@Serializable
data class HereLines(
    val awake: List<String>,
    val asleep: List<String>,
)

/** Who was in a building and what happened, with the traces it left in some of the rooms. */
@Serializable
data class StoryTemplate(
    val id: String,
    val building: BuildingTypeId,
    val opening: String,
    val rooms: Map<RoomTypeId, List<String>>,
)
