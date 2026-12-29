package dev.whatsleft.engine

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
    private val goOut = TownAction.GoOut(BuildingId(2))
    private val leave = IndoorAction.Leave(SurvivorId(1), frontDoor)
    private val knife = ItemStack(ItemTypeId("item.kitchen_knife"), 1)

    @Test
    fun `at home there is somewhere to go and a bed, and nothing there takes a turn`() {
        val home = home()
        assertEquals(true to false, home.isAtHome to home.isOver)
        assertEquals(setOf(goOut, TownAction.GoOut(BuildingId(3))), engine.legalActions(home).filterIsInstance<TownAction.GoOut>().toSet())
        assertTrue(HomeAction.Sleep in engine.legalActions(home))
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
        val place = home.home.places[1]
        assertEquals(place.copy(startedAt = 40, crowd = step.state.raid.crowd, enemies = emptyList()), step.state.raid)
        // Everybody has a place now, and you are at the front door.
        assertEquals(setOf(SurvivorId(1)), step.state.crowd().people.keys)
        assertEquals(place.building.passages.first { it.id == frontDoor }.spot.doorstep(), step.state.crowd().people.getValue(SurvivorId(1)).at)
        assertEquals(home.survivor, step.state.survivor)
        assertEquals(day.road, step.state.home.hour)
        assertEquals(listOf(2), step.state.home.places.map { it.building.id.value })
        assertEquals(mapOf(BuildingId(3) to 1), step.state.home.searched)
        assertEquals(listOf(HomeEvent.HoursPassed(day.road), TownEvent.BuildingEntered(BuildingId(3))), step.events)
    }

    @Test
    fun `an hour that has begun counts as a whole one, and so does the road back`() {
        for ((turns, hours) in listOf(1 to 1, 9 to 1, 10 to 1, 11 to 2, 20 to 2, 21 to 3)) {
            var state = home().after(goOut).state
            state = state.copy(turn = state.turn + turns)
            assertEquals(day.light - day.road - turns / rules.hour.turns, engine.lightLeft(state))
            val out = state.after(leave).state
            assertEquals(2 * day.road + hours, out.home.hour, "after $turns turns")
            assertEquals(day.light - out.home.hour, engine.lightLeft(out))
        }
    }

    @Test
    fun `in the dark nobody goes out, and in a building more walk in with each hour`() {
        fun canGo(hour: Int) = engine.legalActions(home(hour = hour)).any { it is TownAction.GoOut }
        assertEquals(listOf(true, true, false, false), listOf(0, day.light - 1, day.light, day.light + 3).map(::canGo))
        // It strikes for the third time on turn 30.
        for ((hour, dead) in listOf(1 to rules.hour.dead, day.light - 3 to rules.hour.dead, day.light - 2 to day.deadAfterDark, day.light + 4 to day.deadAfterDark)) {
            val inside = start(room = 1, turn = 24, hour = hour)
            assertEquals(dead, engine.deadWithTheHour(inside))
            val step = inside.after(IndoorAction.Search(you, SearchCare.FAST))
            assertEquals(List(dead) { Arrival(ArrivalKind.WANDERER, frontDoor, 30) }, step.all<RaidEvent.ArrivalExpected>().map { it.arrival })
        }
        // The first hour brings nobody, day or night.
        assertEquals(0, engine.deadWithTheHour(start(hour = 12)))
    }

    @Test
    fun `sleep lasts until the morning, heals, and brings other places`() {
        val evening = home(health = 4, hour = 7)
        val step = evening.after(HomeAction.Sleep)
        assertEquals(4 + rules.home.sleep.health to 10 - rules.home.sleep.energy, step.state.survivor.let { it.health to it.energy })
        assertEquals(Triple(2, 0, 2), step.state.home.run { Triple(this.day, hour, danger) })
        assertEquals(listOf(4, 5), step.state.home.places.map { it.building.id.value })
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
        assertEquals(rules.lessonsOffered, engine.legalActions(out).count { it is HomeAction.Learn })
        assertEquals(false, open in engine.legalActions(start(room = 1)))
    }

    @Test
    fun `what does not fit in the pack stays on the floor beside the prize, and whoever sleeps there wakes`() {
        val full = start(room = 3, pack = listOf(ItemStack(beans, rules.pack.slots - 2)), dead = listOf(sleeper(1, 3), sleeper(2, 1)))
        val step = full.after(IndoorAction.OpenPrize(you))
        assertEquals(listOf(ItemStack(ItemTypeId("item.shotgun_shells"), 4)), step.state.raid.building.rooms[3].floor)
        assertEquals(listOf(Mood.HUNTING, Mood.ASLEEP), step.state.crowd().dead.map { it.mood })
    }

    @Test
    fun `the dead drawn by time are counted from the door of each building`() {
        val hour = rules.hour
        var state = home().copy(turn = 41).after(goOut).state
        val due = 41 + hour.deadFrom * hour.turns
        assertEquals(41 + hour.turns, engine.nextHour(state))
        while (state.turn < due) {
            val step = state.after(FightAction.EndTurn)
            val expected = if (step.state.turn == due - hour.noticedTurnsAhead) 1 else 0
            assertEquals(expected, step.all<RaidEvent.ArrivalExpected>().size, "turn ${step.state.turn}")
            assertEquals(if (step.state.turn == due) 1 else 0, step.all<RaidEvent.ArrivalReached>().size)
            state = step.state.copy(raid = step.state.raid.copy(noise = 0))
        }
        assertEquals(due + hour.turns, engine.nextHour(state))
    }

    @Test
    fun `nothing but moving in can be done once the survivor is dead`() {
        val dead = start(health = 1, dead = listOf(dead(1, room = 0, at = Place(9, 26)))).after(FightAction.EndTurn).state
        assertEquals(RaidStatus.DIED to true, dead.raid.status to dead.isOver)
        assertEquals(listOf<GameAction>(HomeAction.MoveIn), engine.legalActions(dead.copy(home = dead.home.copy(things = listOf(rules.home.bench.item)))))
        assertEquals(emptyList(), engine.legalActions(dead.copy(home = dead.home.copy(things = emptyList(), boards = emptyMap()))))
    }
}
