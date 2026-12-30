package dev.whatsleft.simulator

import dev.whatsleft.content.Outcome
import dev.whatsleft.content.Product
import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.indoors.IndoorAction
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

/** More than 1,000 games, played once for all tests. They are outside the class because each test gets its own copy of that. */
private val runs: Map<Style, List<RunResult>> by lazy { Style.entries.associateWith { simulator.play(it, 1L..EACH, days = 15) } }

private const val EACH = 170L

class SimulatorTest {
    @Test
    fun `every bot finishes all of its 170 games and always has a legal action`() {
        for ((style, results) in runs) {
            assertEquals(EACH.toInt(), results.size)
            assertEquals(emptyList(), results.filter { it.isBroken }, style.name)
            assertEquals(content.buildings.keys, results.flatMap { it.raids }.map { it.building }.toSet())
        }
    }

    /** The bots only go where a sensible player would. This one ends up everywhere else. */
    @Test
    fun `a player who does anything at all always has a legal action`() {
        val used = ConcurrentHashMap.newKeySet<String>()
        val made = ConcurrentHashMap.newKeySet<RecipeId>()
        LongStream.rangeClosed(1, 4_000).parallel().forEach { seed ->
            val dice = RandomStream(seed)
            val result = simulator.play(seed, { view ->
                // Leaving at once would hide the later states, so some stay until nothing else is left. The others get home alive now and then.
                val out = view.legal.firstOrNull { it is IndoorAction.Leave }.takeIf { seed % 4 > 0 && dice.nextInt(4) == 0 }
                val places = if (out != null || view.isHome || dice.nextInt(3) > 0) emptyList() else view.reach(Pace.entries[dice.nextInt(2)]).keys.toList()
                val staying = view.legal.filter { it !is IndoorAction.Leave && it !is IndoorAction.LieLow }.ifEmpty { view.legal }
                // A locked door and a screwdriver seldom come together, so that chance is always taken.
                val rare = view.legal.firstOrNull { it is IndoorAction.PickLock }
                (rare ?: out ?: if (places.isEmpty()) staying[dice.nextInt(staying.size)] else FightAction.Walk(view.you, places[dice.nextInt(places.size)])).also { used += (it as? HomeAction.Work)?.job?.value ?: it::class.simpleName!!; (it as? IndoorAction.Make)?.let { craft -> made += craft.recipe } }
            }, days = 15, strangers = true)
            assertTrue(result.ending != Ending.STUCK, "Stuck on day ${result.days} from seed $seed")
        }
        val all = setOf("Walk", "Strike", "Shove", "Shoot", "Special", "ThrowAt", "Guard", "EndTurn", "Search", "Use", "Make", "OpenPrize", "UseFeature", "Hold", "Wear", "TakeOff", "Drop", "PickUp", "Unlock", "PickLock", "Force", "SmashWindow", "Shut", "Open", "BringAlong", "LeaveBehind", "Call",
            "BoardUp", "TakeDownBoards", "PullOver", "Wait", "Learn", "UseItem", "HoldItem", "WearItem", "TakeOffItem", "GoOut", "PutAway", "TakeAlong", "Sleep", "MoveIn")
        // Making armor takes more scrap than somebody who does anything at all ever saves up.
        val jobs = content.jobs.values.filter { it.result !is Outcome.Make }.map { it.id.value }
        assertEquals(all + jobs, used.filter { it != "Leave" && it != "LieLow" && (it in jobs || !it.startsWith("job.armor")) }.toSet())
        // Boards go up at a door, which is in the list above.
        assertEquals(content.recipes.values.filter { it.makes !is Product.Barricade }.map { it.id }.toSet(), made.toSet())
    }

    /** Done when, W-81. */
    @Test
    fun `searching the first rooms and leaving is no better than being careful`() {
        val (careful, hopper) = listOf(Style.CAREFUL, Style.QUICK).map { runs.getValue(it) }
        assertTrue(hopper.map { it.days }.average() <= careful.map { it.days }.average(), "Days: ${hopper.map { it.days }.average()} and ${careful.map { it.days }.average()}")
    }

    /** Done when, W-81. The bots only work the quiet way. */
    @Test
    fun `whoever is quiet at home is never visited`() {
        for ((style, results) in runs) assertEquals(0, results.sumOf { it.visitors }, style.name)
    }

    @Test
    fun `the same seeds give the same results`() {
        for (style in Style.entries) assertEquals(simulator.play(style, 1L..10L, days = 15), simulator.play(style, 1L..10L, days = 15))
    }

    @Test
    fun `a bot never uses what a player could not see`() {
        val engine = Engine(content, RaidGenerator(content))
        for (style in Style.entries) LongStream.rangeClosed(1, 25).parallel().forEach { seed ->
            val random = RandomStreams.fromSeed(seed)
            var state = RaidGenerator(content).startHome(seed)
            val bot = Bot(style, content)
            val blinkered = Bot(style, content)
            while (!state.isOver && state.home.day <= 12) {
                val action = bot.choose(View(state, engine))
                assertEquals(action, blinkered.choose(View(state.withoutTheUnseen(if (state.isAtHome) emptyList() else engine.deadInView(state)), engine)), "$style, seed $seed")
                state = engine.reduce(state, action, random).state
            }
        }
    }

    /** Takes away what is known of the dead out of view, but for the places that they are in the way at, and all loot, the keys of doors between unseen rooms, and what is in the other places. */
    private fun GameState.withoutTheUnseen(inView: List<Dead>): GameState {
        val seen = raid.building.rooms.filter { it.seen }.map { it.id }.toSet()
        val building = raid.building.copy(
            rooms = raid.building.rooms.map {
                if (it.id in seen) it.copy(loot = emptyList())
                else it.copy(loot = emptyList(), type = RoomTypeId("room.unknown"), search = SearchState.SEARCHED_CAREFULLY)
            },
            // The ways between them have to stay, because the screen says when one of the dead in view can get to somebody.
            passages = raid.building.passages.map { if (it is Door && it.from !in seen && it.to !in seen) it.copy(key = null) else it },
        )
        return copy(
            raid = raid.copy(building = building, enemies = raid.enemies.filter { it.room in seen }, crowd = raid.crowd?.let { it.copy(dead = it.dead.map { dead -> if (dead in inView || dead.isHidden) dead else dead.copy(kind = EnemyKind.SHAMBLER, health = 1, mood = Mood.IDLE, after = null) }, met = emptySet()) }),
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
        assertContains(rows, listOf("Whole runs", "Entered 2", "Entered", "Days", "Most days", "Alive", "Starved", "Health paid", "Turns", "Loot found", "Damage taken", "Wore armor", "Armor stopped", "Could board up"))
        assertContains(rows, listOf("Careful", "50.0%", "1.5 (1-1)", "5.0 (1-1)", "9", "50.0%", "50.0%", "1.00", "30.0 (30-30)", "4.0 (2-2)", "4.00", "100.0%", "1.00", "50.0%"))
        assertContains(rows, listOf("shop", "Raids", "Died", "Turns", "Peak noise", "Loot found", "For energy", "No use yet", "Energy spent", "Restored", "Ran dry"))
        assertContains(rows, listOf("Careful", "2", "50.0%", "25.0 (20-20)", "25.0 (10-10)", "3.0 (2-2)", "1.00", "0.00", "3.00", "2.00", "50.0%"))
        assertContains(rows, listOf("Greedy", "1", "0.0%", "3.0 (3-3)", "3.0 (3-3)", "3.0 (3-3)", "1.00", "0.00", "3.00", "2.00", "0.0%"))
        assertContains(text, "PROBLEM: runs that went wrong: 1")
        assertContains(text, "STUCK on day 2 after 12 turns: greedy, seed 7")
    }
}
