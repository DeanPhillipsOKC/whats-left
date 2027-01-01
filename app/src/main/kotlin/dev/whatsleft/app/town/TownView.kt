package dev.whatsleft.app.town

import dev.whatsleft.app.home.hours
import dev.whatsleft.app.raid.Deed
import dev.whatsleft.app.raid.title
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.emptyFor
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.town.TownAction
import dev.whatsleft.model.BuildingId
import dev.whatsleft.model.GameState
import dev.whatsleft.model.NeighborhoodId

/** The town as it is known from outside, and the way to everywhere in it. Nothing in here says what is in a building. */
data class TownView(
    val name: String,
    val parts: List<PartView>,
    val places: List<PlaceView>,
    /** Where you stand. Null is at home. */
    val at: PlaceView?,
    /** The part of town that you are in. */
    val here: NeighborhoodId,
    /** Where the home is. */
    val home: NeighborhoodId,
    /** The hours of the day that are over, and that it has. */
    val hour: Int,
    val day: Int,
    /** The way home. Null while you are there. */
    val goHome: Deed?,
    val homeHours: Int,
    /** The light under the cliff burns, and where. */
    val light: String?,
) {
    val isDark: Boolean get() = hour >= day

    fun place(number: BuildingId): PlaceView = places.first { it.number == number }
}

data class PartView(val id: NeighborhoodId, val name: String, val danger: Int, val line: String, /** From where you are. */ val hours: Int)

/** One building, with what is known about it from outside. */
data class PlaceView(
    val number: BuildingId, val id: String, val name: String, val kind: String, val part: NeighborhoodId, val danger: Int,
    /** The hours there from where you are, and from there straight home. */
    val there: Int, val back: Int,
    /** So many days until there is something in it again. */
    val emptyFor: Int,
    /** Whose pack lies in there. */
    val left: String?,
    val go: Deed,
) {
    val detail: String get() = listOfNotNull(name, kind, DANGER[danger], if (there == 0) "next door" else "${hours(there)} away", if (emptyFor > 0) "empty" else null, left).joinToString()
}

internal val DANGER = listOf("", "Easy", "Dangerous", "Deadly")

/** The day begins at 8 in the morning. */
internal fun clock(hour: Int): String = ((8 + hour) % 24).let { time -> "${(time + 11) % 12 + 1} ${if (time < 12) "am" else "pm"}" }

internal fun townView(state: GameState, engine: Engine, content: GameContent, deed: (TownAction, name: String, line: String, refused: String, hours: Int, warning: Boolean) -> Deed): TownView {
    val town = content.town
    val day = content.rules.day.light
    val hour = state.home.hour
    val places = town.places.mapNotNull { place ->
        val type = content.buildings[place.building ?: return@mapNotNull null] ?: return@mapNotNull null
        val (there, back) = town.hours(state.at, place.number) to town.hours(place.number, null)
        val dark = engine.hoursLeftAfter(state, place.number) < 0
        val empty = content.emptyFor(place.number, state.home)
        PlaceView(
            place.number, place.id, place.name, type.name, place.neighborhood, town.dangerOf(place), there, back, empty,
            state.home.left.firstOrNull { it.place == place.number }?.packs?.firstOrNull()?.title(state.survivor),
            deed(TownAction.GoOut(place.number), "Go", if (dark) "Home after dark" else if (there == 0) "It’s right here" else "There at ${clock(hour + there)}", if (empty > 0) "You’ve searched it" else "Too dark to go", there, dark),
        )
    }
    val back = town.hours(state.at, null)
    return TownView(
        town.name,
        // Every building of a neighborhood is as far away, but for the home.
        town.neighborhoods.map { part -> PartView(part.id, part.name, part.danger, part.line, town.places.first { it.neighborhood == part.id }.let { town.hours(state.at, it.number) }) },
        places, state.at?.let { at -> places.firstOrNull { it.number == at } },
        state.at?.let { town.place(it).neighborhood } ?: town.home, town.home, hour, day,
        if (!state.isOutside) null else deed(TownAction.GoHome, "Go home", if (hour + back > day) "You walk in the dark" else "Back at ${clock(hour + back)}", "", back, hour + back > day),
        back,
        // It is lit on the first night.
        town.light.takeIf { state.home.day > 1 },
    )
}
