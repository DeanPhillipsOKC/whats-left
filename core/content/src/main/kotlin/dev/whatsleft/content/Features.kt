package dev.whatsleft.content

import dev.whatsleft.model.RoomTypeId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The one rule that only this kind of building has. [line] tells it on the way in. */
@Serializable
sealed interface FeatureType {
    val name: String
    val line: String
}

/** Rung in [room], it wakes all of the dead and draws them to the room [to]. */
@Serializable
@SerialName("bell")
data class Bell(override val name: String, override val line: String, val room: RoomTypeId, val to: RoomTypeId, val use: ActionCost, val lastsTurns: Int) : FeatureType

/** In [room]. It opens the lock on the prize, and [cells] in the room [frees] with one of the dead in each. Without it the prize takes [forced] to open. */
@Serializable
@SerialName("lever")
data class Lever(override val name: String, override val line: String, val room: RoomTypeId, val frees: RoomTypeId, val cells: Int, val use: ActionCost, val forced: ActionCost) : FeatureType

/** Opening the prize sets it off, and it adds [noise] on every turn until it is smashed there. */
@Serializable
@SerialName("alarm")
data class Alarm(override val name: String, override val line: String, val noise: Int, val use: ActionCost) : FeatureType

/** In [room]. It makes the weapon in hand do [moreDamage]. */
@Serializable
@SerialName("bench")
data class Bench(override val name: String, override val line: String, val room: RoomTypeId, val moreDamage: Int, val use: ActionCost) : FeatureType

/** Fills [room]. A shot in there kills everybody in it. A shot into it from the next room makes this much [noise]. */
@Serializable
@SerialName("gas")
data class Gas(override val name: String, override val line: String, val room: RoomTypeId, val noise: Int) : FeatureType

/** This many more [sleepers] lie in [room], and the way to the prize goes past them. */
@Serializable
@SerialName("ward")
data class SleepingWard(override val name: String, override val line: String, val room: RoomTypeId, val sleepers: Int) : FeatureType

/** One more room, of the type [room], that lies right under or over the room [under]. One ladder leads there. */
sealed interface Ladder : FeatureType {
    val room: RoomTypeId
    val under: RoomTypeId
}

@Serializable
@SerialName("cellar")
data class Cellar(override val name: String, override val line: String, override val room: RoomTypeId, override val under: RoomTypeId) : Ladder

/** Up there is the prize. Whoever jumps down to the street is out, and it costs them [hurts] health, but never the last of it. */
@Serializable
@SerialName("loft")
data class Loft(override val name: String, override val line: String, override val room: RoomTypeId, override val under: RoomTypeId, val hurts: Int, val use: ActionCost) : Ladder

/** The walls between these [rooms] are glass. Everybody sees through them, also the dead. */
@Serializable
@SerialName("glass")
data class Glass(override val name: String, override val line: String, val rooms: List<RoomTypeId>) : FeatureType

/** The prize takes [forced] to open, and there is no other way. */
@Serializable
@SerialName("vault")
data class Vault(override val name: String, override val line: String, val forced: ActionCost) : FeatureType

/** Nobody hears what is done in another room, unless they see it. Only what is heard out in the street is as loud as anywhere. */
@Serializable
@SerialName("thick_walls")
data class ThickWalls(override val name: String, override val line: String) : FeatureType

/** The racks in [room] stand so close that each one that falls takes the next one with it. */
@Serializable
@SerialName("dominoes")
data class Dominoes(override val name: String, override val line: String, val room: RoomTypeId) : FeatureType

/** Let go in [room], its load comes down in the middle of the room [over]. It does [damage] to all of the dead within [reach] points, and the [crash] draws the others there. */
@Serializable
@SerialName("crane")
data class Crane(override val name: String, override val line: String, val room: RoomTypeId, val over: RoomTypeId, val reach: Int, val damage: Int, val crash: Int, val use: ActionCost) : FeatureType
