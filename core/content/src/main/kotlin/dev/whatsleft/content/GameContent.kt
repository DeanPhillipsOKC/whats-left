package dev.whatsleft.content

import dev.whatsleft.model.BackgroundId
import dev.whatsleft.model.BuildingTypeId
import dev.whatsleft.model.Box
import dev.whatsleft.model.FurnitureId
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.JobId
import dev.whatsleft.model.MoveId
import dev.whatsleft.model.RecipeId
import dev.whatsleft.model.RoomTypeId
import dev.whatsleft.model.SkillId
import dev.whatsleft.model.Stats
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Every preset and game number, already validated. Get one from [loadContent]. */
class GameContent internal constructor(
    val rules: Rules,
    val rooms: Map<RoomTypeId, RoomType>,
    val items: Map<ItemTypeId, ItemType>,
    val buildings: Map<BuildingTypeId, BuildingType>,
    val recipes: Map<RecipeId, Recipe>,
    val stories: Stories,
    /** In the order of the file, which the seed picks from. */
    val skills: Map<SkillId, Skill>,
    /** What can be done at home, in the order of the file, which the screen and the bots keep to. */
    val jobs: Map<JobId, Job>,
    val furniture: Map<FurnitureId, FurnitureType>,
    val moves: Map<MoveId, Move>,
    /** What somebody can have been before all this, in the order of the file. */
    val backgrounds: Map<BackgroundId, Background>,
    val town: Town,
) {
    /** False for what waits on a later rule. Nothing like that is ever found. */
    fun worksInARaid(item: ItemTypeId): Boolean =
        items.getValue(item).worksOnItsOwn || recipes.values.any { item in it.tools || it.uses.any { part -> part.item == item } }
}

@Serializable
data class RoomType(
    val id: RoomTypeId,
    val name: String,
    /** The most telling thing first, because a small room only has space for that. Of those in one list, the first that fits stands there. */
    val furniture: List<List<FurnitureId>>,
    /** How likely the dead are to start here. Nothing ever starts in a building's entry. */
    val threatWeights: ThreatWeights,
    /** How many items a room of this type starts with. */
    val finds: Span,
    val loot: List<LootChance>,
    /** Opens this room when it is locked. A room without one is never locked. */
    val key: ItemTypeId? = null,
)

/** [width] runs along the wall behind it and [depth] into the room, both in points. */
@Serializable
data class FurnitureType(
    val id: FurnitureId,
    val name: String,
    val width: Int,
    val depth: Int,
    val blocks: Blocks,
    /** Stands in the middle of a big room, and not at a wall. */
    val center: Boolean = false,
    /** So many of them stand there in rows, as far as the room has space for them. */
    val rows: Rows? = null,
    /** Tall enough to be pulled over, onto whoever is in front of it. */
    val topples: Boolean = false,
    /** Whoever searches the room looks in here. */
    val searched: Boolean = true,
    /** What nobody can walk through, seen with the wall at the top. Without it, that is everything that it covers. */
    val solid: List<Box> = emptyList(),
)

/** At most [count] behind each other and [columns] side by side, with a [gap] around each, in points. */
@Serializable
data class Rows(val count: Int, val columns: Int, val gap: Int)

@Serializable
enum class Blocks {
    /** Flat on the floor. */
    @SerialName("nothing") NOTHING,

    /** Nobody walks through it, but everybody sees over it. */
    @SerialName("way") WAY,

    /** As high as a person. */
    @SerialName("view") VIEW,
}

/** Compared across every room of a building. A 0 means that kind never starts in this one. */
@Serializable
data class ThreatWeights(val shambler: Int, val sleeper: Int)

/** Any whole number from [min] to [max], both included. */
@Serializable
data class Span(val min: Int, val max: Int) {
    override fun toString() = if (min == max) "$min" else "$min–$max"
}

/** How to lay out one kind of building. Sizes are in map squares. */
@Serializable
data class BuildingType(
    val id: BuildingTypeId,
    val name: String,
    val width: Span,
    val height: Span,
    val rooms: Span,
    /** How many of the dead are inside before the horde adds any. */
    val threats: Span,
    /** No room is narrower or shorter than this. */
    val smallestSide: Int,
    /** The room behind the front door. */
    val entry: RoomTypeId,
    /** The entry is as wide as the building, so every other room is behind it. */
    val entryFillsFront: Boolean,
    /** One of each, besides the entry. */
    val always: List<RoomTypeId>,
    /** Fills whatever rooms are left. Each entry is used at most once. */
    val sometimes: List<RoomChance>,
    /** One for each type of room above. */
    val layout: List<RoomLayout>,
    val chances: BuildingChances,
    /** One of these melee weapons is in the entry, or in a room with an open door to it. */
    val earlyWeapon: List<LootChance>,
    val prize: PrizeType,
    val feature: FeatureType,
)

/**
 * What a building is worth going into. It is in one of these [rooms], as far from the way in as any of them can be. What
 * it [holds] goes into the pack in this order until that is full, so the food comes first.
 */
@Serializable
data class PrizeType(val name: String, val rooms: List<RoomTypeId>, val holds: List<ItemCount>)

@Serializable
data class ItemCount(val item: ItemTypeId, val count: Int)

/** Where one type of room goes in a building. */
@Serializable
data class RoomLayout(
    val room: RoomTypeId,
    /**
     * The room has a door from one of these, on the way in from the front door. No door ever joins two rooms
     * unless one of them opens off the other. Empty for the entry.
     */
    val opensOff: List<RoomTypeId>,
    /** The shortest and longest a wall of this room can be. */
    val sides: Span,
    /** The shorter wall is at most this long, so that a hallway stays narrow. Null when any shape will do. */
    val mostAcross: Int? = null,
    /** The building's back door can be here. */
    val backDoor: Boolean = false,
)

@Serializable
data class RoomChance(val room: RoomTypeId, val weight: Int)

@Serializable
data class BuildingChances(
    /** For each pair of neighbors that may share a door, but does not need one. */
    val extraDoorPercent: Int,
    /** For each of those extra doors, so a braced door never cuts off a room. */
    val bracedPercent: Int,
    /** For each kind of room that has a key. */
    val lockedPercent: Int,
    /** For each outside wall of each room. */
    val windowPercent: Int,
    val backDoorPercent: Int,
    /** That everything one recipe needs lies somewhere in the building, besides the usual finds. */
    val recipePercent: Int,
)

/** An item with twice the [weight] of another turns up twice as often. */
@Serializable
data class LootChance(val item: ItemTypeId, val weight: Int)

@Serializable
enum class ItemHelp {
    /** Shows every room behind an open door or window of this one. */
    @SerialName("light") LIGHT,

    /** Opens a lock without its key. */
    @SerialName("pick_lock") PICK_LOCK,
}

/** Stops so much of what the dead do in one building before it lets anything through. */
@Serializable
data class Armor(val blocks: Int)

@Serializable
data class ItemType(
    val id: ItemTypeId,
    val name: String,
    val tags: Set<ItemTag>,
    val heavy: Boolean,
    /** What a gun fires. Every gun has one, and nothing else does. */
    val ammo: ItemTypeId? = null,
    /** What using one up during a raid does, or null when it cannot be used up that way. */
    val use: ItemUse? = null,
    /** Striking with a melee weapon or firing a gun. Every weapon has one, and nothing else does. */
    val attack: AttackRules? = null,
    /** What only this weapon can do. Every weapon has one, and nothing else does. */
    val move: MoveId? = null,
    /** What happens when it is thrown, or null when that does nothing. */
    val throws: ThrowRules? = null,
    /** Added to the survivor's stats while this is worn. Clothing has this or [armor], and nothing else does. */
    val wear: Stats? = null,
    /** Only one piece of armor is worn at a time. */
    val armor: Armor? = null,
    /** What it does just by being in the pack. */
    val help: ItemHelp? = null,
    /** How many of these take the place of one. */
    val perSlot: Int = 1,
    /** How much scrap there is in it. */
    val scrap: Int? = null,
    /** The noise of cooking on it, once it is at home. */
    val cooks: Int? = null,
) {
    /** False for what only does something as part of a recipe, or waits on a later rule. */
    val worksOnItsOwn: Boolean
        get() = use != null || attack != null || throws != null || wear != null || armor != null || help != null || ItemTag.AMMO in tags || ItemTag.KEY in tags || ItemTag.HOME in tags
}

/**
 * Something a survivor can get better at, up to [most] times in a run. Each time adds all of its numbers.
 * [health] and [energy] raise the most there can be, and [sleep] is health from sleep before the next building.
 */
@Serializable
data class Skill(
    val id: SkillId,
    val name: String,
    val most: Int,
    val stats: Stats = Stats(0, 0, 0),
    val health: Int = 0,
    val energy: Int = 0,
    val packSlots: Int = 0,
    val sleep: Int = 0,
    /** Above 0, the dead who have hold of somebody never slow them down. */
    val slipPast: Int = 0,
    /** Turns taken off a careful search. */
    val quickerSearch: Int = 0,
)

/** Gives back [health] and [energy], up to the survivor's limits. */
@Serializable
data class ItemUse(val turns: Int, val noise: Int, val health: Int, val energy: Int)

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
    @SerialName("clothing") CLOTHING,
    @SerialName("tool") TOOL,
    @SerialName("material") MATERIAL,

    /** Something for the home. It is carried there once, and stays. */
    @SerialName("home") HOME,

    /** Opens a door. The floor plan generator places these, so they are never random loot. */
    @SerialName("key") KEY,
}
