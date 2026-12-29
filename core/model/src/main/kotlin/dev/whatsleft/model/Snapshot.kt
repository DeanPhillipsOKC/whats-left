package dev.whatsleft.model

import kotlinx.serialization.Serializable

/** What a save needs to carry on exactly: replaying later actions also needs the same rolls. */
@Serializable
data class Snapshot(val state: GameState, val random: StreamPositions)
