package dev.whatsleft.engine

import dev.whatsleft.content.emptyFor
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.gear.GearAction
import dev.whatsleft.engine.gear.GearEvent
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.home.HomeEvent
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.town.TownAction
import dev.whatsleft.engine.town.TownEvent
import dev.whatsleft.model.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DayTest : RaidTest() {
    private val day = rules.day
    private val town = content.town
    private val goOut = TownAction.GoOut(BuildingId(2))
    private val leave = IndoorAction.Leave(SurvivorId(1), frontDoor)
    private val knife = ItemStack(ItemTypeId("item.kitchen_knife"), 1)

    private fun places(state: GameState) = engine.legalActions(state).filterIsInstance<TownAction.GoOut>().map { it.to }

    @Test
    fun `at home every place in town can be chosen, and a bed, and nothing there takes a turn`() {
        val home = home()
        assertEquals(listOf(true, false, false), listOf(home.isAtHome, home.isOutside, home.isOver))
        assertEquals(town.places.filter { it.building != null }.map { it.number }, places(home))
        assertTrue(HomeAction.Sleep in engine.legalActions(home) && TownAction.GoHome !in engine.legalActions(home))
        for (action in engine.legalActions(home)) {
            assertEquals(null, engine.chance(home, action))
            assertEquals(0, engine.cost(home, action).turns)
            assertEquals(home.turn, home.after(action).state.turn)
        }
    }

    @Test
    fun `going out takes the survivor and the road, and starts the clock of the building`() {
        val home = home(health = 4, pack = bat).copy(turn = 40)
        val step = home.after(TownAction.GoOut(BuildingId(3)))
        val place = neighborhood.open(home.home, BuildingId(3))
        assertEquals(place.copy(startedAt = 40, crowd = step.state.raid.crowd, enemies = emptyList()), step.state.raid)
        // Everybody has a place now, and you are at the front door.
        assertEquals(setOf(SurvivorId(1)), step.state.crowd().people.keys)
        assertEquals(place.building.passages.first { it.id == frontDoor }.spot.doorstep(), step.state.crowd().people.getValue(SurvivorId(1)).at)
        assertEquals(home.survivor, step.state.survivor)
        assertEquals(town.near, step.state.home.hour)
        assertEquals(mapOf(BuildingId(3) to 1), step.state.home.searched)
        assertEquals(listOf(HomeEvent.HoursPassed(town.near), TownEvent.BuildingEntered(BuildingId(3))), step.events)
    }

    @Test
    fun `an hour that has begun counts as a whole one, and then there is the road back`() {
        for ((turns, hours) in listOf(1 to 1, 9 to 1, 10 to 1, 11 to 2, 20 to 2, 21 to 3)) {
            var state = home().after(goOut).state
            state = state.copy(turn = state.turn + turns)
            assertEquals(day.light - town.near - turns / rules.hour.turns, engine.lightLeft(state))
            val out = state.after(leave).state
            assertEquals(listOf(false, true, false), listOf(out.isAtHome, out.isOutside, out.isInside))
            assertEquals(town.near + hours to BuildingId(2), out.home.hour to out.at, "after $turns turns")
            assertEquals(day.light - out.home.hour, engine.lightLeft(out))
            val home = out.home()
            assertEquals(2 * town.near + hours, home.state.home.hour)
            assertTrue(home.state.isAtHome && TownEvent.CameHome(2 * town.near + hours) in home.events)
        }
    }

    /** Done when, W-86. */
    @Test
    fun `the next building in the same neighborhood costs no time, and another neighborhood does`() {
        val out = home().after(goOut).state.after(leave).state
        val before = out.home.hour
        fun hours(to: Int) = out.after(TownAction.GoOut(BuildingId(to))).state.home.hour - before
        // Ruby's diner, the police station downtown, and the last house under the cliff.
        assertEquals(listOf(0, 2, 3), listOf(3, 11, 25).map(::hours))
        val downtown = home().after(TownAction.GoOut(BuildingId(11))).state
        assertEquals(2, downtown.home.hour)
        val next = downtown.forAnHour().after(leave).state.let { it to it.after(TownAction.GoOut(BuildingId(12))).state }
        assertEquals(next.first.home.hour, next.second.home.hour)
        // Two hours there, an hour in each of the two, and two hours back.
        assertEquals(6, next.second.forAnHour().after(leave).state.home().state.home.hour)
        for (one in town.places) for (other in town.places) assertEquals(town.hours(one.number, other.number), town.hours(other.number, one.number))
    }

    private fun GameState.forAnHour() = copy(turn = turn + 1)

    @Test
    fun `it is said before whether a trip can end in daylight`() {
        val far = BuildingId(25)
        for (hour in 0..9) {
            val home = home(hour = hour)
            val back = home.after(TownAction.GoOut(far)).state.forAnHour().after(leave).state.home().state
            assertEquals(day.light - back.home.hour, engine.hoursLeftAfter(home, far))
        }
    }

    /** Done when, W-86. */
    @Test
    fun `a searched place is empty for 14 days, and nothing else is`() {
        var state = home().after(goOut).state.after(leave).state
        assertTrue(goOut.to !in places(state) && BuildingId(3) in places(state))
        state = state.home().state
        val empty = mutableListOf<Int>()
        repeat(20) {
            if (goOut.to !in places(state)) empty += state.home.day
            assertEquals(goOut.to in places(state), content.emptyFor(goOut.to, state.home) == 0)
            state = state.after(HomeAction.Sleep).state
        }
        assertEquals(14, day.searchedFor)
        assertEquals((1..14).toList(), empty)
    }

    @Test
    fun `there is always a way home, also after dark, and it is heard`() {
        val late = home(hour = day.light - 1).after(goOut).state.after(leave).state
        assertEquals(listOf<GameAction>(TownAction.GoHome), engine.legalActions(late))
        val home = late.home().state
        assertEquals(rules.home.noise.afterDark, home.home.noise)
        assertEquals(0, home().after(goOut).state.after(leave).state.home().state.home.noise)
    }

    @Test
    fun `in the dark nobody goes out, and only then`() {
        fun canGo(hour: Int) = engine.legalActions(home(hour = hour)).any { it is TownAction.GoOut }
        assertEquals(listOf(true, true, false, false), listOf(0, day.light - 1, day.light, day.light + 3).map(::canGo))
    }

    @Test
    fun `sleep lasts until the morning, and heals`() {
        val evening = home(health = 4, hour = 7)
        val step = evening.after(HomeAction.Sleep)
        assertEquals(4 + rules.home.sleep.health to 10 - rules.home.sleep.energy, step.state.survivor.let { it.health to it.energy })
        assertEquals(Triple(2, 0, 2), step.state.home.run { Triple(this.day, hour, danger) })
        assertEquals(HomeEvent.DayBegan(2), step.events.last())
        assertEquals(evening.turn, step.state.turn)
        assertEquals(10, home(health = 9).after(HomeAction.Sleep).state.survivor.health)
    }

    @Test
    fun `every night is safe, also without energy`() {
        for (health in 1..10) for (energy in 0..10) for (hour in listOf(0, 9, 14)) {
            val slept = home(health, energy, hour = hour).after(HomeAction.Sleep).state
            assertTrue(slept.survivor.health >= minOf(10, health + rules.home.sleep.health - rules.home.sleep.energy), "$health health, $energy energy")
            assertTrue(slept.isAtHome && !slept.isOver)
        }
    }

    @Test
    fun `everything can be put away and taken along again`() {
        val gloves = ItemStack(ItemTypeId("item.work_gloves"), 1)
        val pack = listOf(knife, gloves, ItemStack(beans, 3), ItemStack(jug, 1))
        val packed = home(pack = pack, stash = listOf(ItemStack(beans, 1))).let { it.copy(people = it.people.withPerson(it.survivor.copy(worn = setOf(gloves.item)))) }
        var state = packed
        for (stack in pack) {
            val step = state.after(GearAction.PutAway(stack.item))
            assertEquals(listOf<GameEvent>(GearEvent.ItemPutAway(stack)), step.events)
            state = step.state
        }
        assertEquals(emptyList(), state.survivor.pack)
        assertEquals(null to emptySet<ItemTypeId>(), state.survivor.inHand to state.survivor.worn)
        assertEquals(setOf(knife, gloves, ItemStack(beans, 4), ItemStack(jug, 1)), state.home.stash.toSet())
        for (stack in pack) repeat(stack.count) { state = state.after(GearAction.TakeAlong(stack.item)).state }
        assertEquals(pack.toSet(), state.survivor.pack.toSet())
        assertEquals(knife.item, state.survivor.inHand)
        assertEquals(listOf(ItemStack(beans, 1)), state.home.stash)
    }

    @Test
    fun `the stash has no limit, and the pack has one`() {
        val stash = listOf(ItemStack(jug, 50), ItemStack(beans, 200))
        var state = home(stash = stash)
        var taken = 0
        while (GearAction.TakeAlong(jug) in engine.legalActions(state)) state = state.after(GearAction.TakeAlong(jug)).state.also { taken++ }
        assertEquals(rules.pack.slots / rules.pack.heavyItemSlots, taken)
        assertTrue(GearAction.TakeAlong(beans) !in engine.legalActions(state))
    }

    @Test
    fun `at home one eats from the pack first, and then from the stash`() {
        val home = home(energy = 1, pack = listOf(ItemStack(beans, 1)), stash = listOf(ItemStack(beans, 1)))
        val eat = GearAction.UseItem(beans)
        val once = home.after(eat).state
        assertEquals(0 to 1, once.survivor.pack.size to once.home.stash.size)
        val twice = once.after(eat).state
        assertEquals(0 to 7, twice.home.stash.size to twice.survivor.energy)
        assertTrue(eat !in engine.legalActions(twice))
        // In a building the stash is out of reach.
        assertTrue(IndoorAction.Use(you, beans) !in engine.legalActions(start(energy = 1, stash = listOf(ItemStack(beans, 1)))))
    }

    @Test
    fun `the prize holds what it says, and teaches something once the survivor is out`() {
        val open = IndoorAction.OpenPrize(you)
        val before = start(room = 3)
        assertEquals(rules.actions.openPrize, engine.cost(before, open))
        val step = before.after(open)
        assertEquals(before.raid.building.prize.holds, step.state.survivor.pack)
        assertEquals(Prize(RoomId(3), emptyList(), opened = true), step.state.raid.building.prize)
        assertEquals(false, open in engine.legalActions(step.state))
        assertEquals(0, step.state.survivor.prizes)
        val out = step.state.walking(yourPlace(0)).state.after(leave).state
        assertEquals(1, out.survivor.prizes)
        assertEquals(rules.lessonsOffered, engine.legalActions(out.home().state).count { it is HomeAction.Learn })
        assertEquals(false, open in engine.legalActions(start(room = 1)))
    }

    @Test
    fun `what does not fit in the pack stays on the floor beside the prize, and whoever sleeps there wakes`() {
        val full = start(room = 3, pack = listOf(ItemStack(beans, rules.pack.slots - 2)), dead = listOf(sleeper(1, 3), sleeper(2, 1)))
        val step = full.after(IndoorAction.OpenPrize(you))
        assertEquals(listOf(ItemStack(ItemTypeId("item.shotgun_shells"), 4)), step.state.raid.building.rooms[3].floor)
        assertEquals(listOf(true, false), step.state.crowd().dead.map { it.mood != Mood.ASLEEP })
    }

    @Test
    fun `nothing but moving in can be done once the survivor is dead`() {
        val dead = start(health = 1, dead = listOf(dead(1, room = 0, at = Place(9, 26)))).mortal().passes().state
        assertEquals(RaidStatus.DIED to true, dead.raid.status to dead.isOver)
        assertEquals(listOf<GameAction>(HomeAction.MoveIn), engine.legalActions(dead.copy(home = dead.home.copy(things = listOf(rules.home.bench.item)))))
        assertEquals(emptyList(), engine.legalActions(dead.copy(home = dead.home.copy(things = emptyList(), boards = emptyMap()))))
    }
}
