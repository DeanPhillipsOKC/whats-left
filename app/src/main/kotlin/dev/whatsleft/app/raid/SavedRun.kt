package dev.whatsleft.app.raid

import dev.whatsleft.content.GameContent
import dev.whatsleft.model.Door as BuildingDoor
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameJson
import dev.whatsleft.model.Snapshot
import kotlinx.serialization.Serializable

/** The moment at the door of a building. Everything after it can be played again from the actions. */
@Serializable
data class Door(
    val seed: Long,
    val best: Int,
    val snapshot: Snapshot,
    val opening: String,
    val rooms: Map<Int, String>,
    val news: List<String>,
    val tally: Tally,
)

/** Something done since the door. A null [action] is going in. [mark] is how the game stood after it. */
@Serializable
data class Done(val action: GameAction?, val mark: String)

private const val BACK_AT_THE_DOOR = "The game has changed since you last played, so you are back at the door."
private const val LOST = "The run you were in could not be opened after a change to the game. This is a new one."

/** What to write for this moment: a whole one at a door, and otherwise only the [action] that led here. */
internal fun RaidGame.lineAfter(action: GameAction?): String =
    door?.let { GameJson.encodeToString(it) } ?: GameJson.encodeToString(Done(action, mark))

/**
 * The game as it was when the last of these [lines] was written, or null when there are none. An update can change what
 * an action leads to. Then the building starts over, and only if even that is impossible does a new run start.
 */
internal fun resume(lines: List<String>, content: GameContent, newRun: () -> RaidGame): RaidGame? {
    val first = lines.firstOrNull() ?: return null
    val door = unlessChanged { RaidGame.at(GameJson.decodeFromString<Door>(first).also { it.requireKnown(content) }, content) } ?: return newRun().saying(LOST)
    val now = unlessChanged {
        lines.drop(1).map { GameJson.decodeFromString<Done>(it) }.fold(door) { game, done ->
            val next = if (done.action == null) game.goIn() else game.after(done.action)
            check(next !== game && next.mark == done.mark) { "This went differently before" }
            next
        }
    }
    return now?.still() ?: door.saying(BACK_AT_THE_DOOR)
}

/** Something that is gone from the content would otherwise only be missed once the survivor gets to it. */
private fun Door.requireKnown(content: GameContent) {
    val state = snapshot.state
    val raids = state.run.ahead + state.raid
    val rooms = raids.flatMap { it.building.rooms }
    val keys = raids.flatMap { it.building.passages }.filterIsInstance<BuildingDoor>().mapNotNull { it.key }
    require(content.buildings.keys.containsAll(raids.map { it.building.type } + state.run.behind))
    require(content.skills.keys.containsAll(state.survivor.skills))
    require(content.rooms.keys.containsAll(rooms.map { it.type }))
    require(content.items.keys.containsAll((rooms.flatMap { it.loot + it.floor } + raids.flatMap { it.building.prize.holds } + state.survivor.pack).map { it.item } + keys + tally.found.keys))
}

/** An older version may have saved anything at all: unknown fields, items that are gone, or impossible values. */
private fun <T> unlessChanged(read: () -> T): T? = try {
    read()
} catch (_: RuntimeException) {
    null
}
