package dev.whatsleft.worldgen

import dev.whatsleft.content.Cellar
import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.SleepingWard
import dev.whatsleft.content.Span
import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.distancesFrom
import dev.whatsleft.model.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

private val content = loadContent()
private val generator = RaidGenerator(content)

/** Every type of building for each of 10,000 seeds. Made once for all tests, because that takes longer than checking. */
private val starts: List<Pair<GameState, String>> by lazy {
    content.buildings.keys.flatMap { type -> (1L..10_000L).map { type to it } }.parallelStream()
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

    @Test
    fun `every raid starts with a legal action`() = forEveryRaid { state, name ->
        val actions = engine.legalActions(state)
        assertTrue(GameAction.Search(SearchCare.CAREFUL) in actions, name)
        // The way in is also a way straight back out.
        assertTrue(GameAction.Leave(state.raid.building.frontDoor) in actions, name)
    }

    @Test
    fun `the survivor starts fresh behind the front door`() = forEveryRaid { state, name ->
        val raid = state.raid
        assertEquals(raid.entry(), raid.room, name)
        assertEquals(listOf(raid.room), raid.building.rooms.filter { it.seen }.map { it.id }, name)
        val rules = content.rules.survivor
        assertEquals(listOf(rules.health, rules.stamina), listOf(state.survivor.health, state.survivor.stamina), name)
        assertEquals(listOf(0, 0), listOf(state.turn, raid.noise), name)
        assertEquals(RaidStatus.ACTIVE, raid.status, name)
    }

    @Test
    fun `the dead follow the content and stay out of the entry`() = forEveryRaid { state, name ->
        val raid = state.raid
        val threats = threatsOf(raid.building.type)
        assertTrue(raid.enemies.size in threats.min..threats.max, name)
        assertEquals(raid.enemies.size, raid.enemies.map { it.id }.toSet().size, name)
        assertTrue(raid.enemies.all { it.id.value < raid.nextEnemy.value }, name)
        for (enemy in raid.enemies) {
            assertNotEquals(raid.entry(), enemy.room, name)
            val room = raid.building.rooms.first { it.id == enemy.room }
            val weights = content.rooms.getValue(room.type).threatWeights
            val rules = content.rules.enemies
            val (weight, stats) = when (enemy.kind) {
                EnemyKind.SHAMBLER -> weights.shambler to rules.shambler
                EnemyKind.SLEEPER -> weights.sleeper to rules.sleeper
                else -> error("${enemy.kind} in $name")
            }
            assertTrue(weight > 0, name)
            assertEquals(enemy.kind != EnemyKind.SLEEPER, enemy.awake, name)
            assertEquals(stats.health to stats.turnsPerMove, enemy.health to enemy.waits, name)
        }
    }

    @Test
    fun `every threat count, kind and room turns up`() {
        for ((id, type) in content.buildings) {
            val raids = (1L..1_000L).map { generator.start(it, id).state.raid }
            assertEquals(threatsOf(id).run { min..max }.toSet(), raids.map { it.enemies.size }.toSet())
            val starts = raids.flatMap { raid ->
                raid.enemies.map { enemy -> raid.building.rooms.first { it.id == enemy.room }.type to enemy.kind }
            }
            val rooms = (type.always + type.sometimes.map { it.room } + listOfNotNull((type.feature as? Cellar)?.room)).toSet()
            val expected = rooms.flatMap { room ->
                val weights = content.rooms.getValue(room).threatWeights
                listOf(EnemyKind.SHAMBLER to weights.shambler, EnemyKind.SLEEPER to weights.sleeper)
                    .filter { it.second > 0 }.map { room to it.first }
            }
            assertEquals(expected.toSet(), starts.toSet())
        }
    }

    @Test
    fun `the same seed gives the same raid`() {
        for (type in content.buildings.keys) {
            for (seed in 1L..500L) assertEquals(generator.start(seed, type), generator.start(seed, type))
            assertNotEquals(generator.start(1, type), generator.start(2, type))
        }
    }

    @Test
    fun `there are always two other kinds of building ahead, one of them risky`() {
        val seen = List(2) { mutableSetOf<BuildingTypeId>() }
        for (seed in 1L..500L) {
            val (state, random) = generator.startRun(seed)
            assertEquals(state to random, generator.startRun(seed).let { it.state to it.random })
            var last = state.raid
            var ahead = state.run.ahead
            val ids = mutableListOf(last.building.id)
            for (place in 1..4) {
                assertEquals(listOf(false, true), ahead.map { it.risky })
                assertEquals(3, (ahead + last).map { it.building.type }.toSet().size, "seed $seed")
                for ((raid, types) in ahead.zip(seen)) {
                    types += raid.building.type
                    assertEquals(raid.entry(), raid.room)
                    assertEquals(listOf(raid.room), raid.building.rooms.filter { it.seen }.map { it.id })
                    assertEquals(0 to RaidStatus.ACTIVE, raid.noise to raid.status)
                    assertTrue(raid.enemies.none { it.room == raid.room })
                    val usual = threatsOf(raid.building.type)
                    val more = content.rules.run.moreDead(place + 1, raid.risky)
                    assertTrue(raid.enemies.size in usual.min + more..usual.max + more)
                }
                ids += ahead.map { it.building.id }
                last = ahead[(seed % 2).toInt()]
                ahead = generator.after(state.run, place + 1, last.building.type)
            }
            assertEquals(ids.size, ids.toSet().size)
        }
        for (types in seen) assertEquals(content.buildings.keys, types)
    }

    @Test
    fun `later buildings hold more of the dead, up to a limit, and risky ones more still`() {
        val run = content.rules.run
        val places = 1..(run.moreDeadEvery * (run.mostMoreDead + 3))
        val more = places.map { run.moreDead(it, isRisky = false) }
        assertEquals(0 to run.mostMoreDead, more.first() to more.last())
        assertEquals(more.sorted(), more)
        for (place in places) assertEquals(run.risky.moreDead, run.moreDead(place, isRisky = true) - run.moreDead(place, isRisky = false))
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
    fun `from the third building on there is one new kind at a time, and the first four show all of them`() {
        val new = setOf(EnemyKind.SCREAMER, EnemyKind.RIOT_DEAD, EnemyKind.BLOATER, EnemyKind.CRAWLER)
        val rules = content.rules.run.strangers
        assertEquals(3, rules.fromPlace)
        val firsts = mutableSetOf<EnemyKind>()
        for (seed in 1L..200L) {
            val start = generator.startRun(seed).state
            fun kinds(place: Int) = generator.after(start.run, place - 1, start.raid.building.type).map { raid -> raid.enemies.filter { it.kind in new } }
            assertEquals(emptyList(), start.raid.enemies.filter { it.kind in new } + kinds(2).flatten())
            val met = (3..6).map { place ->
                val (one, other) = kinds(place)
                assertEquals(rules.count(place) to rules.count(place), one.size to other.size)
                assertTrue((one + other).all { it.awake == (it.kind != EnemyKind.CRAWLER) })
                (one + other).map { it.kind }.toSet().single()
            }
            assertEquals(new, met.toSet())
            firsts += met.first()
        }
        assertEquals(new, firsts)
    }

    @Test
    fun `what happens in one building changes nothing in the next`() {
        for (seed in 1L..200L) {
            val start = generator.startRun(seed)
            val random = RandomStreams(start.random)
            val dice = RandomStream(seed)
            var state = start.state
            while (!state.isOver) {
                val actions = engine.legalActions(state).let { all -> all.filter { it !is GameAction.Leave }.ifEmpty { all } }
                val next = engine.reduce(state, actions[dice.nextInt(actions.size)], random).state
                if (next.raid.building.id != state.raid.building.id) {
                    // A flashlight in the pack shows more of it at once.
                    fun Raid.dark() = copy(startedAt = 0, building = building.copy(rooms = building.rooms.map { it.copy(seen = false) }))
                    assertTrue(next.raid.dark() in state.run.ahead.map { it.dark() })
                    assertEquals(generator.after(start.state.run, next.run.behind.size + 1, next.raid.building.type), next.run.ahead)
                }
                state = next
            }
        }
    }

    @Test
    fun `placing the dead never changes the building or its loot`() {
        for (type in content.buildings.keys) {
            for (seed in 1L..500L) {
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
