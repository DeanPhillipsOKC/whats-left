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

/** 10,000 runs by each bot, played once for all tests. They are outside the class because each test gets its own copy of that. */
private val runs: Map<Style, List<RunResult>> by lazy {
    Style.entries.associateWith { style ->
        (1L..10_000L step 100).toList().parallelStream().map { simulator.play(style, it..<it + 100) }.toList().flatten()
    }
}

class SimulatorTest {
    @Test
    fun `every bot finishes 10,000 runs and always has a legal action`() {
        for ((style, results) in runs) {
            assertEquals(10_000, results.size)
            assertEquals(emptyList(), results.filter { it.isBroken }, style.name)
            assertEquals(content.buildings.keys, results.flatMap { it.raids }.map { it.building }.toSet())
            assertEquals(setOf(Ending.DIED), results.map { it.ending }.toSet(), style.name)
        }
    }

    private fun List<RunResult>.averageScore() = map { it.score }.average()

    @Test
    fun `careful play gets the furthest`() {
        val (careful, greedy, reckless) = listOf(Style.CAREFUL, Style.GREEDY, Style.RECKLESS).map { runs.getValue(it).averageScore() }
        assertTrue(careful > greedy && greedy > 1.3 * reckless, "careful $careful, greedy $greedy, reckless $reckless")
    }

    @Test
    fun `going for the prize scores at least as well as leaving after two rooms`() {
        val (quick, prize) = listOf(Style.QUICK, Style.PRIZE).map { runs.getValue(it).averageScore() }
        assertTrue(prize >= quick, "prize $prize, two rooms $quick")
    }

    /** Turns cost energy now, so waiting is a price and never a habit. */
    @Test
    fun `lying low whenever it is calm scores far less than doing it now and then`() {
        val always = (1L..2_000L step 100).toList().parallelStream().map { first ->
            (first..<first + 100).map { seed ->
                val bot = Bot(Style.PRIZE, content)
                simulator.play(seed) { view ->
                    GameAction.LieLow.takeIf { it in view.legal && view.deadSeen.none { dead -> dead.awake } } ?: bot.choose(view)
                }
            }
        }.toList().flatten().averageScore()
        val sometimes = runs.getValue(Style.PRIZE).averageScore()
        assertTrue(always < 0.8 * sometimes, "always $always, sometimes $sometimes")
    }

    @Test
    fun `energy runs out often, but starving is rare`() {
        for ((style, results) in runs) assertTrue(results.count { it.starved } <= results.size / 10, "$style: ${results.count { it.starved }} starved")
        for (style in listOf(Style.GREEDY, Style.FIGHTER, Style.PRIZE)) {
            val raids = runs.getValue(style).flatMap { run -> run.raids.filterIndexed { place, _ -> place in 1..3 } }
            val dry = 100.0 * raids.count { it.ranDry } / raids.size
            assertTrue(dry in 20.0..40.0, "$style ran dry in $dry%")
        }
    }

    @Test
    fun `later buildings hurt more than the first`() {
        fun deaths(style: Style, places: IntRange) = runs.getValue(style).flatMap { run -> run.raids.filterIndexed { index, _ -> index in places } }.let { raids -> raids.count { it.died }.toDouble() / raids.size }
        for (style in Style.entries - Style.RECKLESS) assertTrue(deaths(style, 3..7) > deaths(style, 0..0), "$style: ${deaths(style, 0..0)} and later ${deaths(style, 3..7)}")
    }

    @Test
    fun `no way of fighting is best against every kind of the dead`() {
        // Walking out costs the least, but whatever was in the room stays there.
        val best = EnemyKind.entries.associateWith { kind -> (Way.entries - Way.GO).minBy { duel(content, kind, it, 5_000).price } }
        assertEquals(Way.KNIFE, best[EnemyKind.SCREAMER], "$best")
        assertEquals(Way.AXE, best[EnemyKind.RIOT_DEAD], "$best")
        assertEquals(Way.PISTOL, best[EnemyKind.BLOATER], "$best")
        assertTrue(EnemyKind.entries.all { duel(content, it, Way.GO, 5_000).price < duel(content, it, best.getValue(it), 5_000).price })
    }

    /** The limits were set in W-34, before the newer types were made. A police station has the best prize, and may be deadlier. The clinic has a ward full of sleepers since W-62, which is meant to go badly for whoever searches among them. */
    @Test
    fun `no type of building is far deadlier or richer than the first three`() {
        val first = listOf("house", "pharmacy", "hardware_store").map { BuildingTypeId("building.$it") }
        val wrong = mutableListOf<String>()
        for ((style, results) in runs.filterKeys { it.goal == Goal.EVERYTHING }) {
            // Only first buildings, because bots reach the later ones with wounds that say nothing about the type.
            val raids = results.map { it.raids.first() }.groupBy { it.building }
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
        LongStream.rangeClosed(1, 10_000).parallel().forEach { seed ->
            val dice = RandomStream(seed)
            val result = simulator.play(seed) { view ->
                // Leaving at once would hide the later states, so it stays until nothing else is left.
                val staying = view.legal.filter { it !is GameAction.Leave }.ifEmpty { view.legal }
                staying[dice.nextInt(staying.size)].also { used += it::class.simpleName!!; (it as? GameAction.Craft)?.let { craft -> made += craft.recipe } }
            }
            assertTrue(result.ending != Ending.STUCK, "Stuck in building ${result.raids.size} from seed $seed")
        }
        val all = setOf("Move", "OpenPrize", "Learn", "Search", "UnlockDoor", "ForceDoor", "BreakWindow", "Strike", "Shove", "Shoot", "SlipPast", "SprintPast", "UseItem", "HoldItem", "WearItem", "TakeOffItem", "DropItem", "TakeItem", "Craft", "TakeDownBoards", "GoOn", "UseFeature", "LieLow", "Sleep")
        assertEquals(all, used - "Leave")
        assertEquals(content.recipes.keys, made.toSet())
    }

    @Test
    fun `the same seeds give the same results`() {
        for (style in Style.entries) assertEquals(simulator.play(style, 1L..300L), simulator.play(style, 1L..300L))
    }

    @Test
    fun `a bot never uses what a player could not see`() {
        val engine = Engine(content, RaidGenerator(content))
        for (style in Style.entries) LongStream.rangeClosed(1, 600).parallel().forEach { seed ->
            val start = RaidGenerator(content).startRun(seed)
            val random = RandomStreams(start.random)
            var state = start.state
            val bot = Bot(style, content)
            val blinkered = Bot(style, content)
            while (!state.isOver) {
                val action = bot.choose(View(state, engine))
                assertEquals(action, blinkered.choose(View(state.withoutTheUnseen(), engine)), "$style, seed $seed")
                state = engine.reduce(state, action, random).state
            }
        }
    }

    /** Takes away the dead in unseen rooms, all loot, what is behind doors between unseen rooms, and the buildings ahead. */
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
            run = run.copy(ahead = run.ahead.map { raid.copy(building = raid.building.copy(it.building.id), risky = it.risky) }),
        )
    }

    @Test
    fun `the report shows how far each bot gets, and each building on its own`() {
        fun raid(turns: Int, noise: Int, found: Int, died: Boolean = false, building: String = "house") =
            RaidResult(BuildingTypeId("building.$building"), risky = false, died, turns, noise, found, foundForEnergy = 1, foundWithNoUse = 0, energySpent = 3, energyRestored = 2, ranDry = died)
        val text = report(
            mapOf(
                Style.CAREFUL to listOf(
                    RunResult(5, Ending.DIED, listOf(raid(20, 10, 4), raid(10, 30, 2, building = "shop")), score = 2, starved = true, bled = 2, setOf("Board up"), damageTaken = 4, damageBlocked = 1, woreArmor = true),
                    RunResult(6, Ending.DIED, listOf(raid(30, 40, 2, died = true)), score = 0, starved = false, bled = 0, emptySet(), damageTaken = 4, damageBlocked = 1, woreArmor = true),
                ),
                Style.GREEDY to listOf(
                    RunResult(5, Ending.DIED, listOf(raid(5, 6, 7)), score = 1, starved = false, bled = 1, emptySet(), damageTaken = 4, damageBlocked = 1, woreArmor = true),
                    RunResult(7, Ending.STUCK, listOf(raid(9, 9, 9), raid(3, 3, 3, building = "shop")), score = 0, starved = false, bled = 0, emptySet(), damageTaken = 4, damageBlocked = 1, woreArmor = true),
                ),
            ),
        ) { it.value.removePrefix("building.") }

        val rows = text.lines().map { it.trim().split(Regex(" {2,}")) }
        assertContains(rows, listOf("Whole runs", "Entered 2", "Entered", "Score", "Best score", "Starved", "Health paid", "Turns", "Loot found", "Damage taken", "Wore armor", "Armor stopped", "Could board up"))
        assertContains(rows, listOf("Careful", "50.0%", "1.5 (1-1)", "1.0 (0-0)", "2", "50.0%", "1.00", "30.0 (30-30)", "4.0 (2-2)", "4.00", "100.0%", "1.00", "50.0%"))
        assertContains(rows, listOf("Building 2", "Raids", "Died", "Turns", "Peak noise", "Loot found", "For energy", "No use yet", "Energy spent", "Restored", "Ran dry"))
        // The house is also the first building of both runs. The other table is for the usual ones, not the risky ones.
        assertEquals(2, rows.count { it == listOf("Careful", "2", "50.0%", "25.0 (20-20)", "25.0 (10-10)", "3.0 (2-2)", "1.00", "0.00", "3.00", "2.00", "50.0%") })
        assertEquals(2, rows.count { it == listOf("Greedy", "1", "0.0%", "3.0 (3-3)", "3.0 (3-3)", "3.0 (3-3)", "1.00", "0.00", "3.00", "2.00", "0.0%") })
        assertContains(text, "PROBLEM: runs that went wrong: 1")
        assertContains(text, "STUCK in building 2 after 12 turns: greedy, seed 7")
    }
}
