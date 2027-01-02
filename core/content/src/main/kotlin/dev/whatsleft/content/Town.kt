package dev.whatsleft.content

import dev.whatsleft.model.BuildingId
import dev.whatsleft.model.BuildingTypeId
import dev.whatsleft.model.Home
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.NeighborhoodId
import kotlinx.serialization.Serializable

/** Everything around the home, and how far apart it is. Where it is on the picture is the business of the app. */
@Serializable
data class Town(
    val name: String,
    /** Where the home is. */
    val home: NeighborhoodId,
    /** The place where a light burns at night, from the first one on. */
    val light: String,
    /** The hours between the home and a place in its own neighborhood. */
    val near: Int,
    /** What each danger from 1 on means for a building. */
    val danger: List<DangerLevel>,
    val neighborhoods: List<TownPart>,
    /** One for every two neighborhoods, in either direction. */
    val roads: List<Road>,
    val places: List<TownPlace>,
) {
    private val byNumber = places.associateBy { it.number }

    fun place(number: BuildingId): TownPlace = byNumber.getValue(number)

    operator fun contains(number: BuildingId): Boolean = number in byNumber

    fun neighborhood(id: NeighborhoodId): TownPart = neighborhoods.first { it.id == id }

    fun dangerOf(place: TownPlace): Int = place.danger ?: neighborhood(place.neighborhood).danger

    /** The hours on the road, where null is the home. The next building in the same neighborhood is right there. */
    fun hours(from: BuildingId?, to: BuildingId?): Int {
        fun partOf(place: BuildingId?) = place?.let(byNumber::get)?.neighborhood ?: home
        val (one, other) = partOf(from) to partOf(to)
        if (from == to) return 0
        if (one == other) return if (from == null || to == null) near else 0
        return roads.first { it.from == one && it.to == other || it.from == other && it.to == one }.hours
    }
}

/** So many percent of the usual dead for the kind of building, [awakePercent] of them on their feet, and [moreFinds] in each room that holds anything. */
@Serializable
data class DangerLevel(val deadPercent: Int, val awakePercent: Int, val moreFinds: Int)

/** A part of the town. One of its places has the [find] that no other part has. */
@Serializable
data class TownPart(val id: NeighborhoodId, val name: String, val danger: Int, val line: String, val find: ItemTypeId)

@Serializable
data class Road(val from: NeighborhoodId, val to: NeighborhoodId, val hours: Int)

/** Somewhere to go. Homes are saved with its [number], so that never changes. It is as dangerous as its neighborhood, unless it has a [danger] of its own. */
@Serializable
data class TownPlace(
    val number: BuildingId,
    val id: String,
    val name: String,
    /** Null for a kind that isn't built yet. Nobody can go there. */
    val building: BuildingTypeId? = null,
    val neighborhood: NeighborhoodId,
    val danger: Int? = null,
)

/** So many days until there is something to find in this [place] again. At 0 somebody can go there. Where a pack lies, that is always so. */
fun GameContent.emptyFor(place: BuildingId, home: Home): Int {
    val searched = home.searched[place] ?: return 0
    return if (home.left.any { it.place == place }) 0 else (searched + rules.day.searchedFor - home.day).coerceAtLeast(0)
}

/** Everywhere that somebody can go in today. */
fun GameContent.openPlaces(home: Home): List<TownPlace> = town.places.filter { it.building != null && emptyFor(it.number, home) == 0 }
