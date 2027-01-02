package dev.whatsleft.worldgen

import dev.whatsleft.content.DangerLevel
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Glass
import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.SleepingWard
import dev.whatsleft.content.TownPlace
import dev.whatsleft.model.Building
import dev.whatsleft.model.BuildingId
import dev.whatsleft.model.BuildingTypeId
import dev.whatsleft.model.Door
import dev.whatsleft.model.DoorState
import dev.whatsleft.model.Enemy
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.Features
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Home
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.LeftPlace
import dev.whatsleft.model.Meeting
import dev.whatsleft.model.Neighborhood
import dev.whatsleft.model.Plight
import dev.whatsleft.model.Raid
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.model.Room
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.SearchState
import dev.whatsleft.model.Snapshot
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.SurvivorId
import dev.whatsleft.model.shuffled

/** Makes a new home with a fresh survivor in it, and the places around it. */
class RaidGenerator(private val content: GameContent) : Neighborhood {
    private val buildings = BuildingGenerator(content)

    /** The first morning of somebody with this [name] and these [features], or of whoever is first in the content. */
    fun startHome(seed: Long, name: String? = null, features: Features? = null, falls: Int? = null): GameState {
        val rules = content.rules
        val home = Home(seed, day = 1, hour = 0, danger = 1, stash = rules.home.stash.map { ItemStack(it.item, it.count) }, searched = emptyMap(), garden = rules.home.garden.start, boards = FenceSide.entries.associateWith { rules.home.fence.boards }, falls = falls)
        return atHome(home, survivor().let { it.copy(name = name ?: it.name, features = features) }, turn = 0)
    }

    /** At this [home], with nobody but the [survivor]. */
    fun atHome(home: Home, survivor: Survivor, turn: Int): GameState {
        // Any building will do, because it is behind the survivor.
        val behind = raid(BuildingId(0), content.buildings.keys.first(), home.seed, day = 1, USUAL_DANGER, RandomStreams.fromSeed(home.seed))
        return GameState.alone(turn, survivor, behind.copy(status = RaidStatus.LEFT), home)
    }

    /** The chances of one trip. They depend on the place and the day, and on nothing that happened before. */
    fun randomFor(home: Home, to: BuildingId): RandomStreams = RandomStreams.fromSeed(mix(mix(home.seed, TRIPS + home.day).nextLong(), to.value).nextLong())

    private fun survivor() = content.rules.survivor.let {
        Survivor(SurvivorId(1), content.rules.home.names.first().name, it.health, it.energy, it.stats, pack = emptyList(), inHand = null, worn = emptySet())
    }

    /** Straight into a building of this type on the first day, with nothing in the pack. */
    fun start(seed: Long, type: BuildingTypeId): Snapshot {
        val random = RandomStreams.fromSeed(seed)
        val home = Home(seed, day = 1, hour = content.town.near, danger = 1, stash = emptyList(), searched = emptyMap())
        val state = GameState.alone(turn = 0, survivor(), raid(BuildingId(1), type, seed, day = 1, USUAL_DANGER, random), home)
        return Snapshot(state, random.positions())
    }

    /**
     * What is inside comes from the place and when it was last searched, and not from the day, so one that is still waiting is the same tomorrow.
     * It is only built for whoever goes in.
     */
    override fun open(home: Home, place: BuildingId): Raid {
        val left = home.left.firstOrNull { it.place == place } ?: return open(home, content.town.place(place), home.searched[place] ?: 0)
        return asLeft(left, open(home, content.town.place(place), left.since))
    }

    /** One [place] around this [home] that was last searched on the day [since]. */
    private fun open(home: Home, place: TownPlace, since: Int): Raid {
        val seed = mix(mix(home.seed, PLACES + place.number.value).nextLong(), since).nextLong()
        val type = checkNotNull(place.building) { "${place.name} isn't built yet" }
        val raid = raid(place.number, type, home.seed, home.danger, content.town.dangerOf(place), RandomStreams.fromSeed(seed)).copy(since = since)
        val find = findAt(home, place) ?: return raid
        // Something for the home takes the place of everything but the food. Anything else comes on top.
        val isForHome = ItemTag.HOME in content.items.getValue(find).tags
        return raid.copy(building = raid.building.let { building ->
            building.copy(prize = building.prize.copy(holds = listOf(ItemStack(find, 1)) + building.prize.holds.filter { stack -> !isForHome || ItemTag.FOOD in content.items.getValue(stack.item).tags }))
        })
    }

    /** The same building once somebody was in it, with what they lost there. What they searched is searched, and nobody new has come in. */
    private fun asLeft(left: LeftPlace, raid: Raid) = raid.copy(
        building = raid.building.let { building ->
            building.copy(
                rooms = building.rooms.map { if (it.id in left.searched) it.copy(loot = emptyList(), search = SearchState.SEARCHED_CAREFULLY) else it },
                prize = if (left.prizeOpened) building.prize.copy(holds = emptyList(), opened = true) else building.prize,
                feature = building.feature?.let { it.copy(used = it.used || left.featureUsed) },
            )
        },
        enemies = raid.enemies.take(left.dead), meeting = null, packs = left.packs,
    )

    /** What only this neighborhood has, when it is in this [place]. Around each home it is in another one. Null when the home has it or something better. */
    private fun findAt(home: Home, place: TownPlace): ItemTypeId? {
        val town = content.town
        val part = town.neighborhood(place.neighborhood)
        val places = town.places.filter { it.neighborhood == part.id && it.building != null }
        if (mix(home.seed, FINDS + town.neighborhoods.indexOf(part)).pick(places) != place) return null
        val cooks = content.items.getValue(part.find).cooks
        val isBeaten = cooks != null && home.things.any { thing -> content.items.getValue(thing).cooks.let { it != null && it <= cooks } }
        return part.find.takeIf { it !in home.things && !isBeaten }
    }

    private fun mix(seed: Long, number: Int) = RandomStream(seed xor RandomStream(number.toLong()).nextLong())

    private fun raid(id: BuildingId, type: BuildingTypeId, seed: Long, day: Int, danger: Int, random: RandomStreams): Raid {
        val rules = content.rules.danger
        val level = content.town.danger[danger - 1]
        // Its own chances, or everything else in the building would change with it.
        val chance = RandomStream(RandomStream(random.city.position xor MEETING).nextLong())
        val building = buildings.generate(id, type, random, level.moreFinds)
        val entry = building.passages.first { it.id == building.frontDoor }.from
        // Whoever is in here hides where none of the dead are.
        val meeting = if (chance.nextInt(100) < content.rules.meetings.percent) meeting(building, entry, chance) else null
        // Through glass all of it can be seen from the door. Whoever waits in there is only met up close.
        val glass = (content.buildings.getValue(type).feature as? Glass)?.rooms.orEmpty()
        val enemies = placeEnemies(building, entry, meeting?.room, level, rules.moreDead(day), List(rules.strangers.count(day)) { stranger(seed, day) }, random.combat)
        return Raid(
            building = building.copy(rooms = building.rooms.map { if (it.id == entry || it.type in glass && it.id != meeting?.room) it.copy(seen = true) else it }),
            danger = danger,
            room = entry,
            noise = 0,
            startedAt = 0,
            enemies = enemies,
            nextEnemy = EnemyId(enemies.size),
            arrivals = emptyList(),
            lures = emptyList(),
            status = RaidStatus.ACTIVE,
            meeting = meeting,
        )
    }

    /** Mostly close by. Whoever is behind nothing but locked doors is locked in. Null when there is no such room. */
    private fun meeting(building: Building, entry: RoomId, random: RandomStream): Meeting? {
        val ward = building.feature?.room?.takeIf { content.buildings.getValue(building.type).feature is SleepingWard }
        val rooms = building.rooms.filter { it.id != entry && it.under == null && it.id != ward }.ifEmpty { return null }
        val near = rooms.filter { room -> building.passages.any { setOf(it.from, it.to) == setOf(entry, room.id) } }
        val room = random.pick(if (near.isNotEmpty() && random.nextInt(100) < content.rules.meetings.nearPercent) near else rooms).id
        val isLocked = building.passages.filter { it.from == room || it.to == room }.all { it is Door && it.state == DoorState.LOCKED }
        val plight = if (isLocked) Plight.LOCKED_IN else random.pick(listOf(Plight.HURT, Plight.HIDING))
        val how = content.rules.meetings.plights.getValue(plight)
        val person = Survivor(SurvivorId(0), random.pick(content.rules.meetings.names).name, how.health, how.energy, content.rules.survivor.stats, how.pack.map { ItemStack(it.item, it.count) }, how.inHand, worn = emptySet())
        return Meeting(person, plight, room, random.pick(how.lines))
    }

    /** The new kind of this [day]. The order is another around each home, and starts over after the last. */
    private fun stranger(seed: Long, day: Int): EnemyKind {
        val order = RandomStream(seed xor STRANGERS).shuffled(listOf(EnemyKind.SCREAMER, EnemyKind.RIOT_DEAD, EnemyKind.BLOATER, EnemyKind.CRAWLER))
        return order[(day - content.rules.danger.strangers.fromDay) % order.size]
    }

    /** They stand in groups, mostly where there is something to find, and never in the room that is [free]. The [strangers] take the place of the usual kinds. */
    private fun placeEnemies(building: Building, entry: RoomId, free: RoomId?, level: DangerLevel, more: Int, strangers: List<EnemyKind>, random: RandomStream): List<Enemy> {
        val groups = content.rules.danger.groups
        val type = content.buildings.getValue(building.type)
        val rooms = building.rooms.filter { it.id != entry && it.id != free }
        val isGood = { room: Room -> room.id == building.prize.room || room.loot.any { stack -> content.items.getValue(stack.item).tags.any { it in groups.tags } } }
        val places = mutableListOf<RoomId>()
        var left = (random.pick(type.threats) * level.deadPercent + 50) / 100 + more
        fun put(room: RoomId, count: Int) = repeat(count.coerceAtMost(left)) {
            places += room
            left--
        }
        if (random.nextInt(100) < groups.firstPercent) put(entry, 1 + random.nextInt(groups.mostInFirst))
        for (room in random.shuffled(rooms.filter(isGood)).sortedBy { it.id != building.prize.room }) if (random.nextInt(100) < groups.percent) put(room.id, random.pick(groups.size))
        // Whoever is left stands anywhere, in ones and twos.
        // A small room is full some time.
        fun hasSpace(room: Room) = places.count { it == room.id } < room.area.width * room.area.height + MORE_THAN_SQUARES
        while (left > 0) put(random.pickWeighted(rooms.filter(::hasSpace).ifEmpty { rooms }) { room -> content.rooms.getValue(room.type).threatWeights.run { shambler + sleeper } }.id, 1 + random.nextInt(2))
        val usual = places.mapIndexed { index, room ->
            strangers.getOrNull(index)?.let { return@mapIndexed Enemy(EnemyId(index), it, room, awake = it != EnemyKind.CRAWLER) }
            // How dangerous the place is decides it, but some rooms only ever have one of the two.
            val weights = content.rooms.getValue(building.rooms.first { it.id == room }.type).threatWeights
            val isUp = random.nextInt(100) < if (weights.shambler == 0) 0 else if (weights.sleeper == 0) 100 else level.awakePercent
            Enemy(EnemyId(index), if (!isUp) EnemyKind.SLEEPER else if (random.nextInt(100) < groups.runnerPercent) EnemyKind.RUNNER else EnemyKind.SHAMBLER, room, isUp)
        }
        val ward = type.feature as? SleepingWard ?: return usual
        return usual + List(ward.sleepers) { Enemy(EnemyId(usual.size + it), EnemyKind.SLEEPER, checkNotNull(building.feature).room, awake = false) }
    }
}

/** Keeps the order of the new kinds apart from everything else that a seed decides. */
private const val STRANGERS = 0x5CEA4L

/** Keeps whoever can be met apart as well. */
private const val MEETING = 0x3EE71L

/** Keeps the numbers of places apart from those of days. */
private const val PLACES = 1_000_000
private const val TRIPS = 2_000_000
private const val FINDS = 4_000_000

/** With this one a building has as many of the dead as its kind says. */
private const val USUAL_DANGER = 2

/** One for each square of a room, and so many more. */
private const val MORE_THAN_SQUARES = 2
