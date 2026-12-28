package dev.whatsleft.app.home

import dev.whatsleft.app.raid.Tally
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.ItemType
import dev.whatsleft.engine.Engine
import dev.whatsleft.model.BookId
import dev.whatsleft.model.BuildingId
import dev.whatsleft.model.Comer
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Herd
import dev.whatsleft.model.Home
import dev.whatsleft.model.Intruder
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Life
import dev.whatsleft.model.SkillId
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.SurvivorId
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
    val survivor: SavedSurvivor = SavedSurvivor(),
    /** Since version 2. A garden or a fence that is missing is as it was on the first day. */
    val noise: Int = 0,
    val garden: Int? = null,
    val things: List<String> = emptyList(),
    val boards: Map<String, Int> = emptyMap(),
    val inYard: List<SavedIntruder> = emptyList(),
    /** Since version 3. A home from before has a whole week until its first herd. */
    val herdDay: Int? = null,
    val herds: Int = 0,
    val herd: SavedHerd? = null,
    val movedIn: Int = 1,
    val former: List<SavedLife> = emptyList(),
    val isLost: Boolean = false,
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
)

@Serializable
internal data class SavedIntruder(val side: String, val health: Int)

/** The dead who are still to come have a turn, and no health yet. */
@Serializable
internal data class SavedHerd(val turn: Int, val size: Int, val here: List<SavedIntruder> = emptyList(), val coming: List<SavedComer> = emptyList(), val lured: Map<String, Int> = emptyMap())

@Serializable
internal data class SavedComer(val side: String, val turn: Int)

@Serializable
internal data class SavedLife(val name: String, val days: Int)

private const val VERSION = 3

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
        survivor = state.survivor.let {
            SavedSurvivor(
                it.id.value, it.name, it.health, it.energy, it.pack.counts(), it.inHand?.value, it.worn.map(ItemTypeId::value),
                it.skills.map(SkillId::value), it.honed.flatMap { (weapon, times) -> List(times) { weapon.value } }, it.prizes, state.turn,
                tally.peakNoise, tally.damage, tally.found.mapKeys { (item, _) -> item.value }, tally.hungry, tally.met.map(EnemyKind::name),
                it.read.mapKeys { (book, _) -> book.value },
            )
        },
        noise = home.noise, garden = home.garden, things = home.things.map(ItemTypeId::value),
        boards = home.boards.mapKeys { it.key.name }, inYard = home.inYard.saved(),
        herdDay = home.herdDay, herds = home.herds, movedIn = home.movedIn, former = home.former.map { SavedLife(it.name, it.days) }, isLost = home.isLost, loudRaids = home.loudRaids,
        herd = home.herd?.run { SavedHerd(turn, size, here.saved(), coming.map { SavedComer(it.side.name, it.turn) }, lured.mapKeys { it.key.name }) },
    )
}

private fun List<Intruder>.saved() = map { SavedIntruder(it.side.name, it.health) }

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
    fun has(item: String?, what: (ItemType) -> Boolean) = item?.let { content.items[ItemTypeId(it)] }?.takeIf { it.id.value in saved.survivor.pack && what(it) }?.id
    val rules = content.rules.home
    fun side(name: String) = FenceSide.entries.firstOrNull { it.name == name }
    fun dead(all: List<SavedIntruder>) = all.mapNotNull { dead -> side(dead.side)?.let { Intruder(it, dead.health.coerceAtLeast(1)) } }
    val home = Home(
        saved.seed, saved.day.coerceAtLeast(1), saved.hour.coerceAtLeast(0), saved.danger.coerceAtLeast(1),
        known(saved.stash), saved.searched.mapKeys { BuildingId(it.key) }, places = emptyList(),
        saved.noise.coerceIn(0, rules.noise.max), (saved.garden ?: rules.garden.start).coerceIn(0, rules.garden.ready),
        saved.things.map(::ItemTypeId).filter { id -> content.items[id]?.let { ItemTag.HOME in it.tags } == true }.distinct(),
        FenceSide.entries.associateWith { (saved.boards[it.name] ?: rules.fence.boards).coerceIn(0, rules.fence.most) },
        dead(saved.inYard), saved.herdDay ?: (saved.day + rules.herd.every - 1), saved.herds.coerceAtLeast(0),
        saved.herd?.run { Herd(turn, size, dead(here), coming.mapNotNull { dead -> side(dead.side)?.let { Comer(it, dead.turn) } }, lured.mapNotNull { (name, until) -> side(name)?.let { it to until } }.toMap()) },
        saved.movedIn, saved.former.map { Life(it.name, it.days) }, saved.isLost, saved.loudRaids,
    )
    val survivor = saved.survivor.run {
        Survivor(
            SurvivorId(id), name, health, energy, content.rules.survivor.stats, known(pack), has(inHand) { it.attack != null },
            worn.mapNotNull { item -> has(item) { it.wear != null || it.armor != null } }.toSet(),
            skills.map(::SkillId).filter { it in content.skills }, honed.map(::ItemTypeId).filter { it in content.items }.groupingBy { it }.eachCount(), prizes,
            read.mapKeys { BookId(it.key) }.filterKeys { id -> rules.books.any { it.id == id } },
        )
    }
    val generator = RaidGenerator(content)
    val state = generator.atHome(home, survivor, saved.survivor.turns)
    val limits = Engine(content, generator).limits(state)
    val tally = saved.survivor.run {
        Tally(peakNoise, damage, known(found).associate { it.item to it.count }, lastHitBy = null, hungry, EnemyKind.entries.filter { it.name in met }.toSet())
    }
    return HomeGame(
        content, state.copy(survivor = survivor.copy(health = survivor.health.coerceIn(0, limits.health), energy = survivor.energy.coerceIn(0, limits.energy))),
        tally, listOf("Day ${home.day}. Home."),
    )
}
