package dev.whatsleft.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

/** Everything that is true right now. Only `reduce` in :core:engine changes it. */
@Serializable
data class GameState(
    /** The number of turns that have passed. */
    val turn: Int,
    /** Everybody who lives in this home, whether they are in it now or out. */
    val people: Map<SurvivorId, Survivor>,
    /** Who the player is. The dead one stays here until somebody else takes over. */
    val you: SurvivorId,
    /** The building somebody is in, or was in last. Before the first trip it is one that can be seen from home. */
    val raid: Raid,
    val home: Home,
    /** The building that you stand in front of, after you came out of it. Null at home, and inside. */
    val at: BuildingId? = null,
) {
    init {
        require(you in people) { "Nobody here has your id, ${you.value}" }
        require(people.all { (id, person) -> person.id == id }) { "Somebody is kept under another id: $people" }
        require(people.keys.containsAll(raid.team)) { "Somebody in the raid doesn't live here: ${raid.team}" }
    }

    /** You. */
    val survivor: Survivor get() = people.getValue(you)

    val isAtHome: Boolean
        get() = at == null && (raid.status == RaidStatus.LEFT || you !in raid.team)

    /** Out of a building, and not home yet. From here there is a way home, and to every other place. */
    val isOutside: Boolean get() = at != null

    /** In a building that isn't over yet, or was the end. */
    val isInside: Boolean get() = !isAtHome && !isOutside

    /** You are dead, and nobody who was with you is still inside. Somebody else can still move in, as long as there is a home. */
    val isOver: Boolean get() = !hasFallen && (raid.status == RaidStatus.DIED && you in raid.team || survivor.health <= 0 && (isAtHome || raid.crowd?.people.isNullOrEmpty()))

    /** You are down and left for dead, but you aren't. The next thing is a morning at home. */
    val hasFallen: Boolean get() = raid.status == RaidStatus.FELL && you in raid.team

    companion object {
        /** A home with only you in it. In a [raid] that has begun, you are the one inside. */
        fun alone(turn: Int, survivor: Survivor, raid: Raid, home: Home) =
            GameState(turn, mapOf(survivor.id to survivor), survivor.id, raid.copy(team = if (raid.status == RaidStatus.LEFT) emptyList() else listOf(survivor.id)), home)
    }
}

/** The same people, with this [person] as they are now. */
fun Map<SurvivorId, Survivor>.withPerson(person: Survivor): Map<SurvivorId, Survivor> = this + (person.id to person)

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
    /** What the dead have heard from here. It decides who comes at night. */
    val noise: Int = 0,
    /** How far the garden has grown. */
    val garden: Int = 0,
    /** What was found or built for this home, in that order. */
    val things: List<ItemTypeId> = emptyList(),
    /** The boards that are left on each side of the fence. */
    val boards: Map<FenceSide, Int> = emptyMap(),
    /** Those who lived here before, in order. */
    val former: List<Life> = emptyList(),
    /** How many raids of today were loud. Only the first is heard at home. */
    val loudRaids: Int = 0,
    /** Where somebody lost their pack, until somebody has taken it. */
    val left: List<LeftPlace> = emptyList(),
    /** How many falls in a row somebody gets through here, when that was chosen. Null means as many as in the content. */
    val falls: Int? = null,
)

/**
 * A building where somebody lost their pack, as it was left. The building itself is made again from its number and [since], the day it was last
 * searched before. So many of the [dead] were still up in it.
 */
@Serializable
data class LeftPlace(val place: BuildingId, val since: Int, val searched: Set<RoomId>, val prizeOpened: Boolean, val featureUsed: Boolean, val dead: Int, val packs: List<LeftPack>)

/** Everything that somebody of this [name] had with them, where they went down. When they [died] there, they lie beside it, and never get up. */
@Serializable
data class LeftPack(
    val name: String,
    val died: Boolean,
    val room: RoomId,
    val at: Place,
    /** Empty once it is taken. */
    val pack: List<ItemStack>,
    /** The work that went into the weapons in it. */
    val honed: Map<ItemTypeId, Int> = emptyMap(),
    val features: Features? = null,
)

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
    /** The day they came to live in this home. */
    val movedIn: Int = 1,
    /** What they do at home each day, until they get something else to do. You choose for yourself, hour by hour. */
    val task: Task? = null,
    /** How many of the dead they put down with each weapon whose technique they don't know yet. */
    val practice: Map<ItemTypeId, Int> = emptyMap(),
    /** The techniques they know, in the order in which they learned them. It is always written, because without it somebody comes from before there were any. */
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault
    val techniques: List<MoveId> = emptyList(),
    /** Those of them that they never used. The first time costs nothing. */
    val untried: Set<MoveId> = emptySet(),
    /** Their face, hair and coat. Without one they look the way their name always looks. */
    val features: Features? = null,
    /** What they were before all this. Null until it is chosen, which can be done once. */
    val background: BackgroundId? = null,
    /** How many times they were left for dead. */
    val falls: Int = 0,
    /** How many of those are not healed yet. */
    val wounds: Int = 0,
    /** So many more nights until every wound is healed. */
    val healsIn: Int = 0,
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
    /** From 1 to 3. It decides how many of the dead are in here. */
    val danger: Int,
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
    /** Who is in it. Nobody, before it begins and once they are home again. */
    val team: List<SurvivorId> = emptyList(),
    /** Where everybody is, once the raid is played with places. */
    val crowd: Crowd? = null,
    /** Somebody who can be found in here. Null when there is nobody, or once they have been talked to. */
    val meeting: Meeting? = null,
    /** Whoever was found in here and came along, as they were then. They go their own way once everybody is out. */
    val companion: Survivor? = null,
    /** The last day that this place was searched before today, or 0. Together with its number it makes the same building again. */
    val since: Int = 0,
    /** What others lost in here, or you did before. */
    val packs: List<LeftPack> = emptyList(),
    /** Where you went down. */
    val fellAt: Place? = null,
    /** Who brings you and your pack home. */
    val broughtBy: String? = null,
) {
    init {
        require(team.size <= MOST_IN_A_TEAM && team.distinct().size == team.size) { "Not a team: $team" }
    }

    val roomsSearched: Int get() = building.rooms.count { it.search != SearchState.UNTOUCHED }
}

/** You and two others. */
const val MOST_IN_A_TEAM = 3

/** Loud from turn [from] until just before turn [until]. It adds [noise] to the building once, when it goes off. */
@Serializable
data class Lure(
    val room: RoomId,
    val noise: Int,
    val from: Int,
    val until: Int,
    /** Where it lies, or null for the middle of the room. */
    val at: Place? = null,
    /** So sudden that it draws even those who are in the same room as somebody they are after. */
    val isSudden: Boolean = false,
) {
    fun isLoudAt(turn: Int): Boolean = turn in from..<until
}

/** A group of the dead reaches one exit. They are there from the moment the game's turn is [turn] or later, and go [to] where the noise was that drew them. */
@Serializable
data class Arrival(val at: PassageId, val turn: Int, val to: Place? = null)

@Serializable
enum class RaidStatus {
    @SerialName("active") ACTIVE,
    @SerialName("left") LEFT,
    @SerialName("died") DIED,

    /** You went down and lived. */
    @SerialName("fell") FELL,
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
data class Feature(
    val room: RoomId,
    val used: Boolean = false,
    /** The turns of work on it that are done already. */
    val worked: Int = 0,
)

/** The one thing a building is known for, far from the way in. [holds] is everything in it until it is [opened]. */
@Serializable
data class Prize(
    val room: RoomId,
    val holds: List<ItemStack>,
    val opened: Boolean = false,
    /** The turns of forcing it that are done already. */
    val forced: Int = 0,
)

/** A rectangle of map squares. [x] grows to the right and [y] grows downwards. */
@Serializable
data class Area(val x: Int, val y: Int, val width: Int, val height: Int)

/** Something that stands in a room, with its [back] to this side. [box] is all that it covers, and [solid] is what nobody can walk through. */
@Serializable
data class Furniture(
    val type: FurnitureId,
    val box: Box,
    val back: Side,
    val solid: List<Box> = listOf(box),
    /** Somebody pulled it over. It lies in front of its place now, in pieces, and is in nobody's way. */
    val fallen: Boolean = false,
)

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
    /** What stands here from the start. */
    val furniture: List<Furniture> = emptyList(),
    /** A search that isn't finished. It waits here until somebody goes on with it. */
    val searching: Searching? = null,
)

/**
 * A search of so many [turns] that makes so much [noise] in all. [finds] has what each turn that is left will bring, and nobody knows that yet.
 * [stops] has where each of those turns goes.
 */
@Serializable
data class Searching(val care: SearchCare, val turns: Int, val noise: Int, val finds: List<List<ItemStack>>, val stops: List<List<SearchStop>> = emptyList())

/** Whoever searches stands [at] this place and works on something at the point [what]. */
@Serializable
data class SearchStop(val at: Place, val what: Place)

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
    /** One half of the boards is up, and the other half isn't. */
    val halfBoarded: Boolean = false,
    /** The turns of picking its lock that are done already. */
    val picked: Int = 0,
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

/** One of the dead in a building that nobody has gone into yet. From then on it is a [Dead]. */
@Serializable
data class Enemy(val id: EnemyId, val kind: EnemyKind, val room: RoomId, val awake: Boolean)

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

/** Knows what is around a home. The same place around the same home is always the same, until somebody has searched it. */
fun interface Neighborhood {
    /** This [place] as it is today, ready for somebody to go in. */
    fun open(home: Home, place: BuildingId): Raid
}

/** A [job] at home, and what it is done [on] when there is a choice: a weapon, or something to eat. */
@Serializable
data class Task(val job: JobId, val on: ItemTypeId? = null)
