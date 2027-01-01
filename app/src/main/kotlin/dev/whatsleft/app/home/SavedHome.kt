package dev.whatsleft.app.home

import dev.whatsleft.app.raid.Tally
import dev.whatsleft.app.raid.unlessChanged
import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.SaveJson
import dev.whatsleft.engine.openGame
import dev.whatsleft.engine.saveGame
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.worldgen.RaidGenerator
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The home as it lies on the phone, apart from any building. It has to outlive every update. Each part of the game writes and
 * reads its own of the [pieces], with a version of its own. One that is missing gets its beginning, so an older home opens in
 * a newer game. [version] is only about what is around the pieces. A home from each version that was ever installed is a
 * file in the tests that must still open.
 */
@Serializable
private data class SavedGame(
    val version: Int = VERSION,
    /** Everything around the home comes from this, so without it there is no home. */
    val seed: Long,
    val pieces: JsonObject,
    val record: SavedRecord = SavedRecord(),
)

/** What the app itself keeps: what happened to this survivor outside. */
@Serializable
private data class SavedRecord(
    val peakNoise: Int = 0,
    val damage: Int = 0,
    val found: Map<String, Int> = emptyMap(),
    val hungry: Boolean = false,
    val met: List<String> = emptyList(),
    val buildings: Int = 0,
    val killed: Int = 0,
)

/** Since 5 there are pieces, since 6 there are techniques, since 7 everybody was something before, since 8 a fall is not the end, and since 9 there is a town. */
private const val VERSION = 9

internal fun HomeGame.saved(): String = SaveJson.encodeToString(SavedGame(seed = state.home.seed, pieces = saveGame(state), record = tally.saved()))

private fun Tally.saved() = SavedRecord(peakNoise, damage, found.mapKeys { (item, _) -> item.value }, hungry, met.map(EnemyKind::name), buildings, killed)

/** The home in this [text], or null when it can't be read. What the game no longer knows is left out, and nothing else is lost. */
internal fun openHome(text: String, content: GameContent): HomeGame? = unlessChanged {
    val json = SaveJson.parseToJsonElement(text).jsonObject
    val version = json["version"]?.jsonPrimitive?.int ?: 1
    require(version in 1..VERSION) { "This home is from a later game" }
    restore(SaveJson.decodeFromJsonElement(SavedGame.serializer(), if (version < 5) inPieces(json) else json), content)
}

private fun restore(saved: SavedGame, content: GameContent): HomeGame {
    val generator = RaidGenerator(content)
    val state = openGame(saved.pieces, generator.startHome(saved.seed), content)
    val tally = saved.record.run {
        Tally(
            peakNoise, damage, found.mapKeys { ItemTypeId(it.key) }.filter { (item, count) -> item in content.items && count > 0 },
            lastHitBy = null, hungry, EnemyKind.entries.filter { it.name in met }.toSet(), buildings = buildings, killed = killed,
        )
    }
    val home = generator.atHome(state.home, state.survivor, state.turn).copy(people = state.people, you = state.you, at = state.at)
    return HomeGame(content, home, tally, if (home.isOutside) emptyList() else listOf("Day ${home.home.day}. Home."))
}

/**
 * Up to version 4 everything was in one piece, with you and your record under `survivor`, and since version 4 `others`. Version
 * 2 brought noise, a garden and a fence. Version 3 had a herd, and what is still said about one is passed over.
 */
private fun inPieces(old: JsonObject): JsonObject {
    val you = old["survivor"]?.jsonObject ?: JsonObject(emptyMap())
    fun JsonObject.only(vararg names: String) = JsonObject(filterKeys { it in names })
    fun person(saved: JsonObject, movedIn: JsonElement?) = buildJsonObject {
        for ((name, value) in saved.only("id", "name", "health", "energy", "pack", "inHand", "worn", "skills", "prizes", "read")) put(name, value)
        // A weapon was in here once for each time it was worked on.
        saved["honed"]?.let { honed -> put("honed", JsonObject(honed.jsonArray.groupingBy { it.jsonPrimitive.content }.eachCount().mapValues { JsonPrimitive(it.value) })) }
        (saved["movedIn"] ?: movedIn)?.let { put("movedIn", it) }
    }
    val everybody = listOf(person(you, old["movedIn"])) + old["others"]?.jsonArray.orEmpty().map { person(it.jsonObject, movedIn = null) }
    return buildJsonObject {
        old["seed"]?.let { put("seed", it) }
        put("pieces", buildJsonObject {
            put("people", buildJsonObject {
                you["turns"]?.let { put("turn", it) }
                you["id"]?.let { put("you", it) }
                put("everybody", JsonArray(everybody))
            })
            put("home", old.only("day", "hour", "stash", "noise", "garden", "things", "boards", "former", "loudRaids"))
            put("town", old.only("danger", "searched"))
        })
        put("record", you.only("peakNoise", "damage", "found", "hungry", "met"))
    }
}
