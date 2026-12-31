package dev.whatsleft.engine

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemType
import dev.whatsleft.model.BackgroundId
import dev.whatsleft.model.BookId
import dev.whatsleft.model.Features
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.JobId
import dev.whatsleft.model.MoveId
import dev.whatsleft.model.SkillId
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.SurvivorId
import dev.whatsleft.model.Task
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The format of a home that has to outlive every update. What is unknown is passed over, and what is missing gets its default. */
val SaveJson: Json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    encodeDefaults = true
}

/**
 * What one part of the game keeps on the phone, under its own [name]. It is not the state itself but a [form] of plain names
 * and numbers. A field is never taken out or given another meaning. When that can't be helped, [version] goes up, and
 * [renewed] turns the old one into the new one.
 */
internal abstract class Piece<S>(val name: String, private val version: Int, private val form: KSerializer<S>) {
    abstract fun write(state: GameState): S

    /** The [state] with what was [saved] in it. What the content no longer knows is left out. */
    abstract fun read(saved: S, state: GameState, content: GameContent): GameState

    /** For a home from before this piece. In [state], everything is as it is on the first day in a new home. */
    open fun begin(state: GameState): GameState = state

    /** One version later than [version]. */
    protected open fun renewed(old: JsonObject, version: Int): JsonObject = old

    fun toJson(state: GameState) = JsonObject(mapOf(VERSION to JsonPrimitive(version)) + SaveJson.encodeToJsonElement(form, write(state)).jsonObject)

    fun open(json: JsonObject, state: GameState, content: GameContent): GameState {
        val since = json[VERSION]?.jsonPrimitive?.int ?: 1
        require(since in 1..version) { "$name has version $since, and this game knows up to $version" }
        return read(SaveJson.decodeFromJsonElement(form, (since..<version).fold(json, ::renewed)), state, content)
    }

    private companion object {
        const val VERSION = "version"
    }
}

internal fun piecesOf(parts: List<Part<*>>): List<Piece<*>> = (listOf(PeoplePiece) + parts.flatMap { it.saved }).also { all ->
    require(all.distinctBy { it.name }.size == all.size) { "Two pieces of the save have the same name" }
}

/** Everything that lasts, in one piece for each part. The building somebody is in is not in here. */
fun saveGame(state: GameState): JsonObject = saveGame(state, PARTS)

/** The game in [saved]. It starts as the [beginning], the first day of a new home, and each piece puts in what is its own. */
fun openGame(saved: JsonObject, beginning: GameState, content: GameContent): GameState = openGame(saved, beginning, content, PARTS)

internal fun saveGame(state: GameState, parts: List<Part<*>>) = JsonObject(piecesOf(parts).associate { it.name to it.toJson(state) })

internal fun openGame(saved: JsonObject, beginning: GameState, content: GameContent, parts: List<Part<*>>): GameState =
    piecesOf(parts).fold(beginning) { state, piece -> saved[piece.name]?.let { piece.open(it.jsonObject, state, content) } ?: piece.begin(state) }

/** Everybody who lives here belongs to no part, because every part has something to do with them. */
private object PeoplePiece : Piece<SavedPeople>("people", version = 1, SavedPeople.serializer()) {
    override fun write(state: GameState) = SavedPeople(state.turn, state.you.value, state.people.values.map(::SavedPerson))

    override fun read(saved: SavedPeople, state: GameState, content: GameContent): GameState {
        val people = saved.everybody.map { it.open(content) }
        return state.copy(turn = saved.turn, people = people.associateBy { it.id }, you = SurvivorId(saved.you))
    }
}

@Serializable
private data class SavedPeople(val turn: Int = 0, val you: Int = 1, val everybody: List<SavedPerson>)

@Serializable
private data class SavedPerson(
    val id: Int = 1,
    /** The first name there is, when it is missing. */
    val name: String? = null,
    /** As much as they can have, when it is missing. At 0 they are dead, until somebody else moves in. */
    val health: Int? = null,
    val energy: Int? = null,
    val pack: Map<String, Int> = emptyMap(),
    val inHand: String? = null,
    val worn: List<String> = emptyList(),
    val skills: List<String> = emptyList(),
    val honed: Map<String, Int> = emptyMap(),
    val prizes: Int = 0,
    val read: Map<String, Int> = emptyMap(),
    val movedIn: Int = 1,
    val task: SavedTask? = null,
    val practice: Map<String, Int> = emptyMap(),
    /** Before there was anything to learn, everybody knew the technique of what they had in hand. */
    val techniques: List<String>? = null,
    val untried: List<String> = emptyList(),
    /** Without one they look the way their name always looks. */
    val features: Features? = null,
    /** Before there were any, nobody had one. Then it is chosen once. */
    val background: String? = null,
    val falls: Int = 0,
    val wounds: Int = 0,
    val healsIn: Int = 0,
) {
    constructor(person: Survivor) : this(
        person.id.value, person.name, person.health, person.energy, person.pack.counts(), person.inHand?.value, person.worn.map { it.value },
        person.skills.map { it.value }, person.honed.mapKeys { it.key.value }, person.prizes, person.read.mapKeys { it.key.value }, person.movedIn,
        person.task?.let { SavedTask(it.job.value, it.on?.value) }, person.practice.mapKeys { it.key.value }, person.techniques.map { it.value }, person.untried.map { it.value }, person.features, person.background?.value,
        person.falls, person.wounds, person.healsIn,
    )

    fun open(content: GameContent): Survivor {
        fun has(item: String?, what: (ItemType) -> Boolean) = item?.let { content.items[ItemTypeId(it)] }?.takeIf { it.id.value in pack && what(it) }?.id
        val known = (techniques ?: listOfNotNull(inHand?.let { content.items[ItemTypeId(it)]?.move?.value })).map(::MoveId).filter { it in content.moves }.distinct()
        val person = Survivor(
            SurvivorId(id), name ?: content.rules.home.names.first().name, health = 0, energy = 0, content.rules.survivor.stats, content.known(pack), has(inHand) { it.attack != null },
            worn.mapNotNull { item -> has(item) { it.wear != null || it.armor != null } }.toSet(),
            skills.map(::SkillId).filter { it in content.skills }, honed.mapKeys { ItemTypeId(it.key) }.filter { (item, times) -> item in content.items && times > 0 }, prizes,
            read.mapKeys { BookId(it.key) }.filterKeys { id -> content.rules.home.books.any { it.id == id } }, movedIn,
            task?.let { Task(JobId(it.job), it.on?.let(::ItemTypeId)) }?.takeIf { it.job in content.jobs && (it.on == null || it.on in content.items) },
            // Somebody may need fewer than they already have, since the content changed.
            practice.mapKeys { ItemTypeId(it.key) }.filter { (item, times) -> times > 0 && content.items[item]?.move?.let { it !in known } == true }.mapValues { minOf(it.value, content.rules.fight.learnsAfter - 1) }.filterValues { it > 0 },
            known, untried.map(::MoveId).filter { it in known }.toSet(), features, background?.let(::BackgroundId)?.takeIf { it in content.backgrounds },
            falls.coerceAtLeast(0), wounds.coerceAtLeast(0), healsIn.coerceIn(0, content.rules.falls.nights),
        )
        // The most that anybody can have depends on what they have learned.
        val most = content.limitsOf(person)
        return person.copy(health = (health ?: most.health).coerceIn(0, most.health), energy = (energy ?: most.energy).coerceIn(0, most.energy))
    }
}

@Serializable
private data class SavedTask(val job: String, val on: String? = null)

internal fun List<ItemStack>.counts(): Map<String, Int> = groupBy { it.item.value }.mapValues { (_, same) -> same.sumOf { it.count } }

/** What is still there of these [items], each with how many there are. */
internal fun GameContent.known(items: Map<String, Int>): List<ItemStack> =
    items.filter { (item, count) -> ItemTypeId(item) in this.items && count > 0 }.map { (item, count) -> ItemStack(ItemTypeId(item), count) }
