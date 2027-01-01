package dev.whatsleft.app.raid

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.GameJson
import dev.whatsleft.engine.SaveJson
import dev.whatsleft.model.Door as BuildingDoor
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.model.Snapshot
import dev.whatsleft.worldgen.RaidGenerator
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The moment at the door of a building. Everything after it can be played again from the actions. */
@Serializable
data class Door(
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

/** What to write for this moment: a whole one at a door, and otherwise only the [action] that led here. */
internal fun RaidGame.lineAfter(action: GameAction?): String =
    door?.let { GameJson.encodeToString(it) } ?: GameJson.encodeToString(Done(action, mark))

/**
 * The game as it was when the last of these [lines] was written. An update can change what an action leads to. Then the
 * building starts over. It is null when there are no lines, and when even the door can't be opened any more.
 */
internal fun resume(lines: List<String>, content: GameContent): RaidGame? {
    val first = lines.firstOrNull() ?: return null
    // One from before there was a town was in a building that isn't there any more, so it doesn't open.
    val door = unlessChanged { RaidGame.at(SaveJson.decodeFromString<Door>(first).also { it.requireKnown(content) }, content) } ?: return null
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
    val raid = state.raid
    val rooms = raid.building.rooms
    val keys = raid.building.passages.filterIsInstance<BuildingDoor>().mapNotNull { it.key }
    require(raid.building.type in content.buildings)
    require(content.skills.keys.containsAll(state.survivor.skills))
    require(content.rooms.keys.containsAll(rooms.map { it.type }))
    require(content.items.keys.containsAll((rooms.flatMap { it.loot + it.floor } + raid.meeting?.person?.pack.orEmpty() + raid.building.prize.holds + state.survivor.pack + state.home.stash).map { it.item } + keys + tally.found.keys))
}

/** An older version may have saved anything at all: unknown fields, items that are gone, or impossible values. */
internal fun <T> unlessChanged(read: () -> T): T? = try {
    read()
} catch (_: RuntimeException) {
    null
}
