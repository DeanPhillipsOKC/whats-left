package dev.whatsleft.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Something the player chose. The saved list of these replays the game. Each part of the game has its own. */
interface GameAction

/** Something an action caused. Events are added to the log and never changed. Each part of the game has its own. */
interface GameEvent

/** The two ways to work at home. */
@Serializable
enum class Way {
    @SerialName("quiet") QUIET,
    @SerialName("loud") LOUD,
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
