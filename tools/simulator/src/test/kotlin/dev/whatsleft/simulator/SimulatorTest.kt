package dev.whatsleft.simulator

import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.model.*
import dev.whatsleft.worldgen.RaidGenerator
import java.util.concurrent.ConcurrentHashMap
import java.util.stream.LongStream
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private val content = loadContent()
private val simulator = Simulator(content)

/** 1,000 runs by each bot, played once for all tests. They are outside the class because each test gets its own copy of that. */
private val runs: Map<Style, List<RunResult>> by lazy {
    Style.entries.associateWith { style ->
        (1L..1_000L step 100).toList().parallelStream().map { simulator.play(style, it..<it + 100) }.toList().flatten()
    }
}

class SimulatorTest {
    @Test
    fun `every bot finishes 1,000 runs and always has a legal action`() {
        for ((style, results) in runs) {
            assertEquals(1_000, results.size)
            assertEquals(emptyList(), results.filter { it.isBroken }, style.name)
            assertEquals(content.buildings.keys, results.flatMap { it.raids }.map { it.building }.toSet())
        }
    }

    @Test
    fun `no way of fighting is best against every kind of the dead`() {
        val duels = Duels(content, 5_000)
        // Walking out costs the least, but whatever was in the room stays there.
        val best = EnemyKind.entries.associateWith { kind -> (Way.entries - Way.GO).minBy { duels.fight(kind, it).price } }
        assertEquals(Way.KNIFE, best[EnemyKind.SCREAMER], "$best")
        assertEquals(Way.AXE, best[EnemyKind.RIOT_DEAD], "$best")
        assertEquals(Way.PISTOL, best[EnemyKind.BLOATER], "$best")
        assertTrue(EnemyKind.entries.all { duels.fight(it, Way.GO).price < duels.fight(it, best.getValue(it)).price })
    }

    /** The limits were set in W-34, before the newer types were made. A police station has the best prize, and may be deadlier. The clinic has a ward full of sleepers since W-62, which is meant to go badly for whoever searches among them. */
    @Test
    fun `no type of building is far deadlier or richer than the first three`() {
        val first = listOf("house", "pharmacy", "hardware_store").map { BuildingTypeId("building.$it") }
        val wrong = mutableListOf<String>()
        for (style in Style.entries.filter { it.goal == Goal.EVERYTHING }) {
            val results = (1L..10_000L step 100).toList().parallelStream().map { simulator.play(style, it..<it + 100, days = 1) }.toList().flatten()
            // Only first buildings, because bots reach the later ones with wounds that say nothing about the type.
            val raids = results.mapNotNull { it.raids.firstOrNull() }.groupBy { it.building }
            fun check(what: String, highest: (Double) -> Double, value: (List<RaidResult>) -> Double) {
                val measured = raids.mapValues { value(it.value) }
                val known = first.map(measured::getValue)
                // Careful bots die too rarely for a lower limit to mean anything.
                val lowest = if (what == "deaths" && style == Style.CAREFUL) 0.0 else 0.75 * known.min()
                for ((type, amount) in measured) {
                    val slack = when (type.value) {
                        "building.clinic" -> 1.5
                        "building.police_station" -> 1.2
                        else -> 1.0
                    }
                    if (amount !in lowest / slack..highest(known.max()) * slack) wrong += "$style, ${type.value}: $what $amount, others $known"
                }
            }
            check("deaths", { if (style == Style.CAREFUL) it + 1 else 1.4 * it }) { all -> 100.0 * all.count { it.died } / all.size }
            check("loot", { 1.25 * it }) { all -> all.map { it.found }.average() }
        }
        assertEquals(emptyList(), wrong)
    }

    /** The bots only go where a sensible player would. This one ends up everywhere else. */
    @Test
    fun `a player who does anything at all always has a legal action`() {
        val used = ConcurrentHashMap.newKeySet<String>()
        val made = ConcurrentHashMap.newKeySet<RecipeId>()
        LongStream.rangeClosed(1, 3_000).parallel().forEach { seed ->
            val dice = RandomStream(seed)
            val result = simulator.play(seed, { view ->
                // Leaving at once would hide the later states, so it stays until nothing else is left.
                val staying = view.legal.filter { it !is GameAction.Leave }.ifEmpty { view.legal }
                staying[dice.nextInt(staying.size)].also { used += it::class.simpleName!!; (it as? GameAction.Craft)?.let { craft -> made += craft.recipe } }
            }, days = 15, strangers = true)
            assertTrue(result.ending != Ending.STUCK, "Stuck on day ${result.days} from seed $seed")
        }
        val all = setOf("Move", "OpenPrize", "Learn", "Search", "UnlockDoor", "ForceDoor", "BreakWindow", "Strike", "Shove", "Shoot", "SlipPast", "SprintPast", "UseItem", "HoldItem", "WearItem", "TakeOffItem", "DropItem", "TakeItem", "Craft", "TakeDownBoards", "GoOut", "PutAway", "TakeAlong", "UseFeature", "LieLow", "Sleep", "Nap", "Read", "Tend", "Harvest", "Cook", "Defend", "BreakUp", "BuildBench", "Improve", "Fortify", "FaceHerd", "HoldFence", "Flee", "MoveIn")
        // Making armor takes more scrap than somebody who does anything at all ever saves up.
        assertEquals(all, used - setOf("Leave", "Make"))
        assertEquals(content.recipes.keys, made.toSet())
    }

    /** Done when, W-81. Without a reason to go out, there is no game. */
    @Test
    fun `a garden and a bed are not enough to hold off three herds`() {
        val homebody = simulator.play(Style.CAREFUL, 1L..500L, days = 40, goesOut = false)
        assertTrue(homebody.none { it.isBroken })
        assertTrue(homebody.all { it.herdsMet > 0 && it.raids.isEmpty() })
        assertTrue(homebody.all { it.herdsHeld < 3 }, "${homebody.groupingBy { it.herdsHeld }.eachCount()}")
    }

    /** Done when, W-81. */
    @Test
    fun `searching the first rooms and leaving is no better than being careful`() {
        val (careful, hopper) = listOf(Style.CAREFUL, Style.QUICK).map { runs.getValue(it) }
        assertTrue(hopper.map { it.days }.average() <= careful.map { it.days }.average(), "Days: ${hopper.map { it.days }.average()} and ${careful.map { it.days }.average()}")
        assertTrue(hopper.map { it.herdsHeld }.average() <= careful.map { it.herdsHeld }.average(), "Herds: ${hopper.map { it.herdsHeld }.average()} and ${careful.map { it.herdsHeld }.average()}")
    }

    /** Done when, W-81. The bots only work the quiet way. */
    @Test
    fun `whoever is quiet at home is only ever visited by a herd`() {
        for ((style, results) in runs) assertEquals(0, results.sumOf { it.visitors }, style.name)
    }

    /** Done when, W-81. */
    @Test
    fun `the careful bot nearly always holds off the first herd`() {
        val met = runs.getValue(Style.CAREFUL).filter { it.herdsMet > 0 }
        val held = 100.0 * met.count { it.herdsHeld > 0 } / met.size
        assertTrue(met.size > 100 && held >= 95, "$held% of ${met.size}")
    }

    @Test
    fun `the same seeds give the same results`() {
        for (style in Style.entries) assertEquals(simulator.play(style, 1L..100L), simulator.play(style, 1L..100L))
    }

    @Test
    fun `a bot never uses what a player could not see`() {
        val engine = Engine(content, RaidGenerator(content))
        for (style in Style.entries) LongStream.rangeClosed(1, 150).parallel().forEach { seed ->
            val random = RandomStreams.fromSeed(seed)
            var state = RaidGenerator(content).startHome(seed)
            val bot = Bot(style, content)
            val blinkered = Bot(style, content)
            while (!state.isOver && state.home.day <= 30) {
                val action = bot.choose(View(state, engine))
                assertEquals(action, blinkered.choose(View(state.withoutTheUnseen(), engine)), "$style, seed $seed")
                state = engine.reduce(state, action, random).state
            }
        }
    }

    /** Takes away the dead in unseen rooms, all loot, what is behind doors between unseen rooms, and what is in the other places. */
    private fun GameState.withoutTheUnseen(): GameState {
        val seen = raid.building.rooms.filter { it.seen }.map { it.id }.toSet()
        val building = raid.building.copy(
            rooms = raid.building.rooms.map {
                if (it.id in seen) it.copy(loot = emptyList())
                else it.copy(loot = emptyList(), type = RoomTypeId("room.unknown"), search = SearchState.SEARCHED_CAREFULLY)
            },
            passages = raid.building.passages.filter { it.from in seen || it.to in seen },
        )
        return copy(
            raid = raid.copy(building = building, enemies = raid.enemies.filter { it.room in seen }),
            // The survivor knows where to go next and how risky it is, but not what is inside.
            home = home.copy(places = home.places.map { raid.copy(building = raid.building.copy(it.building.id), risky = it.risky) }),
        )
    }

    @Test
    fun `the report shows how far each bot gets, and each building on its own`() {
        fun raid(turns: Int, noise: Int, found: Int, died: Boolean = false, building: String = "house") =
            RaidResult(BuildingTypeId("building.$building"), risky = false, died, turns, noise, found, foundForEnergy = 1, foundWithNoUse = 0, energySpent = 3, energyRestored = 2, ranDry = died)
        val text = report(
            mapOf(
                Style.CAREFUL to listOf(
                    RunResult(5, Ending.DIED, listOf(raid(20, 10, 4), raid(10, 30, 2, building = "shop")), days = 9, starved = true, bled = 2, setOf("Board up"), damageTaken = 4, damageBlocked = 1, woreArmor = true),
                    RunResult(6, Ending.ALIVE, listOf(raid(30, 40, 2, died = true)), days = 1, starved = false, bled = 0, emptySet(), damageTaken = 4, damageBlocked = 1, woreArmor = true),
                ),
                Style.GREEDY to listOf(
                    RunResult(5, Ending.DIED, listOf(raid(5, 6, 7)), days = 1, starved = false, bled = 1, emptySet(), damageTaken = 4, damageBlocked = 1, woreArmor = true),
                    RunResult(7, Ending.STUCK, listOf(raid(9, 9, 9), raid(3, 3, 3, building = "shop")), days = 2, starved = false, bled = 0, emptySet(), damageTaken = 4, damageBlocked = 1, woreArmor = true),
                ),
            ),
        ) { it.value.removePrefix("building.") }

        val rows = text.lines().map { it.trim().split(Regex(" {2,}")) }
        assertContains(rows, listOf("Whole runs", "Entered 2", "Entered", "Days", "Most days", "Herds held", "Alive", "Starved", "Health paid", "Turns", "Loot found", "Damage taken", "Wore armor", "Armor stopped", "Could board up"))
        assertContains(rows, listOf("Careful", "50.0%", "1.5 (1-1)", "5.0 (1-1)", "9", "0.00", "50.0%", "50.0%", "1.00", "30.0 (30-30)", "4.0 (2-2)", "4.00", "100.0%", "1.00", "50.0%"))
        assertContains(rows, listOf("shop", "Raids", "Died", "Turns", "Peak noise", "Loot found", "For energy", "No use yet", "Energy spent", "Restored", "Ran dry"))
        assertContains(rows, listOf("Careful", "2", "50.0%", "25.0 (20-20)", "25.0 (10-10)", "3.0 (2-2)", "1.00", "0.00", "3.00", "2.00", "50.0%"))
        assertContains(rows, listOf("Greedy", "1", "0.0%", "3.0 (3-3)", "3.0 (3-3)", "3.0 (3-3)", "1.00", "0.00", "3.00", "2.00", "0.0%"))
        assertContains(text, "PROBLEM: runs that went wrong: 1")
        assertContains(text, "STUCK on day 2 after 12 turns: greedy, seed 7")
    }
}
