package dev.whatsleft.worldgen

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.SleepingWard
import dev.whatsleft.content.WalkerRules
import dev.whatsleft.model.Building
import dev.whatsleft.model.BuildingId
import dev.whatsleft.model.BuildingTypeId
import dev.whatsleft.model.Enemy
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Home
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Neighborhood
import dev.whatsleft.model.Raid
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.Snapshot
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.SurvivorId
import dev.whatsleft.model.shuffled

/** Makes a new home with a fresh survivor in it, and the places around it. */
class RaidGenerator(private val content: GameContent) : Neighborhood {
    private val buildings = BuildingGenerator(content)

    /** The first morning. */
    fun startHome(seed: Long): GameState {
        val rules = content.rules
        val home = Home(seed, day = 1, hour = 0, danger = 1, stash = rules.home.stash.map { ItemStack(it.item, it.count) }, searched = emptyMap(), places = emptyList(), garden = rules.home.garden.start, boards = FenceSide.entries.associateWith { rules.home.fence.boards }, herdDay = rules.home.herd.every)
        return atHome(home, survivor(), turn = 0)
    }

    /** At this [home], with the places that belong to its day. */
    fun atHome(home: Home, survivor: Survivor, turn: Int): GameState {
        val places = placesFor(home)
        // Any building will do, because it is behind the survivor.
        val behind = places.firstOrNull() ?: raid(BuildingId(0), content.buildings.keys.first(), home.seed, day = 1, risky = false, RandomStreams.fromSeed(home.seed))
        return GameState(turn, survivor, behind.copy(status = RaidStatus.LEFT), home.copy(places = places))
    }

    /** The chances of one trip. They depend on the place and the day, and on nothing that happened before. */
    fun randomFor(home: Home, to: BuildingId): RandomStreams = RandomStreams.fromSeed(mix(mix(home.seed, TRIPS + home.day).nextLong(), to.value).nextLong())

    private fun survivor() = content.rules.survivor.let {
        Survivor(SurvivorId(1), content.rules.home.names.first(), it.health, it.energy, it.stats, pack = emptyList(), inHand = null, worn = emptySet())
    }

    /** Straight into a building of this type on the first day, with nothing in the pack. */
    fun start(seed: Long, type: BuildingTypeId): Snapshot {
        val random = RandomStreams.fromSeed(seed)
        val home = Home(seed, day = 1, hour = content.rules.day.road, danger = 1, stash = emptyList(), searched = emptyMap(), places = emptyList())
        val state = GameState(turn = 0, survivor(), raid(BuildingId(1), type, seed, day = 1, risky = false, random), home)
        return Snapshot(state, random.positions())
    }

    /**
     * The places for one day, of different types as far as that goes. The last is the risky one, and one of each type is. What is inside comes from
     * the place and when it was last searched, and not from the day, so one that is still waiting is the same tomorrow.
     */
    override fun placesFor(home: Home): List<Raid> {
        val rules = content.rules.day
        val types = content.buildings.keys.toList()
        fun typeOf(place: BuildingId) = types[place.value % types.size]
        fun isRisky(place: BuildingId) = place.value < types.size
        val free = List(types.size * rules.ofEachType, ::BuildingId).filter { place -> home.searched[place].let { it == null || it == home.day || home.day - it > rules.searchedFor } }
        val (risky, usual) = mix(home.seed, home.day).shuffled(free).partition(::isRisky)
        val first = (usual.distinctBy(::typeOf) + usual).distinct().take(rules.places - 1)
        val last = risky.firstOrNull { place -> first.none { typeOf(it) == typeOf(place) } } ?: risky.firstOrNull()
        // One that was searched today was still there in the morning, and nothing takes its place before tomorrow.
        return (first + listOfNotNull(last)).filter { home.searched[it] != home.day }.map { place ->
            val seed = mix(mix(home.seed, PLACES + place.value).nextLong(), home.searched[place] ?: 0).nextLong()
            val raid = raid(place, typeOf(place), home.seed, home.danger, isRisky(place), RandomStreams.fromSeed(seed))
            val thing = thingFor(home, isRisky(place), mix(seed, THINGS)) ?: return@map raid
            raid.copy(building = raid.building.let { it.copy(prize = it.prize.copy(holds = listOf(ItemStack(thing, 1)) + it.prize.holds.filter { stack -> ItemTag.FOOD in content.items.getValue(stack.item).tags })) })
        }
    }

    /** What this place has for the home, unless the home has it or something better. */
    private fun thingFor(home: Home, risky: Boolean, random: RandomStream): ItemTypeId? {
        val find = content.rules.home.finds.firstOrNull { random.nextInt(100) < it.percent && it.risky == risky } ?: return null
        val cooks = content.items.getValue(find.item).cooks
        val isBeaten = cooks != null && home.things.any { thing -> content.items.getValue(thing).cooks.let { it != null && it <= cooks } }
        return find.item.takeIf { it !in home.things && !isBeaten }
    }

    private fun mix(seed: Long, number: Int) = RandomStream(seed xor RandomStream(number.toLong()).nextLong())

    private fun raid(id: BuildingId, type: BuildingTypeId, seed: Long, day: Int, risky: Boolean, random: RandomStreams): Raid {
        val rules = content.rules.danger
        val building = buildings.generate(id, type, random, moreFinds = if (risky) rules.risky.moreFinds else 0)
        val entry = building.passages.first { it.id == building.frontDoor }.from
        val enemies = placeEnemies(building, entry, rules.moreDead(day, risky), List(rules.strangers.count(day)) { stranger(seed, day) }, random.combat)
        return Raid(
            building = building.copy(rooms = building.rooms.map { if (it.id == entry) it.copy(seen = true) else it }),
            risky = risky,
            room = entry,
            noise = 0,
            startedAt = 0,
            enemies = enemies,
            nextEnemy = EnemyId(enemies.size),
            arrivals = emptyList(),
            lures = emptyList(),
            status = RaidStatus.ACTIVE,
        )
    }

    /** The new kind of this [day]. The order is another around each home, and starts over after the last. */
    private fun stranger(seed: Long, day: Int): EnemyKind {
        val order = RandomStream(seed xor STRANGERS).shuffled(listOf(EnemyKind.SCREAMER, EnemyKind.RIOT_DEAD, EnemyKind.BLOATER, EnemyKind.CRAWLER))
        return order[(day - content.rules.danger.strangers.fromDay) % order.size]
    }

    /** The [strangers] take the place of the usual kinds. Each one is placed on its own, so a room can hold several. The entry is always clear. */
    private fun placeEnemies(building: Building, entry: RoomId, more: Int, strangers: List<EnemyKind>, random: RandomStream): List<Enemy> {
        val rules = content.rules.enemies
        val starts = building.rooms.filter { it.id != entry }.flatMap { room ->
            val weights = content.rooms.getValue(room.type).threatWeights
            listOf(
                Start(room.id, EnemyKind.SHAMBLER, rules.shambler, awake = true, weights.shambler),
                Start(room.id, EnemyKind.SLEEPER, rules.sleeper, awake = false, weights.sleeper),
            )
        }
        val usual = List(random.pick(content.buildings.getValue(building.type).threats) + more) { index ->
            val (room, kind, stats, awake) = random.pickWeighted(starts) { it.weight }
            val stranger = strangers.getOrNull(index) ?: return@List Enemy(EnemyId(index), kind, room, stats.health, awake, waits = stats.turnsPerMove, staggered = false)
            val its = when (stranger) {
                EnemyKind.SCREAMER -> rules.screamer
                EnemyKind.RIOT_DEAD -> rules.riotDead
                EnemyKind.BLOATER -> rules.bloater
                else -> rules.crawler
            }
            Enemy(EnemyId(index), stranger, room, its.health, awake = stranger != EnemyKind.CRAWLER, waits = its.turnsPerMove, staggered = false)
        }
        val ward = content.buildings.getValue(building.type).feature as? SleepingWard ?: return usual
        return usual + List(ward.sleepers) { Enemy(EnemyId(usual.size + it), EnemyKind.SLEEPER, checkNotNull(building.feature).room, rules.sleeper.health, awake = false, waits = rules.sleeper.turnsPerMove, staggered = false) }
    }
}

/** Keeps the order of the new kinds apart from everything else that a seed decides. */
private const val STRANGERS = 0x5CEA4L

/** Keeps the numbers of places apart from those of days. */
private const val PLACES = 1_000_000
private const val TRIPS = 2_000_000
private const val THINGS = 4_000_000

/** One kind of enemy starting in one room. */
private data class Start(
    val room: RoomId,
    val kind: EnemyKind,
    val stats: WalkerRules,
    val awake: Boolean,
    val weight: Int,
)
