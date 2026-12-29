package dev.whatsleft.engine

import dev.whatsleft.engine.fight.Blow
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.engine.gear.GearEvent
import dev.whatsleft.engine.indoors.IndoorAction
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
    private val strike = FightAction.Strike(you, EnemyId(1))
    private val shoot = FightAction.Shoot(you, EnemyId(1))
    // Close enough to touch, and it takes a lot.
    private val fight = listOf(dead(1, room = 0, at = Place(9, 26)).copy(health = 9))

    private fun packOf(items: List<ItemTypeId>) = items.map { ItemStack(it, 1) }

    /** Odds, damage and noise, as shown before the action. */
    private fun GameState.shown(action: FightAction) = (engine.blow(this, action) as Blow.Hit).let { listOf(it.chance, it.damage, engine.cost(this, action).noise) }

    @Test
    fun `the weapon in hand sets the odds, damage and noise of a strike`() {
        fun strikeWith(item: ItemTypeId?) = start(pack = packOf(listOf(knife, axe, gun)), inHand = item, dead = fight).shown(strike)
        assertEquals(listOf(65, 1, 7), strikeWith(null))
        assertEquals(listOf(85, 2, 4), strikeWith(knife))
        assertEquals(listOf(65, 4, 14), strikeWith(axe))
        assertEquals(strikeWith(null), strikeWith(gun))
    }

    @Test
    fun `a heavy weapon takes energy, and only the last health keeps anybody from swinging it`() {
        val need = content.items.getValue(axe).attack!!.energy
        fun with(energy: Int, health: Int = 10, item: ItemTypeId = axe) = start(energy = energy, health = health, pack = packOf(listOf(item)), inHand = item, dead = fight)
        assertEquals(Price(need, 0), engine.price(with(need), strike))
        assertEquals(Price(need - 1, 1), engine.price(with(need - 1), strike))
        for (seed in 1L..20L) {
            val step = with(energy = 0, health = need + 1).after(strike, seed)
            assertEquals(listOf(SharedEvent.EnergySpent(0, need, Toll.DEED, you)), step.all<SharedEvent.EnergySpent>())
            // The strike that takes nearly everything is still one with the axe.
            assertEquals(65, step.all<SharedEvent.OddsRolled>().single().chance)
            step.all<FightEvent.DeadHurt>().forEach { assertEquals(4, it.damage) }
        }
        val weak = with(energy = 0, health = need)
        assertEquals(null, engine.strikesWith(weak))
        assertEquals(start(dead = fight).shown(strike), weak.shown(strike))
        assertEquals(emptyList(), weak.after(strike).all<SharedEvent.EnergySpent>())
        // A light one always works.
        assertEquals(with(10, item = knife).shown(strike), with(0, health = 1, item = knife).shown(strike))
    }

    @Test
    fun `a gun has to be in hand to fire`() {
        val state = start(pack = pistol + packOf(listOf(knife)), inHand = knife, dead = fight)
        assertTrue(shoot !in engine.legalActions(state))
        val held = state.after(IndoorAction.Hold(you, gun))
        assertTrue(shoot in engine.legalActions(held.state))
        assertEquals(listOf(GearEvent.ItemHeld(gun)), held.all<GearEvent.ItemHeld>())
        assertEquals(0 to rules.fight.actions - 1, held.state.turn to held.state.crowd().people.getValue(you).actions)
        assertEquals(state.survivor.pack, held.state.survivor.pack)
    }

    @Test
    fun `each stat changes its own number`() {
        fun wearing(gear: List<ItemTypeId>) =
            start(pack = pistol + packOf(listOf(knife) + gear), inHand = knife, worn = gear.toSet(), dead = fight)
        assertEquals(listOf(85, 2, 4), wearing(emptyList()).shown(strike))
        assertEquals(listOf(85, 3, 4), wearing(listOf(gloves)).shown(strike))
        assertEquals(listOf(95, 2, 4), wearing(listOf(headlamp)).shown(strike))
        assertEquals(listOf(85, 2, 3), wearing(listOf(shoes)).shown(strike))
        assertEquals(Stats(4, 4, 4), engine.stats(wearing(listOf(gloves, headlamp, shoes))))
        // Strength does not make a bullet hit harder.
        val armed = wearing(listOf(gloves, headlamp, shoes)).let { it.copy(people = it.people.withPerson(it.survivor.copy(inHand = gun))) }
        assertEquals(listOf(95, 4, 34), armed.shown(shoot))
    }

    @Test
    fun `stats below the start make things worse, within limits`() {
        val weak = start(dead = fight).let { it.copy(people = it.people.withPerson(it.survivor.copy(stats = Stats(0, 0, 0)))) }
        assertEquals(listOf(35, 1, 12), weak.shown(strike))
    }

    @Test
    fun `stealth quietens every action, and the noise made is the noise shown`() {
        val state = start(room = 1, pack = packOf(listOf(shoes)), worn = setOf(shoes)).at(lockedDoor)
        for ((action, noise) in listOf(IndoorAction.Search(you, SearchCare.FAST) to 6, IndoorAction.Force(you, lockedDoor) to 15)) {
            assertEquals(noise, engine.cost(state, action).noise, "$action")
            assertEquals(noise, state.after(action).state.raid.noise, "$action")
        }
    }

    @Test
    fun `gear works once worn, and not in a fight`() {
        val wear = IndoorAction.Wear(you, gloves)
        assertTrue(wear !in engine.legalActions(start(pack = packOf(listOf(gloves)), dead = fight)))
        val worn = start(pack = packOf(listOf(gloves))).after(wear)
        assertEquals(rules.survivor.stats.strength + 1, engine.stats(worn.state).strength)
        assertEquals(listOf(GearEvent.ItemWorn(gloves)), worn.all<GearEvent.ItemWorn>())
        assertTrue(wear !in engine.legalActions(worn.state))
    }

    @Test
    fun `armor takes damage off each hit, which still does at least 1`() {
        for ((item, health) in listOf(null to 8, jacket to 9, vest to 9)) {
            val armor = item?.let { content.items.getValue(it).armor!!.blocks } ?: 0
            val step = start(pack = packOf(listOfNotNull(item)), worn = setOfNotNull(item), dead = fight).after(FightAction.EndTurn)
            val bite = step.all<FightEvent.PersonBitten>().single()
            val whole = rules.fight.kinds.getValue(EnemyKind.SHAMBLER).bite
            assertEquals((whole - armor).coerceAtLeast(1), bite.damage)
            assertEquals(whole, bite.damage + bite.blocked)
            assertEquals(health, step.state.survivor.health)
        }
    }

    @Test
    fun `one piece of armor is worn at a time, and it can be taken off`() {
        val start = start(pack = packOf(listOf(gloves, jacket, vest)), worn = setOf(gloves, jacket))
        assertEquals(listOf(IndoorAction.TakeOff(you, jacket)), engine.legalActions(start).filterIsInstance<IndoorAction.TakeOff>())
        val changed = start.after(IndoorAction.Wear(you, vest))
        assertEquals(setOf(gloves, vest), changed.state.survivor.worn)
        assertEquals(listOf(GearEvent.ItemTakenOff(jacket)), changed.all<GearEvent.ItemTakenOff>())
        val off = changed.state.after(IndoorAction.TakeOff(you, vest)).state
        assertEquals(setOf(gloves), off.survivor.worn)
        assertEquals(start.survivor.pack, off.survivor.pack)
        assertEquals(0, engine.armor(off))
        assertTrue(engine.legalActions(start.changed { it.copy(dead = fight) }).none { it is IndoorAction.TakeOff || it is IndoorAction.Wear })
    }

    @Test
    fun `armor makes moving louder, and nothing else`() {
        val bare = start(pack = packOf(listOf(vest)))
        val worn = bare.copy(people = bare.people.withPerson(bare.survivor.copy(worn = setOf(vest))))
        val more = content.items.getValue(vest).armor!!.moreNoise
        val walk = FightAction.Walk(you, theirPlace(0))
        assertEquals(engine.cost(bare, walk).noise + more, engine.cost(worn, walk).noise)
        for (action in listOf(IndoorAction.Search(you, SearchCare.CAREFUL), walk.copy(pace = Pace.SNEAK))) assertEquals(engine.cost(bare, action), engine.cost(worn, action), "$action")
    }

    @Test
    fun `empty hands take the first weapon found, and full hands keep theirs`() {
        val search = IndoorAction.Search(you, SearchCare.CAREFUL)
        assertEquals(knife, start(loot = packOf(listOf(gloves, knife, axe))).after(search).state.survivor.inHand)
        val full = start(pack = packOf(listOf(knife)), loot = packOf(listOf(axe))).after(search)
        assertEquals(knife, full.state.survivor.inHand)
        assertEquals(emptyList(), full.all<GearEvent.ItemHeld>())
    }

    @Test
    fun `hits land as often and as hard as shown`() {
        val state = start(pack = packOf(listOf(knife, gloves, headlamp)), worn = setOf(gloves, headlamp), dead = fight)
        val random = RandomStreams.fromSeed(3)
        val hits = (1..10_000).flatMap { engine.reduce(state, strike, random).all<FightEvent.DeadHurt>() }
        assertTrue(abs(hits.size / 100.0 - 95) <= 2, "${hits.size} of 10,000 hit")
        assertEquals(setOf(3), hits.map { it.damage }.toSet())
    }
}
