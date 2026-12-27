package dev.whatsleft.content

import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.RecipeId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Something to make during a raid from what is in the pack. */
@Serializable
data class Recipe(
    val id: RecipeId,
    val name: String,
    /** Gone once it is made. */
    val uses: List<RecipePart>,
    /** Any one of these has to be in the pack, and stays there. Empty when bare hands will do. */
    val tools: List<ItemTypeId>,
    val turns: Int,
    val noise: Int,
    val makes: Product,
)

@Serializable
data class RecipePart(val item: ItemTypeId, val count: Int)

/** What a recipe leads to. Each kind has its own rules in the engine. */
@Serializable
sealed interface Product {
    /** Shuts an open door between two rooms until the dead have struck it [holdsBlows] times. */
    @Serializable
    @SerialName("barricade")
    data class Barricade(val holdsBlows: Int) : Product

    /**
     * Stays in the room it was made in. It goes off [goesOffAfterTurns] after it is done, adds [noise],
     * and draws the dead for [lastsTurns].
     */
    @Serializable
    @SerialName("lure")
    data class Lure(val goesOffAfterTurns: Int, val lastsTurns: Int, val noise: Int) : Product

    /** Goes in the pack. It never takes more room there than its parts did. */
    @Serializable
    @SerialName("item")
    data class Item(val item: ItemTypeId) : Product
}
