package dev.whatsleft.simulator

import dev.whatsleft.content.Outcome
import dev.whatsleft.content.Product
import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.town.TownAction
import dev.whatsleft.model.*
import dev.whatsleft.testing.isDeep
import dev.whatsleft.testing.many
import dev.whatsleft.testing.onlyWhenDeep
import dev.whatsleft.worldgen.RaidGenerator
import java.util.concurrent.ConcurrentHashMap
import java.util.stream.LongStream
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private val content = loadContent()
private val simulator = Simulator(content)

/** More than 1,000 games in the deep check, played once for all tests. They are outside the class because each test gets its own copy of that. */
private val runs: Map<Style, List<RunResult>> by lazy { Style.entries.associateWith { simulator.play(it, 1L..EACH, days = 15) } }

private val EACH = many(deep = 170, everyday = 10)

/** In turns. */
private const val CLOSE = 20

/** With fewer deaths than this, in percent, nobody can tell one building from another. */
const val RARE = 3.0

/** The same games by bots that take nobody along. */
private val alone: Map<Style, List<RunResult>> by lazy { Style.entries.associateWith { simulator.play(it, 1L..many(deep = 40, everyday = 1), days = 15, takesAlong = false) } }

class SimulatorTest {
    @Test
    fun `every bot finishes all of its 170 games and always has a legal action`() {
        for ((style, results) in runs) {
            assertEquals(EACH.toInt(), results.size)
            assertEquals(emptyList(), results.filter { it.isBroken }, style.name)
            // In a few games they don't get everywhere, and KindsTest goes to every kind.
            if (isDeep) assertEquals(content.buildings.keys, results.flatMap { it.raids }.map { it.building }.toSet())
        }
    }

    /** With a full bag and a pack left in a building, they went in and out of it forever (seeds 3 and 7). Going home is always there for a player. */
    @Test
    fun `no bot goes straight back into the building it came out of`() {
        for (style in Style.entries) (1L..many(deep = 40, everyday = 7)).toList().parallelStream().forEach { seed ->
            val bot = Bot(style, content)
            val result = simulator.play(seed, { view ->
                bot.choose(view).also { action ->
                    if (!view.isOutside) return@also
                    assertTrue(TownAction.GoHome in view.legal, "$style, seed $seed: no way home")
                    assertTrue((action as? TownAction.GoOut)?.to.let { it == null || it != view.outOf }, "$style, seed $seed, day ${view.day}: $action")
                }
            }, days = 15)
            assertEquals(false, result.isBroken, "$style, seed $seed")
        }
    }

    /** Done when, W-108: alone and with somebody, nothing wins every time, and nobody is bitten without having had a say (W-102). */
    @Test
    fun `no way to play always gets out, and every bite was shown before the choice that let it happen`() {
        for ((style, results) in runs.entries + alone.entries) {
            assertEquals(emptyList(), results.filter { it.isBroken }, style.name)
            assertEquals(0, results.sumOf { run -> run.raids.sumOf { it.tally.unseenBites } }, style.name)
        }
        // A few games are too few for everything to come up in them.
        if (!isDeep) return
        for ((style, results) in runs) assertTrue(results.any { it.ending == Ending.DIED }, style.name)
        val raids = runs.values.flatten().flatMap { it.raids }
        assertEquals(Out.entries.toSet(), raids.map { it.tally.out }.toSet())
        assertTrue(alone.values.flatten().flatMap { it.raids }.all { it.tally.out == Out.ALONE || it.tally.out == Out.ALONE_DEAD })
        // Whoever goes looking meets somebody within a few raids.
        val met = runs.getValue(Style.FIGHTER).flatMap { it.raids }.map { "BringAlong" in it.tally.moves }
        assertTrue(met.count { it } * 100 / met.size >= 25, "Met in ${met.count { it } * 100 / met.size}% of ${met.size} raids")
    }

    /** Done when, W-108. */
    @Test
    fun `the bots use what there is in a fight, finish their searches and wait, and the report counts it`() {
        val tallies = runs.values.flatten().flatMap { it.raids }.map { it.tally }
        val used = tallies.flatMap { it.moves.keys }.toSet()
        assertEquals(emptySet(), setOf("Strike", "Shove", "Guard", "Special", "ThrowAt", "PullOver", "Shut", "Shoot", "Walk", "Wait", "LieLow", "BringAlong") - used)
        assertTrue(tallies.sumOf { it.finished } > many(deep = 100, everyday = 5))
        assertTrue(tallies.flatMap { it.stops.keys }.toSet().size >= 4)
        val text = report(runs.mapKeys { it.key.title }) { it.value }
        for (part in listOf("How raids end", "Health lost in a raid", "Broken off in a raid", "Finished later", "Done in a raid", "Every run ended")) assertContains(text, part)
    }

    /** Nothing is balanced before P10. This only keeps any of them from being hopeless, and a school holds twice as many of the dead as a house. Where hardly anybody dies, twice as many is still hardly anybody. */
    @Test
    fun `no type of building is far deadlier than the others`() {
        onlyWhenDeep()
        val raids = runs.filterKeys { it != Style.RECKLESS }.values.flatten().flatMap { it.raids }
        val deadly = raids.groupBy { it.building }.mapValues { (_, those) -> those.count { it.died } * 100.0 / those.size }
        val usual = raids.count { it.died } * 100.0 / raids.size
        // As many as there really are: a dangerous place has more of them than the same building elsewhere.
        val dead = raids.groupBy { it.building }.mapValues { (type, those) -> content.buildings.getValue(type).threats.let { (it.min + it.max) / 2.0 } * those.map { content.town.danger[it.danger - 1].deadPercent }.average() / 100 }
        assertTrue(deadly.all { (type, died) -> died < 2.5 * maxOf(usual, RARE) * maxOf(1.0, dead.getValue(type) / dead.values.average()) }, "$deadly, and $usual for all, with $dead of the dead")
    }

    /** The bots only go where a sensible player would. This one ends up everywhere else. */
    @Test
    fun `a player who does anything at all always has a legal action`() {
        val used = ConcurrentHashMap.newKeySet<String>()
        val made = ConcurrentHashMap.newKeySet<RecipeId>()
        LongStream.rangeClosed(1, many(deep = 4_000, everyday = 50)).parallel().forEach { seed ->
            val dice = RandomStream(seed)
            val result = simulator.play(seed, { view ->
                // Leaving at once would hide the later states, so some stay until nothing else is left. The others get home alive now and then.
                val out = view.legal.firstOrNull { it is IndoorAction.Leave }.takeIf { seed % 4 > 0 && dice.nextInt(4) == 0 }
                val places = if (out != null || view.isHome || view.isOutside || dice.nextInt(3) > 0) emptyList() else view.near
                val staying = view.legal.filter { it !is IndoorAction.Leave && it !is IndoorAction.LieLow }.ifEmpty { view.legal }
                // A locked door and a screwdriver seldom come together, and neither do a bench and a weapon that can still be improved. So those chances are always taken.
                val rare = view.legal.filter { it is IndoorAction.PickLock || it is HomeAction.Work && content.jobs.getValue(it.job).result is Outcome.Improve }.let { if (it.isEmpty()) null else it[dice.nextInt(it.size)] }
                (rare ?: out ?: if (places.isEmpty()) staying[dice.nextInt(staying.size)] else FightAction.Walk(view.you, places[dice.nextInt(places.size)])).also { used += (it as? HomeAction.Work)?.job?.value ?: it::class.simpleName!!; (it as? IndoorAction.Make)?.let { craft -> made += craft.recipe } }
            }, days = 15, strangers = true)
            assertEquals(0, result.raids.sumOf { it.tally.unseenBites }, "Seed $seed")
            assertTrue(result.ending != Ending.STUCK, "Stuck on day ${result.days} from seed $seed")
        }
        // A few games are too few for everything to come up in them.
        if (!isDeep) return
        val all = setOf("Walk", "Strike", "Shove", "Shoot", "Special", "ThrowAt", "Guard", "Search", "Use", "Make", "OpenPrize", "UseFeature", "Hold", "Wear", "TakeOff", "Drop", "PickUp", "Unlock", "PickLock", "Force", "SmashWindow", "Shut", "Open", "BringAlong", "LeaveBehind", "Call", "HelpUp", "Shout",
            "BoardUp", "TakeDownBoards", "PullOver", "Wait", "Learn", "UseItem", "HoldItem", "WearItem", "TakeOffItem", "GoOut", "GoHome", "PutAway", "TakeAlong", "Sleep", "MoveIn", "Settle", "WakeUp", "TakePack")
        // Making armor takes more scrap than somebody who does anything at all ever saves up.
        val jobs = content.jobs.values.filter { it.result !is Outcome.Make }.map { it.id.value }
        assertEquals(all + jobs, used.filter { it != "Leave" && it != "LieLow" && (it in jobs || !it.startsWith("job.armor")) }.toSet())
        // Boards go up at a door, which is in the list above.
        assertEquals(content.recipes.values.filter { it.makes !is Product.Barricade }.map { it.id }.toSet(), made.toSet())
    }

    /** Done when, W-118: in ordinary buildings, on the first day and alone. Both want the same things there, and only fight in another way. What somebody was before gives them a better start (W-88), so here nobody was anything. */
    @Test
    fun `whoever only hits loses clearly more often than whoever uses everything`() {
        onlyWhenDeep()
        fun died(fights: Fights) = simulator.play(Style.GREEDY, 1L..600L, days = 1, takesAlong = false, fights = fights, wasSomebody = false).flatMap { it.raids }.run { count { it.died } * 100.0 / size }
        val (hits, everything) = died(Fights.STRIKE) to died(Fights.WITH_EVERYTHING)
        println("Died in a building, alone on the first day: only hits %.1f%%, with everything %.1f%%".format(hits, everything))
        assertTrue(hits > 1.5 * everything && hits > everything + 3, "$hits and $everything")
    }

    /** Done when, W-119: Dean's circle of noise that draws the dead, whose fight draws the next. */
    @Test
    fun `whoever is careful never has more than two groups come one after the other`() {
        onlyWhenDeep()
        val raids = simulator.play(Style.CAREFUL, 1L..400L, days = 6).flatMap { it.raids }.take(1_000)
        assertEquals(1_000, raids.size)
        // One comes after the other when it is here before the fight with that one can be over and forgotten.
        val chains = raids.map { raid -> raid.tally.groups.zipWithNext().fold(1 to 1) { (longest, now), (one, next) -> (if (next - one <= CLOSE) now + 1 else 1).let { maxOf(longest, it) to it } }.first }
        println("Groups in 1,000 careful raids: ${raids.groupingBy { it.tally.groups.size }.eachCount().toSortedMap()}, longest chain ${chains.max()}")
        assertTrue(chains.max() <= 2)
    }

    /** Done when, W-81. */
    @Test
    fun `searching the first rooms and leaving is no better than being careful`() {
        onlyWhenDeep()
        val (careful, hopper) = listOf(Style.CAREFUL, Style.QUICK).map { runs.getValue(it) }
        // With so many runs the average is good to about half a day for the two of them together.
        assertTrue(hopper.map { it.days }.average() <= careful.map { it.days }.average() + 1, "Days: ${hopper.map { it.days }.average()} and ${careful.map { it.days }.average()}")
    }

    /** Done when, W-81. The bots only work the quiet way. */
    @Test
    fun `whoever is quiet at home is never visited`() {
        for ((style, results) in runs) assertEquals(0, results.sumOf { it.visitors }, style.name)
    }

    @Test
    fun `the same seeds give the same results`() {
        for (style in Style.entries) assertEquals(simulator.play(style, 1L..many(deep = 10, everyday = 1), days = 15), simulator.play(style, 1L..many(deep = 10, everyday = 1), days = 15))
    }

    @Test
    fun `a bot never uses what a player could not see`() {
        val engine = Engine(content, RaidGenerator(content))
        for (style in Style.entries) LongStream.rangeClosed(1, many(deep = 25, everyday = 1)).parallel().forEach { seed ->
            val random = RandomStreams.fromSeed(seed)
            var state = RaidGenerator(content).startHome(seed)
            val bot = Bot(style, content)
            val blinkered = Bot(style, content)
            while (!state.isOver && state.home.day <= 12) {
                val action = bot.choose(View(state, engine))
                assertEquals(action, blinkered.choose(View(state.withoutTheUnseen(if (!state.isInside) emptyList() else engine.deadInView(state)), engine)), "$style, seed $seed")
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
        )
    }

    @Test
    fun `the report shows how far each bot gets, and each building on its own`() {
        fun raid(turns: Int, noise: Int, found: Int, died: Boolean = false, building: String = "house", tally: Tally = Tally()) =
            RaidResult(BuildingTypeId("building.$building"), danger = 2, died, turns, noise, found, foundForEnergy = 1, foundWithNoUse = 0, energySpent = 3, energyRestored = 2, ranDry = died, tally = tally)
        val text = report(
            mapOf(
                Style.CAREFUL.title to listOf(
                    RunResult(5, Ending.DIED, listOf(raid(20, 10, 4, tally = Tally(met = 4, came = 1, unknowing = 2, lost = 3)), raid(10, 30, 2, building = "shop")), days = 9, starved = true, bled = 2, setOf("Board up"), damageTaken = 4, damageBlocked = 1, woreArmor = true),
                    RunResult(6, Ending.ALIVE, listOf(raid(30, 40, 2, died = true)), days = 1, starved = false, bled = 0, emptySet(), damageTaken = 4, damageBlocked = 1, woreArmor = true),
                ),
                Style.GREEDY.title to listOf(
                    RunResult(5, Ending.DIED, listOf(raid(5, 6, 7)), days = 1, starved = false, bled = 1, emptySet(), damageTaken = 4, damageBlocked = 1, woreArmor = true),
                    RunResult(7, Ending.STUCK, listOf(raid(9, 9, 9), raid(3, 3, 3, building = "shop")), days = 2, starved = false, bled = 0, emptySet(), damageTaken = 4, damageBlocked = 1, woreArmor = true),
                ),
            ),
        ) { it.value.removePrefix("building.") }

        val rows = text.lines().map { it.trim().split(Regex(" {2,}")) }
        assertContains(rows, listOf("Whole runs", "Entered 2", "Entered", "Days", "Most days", "Alive", "Starved", "Health paid", "Turns", "Loot found", "Damage taken", "Wore armor", "Armor stopped", "Could board up"))
        assertContains(rows, listOf("Careful", "50.0%", "1.5 (1-1)", "5.0 (1-1)", "9", "50.0%", "50.0%", "1.00", "30.0 (30-30)", "4.0 (2-2)", "4.00", "100.0%", "1.00", "50.0%"))
        assertContains(rows, listOf("shop", "Raids", "Died", "Turns", "Peak noise", "Loot found", "For energy", "No use yet", "Energy spent", "Restored", "Ran dry", "Dead met", "Came after it", "Killed unknowing", "Health lost"))
        assertContains(rows, listOf("Careful", "2", "50.0%", "25.0 (20-20)", "25.0 (10-10)", "3.0 (2-2)", "1.00", "0.00", "3.00", "2.00", "50.0%", "2.00", "25.0%", "50.0%", "1.50"))
        assertContains(rows, listOf("Greedy", "1", "0.0%", "3.0 (3-3)", "3.0 (3-3)", "3.0 (3-3)", "1.00", "0.00", "3.00", "2.00", "0.0%", "0.00", "0.0%", "0.0%", "0.00"))
        assertContains(text, "PROBLEM: runs that went wrong: 1")
        assertContains(text, "STUCK on day 2 after 12 turns: greedy, seed 7")
    }
}
