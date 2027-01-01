package dev.whatsleft.app.raid

import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.indoors.IndoorEvent
import dev.whatsleft.model.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Done when, W-120: what the screen shows of whoever is with you. */
class OrdersTest : RaidRuns() {
    private val nora = SurvivorId(2)
    private val ben = SurvivorId(3)

    /** You with one of the dead a little away, and these people beside you. */
    private fun together(vararg names: Pair<SurvivorId, String>, dead: List<Dead> = emptyList()): GameState = names.foldIndexed(raidWith(*dead.toTypedArray())) { index, state, (id, name) ->
        val you = state.raid.crowd!!.people.getValue(state.you)
        val stand = you.copy(at = Place(you.at.x, you.at.y + 4 * (index + 1)))
        state.copy(
            people = state.people + (id to state.survivor.copy(id = id, name = name, health = 8)),
            raid = state.raid.copy(team = state.raid.team + id, companion = state.survivor.copy(id = id, name = name), crowd = state.raid.crowd!!.let { it.copy(people = it.people + (id to stand)) }),
        )
    }

    private fun GameState.after(action: GameAction, seed: Long = 1) = engine.reduce(this, action, RandomStreams.fromSeed(seed))

    @Test
    fun `four orders are there while somebody is along, and the one that counts is marked`() {
        assertEquals(emptyList(), view(raidWith()).orders)
        val state = together(nora to "Nora")
        assertEquals(listOf("Protect me", "Search ahead", "Stay here", "Get out"), view(state).orders.map { it.deed.name })
        fun marked(state: GameState) = view(state).orders.filter { it.isOn }.map { it.deed.name }
        assertEquals(listOf("Protect me"), marked(state))
        val step = state.after(IndoorAction.Shout(Order.STAY))
        assertEquals(listOf("Stay here"), marked(step.state))
        assertEquals("Staying put", view(step.state).people.single { !it.isYou }.doing)
        // What was shouted, and the answer to it.
        assertEquals(mapOf(state.you to "Stay here!", nora to "Okay. Right here."), calls(state, step))
        // It costs nothing.
        assertTrue(view(state).orders.all { it.deed.turns == 0 && it.deed.noise == 0 })
    }

    @Test
    fun `with two along there are orders for both and for each`() {
        val view = view(together(nora to "Nora", ben to "Ben"))
        assertEquals(listOf(null, nora, ben).associateWith { 4 }, view.orders.groupingBy { it.to }.eachCount())
        assertEquals(3, view.people.size)
        assertTrue(view.people.first().isYou)
    }

    @Test
    fun `whoever is down can be helped up, and is asked for by a tap on them`() {
        val state = together(nora to "Nora").let { state ->
            val crowd = state.raid.crowd!!
            state.copy(raid = state.raid.copy(crowd = crowd.copy(people = crowd.people - nora, fallen = mapOf(nora to Fallen(crowd.people.getValue(nora).at, Facing(1, 0))))))
        }
        val view = view(state)
        assertEquals("Down", view.people.single { !it.isYou }.doing)
        assertTrue(view.plan.others.single().isDown)
        val deed = view.offerFor(Pick.Friend(nora))!!.deeds.single()
        assertEquals("Help up" to IndoorAction.HelpUp(state.you, nora), deed.name to deed.choice?.action)
        // Nobody is left to shout to.
        assertEquals(emptyList(), view.orders)
        // Not with one of the dead on you.
        val held = state.copy(raid = state.raid.copy(crowd = state.raid.crowd!!.copy(dead = together(dead = listOf(dead())).raid.crowd!!.dead)))
        view(held).offerFor(Pick.Friend(nora))!!.deeds.single().let {
            assertNull(it.choice)
            assertEquals("They have hold of you", it.line)
        }
    }

    @Test
    fun `leaving without them asks once`() {
        val runs = mutableListOf<Deed>()
        play(200) { _, now ->
            val state = now.snapshot.state
            if (now.view.status != RaidStatus.ACTIVE) return@play
            for (deed in now.view.deeds()) {
                val leave = deed.choice?.action as? IndoorAction.Leave ?: continue
                val behind = engine.leftBehind(state, leave.door)
                assertEquals(behind.isNotEmpty(), deed.hold, "$deed")
                if (behind.isNotEmpty()) runs += deed
            }
        }
        assertTrue(runs.size > 5, "${runs.size}")
        assertTrue(runs.all { it.name == "Hold to leave" && it.warning && it.line.startsWith("Without ") })
    }

    @Test
    fun `the news say what somebody brings, and not every single thing they find`() {
        val state = together(nora to "Nora")
        val beans = ItemStack(content.items.keys.first(), 2)
        assertEquals(listOf("Nora gives you ${content.items.getValue(beans.item).name} ×2."), news(state, IndoorEvent.PersonGave(nora, listOf(beans))))
        assertNotNull(news(state, IndoorEvent.PersonLost("Nora", wasDown = true)).single { "Nora" in it })
        assertTrue(FightAction.Walk(state.you, state.raid.crowd!!.people.getValue(nora).at) !in engine.legalActions(state))
    }
}
