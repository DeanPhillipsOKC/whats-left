package dev.whatsleft.engine

import dev.whatsleft.engine.gear.GearAction
import dev.whatsleft.engine.gear.GearEvent
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.home.HomeEvent
import dev.whatsleft.engine.raid.RaidAction
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.town.TownAction
import dev.whatsleft.model.*
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CarryingTest : RaidTest() {
    private val batId = bat.single().item
    private val gloves = ItemTypeId("item.work_gloves")
    private val here get() = RoomId(0)

    private fun GameState.floor() = raid.room(here).floor
    private fun carrying(state: GameState) =
        engine.legalActions(state).filter { it is GearAction.DropItem || it is GearAction.TakeItem }

    @Test
    fun `with a full pack, dropping one thing makes room to take another`() {
        val full = start(pack = listOf(ItemStack(beans, 12)), loot = listOf(ItemStack(officeKey, 1)))
            .after(RaidAction.Search(SearchCare.CAREFUL)).state
        assertEquals(listOf(ItemStack(officeKey, 1)), full.floor())
        assertEquals(listOf<GameAction>(GearAction.DropItem(beans)), carrying(full))

        val dropped = full.after(GearAction.DropItem(beans))
        assertEquals(listOf(GearEvent.ItemDropped(here, beans)), dropped.events)
        assertEquals(full.turn + rules.actions.drop.turns, dropped.state.turn)

        val taken = dropped.state.after(GearAction.TakeItem(officeKey)).state
        assertEquals(listOf(ItemStack(beans, 11), ItemStack(officeKey, 1)), taken.survivor.pack)
        assertEquals(listOf(ItemStack(beans, 1)), taken.floor())
        assertEquals(dropped.state.turn + rules.actions.take.turns, taken.turn)
    }

    @Test
    fun `a heavy item needs two slots`() {
        val floor = listOf(ItemStack(jug, 1), ItemStack(officeKey, 1))
        fun takes(tins: Int) = carrying(start(pack = listOf(ItemStack(beans, tins)), floor = floor)).filterIsInstance<GearAction.TakeItem>().map { it.item }
        assertEquals(listOf(jug, officeKey), takes(tins = 10))
        assertEquals(listOf(officeKey), takes(tins = 11))
        assertEquals(emptyList(), takes(tins = 12))
    }

    @Test
    fun `nothing changes hands while one of the dead is in the way`() {
        val state = start(pack = bat, floor = listOf(ItemStack(beans, 1)), enemies = listOf(awake(1, room = 0)))
        assertEquals(emptyList(), carrying(state))
    }

    @Test
    fun `dropping the last one takes it out of hand or off, and empty hands take the next weapon`() {
        val state = start(pack = listOf(ItemStack(batId, 2), ItemStack(gloves, 1)), worn = setOf(gloves))
        val one = state.after(GearAction.DropItem(batId)).state
        assertEquals(batId, one.survivor.inHand)
        val none = one.after(GearAction.DropItem(batId)).state.after(GearAction.DropItem(gloves)).state
        assertEquals(null, none.survivor.inHand)
        assertEquals(emptySet(), none.survivor.worn)
        assertEquals(emptyList(), none.survivor.pack)

        assertEquals(null, none.after(GearAction.TakeItem(gloves)).state.survivor.inHand)
        assertEquals(batId, none.after(GearAction.TakeItem(batId)).state.survivor.inHand)
    }

    @Test
    fun `a second search does not find what already lies on the floor`() {
        val state = start(pack = listOf(ItemStack(beans, 12)), loot = listOf(ItemStack(jug, 6)))
        val fast = state.after(RaidAction.Search(SearchCare.FAST))
        val careful = fast.state.after(RaidAction.Search(SearchCare.CAREFUL))
        assertEquals(6, (fast.all<RaidEvent.ItemLeftBehind>() + careful.all<RaidEvent.ItemLeftBehind>()).sumOf { it.left.count })
        assertEquals(listOf(ItemStack(jug, 6)), careful.state.floor())
    }

    /** Everything carried, hidden and lying about, in every room. */
    private fun GameState.everything(): Map<ItemTypeId, Int> =
        (survivor.pack + raid.building.rooms.flatMap { it.loot + it.floor } + raid.building.prize.holds + home.stash).groupBy { it.item }.mapValues { (_, all) -> all.sumOf { it.count } }

    @Test
    fun `an item is never lost or in two places`() {
        var moved = 0
        for (seed in 1L..400L) {
            val dice = Random(seed)
            val random = RandomStreams.fromSeed(seed)
            var state = start(
                pack = pistol + bat + ItemStack(beans, 5),
                loot = listOf(ItemStack(officeKey, 1), ItemStack(beans, 3), ItemStack(jug, 2)),
                enemies = listOf(awake(1, room = 3)),
            )
            repeat(80) {
                val action = engine.legalActions(state).filter { it !is RaidAction.Leave && it !is TownAction.GoOut && it !is HomeAction.Harvest }.randomOrNull(dice) ?: return@repeat
                val step = engine.reduce(state, action, random)
                val used = step.events.mapNotNull { (it as? GearEvent.ItemUsed)?.item ?: (it as? HomeEvent.MealCooked)?.item }.groupingBy { it }.eachCount() +
                    step.events.filterIsInstance<HomeEvent.NightVisit>().flatMap { it.took }.associate { it.item to it.count }
                val left = step.state.everything()
                assertEquals(state.everything(), (left.keys + used.keys).associateWith { (left[it] ?: 0) + (used[it] ?: 0) }, "$action, seed $seed")
                assertTrue(engine.slotsUsed(step.state) <= rules.pack.slots)
                if (action is GearAction.TakeItem) moved++
                state = step.state
            }
        }
        assertTrue(moved > 300, "Only $moved were taken")
    }
}
