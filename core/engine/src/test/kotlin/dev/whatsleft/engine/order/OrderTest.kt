package dev.whatsleft.engine.order

import dev.whatsleft.engine.GameJson
import dev.whatsleft.engine.Step
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.fight.movesOf
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.indoors.Interruption
import dev.whatsleft.engine.indoors.MARA
import dev.whatsleft.engine.indoors.TwoRooms
import dev.whatsleft.engine.indoors.YOU
import dev.whatsleft.engine.indoors.inView
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.walking.waysFrom
import dev.whatsleft.model.*
import dev.whatsleft.testing.many
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Anything can be chosen however far away it is, and it is one choice (W-110 and W-117). */
class OrderTest : TwoRooms() {
    /** One long hall of 16 by 4 squares, and a small room at its far end. So there is room for four turns. */
    private fun hall(you: Place, vararg dead: Dead, mara: Place? = null, door: DoorState = DoorState.LOCKED): GameState = rooms(you, *dead, mara = mara).let { state ->
        val (hall, room) = state.raid.building.rooms
        val shelf = content.furniture.values.first { it.topples }
        val thing = Furniture(shelf.id, Box(108, 0, 10, 4), Side.TOP, solid = listOf(Box(108, 0, 10, 4)))
        val halls = listOf(hall.copy(area = Area(0, 0, 16, 4), furniture = listOf(thing)), room.copy(area = Area(16, 0, 4, 4), seen = true, loot = hall.loot))
        val ways = listOf(way.copy(state = door, spot = WallSpot(15, 1, Side.RIGHT)))
        val built = state.copy(raid = state.raid.copy(building = state.raid.building.copy(rooms = halls, passages = ways, prize = state.raid.building.prize.copy(room = room.id))))
        val seen = built.crowd().inView(content.groundOf(built.raid)).map { it.id }.toSet()
        built.with { it.copy(met = seen) }
    }

    private fun GameState.at(who: SurvivorId = YOU) = crowd().people.getValue(who).at

    /** It lies there and doesn't come any closer. */
    private fun still(id: Int, x: Int, y: Int) = dead(id, x, y, mood = Mood.ASLEEP)

    /** Far off, slow and after them: there is a fight, and nobody gets hurt in it for a while. */
    private val far = dead(7, 126, 28, EnemyKind.CRAWLER)

    private val strike = FightAction.Strike(YOU, EnemyId(1))

    @Test
    fun `everything takes as long as it says, in a fight and out of it, near and far`() {
        for (others in listOf(emptyArray(), arrayOf(far))) for (away in listOf(4, 16, 17, 40, 90)) {
            val x = 8 + away
            val state = hall(Place(8, 12), still(1, x, 12), *others)
            assertEquals(others.isNotEmpty(), engine.isFight(state))
            for (what in listOf(strike, FightAction.Shove(YOU, EnemyId(1)), FightAction.Walk(YOU, Place(x - 4, 16)), IndoorAction.Force(YOU, way.id))) {
                val said = engine.cost(state, what).turns
                assertTrue(said >= 1)
                val step = state.does(what)
                // One that comes gets hold of them before they are at the far end, or has lost them and sees them again.
                if (step.stop() == null) assertEquals(said, step.turns(), "$what, $away away") else assertTrue(others.isNotEmpty() && step.stop()!!.why in setOf(Interruption.CAUGHT, Interruption.COMES), "$what: ${step.stop()}")
                assertEquals(emptyList(), step.bites())
            }
        }
    }

    @Test
    fun `from far away the odds and what it does are the same as from close by`() {
        val state = hall(Place(8, 12), dead(1, 80, 12))
        val close = hall(Place(76, 12), dead(1, 80, 12))
        for (what in listOf(strike, FightAction.Shove(YOU, EnemyId(1)))) {
            assertEquals(engine.chance(close, what), engine.chance(state, what))
            assertEquals(engine.blow(close, what)!!::class, engine.blow(state, what)!!::class)
            assertEquals(engine.cost(close, what).noise, engine.cost(state, what).noise)
        }
    }

    @Test
    fun `whoever is chosen is followed, and it doesn't matter that others notice on the way`() {
        val state = hall(Place(8, 12), dead(1, 100, 12, EnemyKind.CRAWLER), dead(2, 60, 28, mood = Mood.IDLE, facing = Facing(-1, -1)))
        val step = state.does(strike)
        assertTrue(step.events.any { it is FightEvent.DeadNoticed })
        assertTrue(step.stop() == null || step.stop()!!.why == Interruption.CAUGHT, "${step.stop()}")
        assertTrue(step.turns() > 1)
        // Whoever only walks somewhere hears of it.
        assertEquals(Interruption.COMES, hall(Place(8, 12), dead(2, 60, 28, mood = Mood.IDLE, facing = Facing(-1, -1))).does(FightAction.Walk(YOU, Place(80, 12))).stop()?.why)
    }

    @Test
    fun `one that nobody has seen yet stops them, whatever they are doing`() {
        val state = hall(Place(8, 12), still(1, 120, 28), door = DoorState.BROKEN).with { crowd -> crowd.copy(dead = crowd.dead + dead(3, 150, 28, EnemyKind.RUNNER)) }
        val step = state.does(strike)
        assertEquals(Interruption.CAME_INTO_VIEW to EnemyId(3), step.stop()?.run { why to by })
        assertTrue(step.stop()!!.turnsLeft > 0)
        assertEquals(emptyList(), step.bites())
    }

    @Test
    fun `nobody gets at one that stands behind another in a door`() {
        val state = hall(Place(60, 12), dead(1, 140, 12), dead(2, 128, 12, EnemyKind.CRAWLER), door = DoorState.BROKEN)
        assertFalse(engine.isLegal(state, strike))
        assertTrue(engine.isLegal(state, FightAction.Strike(YOU, EnemyId(2))))
    }

    @Test
    fun `the shelves of the next room are one choice, and what doesn't fit into that turn takes more`() {
        val open = hall(Place(8, 12), door = DoorState.BROKEN)
        val search = IndoorAction.Search(YOU, SearchCare.CAREFUL, room = RoomId(1))
        val found = open.does(search)
        assertEquals(SearchState.SEARCHED_CAREFULLY, found.state.room(1).search)
        assertEquals(engine.cost(open, search).turns, found.turns())
        assertTrue(found.turns() > content.rules.actions.searchCarefully.turns)
        val forced = hall(Place(8, 12)).does(IndoorAction.Force(YOU, way.id))
        assertEquals(DoorState.BROKEN, (forced.state.raid.building.passages.single() as Door).state)
    }

    @Test
    fun `what stopped them can be chosen again, and takes what is left`() {
        val state = hall(Place(8, 12), dead(1, 150, 28), door = DoorState.BROKEN)
        assertFalse(engine.isFight(state))
        for (action in listOf(IndoorAction.Search(YOU, SearchCare.CAREFUL, room = RoomId(1)), FightAction.Walk(YOU, Place(120, 4)))) {
            val step = state.does(action)
            val stop = assertNotNull(step.stop())
            assertTrue(engine.isLegal(step.state, action))
            assertEquals(stop.turnsLeft, engine.cost(step.state, action).turns)
            assertEquals(emptyList(), step.bites())
        }
    }

    // Everything together

    /** Everything that you could tap: whatever is in view, at any distance. */
    private fun choices(state: GameState, random: RandomStream): List<GameAction> {
        val who = YOU
        val ground = content.groundOf(state.raid)
        val dead = state.crowd().inView(ground).flatMap { listOf(FightAction.Strike(who, it.id), FightAction.Shove(who, it.id)) + content.movesOf(state.survivor).map { move -> FightAction.Special(who, move.id, it.id) } }
        val doors = state.raid.building.passages.flatMap { listOf(IndoorAction.Force(who, it.id), IndoorAction.Shut(who, it.id), IndoorAction.SmashWindow(who, it.id), IndoorAction.Unlock(who, it.id)) }
        val rooms = state.raid.building.rooms.map { IndoorAction.Search(who, SearchCare.FAST, it.id) }
        val places = engine.ways(state, who).places
        val spots = (1..4).map { FightAction.Walk(who, places[random.nextInt(places.size)]) }
        return dead + doors + rooms + spots
    }

    private fun raid(seed: Long): GameState {
        val random = RandomStream(seed)
        val type = content.buildings.keys.toList()[random.nextInt(content.buildings.size)]
        val state = generator.start(seed, type).state
        val building = state.raid.building.run { copy(passages = passages.map { if (it is Door && random.nextInt(4) > 0) it.copy(state = DoorState.BROKEN) else it }, rooms = rooms.map { if (random.nextInt(2) == 0) it.copy(seen = true) else it }) }
        val ground = content.groundOf(state.raid.copy(building = building)) { true }
        val door = building.passages.first { it.id == building.frontDoor }.spot.doorstep()
        val floor = random.shuffled(ground.waysFrom(door).places.filter { place -> building.passages.none { ground.isInDoorway(place, it) } }.filter { ground.fits(it) })
        val places = floor.take(300).fold(listOf(door)) { all, place -> if (all.size < 8 && all.none { it.below == place.below && hypot((it.x - place.x).toDouble(), (it.y - place.y).toDouble()) < 3 }) all + place else all }
        val kinds = rules.kinds.keys.toList()
        val team = if (random.nextInt(2) == 0) listOf(YOU) else listOf(YOU, MARA)
        val dead = places.drop(2).mapIndexed { index, at ->
            val kind = kinds[random.nextInt(kinds.size)]
            val mood = Mood.entries[random.nextInt(3)]
            Dead(EnemyId(index), kind, at, Facing(random.nextInt(7) - 3, 1), rules.kinds.getValue(kind).health, mood, YOU.takeIf { mood == Mood.HUNTING })
        }
        val stands = team.withIndex().associate { (index, id) -> id to Stand(places[index], Facing(0, 1)) }
        val people = team.associateWith { state.survivor.copy(id = it, techniques = content.moves.keys.toList()) }
        return state.copy(people = people, raid = state.raid.copy(building = building, enemies = emptyList(), nextEnemy = EnemyId(dead.size), crowd = Crowd(stands, dead), team = team))
    }

    @Test
    fun `in 1,000 raids with random choices, no bite lands that was not shown before the choice`() {
        val used = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        val bites = (1L..many(deep = 1_000, everyday = 200)).toList().parallelStream().mapToInt { seed ->
            var state = raid(seed)
            val random = RandomStream(seed)
            val streams = RandomStreams.fromSeed(seed)
            var count = 0
            for (move in 1..40) {
                if (state.isOver || state.hasFallen || !state.isInside) break
                val action = choices(state, random).let { all -> (1..5).map { all[random.nextInt(all.size)] }.firstOrNull { engine.isLegal(state, it) } }
                    ?: engine.legalActions(state).let { it[random.nextInt(it.size)] }
                used += action::class.simpleName!!
                val name = "Seed $seed, move $move: $action"
                val shown = engine.bitesAfter(state, action)
                val step = engine.reduce(state, action, streams)
                for (bite in step.bites()) assertTrue(shown[bite.by]?.who == bite.who, name)
                // Nobody goes on after they were hurt.
                val bitten = step.events.indexOfFirst { it is FightEvent.PersonBitten && it.damage > 0 }
                if (bitten >= 0) assertEquals(0, step.events.drop(bitten).count { it is RaidEvent.TurnPassed }, name)
                count += step.bites().size
                state = step.state
            }
            count
        }.sum()
        assertEquals(emptySet(), "Strike Shove Special Force Shut SmashWindow Search Walk".split(" ").toSet() - used)
        assertTrue(bites > many(deep = 300, everyday = 60), "$bites bites")
    }

    @Test
    fun `a raid that is saved goes on in the same way`() {
        val streams = RandomStreams.fromSeed(3)
        val middle = engine.reduce(hall(Place(8, 12), dead(1, 60, 12), far, mara = Place(8, 20)), strike, streams).state
        val opened = GameJson.decodeFromString<Snapshot>(GameJson.encodeToString(Snapshot(middle, streams.positions())))
        assertEquals(middle, opened.state)
        fun onFrom(begin: GameState, random: RandomStreams): Step = (1..3).fold(Step(begin, emptyList())) { step, _ -> engine.reduce(step.state, if (engine.isLegal(step.state, strike)) strike else IndoorAction.Wait, random) }
        assertEquals(onFrom(middle, streams), onFrom(opened.state, RandomStreams(opened.random)))
    }
}
