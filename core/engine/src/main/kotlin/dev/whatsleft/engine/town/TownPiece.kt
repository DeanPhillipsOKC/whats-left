package dev.whatsleft.engine.town

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Piece
import dev.whatsleft.model.BuildingId
import dev.whatsleft.model.GameState
import kotlinx.serialization.Serializable

/** What is known of the town. Its places follow from the seed of the home and the day, so they are not in here. */
internal object TownPiece : Piece<SavedTown>("town", version = 1, SavedTown.serializer()) {
    override fun write(state: GameState) = SavedTown(state.home.danger, state.home.searched.mapKeys { it.key.value })

    override fun read(saved: SavedTown, state: GameState, content: GameContent): GameState {
        val danger = saved.danger ?: return begin(state).withSearched(saved)
        return state.copy(home = state.home.copy(danger = danger.coerceAtLeast(1))).withSearched(saved)
    }

    /** The dead come closer by a day each day. */
    override fun begin(state: GameState): GameState = state.copy(home = state.home.copy(danger = state.home.day))

    private fun GameState.withSearched(saved: SavedTown) = copy(home = home.copy(searched = saved.searched.mapKeys { BuildingId(it.key) }))
}

@Serializable
internal data class SavedTown(
    val danger: Int? = null,
    /** The day on which each place was searched. */
    val searched: Map<Int, Int> = emptyMap(),
)
