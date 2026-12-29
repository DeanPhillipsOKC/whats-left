package dev.whatsleft.journal

import dev.whatsleft.engine.GameJson
import dev.whatsleft.engine.saveGame
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.Snapshot
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** One line of the journal. The time comes from the app, because the core has no clock. */
@Serializable
sealed interface Entry {
    val at: String
}

/** Where a stretch of play begins: at home with all that is saved of it, or [inside] a building. Everything after it follows from the actions. */
@Serializable
@SerialName("begin")
data class Begin(
    override val at: String,
    /** Which build this is. Only the same one is sure to play it the same way. */
    val build: String,
    val seed: Long,
    val home: JsonObject? = null,
    val inside: Snapshot? = null,
) : Entry

/** Something that was done, and everything there is to know about why. */
@Serializable
@SerialName("move")
data class Move(
    override val at: String,
    val day: Int,
    val hour: Int,
    val turn: Int,
    /** What the player saw before it, in words. */
    val saw: String,
    /** As the button said it. */
    val name: String,
    /** In percent, as the button said it. Null when it always works. */
    val odds: Int? = null,
    /** What the screen said after it. */
    val came: List<String>,
    /** Everything else there was to choose, with the odds. */
    val others: List<String>,
    /** How long the player looked at it first. */
    val seconds: Int,
    val action: GameAction,
    /** The same for the same moment only: how the game stood after it. */
    val mark: String,
) : Entry

fun Entry.toLine(): String = GameJson.encodeToString(Entry.serializer(), this)

/** Null for a line that says something else, was cut off, or is from a game that wrote it another way. */
fun entryOf(line: String): Entry? = if (!line.startsWith("{")) null else try {
    GameJson.decodeFromString(Entry.serializer(), line)
} catch (_: IllegalArgumentException) {
    null
}

/** A stretch that starts at this [moment]. At home, it has what the saved home has. */
fun beginAt(moment: Snapshot, at: String, build: String): Begin = moment.state.run {
    if (isAtHome) Begin(at, build, home.seed, home = saveGame(this)) else Begin(at, build, home.seed, inside = moment)
}
