package dev.whatsleft.engine

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.Span
import dev.whatsleft.engine.combat.CombatAction
import dev.whatsleft.engine.combat.CombatEvent
import dev.whatsleft.engine.gear.GearAction
import dev.whatsleft.engine.gear.GearEvent
import dev.whatsleft.engine.raid.RaidAction
import dev.whatsleft.model.*
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EquipmentTest : RaidTest() {
    private val knife = ItemTypeId("item.kitchen_knife")
    private val axe = ItemTypeId("item.fire_axe")
    private val gun = pistol[0].item
    private val gloves = ItemTypeId("item.work_gloves")
    private val jacket = ItemTypeId("item.leather_jacket")
    private val vest = ItemTypeId("item.police_vest")
    private val headlamp = ItemTypeId("item.headlamp")
    private val shoes = ItemTypeId("item.running_shoes")
    private val enemy = EnemyId(1)
    private val strike = CombatAction.Strike(enemy)
    private val shoot = CombatAction.Shoot(enemy)
    private val fight = listOf(awake(1, room = 0))

    private fun packOf(items: List<ItemTypeId>) = items.map { ItemStack(it, 1) }

    /** Odds, damage and noise, as shown before the action. */
    private fun GameState.shown(action: GameAction) =
        listOf(engine.chance(this, action), engine.damage(this, action), engine.cost(this, action).noise)

    @Test
    fun `the weapon in hand sets the odds, damage and noise of a strike`() {
        fun strikeWith(item: ItemTypeId?) = start(pack = packOf(listOf(knife, axe, gun)), inHand = item, enemies = fight).shown(strike)
        assertEquals(listOf<Any?>(65, Span(1, 2), 7), strikeWith(null))
        assertEquals(listOf<Any?>(85, Span(1, 2), 4), strikeWith(knife))
        assertEquals(listOf<Any?>(65, Span(3, 5), 14), strikeWith(axe))
        assertEquals(strikeWith(null), strikeWith(gun))
    }

    @Test
    fun `a heavy weapon takes energy, and only the last health keeps anybody from swinging it`() {
        val need = content.items.getValue(axe).attack!!.energy
        fun with(energy: Int, health: Int = 10, item: ItemTypeId = axe) = start(energy = energy, health = health, pack = packOf(listOf(item)), inHand = item, enemies = fight)
        assertEquals(Price(need, 0), engine.price(with(need), strike))
        assertEquals(Price(need - 1, 1), engine.price(with(need - 1), strike))
        for (seed in 1L..20L) {
            val step = with(energy = 0, health = need + 1).after(strike, seed)
            assertEquals(listOf(SharedEvent.EnergySpent(0, need, Toll.DEED, SurvivorId(1))), step.all<SharedEvent.EnergySpent>())
            // The strike that takes nearly everything is still one with the axe.
            assertEquals(65, step.all<SharedEvent.OddsRolled>().single().chance)
            step.all<CombatEvent.EnemyHurt>().forEach { assertEquals(3, it.damage) }
        }
        val weak = with(energy = 0, health = need)
        assertEquals(null, engine.strikesWith(weak))
        assertEquals(start(enemies = fight).shown(strike), weak.shown(strike))
        assertEquals(emptyList(), weak.after(strike).all<SharedEvent.EnergySpent>())
        // A light one always works.
        assertEquals(with(10, item = knife).shown(strike), with(0, health = 1, item = knife).shown(strike))
    }

    @Test
    fun `a gun has to be in hand to fire`() {
        val state = start(pack = pistol + packOf(listOf(knife)), inHand = knife, enemies = fight)
        assertTrue(shoot !in engine.legalActions(state))
        val held = state.after(GearAction.HoldItem(gun))
        assertTrue(shoot in engine.legalActions(held.state))
        assertEquals(listOf(GearEvent.ItemHeld(gun)), held.all<GearEvent.ItemHeld>())
        assertEquals(rules.actions.hold, ActionCost(held.state.turn, held.state.raid.noise))
        assertEquals(state.survivor.pack, held.state.survivor.pack)
    }

    @Test
    fun `each stat changes its own number`() {
        fun wearing(gear: List<ItemTypeId>) =
            start(pack = pistol + packOf(listOf(knife) + gear), inHand = knife, worn = gear.toSet(), enemies = fight)
        assertEquals(listOf<Any?>(85, Span(1, 2), 4), wearing(emptyList()).shown(strike))
        assertEquals(listOf<Any?>(85, Span(2, 3), 4), wearing(listOf(gloves)).shown(strike))
        assertEquals(listOf<Any?>(95, Span(1, 2), 4), wearing(listOf(headlamp)).shown(strike))
        assertEquals(listOf<Any?>(85, Span(1, 2), 3), wearing(listOf(shoes)).shown(strike))
        assertEquals(Stats(4, 4, 4), engine.stats(wearing(listOf(gloves, headlamp, shoes))))
        // Strength does not make a bullet hit harder.
        val armed = wearing(listOf(gloves, headlamp, shoes)).let { it.copy(people = it.people.withPerson(it.survivor.copy(inHand = gun))) }
        assertEquals(listOf<Any?>(95, Span(2, 4), 34), armed.shown(shoot))
    }

    @Test
    fun `stats below the start make things worse, within limits`() {
        val weak = start(enemies = fight).let { it.copy(people = it.people.withPerson(it.survivor.copy(stats = Stats(0, 0, 0)))) }
        assertEquals(listOf<Any?>(35, Span(1, 1), 12), weak.shown(strike))
    }

    @Test
    fun `stealth quietens every action, and the noise made is the noise shown`() {
        val state = start(room = 1, pack = packOf(listOf(shoes)), worn = setOf(shoes))
        for ((action, noise) in listOf(
            RaidAction.Move(hallDoor, Pace.WALK) to 2,
            RaidAction.Search(SearchCare.FAST) to 6,
            RaidAction.ForceDoor(lockedDoor) to 15,
        )) {
            assertEquals(noise, engine.cost(state, action).noise, "$action")
            assertEquals(noise, state.after(action).state.raid.noise, "$action")
        }
    }

    @Test
    fun `gear works once worn, and not in a fight`() {
        val wear = GearAction.WearItem(gloves)
        assertTrue(wear !in engine.legalActions(start(pack = packOf(listOf(gloves)), enemies = fight)))
        val worn = start(pack = packOf(listOf(gloves))).after(wear)
        assertEquals(rules.survivor.stats.strength + 1, engine.stats(worn.state).strength)
        assertEquals(listOf(GearEvent.ItemWorn(gloves)), worn.all<GearEvent.ItemWorn>())
        assertTrue(wear !in engine.legalActions(worn.state))
    }

    @Test
    fun `armor takes damage off each hit, which still does at least 1`() {
        val hitter = listOf(awake(1, room = 0).copy(waits = 1))
        fun hits(worn: ItemTypeId?) = (1L..400L).flatMap { seed ->
            start(pack = packOf(listOfNotNull(worn, knife)), worn = setOfNotNull(worn), inHand = knife, enemies = hitter)
                .after(strike, seed).all<CombatEvent.SurvivorHurt>()
        }
        val rolls = hits(null)
        assertTrue(rolls.isNotEmpty() && rolls.all { it.blocked == 0 })
        for (item in listOf(jacket, vest)) {
            val blocks = content.items.getValue(item).armor!!.blocks
            assertEquals(rolls.map { (it.damage - blocks).coerceAtLeast(1) }, hits(item).map { it.damage })
            assertEquals(rolls.map { it.damage }, hits(item).map { it.damage + it.blocked })
        }
    }

    @Test
    fun `one piece of armor is worn at a time, and it can be taken off`() {
        val start = start(pack = packOf(listOf(gloves, jacket, vest)), worn = setOf(gloves, jacket))
        assertEquals(listOf(GearAction.TakeOffItem(jacket)), engine.legalActions(start).filterIsInstance<GearAction.TakeOffItem>())
        val changed = start.after(GearAction.WearItem(vest))
        assertEquals(setOf(gloves, vest), changed.state.survivor.worn)
        assertEquals(listOf(GearEvent.ItemTakenOff(jacket)), changed.all<GearEvent.ItemTakenOff>())
        val off = changed.state.after(GearAction.TakeOffItem(vest)).state
        assertEquals(setOf(gloves), off.survivor.worn)
        assertEquals(start.survivor.pack, off.survivor.pack)
        assertEquals(0, engine.armor(off))
        assertTrue(engine.legalActions(start.copy(raid = start.raid.copy(enemies = fight))).none { it is GearAction.TakeOffItem || it is GearAction.WearItem })
    }

    @Test
    fun `armor makes moving louder, and nothing else`() {
        val bare = start(pack = packOf(listOf(vest)))
        val worn = bare.copy(people = bare.people.withPerson(bare.survivor.copy(worn = setOf(vest))))
        val more = content.items.getValue(vest).armor!!.moreNoise
        for ((action, rattle) in listOf(
            RaidAction.Move(hallDoor, Pace.SNEAK) to more, RaidAction.Move(hallDoor, Pace.WALK) to more,
            RaidAction.Leave(frontDoor) to more, RaidAction.Search(SearchCare.CAREFUL) to 0,
        )) assertEquals(engine.cost(bare, action).noise + rattle, engine.cost(worn, action).noise, "$action")
    }

    @Test
    fun `empty hands take the first weapon found, and full hands keep theirs`() {
        val search = RaidAction.Search(SearchCare.CAREFUL)
        assertEquals(knife, start(loot = packOf(listOf(gloves, knife, axe))).after(search).state.survivor.inHand)
        val full = start(pack = packOf(listOf(knife)), loot = packOf(listOf(axe))).after(search)
        assertEquals(knife, full.state.survivor.inHand)
        assertEquals(emptyList(), full.all<GearEvent.ItemHeld>())
    }

    @Test
    fun `hits land as often and as hard as shown`() {
        val state = start(pack = packOf(listOf(knife, gloves, headlamp)), worn = setOf(gloves, headlamp), enemies = fight)
        val random = RandomStreams.fromSeed(3)
        val hits = (1..10_000).flatMap { engine.reduce(state, strike, random).all<CombatEvent.EnemyHurt>() }
        assertTrue(abs(hits.size / 100.0 - 95) <= 2, "${hits.size} of 10,000 hit")
        assertEquals(setOf(2, 3), hits.map { it.damage }.toSet())
    }
}
