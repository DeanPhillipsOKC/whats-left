package dev.whatsleft.app.town

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import dev.whatsleft.app.R
import dev.whatsleft.model.NeighborhoodId
import java.lang.ref.SoftReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Each picture of the town, with its name in `places.json`. */
internal enum class Sight(@param:DrawableRes val picture: Int, val key: String, val part: String? = null) {
    CITY(R.drawable.town_city, "city"),
    NIGHT(R.drawable.town_city_night, "city"),
    BEND(R.drawable.town_bend, "bend", "willow_bend"),
    COPPER(R.drawable.town_copper, "copper", "copper_square"),
    MERCY(R.drawable.town_mercy, "mercy", "mercy_hill"),
    IRON(R.drawable.town_iron, "iron", "ironside"),
    ORCHARD(R.drawable.town_orchard, "orchard", "orchard_hollow"),
    ;

    companion object {
        fun of(part: NeighborhoodId): Sight = entries.first { it.part == part.value.removePrefix("neighborhood.") }
    }
}

/** What each place is called in `places.json`. */
private val KEYS = mapOf(
    "miller_house" to "miller", "nails_and_more" to "nails", "rubys_diner" to "ruby", "corner_pharmacy" to "corner", "bell_house" to "bell", "st_annes" to "anne",
    "hales" to "store", "meridian" to "office", "first_bank" to "bank", "hotel_astor" to "hotel", "police_station" to "police", "main_street_grill" to "grill",
    "mercy_hospital" to "mercy", "lincoln_school" to "lincoln", "wellness_drugs" to "well", "trinity_church" to "trinity", "garage_house" to "garage",
    "depot" to "depot", "mill" to "mill", "freight_hall" to "freight", "truck_stop" to "truck",
    "hayes_farm" to "farm", "red_barn" to "barn", "old_chapel" to "chapel", "last_house" to "light",
)

internal const val HOME = "home"

/** A point of a picture, as parts of its width and height. */
private fun List<Float>.point(from: Int = 0) = Offset(this[from], this[from + 1])

/** Where everything is on one picture. `docs/town/README.md` says what the numbers are. */
@Serializable
internal class Layout(private val places: Map<String, List<Float>>, private val hoods: Map<String, List<Float>>, private val paths: Map<String, List<List<Float>>>, private val falls: List<Float>, private val smoke: List<List<Float>>) {
    /** The door of this place. Null is the home. */
    fun door(place: String?): Offset = spot(place).point()

    /** Where a pin goes, over the roof. */
    fun above(place: String?): Offset = spot(place).point(2)

    fun middle(sight: Sight): Offset = hoods.getValue(sight.key).point()
    fun over(sight: Sight): Offset = hoods.getValue(sight.key).point(2)

    val waterfall: Offset get() = falls.point()
    val chimneys: List<Offset> get() = smoke.map { it.point() }

    /** Each road is in there once, and is turned around for the way back. */
    fun road(from: String, to: String): List<Offset> = (paths["$from|$to"] ?: paths["$to|$from"]?.asReversed()).orEmpty().map { it.point() }

    private fun spot(place: String?) = places.getValue(if (place == null) HOME else keyOf(place))

    fun knows(place: String) = KEYS[place.removePrefix("place.")] in places

    companion object {
        fun keyOf(place: String?) = if (place == null) HOME else KEYS.getValue(place.removePrefix("place."))
    }
}

/** The way from one place to another, on the picture of their neighborhood or of the whole city. */
internal class Way(val sight: Sight, val points: List<Offset>)

/**
 * The pictures of the town and where everything is on them. They are large, so they are read behind the screen, long before somebody can
 * get to the map, and they stay for as long as the phone has room for them.
 */
internal class TownArt(val layouts: Map<String, Layout>, private val pictures: Map<Sight, ImageBitmap>) {
    fun picture(sight: Sight): ImageBitmap = pictures.getValue(sight)
    fun layout(sight: Sight): Layout = layouts.getValue(sight.key)

    /** Where a null is the home. */
    fun way(view: TownView, from: PlaceView?, to: PlaceView?): Way {
        val (here, there) = listOf(from, to).map { Sight.of(it?.part ?: view.home) }
        val sight = if (here == there) here else Sight.CITY
        val layout = layout(sight)
        val road = if (here == there) layout.road(Layout.keyOf(from?.id), Layout.keyOf(to?.id)) else layout.road(here.key, there.key).let { all ->
            // The last steps go to the door, and not to the middle of the neighborhood.
            all.subList(minOf(3, all.size / 4), maxOf(1, all.size - 3))
        }
        fun step(place: PlaceView?) = layout.door(place?.id) + Offset(0f, DOORSTEP)
        return Way(sight, listOf(step(from)) + road + step(to))
    }

    companion object {
        private const val DOORSTEP = 0.012f
        private var kept: SoftReference<TownArt>? = null

        /** If they are there already. */
        val ready: TownArt? get() = kept?.get()

        suspend fun load(resources: Resources): TownArt = ready ?: withContext(Dispatchers.Default) { read(resources) }

        fun read(resources: Resources): TownArt = synchronized(this) {
            ready ?: TownArt(layouts(resources), Sight.entries.associateWith { sight ->
                // Straight into the memory of the screen, so that showing one for the first time costs nothing.
                val options = BitmapFactory.Options().apply { inScaled = false; inPreferredConfig = Bitmap.Config.HARDWARE }
                checkNotNull(BitmapFactory.decodeResource(resources, sight.picture, options)).asImageBitmap()
            }).also { kept = SoftReference(it) }
        }

        fun layouts(resources: Resources): Map<String, Layout> = Json.decodeFromString(resources.assets.open("town/places.json").bufferedReader().use { it.readText() })
    }
}
