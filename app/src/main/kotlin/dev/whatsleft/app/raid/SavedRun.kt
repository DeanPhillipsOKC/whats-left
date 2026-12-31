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
    var isOld = false
    val door = unlessChanged {
        // What an older raid says about the dead that is no longer kept is left out.
        val written = SaveJson.decodeFromJsonElement<Door>(withTechniques(withPeople(GameJson.parseToJsonElement(first).jsonObject), content)).also { it.requireKnown(content) }
        isOld = written.snapshot.state.raid.crowd == null
        RaidGame.at(if (isOld) written.withPlaces(content) else written, content)
    } ?: return null
    if (isOld) return door.saying(BACK_AT_THE_DOOR)
    val now = unlessChanged {
        lines.drop(1).map { GameJson.decodeFromString<Done>(it) }.fold(door) { game, done ->
            val next = if (done.action == null) game.goIn() else game.after(done.action)
            check(next !== game && next.mark == done.mark) { "This went differently before" }
            next
        }
    }
    return now?.still() ?: door.saying(BACK_AT_THE_DOOR)
}

/** From before everybody had a place in the building. They get one now, and the rest is as it was when the survivor came to this door. */
private fun Door.withPlaces(content: GameContent): Door {
    val random = RandomStreams(snapshot.random)
    val state = Engine(content, RaidGenerator(content)).withPlaces(snapshot.state, random)
    return copy(snapshot = Snapshot(state, random.positions()))
}

private fun JsonObject.changing(name: String, change: (JsonObject) -> JsonObject) = JsonObject(this + (name to change(getValue(name).jsonObject)))

/** Before there was anything to learn, everybody knew the technique of what they had in hand. */
private fun withTechniques(door: JsonObject, content: GameContent): JsonObject = door.changing("snapshot") { snapshot ->
    snapshot.changing("state") { state ->
        state.changing("people") { people ->
            JsonObject(people.mapValues { (_, person) ->
                val known = person.jsonObject["inHand"]?.jsonPrimitive?.contentOrNull?.let { content.items[ItemTypeId(it)]?.move }
                if ("techniques" in person.jsonObject) person else JsonObject(person.jsonObject + ("techniques" to JsonArray(listOfNotNull(known?.let { JsonPrimitive(it.value) }))))
            })
        }
    }
}

/** Before there were people, the state had one survivor, and a home could have a herd. */
private fun withPeople(door: JsonObject): JsonObject {
    return door.changing("snapshot") { snapshot ->
        snapshot.changing("state") { state ->
            val survivor = state["survivor"]?.jsonObject ?: return@changing state
            val id = survivor.getValue("id")
            val home = state.getValue("home").jsonObject
            val you = JsonObject(survivor + listOfNotNull(home["movedIn"]?.let { "movedIn" to it }))
            JsonObject(state - "survivor" + mapOf("people" to JsonObject(mapOf(id.jsonPrimitive.content to you)), "you" to id, "home" to JsonObject(home - BEFORE_PEOPLE)))
                .changing("raid") { JsonObject(it + ("team" to JsonArray(listOf(id)))) }
        }
    }
}

private val BEFORE_PEOPLE = setOf("movedIn", "herdDay", "herds", "herd", "inYard", "isLost")

/** Something that is gone from the content would otherwise only be missed once the survivor gets to it. */
private fun Door.requireKnown(content: GameContent) {
    val state = snapshot.state
    val raids = state.home.places + state.raid
    val rooms = raids.flatMap { it.building.rooms }
    val keys = raids.flatMap { it.building.passages }.filterIsInstance<BuildingDoor>().mapNotNull { it.key }
    require(content.buildings.keys.containsAll(raids.map { it.building.type }))
    require(content.skills.keys.containsAll(state.survivor.skills))
    require(content.rooms.keys.containsAll(rooms.map { it.type }))
    require(content.items.keys.containsAll((rooms.flatMap { it.loot + it.floor } + raids.flatMap { it.meeting?.person?.pack.orEmpty() } + raids.flatMap { it.building.prize.holds } + state.survivor.pack + state.home.stash).map { it.item } + keys + tally.found.keys))
}

/** An older version may have saved anything at all: unknown fields, items that are gone, or impossible values. */
internal fun <T> unlessChanged(read: () -> T): T? = try {
    read()
} catch (_: RuntimeException) {
    null
}
