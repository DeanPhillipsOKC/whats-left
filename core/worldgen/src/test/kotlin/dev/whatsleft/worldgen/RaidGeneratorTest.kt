package dev.whatsleft.worldgen

import dev.whatsleft.content.Glass
import dev.whatsleft.content.Ladder
import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.SleepingWard
import dev.whatsleft.content.Span
import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.distancesFrom
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.town.TownAction
import dev.whatsleft.model.*
import dev.whatsleft.testing.many
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

private val content = loadContent()
private val generator = RaidGenerator(content)

/** Every type of building for each of 10,000 seeds in the deep check. Made once for all tests, because that takes longer than checking. */
private val starts: List<Pair<GameState, String>> by lazy {
    content.buildings.keys.flatMap { type -> (1L..many(deep = 10_000, everyday = 500)).map { type to it } }.parallelStream()
        .map { (type, seed) -> generator.start(seed, type).state to "${type.value} from seed $seed" }.toList()
}

class RaidGeneratorTest {
    private val engine = Engine(content, RaidGenerator(content))

    private fun forEveryRaid(check: (state: GameState, name: String) -> Unit) =
        starts.parallelStream().forEach { (state, name) -> check(state, name) }

    /** With those in a ward, who are always there. */
    private fun threatsOf(type: BuildingTypeId) = content.buildings.getValue(type).run {
        val more = (feature as? SleepingWard)?.sleepers ?: 0
        Span(threats.min + more, threats.max + more)
    }

    private fun Raid.entry() = building.passages.first { it.id == building.frontDoor }.from

    /** The first room, and what is behind glass, but for whoever waits there. */
    private fun Raid.seenFromTheDoor(): List<RoomId> {
        val glass = (content.buildings.getValue(building.type).feature as? Glass)?.rooms.orEmpty()
        return building.rooms.filter { it.id == room || it.type in glass && it.id != meeting?.room }.map { it.id }
    }

    @Test
    fun `every raid starts with a legal action`() = forEveryRaid { state, name ->
        val actions = engine.legalActions(engine.withPlaces(state, RandomStreams.fromSeed(1)))
        assertTrue(IndoorAction.Search(state.you, SearchCare.CAREFUL) in actions, name)
        // The way in is also a way straight back out.
        assertTrue(IndoorAction.Leave(state.you, state.raid.building.frontDoor) in actions, name)
    }

    @Test
    fun `the survivor starts fresh behind the front door`() = forEveryRaid { state, name ->
        val raid = state.raid
        assertEquals(raid.entry(), raid.room, name)
        assertEquals(raid.seenFromTheDoor(), raid.building.rooms.filter { it.seen }.map { it.id }, name)
        val rules = content.rules.survivor
        assertEquals(listOf(rules.health, rules.energy), listOf(state.survivor.health, state.survivor.energy), name)
        assertEquals(listOf(0, 0), listOf(state.turn, raid.noise), name)
        assertEquals(RaidStatus.ACTIVE, raid.status, name)
    }

    @Test
    fun `the dead follow the content, and hardly any are in the entry`() = forEveryRaid { state, name ->
        val raid = state.raid
        val threats = threatsOf(raid.building.type)
        assertTrue(raid.enemies.size in threats.min..threats.max, name)
        assertEquals(raid.enemies.size, raid.enemies.map { it.id }.toSet().size, name)
        assertTrue(raid.enemies.all { it.id.value < raid.nextEnemy.value }, name)
        assertTrue(raid.enemies.count { it.room == raid.entry() } <= content.rules.danger.groups.mostInFirst, name)
        assertTrue(raid.enemies.none { it.room == raid.meeting?.room }, name)
        for (enemy in raid.enemies) {
            val room = raid.building.rooms.first { it.id == enemy.room }
            val weights = content.rooms.getValue(room.type).threatWeights
            val weight = when (enemy.kind) {
                EnemyKind.SHAMBLER, EnemyKind.RUNNER -> weights.shambler
                EnemyKind.SLEEPER -> weights.sleeper
                else -> error("${enemy.kind} in $name")
            }
            assertTrue(weight > 0, name)
            assertEquals(enemy.kind != EnemyKind.SLEEPER, enemy.awake, name)
        }
    }

    /** Done when, W-118. */
    @Test
    fun `there are about 8 in a small building and 16 in a large one, and most rooms with something good have a group`() {
        var (good, held) = 0 to 0
        val (small, large) = content.buildings.keys.partition { it.value != "building.school" }
        for (type in small + large) {
            val raids = (1L..500L).map { generator.start(it, type).state.raid }
            val usual = raids.map { it.enemies.size }.average()
            assertTrue(if (type in small) usual in 6.0..10.5 else usual in 14.0..18.0, "$type has $usual")
            for (raid in raids) for (room in raid.building.rooms) if (room.id != raid.entry() && room.id != raid.meeting?.room && (room.id == raid.building.prize.room || room.loot.any { stack -> content.items.getValue(stack.item).tags.any { it in content.rules.danger.groups.tags } })) {
                good++
                if (raid.enemies.count { it.room == room.id } > 1) held++
            }
        }
        assertTrue(held * 100 > good * 60, "$held of $good")
    }

    @Test
    fun `every threat count, kind and room turns up`() {
        for ((id, type) in content.buildings) {
            val raids = (1L..1_000L).map { generator.start(it, id).state.raid }
            assertEquals(threatsOf(id).run { min..max }.toSet(), raids.map { it.enemies.size }.toSet())
            val starts = raids.flatMap { raid ->
                raid.enemies.filter { it.kind != EnemyKind.RUNNER }.map { enemy -> raid.building.rooms.first { it.id == enemy.room }.type to enemy.kind }
            }
            val rooms = (raids.map { raid -> raid.building.rooms.first { it.id == raid.entry() }.type } + type.always + type.sometimes.map { it.room } + listOfNotNull((type.feature as? Ladder)?.room)).toSet()
            val expected = rooms.flatMap { room ->
                val weights = content.rooms.getValue(room).threatWeights
                listOf(EnemyKind.SHAMBLER to weights.shambler, EnemyKind.SLEEPER to weights.sleeper)
                    .filter { it.second > 0 }.map { room to it.first }
            }
            assertEquals(emptySet(), (expected - starts.toSet()).toSet(), "$id")
            assertEquals(emptySet(), starts.toSet() - expected.toSet(), "$id")
        }
    }

    @Test
    fun `the same seed gives the same raid`() {
        for (type in content.buildings.keys) {
            for (seed in 1L..many(deep = 500, everyday = 100)) assertEquals(generator.start(seed, type), generator.start(seed, type))
            assertNotEquals(generator.start(1, type), generator.start(2, type))
        }
    }

    /** Everywhere that somebody can go. */
    private val places = content.town.places.filter { it.building != null }

    private fun everywhere(home: Home) = places.map { generator.open(home, it.number) }

    /** Done when, W-86: somewhere in each neighborhood is something that no other one has, and something for the home is never there twice. */
    @Test
    fun `each neighborhood has one thing of its own in one of its places, unless there is something as good at home`() {
        val parts = content.town.neighborhoods
        val finds = parts.map { it.find }
        val at = parts.associateWith { mutableSetOf<BuildingId>() }
        for (seed in 1L..40L) {
            val home = generator.startHome(seed).home
            fun found(home: Home) = everywhere(home).flatMap { raid -> raid.building.prize.holds.filter { it.item in finds }.map { raid.building.id to it.item } }
            val found = found(home)
            assertEquals(finds, found.sortedBy { (_, item) -> finds.indexOf(item) }.map { it.second })
            for ((place, item) in found) {
                val part = parts.first { it.find == item }
                assertEquals(part.id, content.town.place(place).neighborhood)
                at.getValue(part) += place
                // Something for the home takes the place of what else is in there, but for the food. Anything else comes on top.
                val holds = generator.open(home, place).building.prize.holds
                val usual = content.buildings.getValue(content.town.place(place).building!!).prize.holds
                val stays = if (ItemTag.HOME in content.items.getValue(item).tags) usual.filter { ItemTag.FOOD in content.items.getValue(it.item).tags } else usual
                assertEquals(listOf(item) + stays.map { it.item }, holds.map { it.item })
            }
            val own = finds.filter { ItemTag.HOME in content.items.getValue(it).tags }
            assertEquals(finds - own.toSet(), found(home.copy(things = own)).map { it.second }.sortedBy(finds::indexOf))
            assertTrue(found(home.copy(things = listOf(ItemTypeId("item.hot_plate")))).none { content.items.getValue(it.second).cooks != null })
        }
        // Around another home it is somewhere else.
        for ((part, found) in at) assertEquals(places.filter { it.neighborhood == part.id }.map { it.number }.toSet(), found, part.name)
    }

    /** Done when, W-78. */
    @Test
    fun `there is scrap in most rooms of every kind, and never in the first`() {
        val rules = content.rules.home.scrap
        val rooms = starts.flatMap { (state, name) ->
            assertTrue(state.raid.building.rooms.first { it.id == state.raid.room }.loot.none { it.item == rules.item }, name)
            state.raid.building.rooms.filter { it.id != state.raid.room }
        }
        for ((type, all) in rooms.groupBy { it.type }) {
            val percent = all.count { room -> room.loot.any { it.item == rules.item } } * 100.0 / all.size
            // Fewer rooms are further off by chance.
            val off = many(deep = 3, everyday = 8)
            assertTrue(percent in (rules.percent - off).toDouble()..(rules.percent + off).toDouble(), "$type: $percent")
        }
    }

    /** Done when, W-86. */
    @Test
    fun `danger decides how many of the dead are in a place, and downtown has the most`() {
        val rules = content.rules.danger
        assertEquals(listOf(60, 100, 175), content.town.danger.map { it.deadPercent })
        for (seed in 1L..many(deep = 100, everyday = 20)) for (day in listOf(1, 9)) {
            val home = generator.startHome(seed).home.copy(day = day, danger = day)
            for (place in places) {
                val raid = generator.open(home, place.number)
                assertEquals(place.building to content.town.dangerOf(place), raid.building.type to raid.danger)
                assertEquals(raid.entry(), raid.room)
                assertEquals(raid.seenFromTheDoor(), raid.building.rooms.filter { it.seen }.map { it.id })
                assertEquals(0 to RaidStatus.ACTIVE, raid.noise to raid.status)
                assertTrue(raid.enemies.count { it.room == raid.room } <= rules.groups.mostInFirst)
                val type = content.buildings.getValue(raid.building.type)
                val percent = content.town.danger[raid.danger - 1].deadPercent
                fun dead(usual: Int) = (usual * percent + 50) / 100 + rules.moreDead(day) + ((type.feature as? SleepingWard)?.sleepers ?: 0)
                assertTrue(raid.enemies.size in dead(type.threats.min)..dead(type.threats.max), "${place.name}: ${raid.enemies.size}")
            }
        }
        val downtown = NeighborhoodId("neighborhood.copper_square")
        assertTrue(content.town.neighborhoods.all { it.id == downtown || it.danger < content.town.neighborhood(downtown).danger })
    }

    @Test
    fun `a place that is still waiting is the same on another day, and another one once it was searched`() {
        for (seed in 1L..many(deep = 50, everyday = 10)) {
            val home = generator.startHome(seed).home
            fun Raid.plan() = building.copy(rooms = building.rooms.map { it.copy(loot = emptyList()) })
            val first = everywhere(home).map { it.plan() }
            assertEquals(first, everywhere(home.copy(day = 30)).map { it.plan() })
            val again = everywhere(home.copy(day = 30, searched = places.associate { it.number to 1 })).map { it.plan() }
            assertTrue(first.zip(again).all { (one, other) -> one != other })
        }
    }

    @Test
    fun `later days hold more of the dead, up to a limit`() {
        val danger = content.rules.danger
        val more = (1..(danger.moreDeadEvery * (danger.mostMoreDead + 3))).map(danger::moreDead)
        assertEquals(0 to danger.mostMoreDead, more.first() to more.last())
        assertEquals(more.sorted(), more)
    }

    @Test
    fun `a new home starts with what the rules say, and the survivor sees it from outside`() {
        val state = generator.startHome(3)
        assertTrue(state.isAtHome && !state.isOver)
        assertEquals(content.rules.home.stash.map { it.item to it.count }, state.home.stash.map { it.item to it.count })
        assertEquals(emptyList(), state.survivor.pack)
    }

    @Test
    fun `every building has a meal that no locked door is in front of, and it is only in the first room when that is shut in`() {
        for (type in content.buildings.keys) for (seed in 1L..500L) {
            val raid = generator.start(seed, type).state.raid
            val open = distancesFrom(raid.room, raid.building) { it is Door && it.state == DoorState.UNLOCKED }
            val meals = raid.building.rooms.filter { room -> room.loot.any { ItemTag.FOOD in content.items.getValue(it.item).tags } }
            assertTrue(meals.any { it.id in open && (it.id != raid.room || open.size == 1) }, "${type.value}, seed $seed")
        }
    }

    @Test
    fun `from the third day on there is one new kind at a time, and the first four show all of them`() {
        val new = setOf(EnemyKind.SCREAMER, EnemyKind.RIOT_DEAD, EnemyKind.BLOATER, EnemyKind.CRAWLER)
        val rules = content.rules.danger.strangers
        assertEquals(3, rules.fromDay)
        val firsts = mutableSetOf<EnemyKind>()
        for (seed in 1L..200L) {
            val home = generator.startHome(seed).home
            fun kinds(day: Int) = places.take(3).map { generator.open(home.copy(day = day, danger = day), it.number) }.map { raid -> raid.enemies.filter { it.kind in new } }
            assertEquals(emptyList(), (kinds(1) + kinds(2)).flatten())
            val met = (3..6).map { day ->
                val places = kinds(day)
                assertEquals(List(3) { rules.count(day) }, places.map { it.size })
                assertTrue(places.flatten().all { it.awake == (it.kind != EnemyKind.CRAWLER) })
                places.flatten().map { it.kind }.toSet().single()
            }
            assertEquals(new, met.toSet())
            firsts += met.first()
        }
        assertEquals(new, firsts)
    }

    @Test
    fun `what happens in one place changes nothing in another`() {
        for (seed in 1L..many(deep = 60, everyday = 15)) {
            val dice = RandomStream(seed)
            val random = RandomStreams.fromSeed(seed)
            var state = generator.startHome(seed)
            repeat(400) {
                if (state.isOver) return@repeat
                val actions = engine.legalActions(state)
                val action = actions[dice.nextInt(actions.size)]
                val next = engine.reduce(state, action, random).state
                if (action is TownAction.GoOut) {
                    // A flashlight in the pack shows more of it at once, and everybody has a place now. A pack that was lost there is moved out of the furniture.
                    fun Raid.dark() = copy(startedAt = 0, team = emptyList(), crowd = null, enemies = emptyList(), building = building.copy(rooms = building.rooms.map { it.copy(seen = false) }), packs = packs.map { it.copy(at = Place(0, 0)) })
                    assertEquals(RaidGenerator(content).open(state.home, action.to).dark(), next.raid.dark())
                }
                state = next
            }
        }
    }

    @Test
    fun `placing the dead never changes the building or its loot`() {
        for (type in content.buildings.keys) {
            for (seed in 1L..many(deep = 500, everyday = 100)) {
                val random = RandomStreams.fromSeed(seed)
                val alone = BuildingGenerator(content).generate(BuildingId(1), type, random)
                val raid = generator.start(seed, type)
                assertEquals(alone, raid.state.raid.building.copy(rooms = raid.state.raid.building.rooms.map { it.copy(seen = false) }))
                // The snapshot carries on where setting up stopped.
                val used = random.positions()
                assertEquals(used.city to used.loot, raid.random.city to raid.random.loot)
                assertNotEquals(used.combat, raid.random.combat)
            }
        }
    }
}
