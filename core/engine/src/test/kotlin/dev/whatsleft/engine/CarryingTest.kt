package dev.whatsleft.engine

import dev.whatsleft.content.Outcome
import dev.whatsleft.engine.gear.GearEvent
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.home.HomeEvent
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.town.TownAction
import dev.whatsleft.model.*
import dev.whatsleft.testing.many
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
        engine.legalActions(state).filter { it is IndoorAction.Drop || it is IndoorAction.PickUp }

    @Test
    fun `with a full pack, dropping one thing makes room to take another`() {
        val full = start(pack = listOf(ItemStack(beans, 12)), loot = listOf(ItemStack(officeKey, 1)))
            .after(IndoorAction.Search(you, SearchCare.CAREFUL)).state
        assertEquals(listOf(ItemStack(officeKey, 1)), full.floor())
        assertEquals(listOf<GameAction>(IndoorAction.Drop(you, beans)), carrying(full))

        val dropped = full.after(IndoorAction.Drop(you, beans))
        assertEquals(listOf(GearEvent.ItemDropped(here, beans)), dropped.events)
        assertEquals(full.turn, dropped.state.turn)

        val taken = dropped.state.after(IndoorAction.PickUp(you, officeKey)).state
        assertEquals(listOf(ItemStack(beans, 11), ItemStack(officeKey, 1)), taken.survivor.pack)
        assertEquals(listOf(ItemStack(beans, 1)), taken.floor())
        assertEquals(dropped.state.turn + 1, taken.turn)
    }

    @Test
    fun `a heavy item needs two slots`() {
        val floor = listOf(ItemStack(jug, 1), ItemStack(officeKey, 1))
        fun takes(tins: Int) = carrying(start(pack = listOf(ItemStack(beans, tins)), floor = floor)).filterIsInstance<IndoorAction.PickUp>().map { it.item }
        assertEquals(listOf(jug, officeKey), takes(tins = 10))
        assertEquals(listOf(officeKey), takes(tins = 11))
        assertEquals(emptyList(), takes(tins = 12))
    }

    @Test
    fun `nothing changes hands in a fight`() {
        val state = start(pack = bat, floor = listOf(ItemStack(beans, 1)), dead = listOf(dead(1, room = 0)))
        assertEquals(emptyList(), carrying(state))
    }

    @Test
    fun `dropping the last one takes it out of hand or off, and empty hands take the next weapon`() {
        val state = start(pack = listOf(ItemStack(batId, 2), ItemStack(gloves, 1)), worn = setOf(gloves))
        val one = state.after(IndoorAction.Drop(you, batId)).state
        assertEquals(batId, one.survivor.inHand)
        val none = one.after(IndoorAction.Drop(you, batId)).state.after(IndoorAction.Drop(you, gloves)).state
        assertEquals(null, none.survivor.inHand)
        assertEquals(emptySet(), none.survivor.worn)
        assertEquals(emptyList(), none.survivor.pack)

        assertEquals(null, none.after(IndoorAction.PickUp(you, gloves)).state.survivor.inHand)
        assertEquals(batId, none.after(IndoorAction.PickUp(you, batId)).state.survivor.inHand)
    }

    @Test
    fun `a second search does not find what already lies on the floor`() {
        val state = start(pack = listOf(ItemStack(beans, 12)), loot = listOf(ItemStack(jug, 6)))
        val fast = state.after(IndoorAction.Search(you, SearchCare.FAST))
        val careful = fast.state.after(IndoorAction.Search(you, SearchCare.CAREFUL))
        assertEquals(6, (fast.all<RaidEvent.ItemLeftBehind>() + careful.all<RaidEvent.ItemLeftBehind>()).sumOf { it.left.count })
        assertEquals(listOf(ItemStack(jug, 6)), careful.state.floor())
    }

    private val axe = ItemTypeId("item.fire_axe")
    private val knife = ItemTypeId("item.kitchen_knife")
    private val vest = ItemTypeId("item.police_vest")
    private val jacket = ItemTypeId("item.leather_jacket")

    /** Done when, W-133. */
    @Test
    fun `what you hold and wear takes no slots, and of two of the same only the one in use is free`() {
        fun slots(vararg pack: ItemStack, inHand: ItemTypeId? = null, worn: Set<ItemTypeId> = emptySet()) = engine.slotsUsed(start(pack = pack.toList(), inHand = inHand, worn = worn))
        assertEquals(3, slots(ItemStack(axe, 1), ItemStack(gloves, 1)))
        assertEquals(0, slots(ItemStack(axe, 1), ItemStack(gloves, 1), ItemStack(vest, 1), inHand = axe, worn = setOf(gloves, vest)))
        assertEquals(2, slots(ItemStack(axe, 2), inHand = axe))
        assertEquals(1, slots(ItemStack(gloves, 2), worn = setOf(gloves)))
    }

    @Test
    fun `changing is one tap with a full bag, and what has no room stays on the floor, as it says before`() {
        val fits = start(pack = listOf(ItemStack(beans, 11), ItemStack(batId, 1), ItemStack(knife, 1)), inHand = batId)
        assertEquals(null, engine.leaves(fits, knife))
        val changed = fits.after(IndoorAction.Hold(you, knife)).state
        assertEquals(knife to emptyList(), changed.survivor.inHand to changed.floor())
        assertEquals(12, engine.slotsUsed(changed))

        val heavy = start(pack = listOf(ItemStack(beans, 11), ItemStack(axe, 1), ItemStack(knife, 1)), inHand = axe)
        assertEquals(axe, engine.leaves(heavy, knife))
        val step = heavy.after(IndoorAction.Hold(you, knife))
        assertEquals(knife to listOf(ItemStack(axe, 1)), step.state.survivor.inHand to step.state.floor())
        assertTrue(GearEvent.ItemDropped(here, axe) in step.events)

        val armor = start(pack = listOf(ItemStack(beans, 11), ItemStack(vest, 1), ItemStack(jacket, 1)), worn = setOf(vest))
        assertEquals(vest, engine.leaves(armor, jacket))
        val worn = armor.after(IndoorAction.Wear(you, jacket)).state
        assertEquals(setOf(jacket) to listOf(ItemStack(vest, 1)), worn.survivor.worn to worn.floor())
    }

    @Test
    fun `taking something off needs room, or it stays on the floor`() {
        fun off(tins: Int) = start(pack = listOf(ItemStack(beans, tins), ItemStack(jacket, 1)), worn = setOf(jacket)).let { it to it.after(IndoorAction.TakeOff(you, jacket)).state }
        off(11).let { (before, after) -> assertEquals(Triple(null, emptySet<ItemTypeId>(), emptyList<ItemStack>()), Triple(engine.leaves(before, jacket), after.survivor.worn, after.floor())) }
        off(12).let { (before, after) -> assertEquals(Triple(jacket, emptySet<ItemTypeId>(), listOf(ItemStack(jacket, 1))), Triple(engine.leaves(before, jacket), after.survivor.worn, after.floor())) }
    }

    @Test
    fun `with a full bag, a free hand and a free place on the body still take something`() {
        val floor = listOf(ItemStack(axe, 1), ItemStack(vest, 1), ItemStack(gloves, 1), ItemStack(officeKey, 1))
        val full = start(pack = listOf(ItemStack(beans, 12)), floor = floor)
        fun takes(state: GameState) = carrying(state).filterIsInstance<IndoorAction.PickUp>().map { it.item }.toSet()
        assertEquals(setOf(axe, vest, gloves), takes(full))
        val all = listOf(axe, vest, gloves).fold(full) { state, item -> state.after(IndoorAction.PickUp(you, item)).state }
        assertEquals(axe to setOf(vest, gloves), all.survivor.run { inHand to worn })
        assertEquals(12, engine.slotsUsed(all))
        // The same things again have no place left, and neither has a second suit of armor.
        assertEquals(emptySet(), takes(start(pack = all.survivor.pack, inHand = axe, worn = all.survivor.worn, floor = floor + ItemStack(jacket, 1) + ItemStack(knife, 1))))
        // Found in a search, it is the same.
        val found = start(pack = listOf(ItemStack(beans, 12)), loot = listOf(ItemStack(vest, 1))).after(IndoorAction.Search(you, SearchCare.CAREFUL)).state
        assertEquals(setOf(vest) to emptyList(), found.survivor.worn to found.floor())
    }

    /** Everything carried, hidden and lying about, in every room. */
    private fun GameState.everything(): Map<ItemTypeId, Int> =
        (survivor.pack + raid.building.rooms.flatMap { it.loot + it.floor } + raid.building.prize.holds + home.stash + (if (!isInside) home.left.flatMap { it.packs } else raid.packs).flatMap { it.pack }).groupBy { it.item }.mapValues { (_, all) -> all.sumOf { it.count } }

    @Test
    fun `an item is never lost or in two places`() {
        var moved = 0
        for (seed in 1L..many(deep = 400, everyday = 60)) {
            val dice = Random(seed)
            val random = RandomStreams.fromSeed(seed)
            var state = start(
                pack = pistol + bat + ItemStack(beans, 5),
                loot = listOf(ItemStack(officeKey, 1), ItemStack(beans, 3), ItemStack(jug, 2)),
                dead = listOf(dead(1, room = 3)),
            )
            repeat(80) {
                val action = engine.legalActions(state).filter { it !is IndoorAction.Leave && it !is TownAction.GoOut && it !is HomeAction.Settle && !it.leadsTo<Outcome.Harvest>() }.randomOrNull(dice) ?: return@repeat
                val step = engine.reduce(state, action, random)
                val used = step.events.mapNotNull { (it as? GearEvent.ItemUsed)?.item ?: (it as? HomeEvent.MealCooked)?.item }.groupingBy { it }.eachCount() +
                    step.events.filterIsInstance<HomeEvent.NightVisit>().flatMap { it.took }.associate { it.item to it.count }
                val left = step.state.everything()
                assertEquals(state.everything(), (left.keys + used.keys).associateWith { (left[it] ?: 0) + (used[it] ?: 0) }, "$action, seed $seed")
                assertTrue(engine.slotsUsed(step.state) <= rules.pack.slots)
                if (action is IndoorAction.PickUp) moved++
                state = step.state
            }
        }
        assertTrue(moved > many(deep = 300, everyday = 45), "Only $moved were taken")
    }
}
