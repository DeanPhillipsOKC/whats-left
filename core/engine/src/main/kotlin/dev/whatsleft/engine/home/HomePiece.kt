package dev.whatsleft.engine.home

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemTag
import dev.whatsleft.engine.Piece
import dev.whatsleft.engine.counts
import dev.whatsleft.engine.known
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Life
import kotlinx.serialization.Serializable

/** The house, its day, and everything in it. */
internal object HomePiece : Piece<SavedHome>("home", version = 1, SavedHome.serializer()) {
    override fun write(state: GameState) = with(state.home) {
        SavedHome(
            day, hour, stash.counts(), noise, garden, things.map { it.value }, boards.mapKeys { it.key.name },
            former.map { SavedLife(it.name, it.days) }, loudRaids, falls,
        )
    }

    override fun read(saved: SavedHome, state: GameState, content: GameContent): GameState {
        val rules = content.rules.home
        return state.copy(
            home = state.home.copy(
                day = saved.day.coerceAtLeast(1), hour = saved.hour.coerceAtLeast(0), stash = content.known(saved.stash),
                noise = saved.noise.coerceIn(0, rules.noise.max), garden = (saved.garden ?: rules.garden.start).coerceIn(0, rules.garden.ready),
                things = saved.things.map(::ItemTypeId).filter { id -> content.items[id]?.let { ItemTag.HOME in it.tags } == true }.distinct(),
                boards = FenceSide.entries.associateWith { (saved.boards[it.name] ?: rules.fence.boards).coerceIn(0, rules.fence.most) },
                former = saved.former.map { Life(it.name, it.days) }, loudRaids = saved.loudRaids,
                falls = saved.falls?.takeIf { chosen -> content.rules.falls.choices.any { it.survives == chosen } },
            ),
        )
    }
}

@Serializable
internal data class SavedHome(
    val day: Int = 1,
    val hour: Int = 0,
    val stash: Map<String, Int> = emptyMap(),
    val noise: Int = 0,
    /** A garden or a fence that is missing is as it was on the first day. */
    val garden: Int? = null,
    val things: List<String> = emptyList(),
    val boards: Map<String, Int> = emptyMap(),
    val former: List<SavedLife> = emptyList(),
    val loudRaids: Int = 0,
    val falls: Int? = null,
)

@Serializable
internal data class SavedLife(val name: String, val days: Int)
