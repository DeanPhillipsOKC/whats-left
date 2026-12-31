package dev.whatsleft.content

import dev.whatsleft.model.BackgroundId
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.MoveId
import kotlinx.serialization.Serializable

/**
 * What somebody did before all this. They come with what it [starts] them with, hold what is [inHand], and already know the technique that it [knows].
 * The numbers after that are what they are good at, for as long as they live. Each is added to what everybody has, or taken off what everybody pays.
 */
@Serializable
data class Background(
    val id: BackgroundId,
    val name: String,
    val starts: List<ItemCount>,
    val inHand: ItemTypeId? = null,
    val knows: MoveId? = null,
    /** Less energy to be on guard. */
    val guard: Int = 0,
    /** More health from everything that heals wounds. */
    val heals: Int = 0,
    /** Fewer turns until somebody who is down stands again. */
    val helpTurns: Int = 0,
    /** Less scrap for everything that is built at home. */
    val scrap: Int = 0,
    /** More energy from everything to eat. */
    val meals: Int = 0,
    /** What somebody who was one says about it. One of these goes with a stranger. */
    val lines: List<String>,
) {
    val isGoodAtSomething: Boolean get() = guard + heals + helpTurns + scrap + meals > 0
}
