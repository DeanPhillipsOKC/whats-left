package dev.whatsleft.app.raid

import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.Step
import dev.whatsleft.model.*
import dev.whatsleft.worldgen.RaidGenerator
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class RaidGameTest {
    private val content = loadContent()
    private val engine = Engine(content)

    /** Random raids in every building type. [check] sees each moment of them. */
    private fun forEveryMoment(raids: Long = 200, check: (state: GameState, view: RaidView) -> Unit) {
        for (type in content.buildings.keys) for (seed in 1L..raids) {
            val start = RaidGenerator(content).start(seed, type)
            val random = RandomStreams(start.random)
            val dice = RandomStream(seed)
            var state = start.state
            while (true) {
                check(state, raidView(state, engine, content))
                // Leaving early would hide most of the building.
                val actions = engine.legalActions(state).let { all -> all.filter { it !is GameAction.Leave }.ifEmpty { all } }
                if (actions.isEmpty() || state.turn > 150) break
                state = engine.reduce(state, actions[dice.nextInt(actions.size)], random).state
            }
        }
    }

    private fun RaidView.choices() = (subjects + packItems).flatMap { it.choices }

    @Test
    fun `a whole raid can be played from the buttons alone`() {
        val endings = (1L..300L).map { seed ->
            val dice = RandomStream(seed)
            var game = RaidGame.start(content, seed, content.buildings.keys.first())
            while (game.view.status == RaidStatus.ACTIVE) {
                val choices = game.view.choices()
                game = game.after(choices[dice.nextInt(choices.size)].action)
            }
            assertTrue(game.view.subjects.isEmpty())
            game.view.status
        }
        assertEquals(setOf(RaidStatus.LEFT, RaidStatus.DIED), endings.toSet())
    }

    @Test
    fun `every legal action has one button with its odds and cost`() = forEveryMoment { state, view ->
        val choices = view.choices()
        assertEquals(engine.legalActions(state).toSet(), choices.map { it.action }.toSet())
        assertEquals(choices.size, choices.map { it.action }.toSet().size)
        for (choice in choices) {
            assertEquals(engine.chance(state, choice.action), choice.chance)
            val cost = engine.cost(state, choice.action)
            assertEquals(listOf(cost.turns, cost.noise), listOf(choice.turns, choice.noise))
            assertEquals(engine.damage(state, choice.action), choice.damage)
        }
    }

    @Test
    fun `unseen rooms and the dead in them stay hidden`() = forEveryMoment { state, view ->
        val rooms = state.raid.building.rooms
        val seen = rooms.filter { it.seen }.map { it.id }.toSet()
        assertEquals(rooms.filter { it.seen }.map { it.area }, view.plan.rooms.map { it.area })
        assertEquals(state.raid.enemies.count { it.room in seen }, view.plan.enemies.size)

        // Changing what is unseen changes nothing on the screen.
        val hidden = state.copy(
            raid = state.raid.copy(
                enemies = state.raid.enemies.filter { it.room in seen },
                building = state.raid.building.copy(
                    rooms = rooms.map {
                        val bare = it.copy(loot = emptyList())
                        if (it.seen) bare else bare.copy(type = RoomTypeId("room.kitchen"), search = SearchState.SEARCHED_FAST)
                    },
                ),
            ),
        )
        assertEquals(view, raidView(hidden, engine, content))
    }

    @Test
    fun `every visible enemy shows what it does next`() = forEveryMoment { _, view ->
        if (view.status == RaidStatus.ACTIVE) {
            val shown = view.subjects.filter { it.label in view.plan.enemies.map { enemy -> enemy.label } }
            assertEquals(view.plan.enemies.size, shown.size)
            assertTrue(shown.all { it.detail != null })
        }
    }

    @Test
    fun `the pack lists everything carried and says what it is for`() = forEveryMoment { state, view ->
        assertEquals(state.survivor.pack.size, view.packItems.size)
        assertTrue(view.packItems.all { it.detail.isNotBlank() })
    }

    @Test
    fun `stats and what is equipped are shown`() {
        val state = RaidGenerator(content).start(1, content.buildings.keys.first()).state
        val knife = ItemTypeId("item.kitchen_knife")
        val gloves = ItemTypeId("item.work_gloves")
        val equipped = state.copy(
            survivor = state.survivor.copy(
                pack = listOf("bandage", "kitchen_knife", "work_gloves", "pistol").map { ItemStack(ItemTypeId("item.$it"), 1) },
                inHand = knife,
                worn = setOf(gloves),
            ),
        )
        val view = raidView(equipped, engine, content)
        assertEquals(listOf(StatView("Strength", 4, true), StatView("Aim", 3, false), StatView("Stealth", 3, false)), view.stats)
        assertEquals(listOf("Kitchen knife (in hand)", "Work gloves (worn)", "Bandage", "Pistol"), view.pack)
        assertEquals("Strikes: 85% for 2, +4 noise", view.packItems.first().detail)
        assertEquals("+1 strength while worn", view.packItems[1].detail)
        assertEquals(listOf("Hold"), view.packItems.last().choices.map { it.name })
    }

    @Test
    fun `a second tap on an old button does nothing`() {
        val start = RaidGame.start(content, 1, content.buildings.keys.first())
        val search = GameAction.Search(SearchCare.CAREFUL)
        val searched = start.after(search)
        assertNotEquals(start.view, searched.view)
        assertSame(searched, searched.after(search))
    }

    @Test
    fun `the news leaves out what happens in unseen rooms`() {
        val state = RaidGenerator(content).start(1, content.buildings.keys.first()).state
        val here = state.raid.room
        val unseen = state.raid.building.rooms.first { !it.seen }.id
        val door = state.raid.building.frontDoor
        fun news(vararg events: GameEvent) = describe(state, Step(state, events.toList()), content)

        assertEquals(emptyList(), news(GameEvent.EnemyAppeared(EnemyId(9), EnemyKind.RUNNER, unseen)))
        assertEquals(
            listOf("A runner gets in from the street.", "The runner hits you for 2."),
            news(GameEvent.EnemyAppeared(EnemyId(9), EnemyKind.RUNNER, here), GameEvent.SurvivorHurt(EnemyId(9), 2)),
        )
        val swarm = GameEvent.ArrivalExpected(Arrival(ArrivalKind.SWARM, door, 5))
        assertEquals(1, news(swarm, swarm).size)
        assertContains(news(GameEvent.RoomSearched(here, SearchCare.FAST)), "You find nothing.")
    }
}
