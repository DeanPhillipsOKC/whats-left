package dev.whatsleft.engine.town

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Piece
import dev.whatsleft.engine.plusStack
import dev.whatsleft.model.BuildingId
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.LeftPlace
import dev.whatsleft.model.withPerson
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** What is known of the town. What is inside its places follows from the seed of the home, so it is not in here. */
internal object TownPiece : Piece<SavedTown>("town", version = 2, SavedTown.serializer()) {
    override fun write(state: GameState) = SavedTown(state.home.danger, state.home.searched.mapKeys { it.key.value }, state.home.left, state.at?.value)

    override fun read(saved: SavedTown, state: GameState, content: GameContent): GameState {
        val danger = saved.danger ?: return begin(state).withPlaces(saved, content)
        return state.copy(home = state.home.copy(danger = danger.coerceAtLeast(1))).withPlaces(saved, content)
    }

    /** The dead come closer by a day each day. */
    override fun begin(state: GameState): GameState = state.copy(home = state.home.copy(danger = state.home.day))

    /** Up to version 1 there was no town, only numbers that stood for other buildings. Whatever packs lay in those are at home now. */
    override fun renewed(old: JsonObject, version: Int): JsonObject = JsonObject(old - setOf("searched", "left") + listOfNotNull(old["left"]?.let { "brought" to it }))

    private fun GameState.withPlaces(saved: SavedTown, content: GameContent): GameState {
        fun isThere(place: BuildingId) = place in content.town && content.town.place(place).building != null
        val brought = saved.brought.mapNotNull { it.known(content) }.flatMap { it.packs }
        return copy(
            home = home.copy(
                searched = saved.searched.mapKeys { BuildingId(it.key) }.filterKeys(::isThere), left = saved.left.filter { isThere(it.place) }.mapNotNull { it.known(content) },
                stash = brought.flatMap { it.pack }.fold(home.stash) { stash, stack -> stash.plusStack(stack) },
            ),
            people = if (brought.isEmpty()) people else people.withPerson(survivor.copy(honed = survivor.honed + brought.flatMap { it.honed.entries }.associate { (weapon, times) -> weapon to maxOf(times, survivor.honed[weapon] ?: 0) })),
            at = saved.at?.let(::BuildingId)?.takeIf(::isThere),
        )
    }

    /** Without what this game no longer has. */
    private fun LeftPlace.known(content: GameContent) = copy(packs = packs.map { lost -> lost.copy(pack = lost.pack.filter { it.item in content.items && it.count > 0 }) }.filter { it.pack.isNotEmpty() }).takeIf { it.packs.isNotEmpty() }
}

@Serializable
internal data class SavedTown(
    val danger: Int? = null,
    /** The day on which each place was searched. */
    val searched: Map<Int, Int> = emptyMap(),
    /** Where a pack still lies. */
    val left: List<LeftPlace> = emptyList(),
    /** The building that you stand in front of. Null at home. */
    val at: Int? = null,
    /** Packs from before there was a town. They are only ever read. */
    val brought: List<LeftPlace> = emptyList(),
)
