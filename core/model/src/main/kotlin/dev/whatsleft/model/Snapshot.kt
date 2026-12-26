package dev.whatsleft.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What a save needs to carry on exactly: replaying later actions also needs the same rolls. */
@Serializable
data class Snapshot(val state: GameState, val random: StreamPositions)

/** The one JSON format for saved games. An unknown or missing field is an error, not a guess. */
val GameJson: Json = Json
