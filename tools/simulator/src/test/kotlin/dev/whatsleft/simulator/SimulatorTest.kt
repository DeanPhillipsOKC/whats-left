package dev.whatsleft.simulator

import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.model.*
import dev.whatsleft.worldgen.RaidGenerator
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SimulatorTest {
    private val content = loadContent()
    private val simulator = Simulator(content)
    private val types = content.buildings.keys.toList()

    @Test
    fun `every bot finishes 10,000 raids and always has a legal action`() {
        for (style in Style.entries) {
            val results = simulator.play(style, 1L..10_000L)
            assertEquals(10_000, results.size)
            assertEquals(emptyList(), results.filter { it.isBroken }, style.name)
            assertEquals(types.toSet(), results.map { it.building }.toSet())
        }
    }

    /** The bots only go where a sensible player would. This one ends up everywhere else. */
    @Test
    fun `a player who does anything at all always has a legal action`() {
        val used = mutableSetOf<String>()
        for (seed in 1L..10_000L) {
            val dice = RandomStream(seed)
            val result = simulator.play(seed, types[(seed % types.size).toInt()]) { view ->
                // Leaving at once would hide the later states, so it stays until nothing else is left.
                val staying = view.legal.filter { it !is GameAction.Leave }.ifEmpty { view.legal }
                staying[dice.nextInt(staying.size)].also { used += it::class.simpleName!! }
            }
            assertTrue(result.ending != Ending.STUCK, "Stuck in ${result.building.value} from seed $seed")
        }
        val all = setOf("Move", "Search", "UnlockDoor", "ForceDoor", "BreakWindow", "Strike", "Shove", "Shoot", "SlipPast", "UseItem", "HoldItem", "WearItem")
        assertEquals(all, used - "Leave")
    }

    @Test
    fun `the same seeds give the same results`() {
        for (style in Style.entries) assertEquals(simulator.play(style, 1L..300L), simulator.play(style, 1L..300L))
    }

    @Test
    fun `a bot never uses what a player could not see`() {
        val engine = Engine(content)
        for (style in Style.entries) for (seed in 1L..300L) for (type in types) {
            val start = RaidGenerator(content).start(seed, type)
            val random = RandomStreams(start.random)
            var state = start.state
            val bot = Bot(style, content)
            val blinkered = Bot(style, content)
            while (state.raid.status == RaidStatus.ACTIVE) {
                val action = bot.choose(View(state, engine))
                assertEquals(action, blinkered.choose(View(state.withoutTheUnseen(), engine)), "$style, $type, seed $seed")
                state = engine.reduce(state, action, random).state
            }
        }
    }

    /** Takes away the dead in other rooms, all loot, and what is behind doors between unseen rooms. */
    private fun GameState.withoutTheUnseen(): GameState {
        val seen = raid.building.rooms.filter { it.seen }.map { it.id }.toSet()
        val building = raid.building.copy(
            rooms = raid.building.rooms.map {
                if (it.id in seen) it.copy(loot = emptyList())
                else it.copy(loot = emptyList(), type = RoomTypeId("room.unknown"), search = SearchState.SEARCHED_CAREFULLY)
            },
            passages = raid.building.passages.filter { it.from in seen || it.to in seen },
        )
        return copy(raid = raid.copy(building = building, enemies = raid.enemies.filter { it.room == raid.room }))
    }

    @Test
    fun `the report shows each bot's death rate, turns, noise and loot`() {
        fun raid(ending: Ending, turns: Int, noise: Int, found: Int, out: Int, building: String = "house") =
            RaidResult(7, BuildingTypeId("building.$building"), ending, turns, noise, found, foundForStamina = 1, foundWithNoUse = 0, out)
        val text = report(
            mapOf(
                Style.CAREFUL to listOf(raid(Ending.LEFT, 20, 10, 4, 4), raid(Ending.DIED, 30, 40, 2, 0)),
                Style.GREEDY to listOf(raid(Ending.LEFT, 5, 6, 7, 8), raid(Ending.STUCK, 9, 9, 9, 0, "shop")),
            ),
        ) { it.building.value.removePrefix("building.") }

        val rows = text.lines().map { it.trim().split(Regex(" {2,}")) }
        assertContains(rows, listOf("All buildings", "Died", "Turns", "Peak noise", "Loot found", "For stamina", "No use yet", "Carried out"))
        assertContains(rows, listOf("Careful", "50.0%", "25.0 (20-20)", "25.0 (10-10)", "3.0 (2-2)", "1.00", "0.00", "2.0 (0-0)"))
        // Greedy's only raid in the house.
        assertContains(rows, listOf("Greedy", "0.0%", "5.0 (5-5)", "6.0 (6-6)", "7.0 (7-7)", "1.00", "0.00", "8.0 (8-8)"))
        assertContains(text, "PROBLEM: raids that went wrong: 1")
        assertContains(text, "STUCK after 9 turns: greedy, building.shop, seed 7")
    }
}
