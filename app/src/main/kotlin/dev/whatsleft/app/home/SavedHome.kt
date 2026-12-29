package dev.whatsleft.app.home

import dev.whatsleft.app.raid.Tally
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.ItemType
import dev.whatsleft.engine.Engine
import dev.whatsleft.model.BookId
import dev.whatsleft.model.BuildingId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Home
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.JobId
import dev.whatsleft.model.Life
import dev.whatsleft.model.SkillId
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.SurvivorId
import dev.whatsleft.model.Task
import dev.whatsleft.worldgen.RaidGenerator
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * The home as it lies on the phone, apart from any building. It has to outlive every update, so it is not the game state itself:
 * plain names and numbers, and a value that is missing gets its default. A field is never taken out or given another
 * meaning. When that can't be helped, [version] goes up and [restore] turns the old one into the new one. Each version
 * that was ever installed has a file in the tests that must still open.
 */
@Serializable
internal data class SavedHome(
    val version: Int = VERSION,
    val seed: Long,
    val day: Int = 1,
    val hour: Int = 0,
    val danger: Int = day,
    val stash: Map<String, Int> = emptyMap(),
    /** The day on which each place was searched. */
    val searched: Map<Int, Int> = emptyMap(),
    /** You. */
    val survivor: SavedSurvivor = SavedSurvivor(),
    /** Since version 4: everybody else who lives here. */
    val others: List<SavedSurvivor> = emptyList(),
    /** Since version 2. A garden or a fence that is missing is as it was on the first day. */
    val noise: Int = 0,
    val garden: Int? = null,
    val things: List<String> = emptyList(),
    val boards: Map<String, Int> = emptyMap(),
    /** Since version 3. Up to then there was a herd, and what is still said about one in an older home is passed over: that night is an evening like any other. */
    /** Yours, up to version 3. Since then each has their own. */
    val movedIn: Int = 1,
    val former: List<SavedLife> = emptyList(),
    val loudRaids: Int = 0,
)

@Serializable
internal data class SavedSurvivor(
    val id: Int = 1,
    val name: String = "Mara",
    /** Since version 3 it can be 0, until somebody else moves in. */
    val health: Int = 10,
    val energy: Int = 10,
    val pack: Map<String, Int> = emptyMap(),
    val inHand: String? = null,
    val worn: List<String> = emptyList(),
    val skills: List<String> = emptyList(),
    /** A weapon is in here once for each time it was worked on. */
    val honed: List<String> = emptyList(),
    val prizes: Int = 0,
    val turns: Int = 0,
    val peakNoise: Int = 0,
    val damage: Int = 0,
    val found: Map<String, Int> = emptyMap(),
    val hungry: Boolean = false,
    val met: List<String> = emptyList(),
    val read: Map<String, Int> = emptyMap(),
    val movedIn: Int? = null,
    /** What they do each day, and on what. */
    val job: String? = null,
    val on: String? = null,
)

@Serializable
internal data class SavedLife(val name: String, val days: Int)

private const val VERSION = 4

private val json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    encodeDefaults = true
}

internal fun HomeGame.saved(): String = json.encodeToString(savedHome(state, tally))

private fun savedHome(state: GameState, tally: Tally): SavedHome {
    val home = state.home
    return SavedHome(
        seed = home.seed, day = home.day, hour = home.hour, danger = home.danger,
        stash = home.stash.counts(),
        searched = home.searched.mapKeys { it.key.value },
        survivor = state.survivor.saved(tally, state.turn),
        others = state.people.values.filter { it.id != state.you }.map { it.saved(Tally(), turns = 0) },
        noise = home.noise, garden = home.garden, things = home.things.map(ItemTypeId::value),
        boards = home.boards.mapKeys { it.key.name },
        movedIn = state.survivor.movedIn, former = home.former.map { SavedLife(it.name, it.days) }, loudRaids = home.loudRaids,
    )
}

private fun Survivor.saved(tally: Tally, turns: Int) = SavedSurvivor(
    id.value, name, health, energy, pack.counts(), inHand?.value, worn.map(ItemTypeId::value),
    skills.map(SkillId::value), honed.flatMap { (weapon, times) -> List(times) { weapon.value } }, prizes, turns,
    tally.peakNoise, tally.damage, tally.found.mapKeys { (item, _) -> item.value }, tally.hungry, tally.met.map(EnemyKind::name),
    read.mapKeys { (book, _) -> book.value }, movedIn, task?.job?.value, task?.on?.value,
)

private fun List<ItemStack>.counts() = groupBy { it.item.value }.mapValues { (_, same) -> same.sumOf { it.count } }

/** The home in this [text], or null when it can't be read at all. What the game no longer knows is left out, and nothing else is lost. */
internal fun openHome(text: String, content: GameContent): HomeGame? {
    val saved = try {
        json.decodeFromString<SavedHome>(text)
    } catch (_: SerializationException) {
        return null
    }
    return restore(saved, content)
}

private fun restore(saved: SavedHome, content: GameContent): HomeGame {
    fun known(items: Map<String, Int>) = items.filter { (item, count) -> ItemTypeId(item) in content.items && count > 0 }.map { (item, count) -> ItemStack(ItemTypeId(item), count) }
    val rules = content.rules.home
    val home = Home(
        saved.seed, saved.day.coerceAtLeast(1), saved.hour.coerceAtLeast(0), saved.danger.coerceAtLeast(1),
        known(saved.stash), saved.searched.mapKeys { BuildingId(it.key) }, places = emptyList(),
        saved.noise.coerceIn(0, rules.noise.max), (saved.garden ?: rules.garden.start).coerceIn(0, rules.garden.ready),
        saved.things.map(::ItemTypeId).filter { id -> content.items[id]?.let { ItemTag.HOME in it.tags } == true }.distinct(),
        FenceSide.entries.associateWith { (saved.boards[it.name] ?: rules.fence.boards).coerceIn(0, rules.fence.most) },
        saved.former.map { Life(it.name, it.days) }, saved.loudRaids,
    )
    fun person(saved: SavedSurvivor, movedIn: Int) = saved.run {
        fun has(item: String?, what: (ItemType) -> Boolean) = item?.let { content.items[ItemTypeId(it)] }?.takeIf { it.id.value in pack && what(it) }?.id
        Survivor(
            SurvivorId(id), name, health, energy, content.rules.survivor.stats, known(pack), has(inHand) { it.attack != null },
            worn.mapNotNull { item -> has(item) { it.wear != null || it.armor != null } }.toSet(),
            skills.map(::SkillId).filter { it in content.skills }, honed.map(::ItemTypeId).filter { it in content.items }.groupingBy { it }.eachCount(), prizes,
            read.mapKeys { BookId(it.key) }.filterKeys { id -> rules.books.any { it.id == id } }, movedIn,
            job?.let { Task(JobId(it), on?.let(::ItemTypeId)) }?.takeIf { it.job in content.jobs && (it.on == null || it.on in content.items) },
        )
    }
    val you = person(saved.survivor, saved.survivor.movedIn ?: saved.movedIn)
    val people = (saved.others.map { person(it, it.movedIn ?: 1) } + you).associateBy { it.id }
    val generator = RaidGenerator(content)
    val engine = Engine(content, generator)
    val open = generator.atHome(home, you, saved.survivor.turns).copy(people = people)
    // The most that anybody can have depends on what they have learned.
    val state = open.copy(people = people.mapValues { (id, person) ->
        val limits = engine.limits(open.copy(you = id))
        person.copy(health = person.health.coerceIn(0, limits.health), energy = person.energy.coerceIn(0, limits.energy))
    })
    val tally = saved.survivor.run {
        Tally(peakNoise, damage, known(found).associate { it.item to it.count }, lastHitBy = null, hungry, EnemyKind.entries.filter { it.name in met }.toSet())
    }
    return HomeGame(content, state, tally, listOf("Day ${home.day}. Home."))
}
