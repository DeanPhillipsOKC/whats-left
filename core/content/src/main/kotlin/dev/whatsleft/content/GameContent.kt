package dev.whatsleft.content

import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.RoomTypeId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Every preset and game number, already validated. Get one from [loadContent]. */
class GameContent internal constructor(
    val rules: Rules,
    val rooms: Map<RoomTypeId, RoomType>,
    val items: Map<ItemTypeId, ItemType>,
)

@Serializable
data class RoomType(
    val id: RoomTypeId,
    val name: String,
    /** How many items a room of this type starts with. */
    val finds: Finds,
    val loot: List<LootChance>,
)

@Serializable
data class Finds(val min: Int, val max: Int)

/** An item with twice the [weight] of another turns up twice as often. */
@Serializable
data class LootChance(val item: ItemTypeId, val weight: Int)

@Serializable
data class ItemType(
    val id: ItemTypeId,
    val name: String,
    val tags: Set<ItemTag>,
    val heavy: Boolean,
)

/** What an item counts as. Rules and effect presets ask for a tag, not for one exact item. */
@Serializable
enum class ItemTag {
    @SerialName("food") FOOD,
    @SerialName("water") WATER,

    /** Turns back the bite clock. */
    @SerialName("medicine") MEDICINE,
    @SerialName("first_aid") FIRST_AID,
    @SerialName("melee") MELEE,
    @SerialName("gun") GUN,
    @SerialName("ammo") AMMO,
    @SerialName("tool") TOOL,
    @SerialName("material") MATERIAL,

    /** Opens a door. The floor plan generator places these, so they are never random loot. */
    @SerialName("key") KEY,
}
