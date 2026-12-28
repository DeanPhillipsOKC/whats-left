package dev.whatsleft.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Everything that is true right now. Only `reduce` in :core:engine changes it. */
@Serializable
data class GameState(
    val turn: Int,
    val survivor: Survivor,
    /** The building the survivor is in, or was in last. Before the first trip it is one that can be seen from home. */
    val raid: Raid,
    val home: Home,
) {
    val isAtHome: Boolean
        get() = raid.status == RaidStatus.LEFT

    /** The survivor is dead. Somebody else can still move in, as long as there is a home. */
    val isOver: Boolean get() = raid.status == RaidStatus.DIED || survivor.health <= 0 || home.isLost
}

/** Everything that stays where it is when the survivor goes out. */
@Serializable
data class Home(
    /** Everything around this home comes from this, so nothing done in one place changes another. */
    val seed: Long,
    /** The first is 1. */
    val day: Int,
    /** How many hours of today are over. There can be more of them than hours of light. */
    val hour: Int,
    /** How far the dead have come, in days. */
    val danger: Int,
    val stash: List<ItemStack>,
    /** Where a survivor has been, and the last day they were there. */
    val searched: Map<BuildingId, Int>,
    /** Where the survivor can go today. Each is ready to start. */
    val places: List<Raid>,
    /** What the dead have heard from here. It decides who comes at night. */
    val noise: Int = 0,
    /** How far the garden has grown. */
    val garden: Int = 0,
    /** What was found or built for this home, in that order. */
    val things: List<ItemTypeId> = emptyList(),
    /** The boards that are left on each side of the fence. */
    val boards: Map<FenceSide, Int> = emptyMap(),
    /** The dead who got in at night. Nothing else can be done here until they are gone. */
    val inYard: List<Intruder> = emptyList(),
    /** The herd comes in the night after this day. */
    val herdDay: Int = 7,
    /** How many herds this home has seen. */
    val herds: Int = 0,
    /** The night it comes, turn by turn. Null on every other. */
    val herd: Herd? = null,
    /** The day the survivor moved in. */
    val movedIn: Int = 1,
    /** Those who lived here before, in order. */
    val former: List<Life> = emptyList(),
    /** Nobody can live here any more. */
    val isLost: Boolean = false,
    /** How many raids of today were loud. Only the first is heard at home. */
    val loudRaids: Int = 0,
)

/** The dead at the fence during that night. After so many turns it is dawn. */
@Serializable
data class Herd(
    val turn: Int,
    /** How many came in all. */
    val size: Int,
    val here: List<Intruder>,
    val coming: List<Comer>,
    /** Where a lure keeps them busy, and until which turn. */
    val lured: Map<FenceSide, Int> = emptyMap(),
)

/** One of the dead who gets to this [side] on that [turn]. */
@Serializable
data class Comer(val side: FenceSide, val turn: Int)

/** Somebody who is dead now, and how many days they lived in this home. */
@Serializable
data class Life(val name: String, val days: Int)

/** A side of the fence, seen from above. The gate is in front. */
@Serializable
enum class FenceSide {
    @SerialName("back") BACK,
    @SerialName("right") RIGHT,
    @SerialName("front") FRONT,
    @SerialName("left") LEFT,
}

/** One of the dead in the yard, who came in at this [side]. */
@Serializable
data class Intruder(val side: FenceSide, val health: Int)

@Serializable
data class Survivor(
    val id: SurvivorId,
    val name: String,
    val health: Int,
    val energy: Int,
    /** Without what is worn. The engine adds that. */
    val stats: Stats,
    val pack: List<ItemStack>,
    /** The weapon in use, which stays in the pack too. Null means bare hands. */
    val inHand: ItemTypeId?,
    /** Gear being worn, which stays in the pack too. */
    val worn: Set<ItemTypeId>,
    /** What was learned on this run, in order. The same one can be in here more than once. */
    val skills: List<SkillId> = emptyList(),
    /** How many times each weapon was worked on at a bench. Every time makes it hit harder, for as long as it isn't left behind. */
    val honed: Map<ItemTypeId, Int> = emptyMap(),
    /** How many prizes they got out with. Each teaches something. */
    val prizes: Int = 0,
    /** How many times they sat down with each book. */
    val read: Map<BookId, Int> = emptyMap(),
) {
    init {
        val carried = pack.map { it.item }
        require(inHand == null || inHand in carried) { "${inHand?.value} is in hand but not in the pack" }
        require(carried.containsAll(worn)) { "Something worn is not in the pack: $worn" }
    }
}

/** [strength] adds damage to strikes, [aim] adds to the chance to hit, and [stealth] takes off noise. */
@Serializable
data class Stats(val strength: Int, val aim: Int, val stealth: Int) {
    operator fun plus(other: Stats) = Stats(strength + other.strength, aim + other.aim, stealth + other.stealth)
}

@Serializable
data class ItemStack(val item: ItemTypeId, val count: Int) {
    init {
        require(count > 0) { "An item stack needs at least one item, got $count of ${item.value}" }
    }
}

@Serializable
data class Raid(
    val building: Building,
    /** Holds more of the dead than usual, and more to find. */
    val risky: Boolean,
    /** The room the survivor is in, or was last in once the raid is over. */
    val room: RoomId,
    val noise: Int,
    /** The game's turn when the survivor came in. The dead drawn by time are counted from here. */
    val startedAt: Int,
    /** The dead who are still up. One that is put down is removed. */
    val enemies: List<Enemy>,
    /** The id for the next enemy to appear, so no id is ever used twice in one building. */
    val nextEnemy: EnemyId,
    /** What noise and time have drawn to the building, on its way or already here. Never removed during a raid. */
    val arrivals: List<Arrival>,
    /** Everything rigged to make noise, whether it still has to go off, is loud now, or is over. */
    val lures: List<Lure>,
    val status: RaidStatus,
    /** The most noise there was so far. Too much of it follows the survivor home. */
    val loudest: Int = 0,
) {
    val roomsSearched: Int get() = building.rooms.count { it.search != SearchState.UNTOUCHED }
}

/** Loud from turn [from] until just before turn [until]. It adds [noise] to the building once, when it goes off. */
@Serializable
data class Lure(val room: RoomId, val noise: Int, val from: Int, val until: Int) {
    fun isLoudAt(turn: Int): Boolean = turn in from..<until
}

/** The dead reaching one exit. They are there from the moment the game's turn is [turn] or later. */
@Serializable
data class Arrival(val kind: ArrivalKind, val at: PassageId, val turn: Int)

@Serializable
enum class ArrivalKind {
    @SerialName("group") GROUP,

    /** One of the dead, drawn by time and not by noise. */
    @SerialName("wanderer") WANDERER,

    /** One runner, drawn by noise that is not enough for a group. */
    @SerialName("runner") RUNNER,

    /** Comes to every exit at once. */
    @SerialName("swarm") SWARM,
}

@Serializable
enum class RaidStatus {
    @SerialName("active") ACTIVE,
    @SerialName("left") LEFT,
    @SerialName("died") DIED,
}

@Serializable
data class Building(
    val id: BuildingId,
    val type: BuildingTypeId,
    val rooms: List<Room>,
    val passages: List<Passage>,
    /** The way in. A raid starts in the room behind it. */
    val frontDoor: PassageId,
    val prize: Prize,
    /** The one that everybody in town knows about. */
    val meal: Meal,
    val feature: Feature? = null,
)

/** Something to eat, which is among the loot of this [room] until it is found. */
@Serializable
data class Meal(val room: RoomId, val item: ItemTypeId)

/** The one thing only this kind of building has, which is in this [room]. The content says what it does. Most work once, and then they are [used]. */
@Serializable
data class Feature(val room: RoomId, val used: Boolean = false)

/** The one thing a building is known for, far from the way in. [holds] is everything in it until it is [opened]. */
@Serializable
data class Prize(val room: RoomId, val holds: List<ItemStack>, val opened: Boolean = false)

/** A rectangle of map squares. [x] grows to the right and [y] grows downwards. */
@Serializable
data class Area(val x: Int, val y: Int, val width: Int, val height: Int)

/** One square's worth of wall: the [side] of the square at [x], [y]. */
@Serializable
data class WallSpot(val x: Int, val y: Int, val side: Side)

@Serializable
enum class Side {
    @SerialName("top") TOP,
    @SerialName("right") RIGHT,
    @SerialName("bottom") BOTTOM,
    @SerialName("left") LEFT,
}

@Serializable
data class Room(
    val id: RoomId,
    val type: RoomTypeId,
    /** The survivor has seen inside, so the map may ink it in. */
    val seen: Boolean,
    val search: SearchState,
    /** What is still hidden here. Finding an item removes it. */
    val loot: List<ItemStack>,
    /** What lies in plain sight: found with no room for it, or dropped. */
    val floor: List<ItemStack>,
    val area: Area,
    /** The room right above, for a cellar. It has the same [area], and the way down is a door whose spot is in the floor. */
    val under: RoomId? = null,
)

@Serializable
enum class SearchState {
    @SerialName("untouched") UNTOUCHED,
    @SerialName("searched_fast") SEARCHED_FAST,
    @SerialName("searched_carefully") SEARCHED_CAREFULLY,
}

/** A way between two rooms, or between a room and the street. */
@Serializable
sealed interface Passage {
    val id: PassageId
    val from: RoomId

    /** Null means the street, which makes this an exit. */
    val to: RoomId?

    /** Where it sits in the wall. The square is inside [from]. */
    val spot: WallSpot
}

@Serializable
@SerialName("door")
data class Door(
    override val id: PassageId,
    override val from: RoomId,
    override val to: RoomId?,
    val state: DoorState,
    /** The item that unlocks it, or null if it can only be forced. */
    val key: ItemTypeId?,
    override val spot: WallSpot,
    /** How many more blows it can take, with boards across it or only [shut]. Nobody gets through until it is 0. */
    val boards: Int = 0,
    /** Slammed shut on one of the dead, without any boards. */
    val shut: Boolean = false,
) : Passage

@Serializable
enum class DoorState {
    @SerialName("unlocked") UNLOCKED,
    @SerialName("locked") LOCKED,
    @SerialName("braced") BRACED,
    @SerialName("broken") BROKEN,
}

@Serializable
@SerialName("window")
data class Window(
    override val id: PassageId,
    override val from: RoomId,
    override val to: RoomId?,
    val broken: Boolean,
    override val spot: WallSpot,
) : Passage

@Serializable
data class Enemy(
    val id: EnemyId,
    val kind: EnemyKind,
    val room: RoomId,
    val health: Int,
    val awake: Boolean,
    /** Turns until its next move happens. It does not count down while the enemy lies still. */
    val waits: Int,
    /** Shoved off balance. Its next move is to recover, and until then it is in nobody's way. */
    val staggered: Boolean,
    /** It has not noticed the survivor who sneaked in. It is [staggered] too, and comes round in the same way. */
    val offGuard: Boolean = false,
) {
    /** Nobody knows that it is there until its room is searched, so nothing may tell the player about it. */
    val isHidden: Boolean get() = kind == EnemyKind.CRAWLER && !awake
}

/** Each kind follows its own rules in the engine. */
@Serializable
enum class EnemyKind {
    @SerialName("shambler") SHAMBLER,
    @SerialName("sleeper") SLEEPER,
    @SerialName("runner") RUNNER,

    /** Makes noise on every turn that it sees the survivor. */
    @SerialName("screamer") SCREAMER,

    /** Its armor takes something off every hit. */
    @SerialName("riot_dead") RIOT_DEAD,

    /** Hurts whoever kills it up close. */
    @SerialName("bloater") BLOATER,

    /** Lies under something until its room is searched. */
    @SerialName("crawler") CRAWLER,
}

/** Knows what is around a home. The same home on the same day always has the same places. */
fun interface Neighborhood {
    fun placesFor(home: Home): List<Raid>
}
