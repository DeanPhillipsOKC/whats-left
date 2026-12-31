package dev.whatsleft.engine

import dev.whatsleft.content.ItemTag
import dev.whatsleft.engine.gear.GearAction
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.home.HomeEvent
import dev.whatsleft.engine.home.effortOf
import dev.whatsleft.model.BackgroundId
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.JobId
import dev.whatsleft.model.withPerson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** W-88: what somebody was gives them something to start with, and something that lasts. */
class BackgroundTest : RaidTest() {
    private val scrap = rules.home.scrap.item

    private fun GameState.settled() = engine.legalActions(this).filterIsInstance<HomeAction.Settle>().map { it.background }

    private fun was(name: String, state: GameState = home()) = state.after(HomeAction.Settle(BackgroundId("background.$name"))).state

    private fun GameState.hurt(health: Int = 1, energy: Int = 1) = copy(people = people.withPerson(survivor.copy(health = health, energy = energy)))

    @Test
    fun `it is chosen once, and costs nothing`() {
        val before = home()
        assertEquals(content.backgrounds.keys.toList(), before.settled())
        assertEquals(4, before.settled().size)
        for (id in before.settled()) {
            val step = before.after(HomeAction.Settle(id))
            val background = content.backgrounds.getValue(id)
            assertEquals(emptyList(), step.state.settled())
            assertEquals(id, step.state.survivor.background)
            assertEquals(background.starts.map { ItemStack(it.item, it.count) }, step.state.survivor.pack)
            assertEquals(background.inHand to listOfNotNull(background.knows), step.state.survivor.run { inHand to techniques })
            assertEquals(before.home, step.state.home)
            assertEquals(before.turn to before.survivor.energy, step.state.turn to step.state.survivor.energy)
            assertEquals(listOf(HomeEvent.Settled(you, id)), step.all<HomeEvent.Settled>())
        }
    }

    @Test
    fun `whoever has no room for it finds it in the stash, and keeps what they had in hand`() {
        val full = home().let { it.copy(people = it.people.withPerson(it.survivor.copy(pack = bat + ItemStack(jug, 40), inHand = bat.single().item))) }
        val after = was("carpenter", full)
        assertEquals(full.survivor.pack to full.survivor.inHand, after.survivor.pack to after.survivor.inHand)
        assertTrue(after.home.stash.any { it.item == ItemTypeId("item.hammer") })
    }

    @Test
    fun `a cop is on guard for nothing`() {
        assertEquals(rules.fight.guardEnergy, content.guardEnergy(home().survivor))
        assertEquals(0, content.guardEnergy(was("cop").survivor))
        for (other in listOf("nurse", "carpenter", "homemaker")) assertEquals(rules.fight.guardEnergy, content.guardEnergy(was(other).survivor))
    }

    @Test
    fun `a nurse heals more, and somebody who is down stands again after one turn`() {
        val bandage = ItemTypeId("item.bandage")
        val heals = content.items.getValue(bandage).use!!.health
        val nurse = was("nurse").hurt()
        assertEquals(1 + heals + 2, nurse.after(GearAction.UseItem(bandage)).state.survivor.health)
        assertEquals(1 to rules.company.helpTurns, content.helpTurns(nurse.survivor) to content.helpTurns(home().survivor))
        // Food is no medicine.
        assertEquals(content.items.getValue(beans).use, content.useBy(nurse.survivor, beans))
    }

    @Test
    fun `a carpenter builds with less scrap`() {
        fun scrap(state: GameState, job: String) = content.effortOf(HomeAction.Work(JobId("job.$job")), state).uses.filter { it.item == scrap }.sumOf { it.count }
        for (job in listOf("bench_quiet", "bench_loud", "armor_loud", "fence_quiet", "fence_loud")) assertEquals(scrap(home(), job) - 1, scrap(was("carpenter"), job), job)
        val (bench, less) = work("bench_loud") to was("carpenter", home(stash = listOf(ItemStack(scrap, 2))))
        val built = less.after(bench).state
        assertTrue(rules.home.bench.item in built.home.things)
        assertEquals(emptyList(), built.home.stash)
    }

    @Test
    fun `every meal of a homemaker gives more`() {
        val hungry = was("homemaker").hurt(energy = 0)
        for (food in content.items.values.filter { ItemTag.FOOD in it.tags }) assertEquals(food.use!!.energy + 2, content.useBy(hungry.survivor, food.id).energy, food.name)
        assertEquals(content.items.getValue(beans).use!!.energy + 2, hungry.after(GearAction.UseItem(beans)).state.survivor.energy)
        // Two days of it, at two meals a day.
        assertEquals(4, hungry.survivor.pack.filter { ItemTag.FOOD in content.items.getValue(it.item).tags }.sumOf { it.count })
    }

    @Test
    fun `what somebody says about it stays the same, and there is something for everybody`() {
        assertNull(content.lineOf(home().survivor, home()))
        for (id in content.backgrounds.keys) {
            val state = home().after(HomeAction.Settle(id)).state
            val line = assertNotNull(content.lineOf(state.survivor, state))
            assertTrue(line in content.backgrounds.getValue(id).lines)
            assertEquals(line, content.lineOf(state.survivor.copy(health = 1), state.copy(turn = 40)))
        }
        // Strangers were all kinds of things.
        assertEquals(content.backgrounds.keys, (1L..40L).map { content.backgroundOf(2, it) }.toSet())
    }
}
