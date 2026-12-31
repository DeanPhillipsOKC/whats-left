package dev.whatsleft.engine

import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.home.HomeEvent
import dev.whatsleft.engine.indoors.BEANS
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.indoors.KNIFE
import dev.whatsleft.engine.indoors.TwoRooms
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.town.TownAction
import dev.whatsleft.model.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** W-84: a fall isn't the end, and what somebody had with them stays where they went down. */
class FallsTest : TwoRooms() {
    private val whole = Engine(content, generator)
    private val falls = content.rules.falls
    private val bat = ItemTypeId("item.baseball_bat")
    private val jug = ItemTypeId("item.water_jug")
    private val things = listOf(ItemStack(bat, 1), ItemStack(BEANS, 3))

    private fun GameState.act(action: GameAction): Step = whole.reduce(this, action, RandomStreams.fromSeed(home.seed))

    private fun GameState.being(change: (Survivor) -> Survivor) = copy(people = people.withPerson(change(survivor)))

    /** At home on the first day, with something in the pack. */
    private val morning = generator.startHome(5).being { it.copy(pack = things, inHand = bat, honed = mapOf(bat to 1)) }

    /** Goes out, and has nothing left when the hour strikes. */
    private fun GameState.falls(to: BuildingId = home.places.first().building.id): GameState {
        var state = act(TownAction.GoOut(to)).state.being { it.copy(health = 1, energy = 0) }
        while (!state.hasFallen && !state.isOver) state = state.act(IndoorAction.Wait).state
        return state
    }

    private fun GameState.sleep(nights: Int = 1): GameState = (1..nights).fold(this) { state, _ -> state.act(HomeAction.Sleep).state }

    private fun GameState.isDead() = isOver && raid.status == RaidStatus.DIED

    @Test
    fun `whoever falls wakes up at home the next morning without the pack, and is wounded for 3 nights`() {
        val down = morning.falls()
        assertEquals(listOf(true, false, false), listOf(down.hasFallen, down.isOver, down.isAtHome))
        assertEquals(listOf<GameAction>(HomeAction.WakeUp), whole.legalActions(down))
        val step = down.act(HomeAction.WakeUp)
        val home = step.state
        assertTrue(HomeEvent.WokeUp(down.you, by = null) in step.events)
        assertTrue(home.isAtHome && !home.isOver && home.survivor.health > 0)
        assertEquals(listOf(morning.you, morning.survivor.name, 2), listOf(home.you, home.survivor.name, home.home.day))
        assertEquals(Triple(emptyList(), null, emptyMap()), home.survivor.run { Triple(pack, inHand, honed) })
        assertEquals(emptyList(), home.home.former)
        // The number is in rules.json.
        assertEquals(1 to 3, falls.survives to falls.nights)
        assertEquals(listOf(0, 0, 0, 1), (0..3).map { whole.fallsLeft(home.sleep(it)) })
        assertEquals(listOf(3, 2, 1, 0), (0..3).map { home.sleep(it).survivor.healsIn })
    }

    @Test
    fun `a fall while wounded is a death, and one after that isn't`() {
        val home = morning.falls().act(HomeAction.WakeUp).state
        assertTrue(home.falls().isDead())
        assertTrue(home.sleep(falls.nights - 1).falls().isDead())
        val healed = home.sleep(falls.nights).falls()
        assertTrue(healed.hasFallen && !healed.isOver)
        assertEquals(2, healed.act(HomeAction.WakeUp).state.survivor.falls)
    }

    @Test
    fun `the pack lies where they fell with everything in it, and its place can be chosen until somebody has taken it`() {
        val down = morning.falls()
        val before = down.raid.building
        val home = down.act(HomeAction.WakeUp).state
        val left = home.home.left.single()
        val lost = left.packs.single()
        assertEquals(before.id, left.place)
        assertEquals(things to mapOf(bat to 1), lost.pack to lost.honed)
        assertEquals(listOf(down.raid.fellAt, down.raid.room, false), listOf(lost.at, lost.room, lost.died))
        for (day in 0..30) {
            val places = home.sleep(day).home.places
            // One more card than on any other day.
            assertEquals(1, places.count { it.building.id == before.id }, "day $day")
            assertTrue(places.size - 1 <= content.rules.day.places)
        }
        val back = home.sleep(12).act(TownAction.GoOut(before.id)).state
        assertEquals(before.rooms.map { it.area to it.type }, back.raid.building.rooms.map { it.area to it.type })
        assertEquals(listOf(lost), back.raid.packs)
        assertTrue(back.raid.crowd!!.dead.size <= left.dead)
        val taken = back.beside(0).act(IndoorAction.TakePack(back.you, 0))
        assertEquals(things, taken.state.survivor.pack)
        assertEquals(bat to mapOf(bat to 1), taken.state.survivor.inHand to taken.state.survivor.honed)
        assertFalse(whole.isLegal(taken.state, IndoorAction.TakePack(back.you, 0)))
        val again = taken.state.out()
        assertEquals(emptyList(), again.home.left)
        // Without a pack it is a place like any other, which was searched today.
        assertTrue(again.home.places.none { it.building.id == before.id })
    }

    /** With you right beside this pack. */
    private fun GameState.beside(index: Int) = raid.packs[index].let { pack ->
        copy(raid = raid.copy(packs = raid.packs.mapIndexed { i, it -> if (i == index) pack.copy(room = raid.room, at = crowd().people.getValue(you).at) else it }))
    }

    private fun GameState.out(): GameState = act(IndoorAction.Leave(you, raid.building.frontDoor)).state.also { assertTrue(it.isAtHome) }

    @Test
    fun `what doesn't fit stays in there, and so does the mark`() {
        val home = morning.falls().act(HomeAction.WakeUp).state
        // There is room for one more thing.
        val room = whole.limits(home).packSlots - 1
        val full = home.being { it.copy(pack = listOf(ItemStack(jug, (1..100).last { count -> whole.slotsUsed(ItemStack(jug, count)) <= room }))) }
        val back = full.act(TownAction.GoOut(home.home.left.single().place)).state.beside(0)
        val after = back.act(IndoorAction.TakePack(back.you, 0)).state.out()
        val rest = after.home.left.single().packs.single().pack
        assertTrue(rest.isNotEmpty() && rest.sumOf { it.count } < things.sumOf { it.count })
        assertEquals(1, after.home.places.count { it.building.id == back.raid.building.id })
    }

    @Test
    fun `whoever dies stays in there with their name, and never gets up`() {
        val home = morning.falls().act(HomeAction.WakeUp).state.being { it.copy(pack = things) }
        val dead = home.falls(home.home.places.first { place -> home.home.left.none { it.place == place.building.id } }.building.id)
        assertTrue(dead.isDead())
        val next = dead.act(HomeAction.MoveIn).state
        assertEquals(listOf(false, true), next.home.left.flatMap { it.packs }.map { it.died })
        val grave = next.home.left.last()
        assertEquals(dead.survivor.name, grave.packs.single().name)
        assertTrue(next.survivor.name != dead.survivor.name && next.survivor.wounds == 0)
        val back = next.act(TownAction.GoOut(grave.place)).state
        assertEquals(grave.packs, back.raid.packs)
        // Those in there are the ones that were left, and nobody else.
        assertTrue(back.crowd().dead.size <= grave.dead)
    }

    @Test
    fun `whoever is with you and stands brings you home, with your pack`() {
        val down = rooms(Place(12, 12), dead(1, 16, 12), mara = Place(28, 28)).being { it.copy(health = 1) }.does(IndoorAction.Wait)
        val event = down.events.filterIsInstance<RaidEvent.SurvivorFell>().single()
        assertEquals(down.state.raid.broughtBy, event.by)
        assertTrue(down.state.hasFallen && event.by != null)
        val home = down.state.act(HomeAction.WakeUp).state
        assertEquals(down.state.survivor.pack to KNIFE, home.survivor.pack to home.survivor.inHand)
        assertEquals(emptyList(), home.home.left)
        assertEquals(falls.nights, home.survivor.healsIn)
    }

    @Test
    fun `how many falls is a choice at home, and isn't one of the things to do there`() {
        assertTrue(whole.legalActions(morning).none { it is HomeAction.AllowFalls })
        assertFalse(whole.isLegal(morning, HomeAction.AllowFalls(7)))
        assertFalse(whole.isLegal(morning.act(TownAction.GoOut(morning.home.places.first().building.id)).state, HomeAction.AllowFalls(0)))
        val never = morning.act(HomeAction.AllowFalls(0)).state
        assertEquals(morning.home.copy(falls = 0), never.home)
        assertTrue(never.falls().isDead())
        var always = morning.act(HomeAction.AllowFalls(1000)).state
        repeat(4) { always = always.falls().also { down -> assertTrue(down.hasFallen) }.act(HomeAction.WakeUp).state }
        assertEquals(4, always.survivor.falls)
    }

    @Test
    fun `after a death somebody from home goes on, and a stranger only comes when nobody is left`() {
        val sam = morning.survivor.copy(id = SurvivorId(9), name = "Sam", pack = emptyList(), inHand = null, honed = emptyMap())
        val dead = morning.act(HomeAction.AllowFalls(0)).state.let { it.copy(people = it.people.withPerson(sam)) }.falls()
        assertTrue(dead.isDead())
        assertEquals(listOf<GameAction>(HomeAction.GoOnAs(sam.id)), whole.legalActions(dead))
        val step = dead.act(HomeAction.GoOnAs(sam.id))
        val next = step.state
        assertTrue(HomeEvent.GoesOn(sam.id) in step.events)
        assertEquals(listOf("Sam", 2), listOf(next.survivor.name, next.home.day))
        assertEquals(setOf(sam.id), next.people.keys)
        assertEquals(dead.survivor.name, next.home.former.single().name)
        // They live in the same home, with everything in it.
        assertEquals(dead.home.stash to dead.home.things, next.home.stash to next.home.things)
        assertTrue(next.home.left.single().packs.single().died)
        assertNull(whole.legalActions(next.falls()).singleOrNull { it is HomeAction.GoOnAs })
    }

    @Test
    fun `it is all still there after the app was closed`() {
        val home = morning.act(HomeAction.AllowFalls(1000)).state.falls().act(HomeAction.WakeUp).state
        val opened = openGame(saveGame(home), generator.startHome(home.home.seed), content)
        assertEquals(home.home.left to home.home.falls, opened.home.left to opened.home.falls)
        assertEquals(home.survivor.run { listOf(falls, wounds, healsIn) }, opened.survivor.run { listOf(falls, wounds, healsIn) })
    }
}
