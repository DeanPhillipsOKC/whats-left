package dev.whatsleft.engine.goal

import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.GameJson
import dev.whatsleft.engine.SharedEvent
import dev.whatsleft.engine.Step
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.engine.fight.goAllTheWay
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.indoors.IndoorEvent
import dev.whatsleft.engine.indoors.Interruption
import dev.whatsleft.engine.indoors.MARA
import dev.whatsleft.engine.indoors.TwoRooms
import dev.whatsleft.engine.indoors.YOU
import dev.whatsleft.engine.indoors.inView
import dev.whatsleft.engine.walking.waysFrom
import dev.whatsleft.model.*
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What somebody wants to do, however far away it is (W-110). */
class GoalTest : TwoRooms() {
    /** One long hall of 16 by 4 squares, and a small room at its far end. So there is room for four turns. */
    private fun hall(you: Place, vararg dead: Dead, mara: Place? = null, door: DoorState = DoorState.LOCKED): GameState = rooms(you, *dead, mara = mara).let { state ->
        val (hall, room) = state.raid.building.rooms
        val shelf = content.furniture.values.first { it.topples }
        val thing = Furniture(shelf.id, Box(108, 0, 10, 4), Side.TOP, solid = listOf(Box(108, 0, 10, 4)))
        val halls = listOf(hall.copy(area = Area(0, 0, 16, 4), furniture = listOf(thing)), room.copy(area = Area(16, 0, 4, 4), seen = true, loot = hall.loot))
        val ways = listOf(way.copy(state = door, spot = WallSpot(15, 1, Side.RIGHT)))
        val built = state.copy(raid = state.raid.copy(building = state.raid.building.copy(rooms = halls, passages = ways, prize = state.raid.building.prize.copy(room = room.id))))
        val seen = built.crowd().inView(content.groundOf(built.raid)).map { it.id }.toSet()
        built.with { it.copy(known = seen, met = seen) }
    }

    private fun go(what: GameAction, pace: Pace = Pace.WALK, guarded: Boolean = false, who: SurvivorId = YOU) = GoalAction.GoFor(who, what, pace, guarded)

    private fun GameState.stand(who: SurvivorId = YOU) = crowd().people.getValue(who)

    /** It lies there and doesn't come any closer, but another one keeps the fight going from behind a line that nobody crosses. */
    private fun still(id: Int, x: Int, y: Int) = dead(id, x, y, mood = Mood.ASLEEP)

    /** Far off, slow and after them: there is a fight, and nobody gets hurt in it for a while. */
    private val far = dead(7, 126, 28, EnemyKind.CRAWLER)

    // Every kind of goal, in a fight

    @Test
    fun `every kind of goal is asked about again in every turn of a fight, alone and with two`() {
        val strike = FightAction.Strike(YOU, EnemyId(1))
        for (mara in listOf(null, Place(4, 28))) for ((turns, away) in listOf(1 to 10, 2 to 24, 4 to 72)) {
            val x = 8 + away
            val kinds = buildList {
                add(strike to hall(Place(8, 12), still(1, x, 12), far, mara = mara))
                add(FightAction.Shove(YOU, EnemyId(1)) to hall(Place(8, 12), still(1, x, 12), far, mara = mara))
                add(FightAction.Walk(YOU, Place(x - 4, 12)) to hall(Place(8, 12), far, mara = mara))
                add(IndoorAction.Force(YOU, way.id) to hall(Place(128 - away, 12), far.copy(at = Place(4, 28)), mara = mara?.let { Place(60, 28) }))
                if (mara != null) add(FightAction.Hold(YOU, EnemyId(1)) to hall(Place(8, 12), dead(1, x, 12), mara = mara).with { crowd -> crowd.copy(dead = crowd.dead.map { it.copy(after = MARA) }) })
            }
            for ((what, begin) in kinds) {
                var state = begin
                val name = "$what, $turns turns away, ${if (mara == null) "alone" else "with two"}"
                assertTrue(engine.isFight(state), name)
                var asked = 0
                while (true) {
                    asked++
                    assertTrue(asked <= 8, name)
                    // Each time there is everything else that can be done, too.
                    val others = engine.legalActions(state)
                    assertTrue(others.any { it is FightAction.Guard && it.who == YOU } && FightAction.EndTurn in others, name)
                    if (engine.isLegal(state, what)) break
                    assertTrue(engine.isLegal(state, go(what)), "$name: ${state.crowd()}")
                    val step = state.does(go(what))
                    val walked = step.events.filterIsInstance<FightEvent.PersonWalked>()
                    assertTrue(walked.size <= 1 && walked.all { it.who == YOU }, name)
                    assertTrue(step.turns() <= 1, name)
                    assertEquals(emptyList(), step.bites(), name)
                    state = step.state
                    if (state.stand().goal == null) break
                    assertEquals(what, state.stand().goal, name)
                    // Nobody takes a step that wasn't tapped, whoever ends the turn.
                    val at = state.stand().at
                    if (state.stand().actions < rules.actions) {
                        val ended = state.does(FightAction.EndTurn)
                        assertTrue(ended.events.none { it is FightEvent.PersonWalked }, name)
                        state = ended.state
                        assertEquals(at to what, state.stand().run { this.at to goal }, name)
                    }
                }
                if (what is FightAction.Strike) assertEquals(turns, asked, name)
            }
        }
    }

    @Test
    fun `it says how long it takes, and that is how long it is`() {
        val strike = FightAction.Strike(YOU, EnemyId(1))
        for (away in 14..100 step 7) {
            var state = hall(Place(8, 12), still(1, 8 + away, 12), far)
            val said = if (engine.isLegal(state, strike)) 1 else assertNotNull(engine.turnsFor(state, go(strike)))
            var turns = 1
            while (!engine.isLegal(state, strike)) {
                val step = state.does(go(strike))
                state = if (step.turns() == 0) step.state.does(FightAction.EndTurn).state else step.state
                turns++
            }
            assertEquals(said, turns, "$away points away")
        }
    }

    @Test
    fun `from far away the odds and what it does are the same as from close by`() {
        val state = hall(Place(8, 12), dead(1, 80, 12))
        val close = hall(Place(76, 12), dead(1, 80, 12))
        for (what in listOf(FightAction.Strike(YOU, EnemyId(1)), FightAction.Shove(YOU, EnemyId(1)))) {
            assertFalse(engine.isLegal(state, what))
            assertEquals(engine.chance(close, what), engine.chance(state, go(what)))
            assertEquals(engine.blow(close, what)!!::class, engine.blow(engine.there(state, what)!!, what)!!::class)
        }
        // Nothing but the steps is paid for on the way.
        assertEquals(0 to rules.walkNoise, engine.price(state, go(FightAction.Strike(YOU, EnemyId(1)))).energy to engine.cost(state, go(FightAction.Strike(YOU, EnemyId(1)))).noise)
    }

    @Test
    fun `it follows one of the dead that moves, and is over when that one is gone`() {
        val strike = FightAction.Strike(YOU, EnemyId(1))
        val state = hall(Place(8, 12), dead(1, 100, 12, EnemyKind.CRAWLER).copy(after = MARA), mara = Place(100, 28))
        val step = state.does(go(strike))
        assertEquals(Place(32, 12).x, step.state.stand().at.x)
        val next = step.state.does(FightAction.EndTurn).state
        assertEquals(strike, next.stand().goal)
        assertTrue(next.dead(1).at != state.dead(1).at)
        val gone = next.with { it.copy(dead = it.dead.filter { dead -> dead.id != EnemyId(1) } + far.copy(after = MARA)) }.does(FightAction.Guard(MARA))
        assertNull(gone.state.stand().goal)
        assertTrue(gone.events.any { it == GoalEvent.Dropped(YOU) })
    }

    @Test
    fun `each of two people has their own goal, and doing something else ends it`() {
        val state = hall(Place(8, 12), still(1, 90, 12), still(2, 100, 28), far, mara = Place(8, 24))
        val mine = FightAction.Strike(YOU, EnemyId(1))
        val hers = FightAction.Shove(MARA, EnemyId(2))
        val first = state.does(go(mine))
        assertEquals(0 to 0, first.turns() to first.state.stand().actions)
        val both = first.state.does(go(hers, who = MARA))
        // Nobody has anything left, so the turn is over by itself.
        assertEquals(1, both.turns())
        assertEquals(listOf(mine, hers), both.state.crowd().people.values.map { it.goal })
        val other = both.state.does(FightAction.Guard(YOU)).state
        assertEquals(listOf(null, hers), other.crowd().people.values.map { it.goal })
        val up = both.state.does(GoalAction.GiveUp(MARA))
        assertEquals(0 to listOf(mine, null), up.turns() to up.state.crowd().people.values.map { it.goal })
        assertFalse(engine.isLegal(up.state, GoalAction.GiveUp(MARA)))
    }

    @Test
    fun `whoever goes guarded is only on guard, and only pays for it, when somebody would bite them there`() {
        val strike = FightAction.Strike(YOU, EnemyId(1))
        val calm = hall(Place(8, 12), still(1, 90, 12), far)
        assertEquals(0, engine.price(calm, go(strike, guarded = true)).energy)
        val walked = calm.does(go(strike, guarded = true))
        assertEquals(calm.survivor.energy to Place(32, 12), walked.state.survivor.energy to walked.state.stand().at)

        // This one is right where they would walk past.
        val near = hall(Place(8, 12), still(1, 90, 12), dead(2, 34, 16))
        val open = near.does(go(strike))
        assertTrue(open.bites().isNotEmpty())
        assertEquals(setOf(EnemyId(2)), engine.bitesAfter(near, go(strike)).filterValues { it.damage > 0 }.keys)
        assertTrue(engine.guards(near, go(strike, guarded = true)) || engine.bitesAfter(near, go(strike, guarded = true)).isEmpty())
        val careful = near.does(go(strike, guarded = true))
        assertEquals(emptyList(), careful.bites())
        assertEquals(near.survivor.energy - engine.price(near, go(strike, guarded = true)).energy, careful.state.survivor.energy)
        assertTrue(careful.state.stand().at.x > 8)
    }

    @Test
    fun `whoever stands in the way of it is no reason to stay where they are`() {
        // One is in the door, with the other one behind it.
        val strike = FightAction.Strike(YOU, EnemyId(1))
        val state = hall(Place(60, 12), dead(1, 140, 12), dead(2, 128, 12, EnemyKind.CRAWLER), door = DoorState.BROKEN)
        assertTrue(engine.isLegal(state, go(strike)))
        assertTrue(state.does(go(strike)).state.stand().at.x > 60)
    }

    // Out of a fight

    @Test
    fun `without a fight one tap walks all the way and does it`() {
        val strike = FightAction.Strike(YOU, EnemyId(1))
        for (mara in listOf(null, Place(4, 28))) for (away in listOf(16, 40, 90)) {
            val hit = hall(Place(8, 12), still(1, 8 + away, 12), mara = mara).run { does(if (engine.isLegal(this, strike)) strike else go(strike)) }
            assertTrue(hit.events.any { it is FightEvent.PersonWalked }, "$away")
            assertTrue(hit.events.any { it is SharedEvent.OddsRolled || it is FightEvent.DeadHurt }, "$away")
            assertNull(hit.state.stand().goal)
        }
        // The shelves of the next room. The button said how long that takes.
        val open = hall(Place(8, 12), door = DoorState.BROKEN)
        val search = IndoorAction.Search(YOU, SearchCare.CAREFUL, room = RoomId(1))
        assertFalse(engine.isLegal(open, search))
        for (pace in Pace.entries) {
            val found = open.does(go(search, pace))
            assertEquals(SearchState.SEARCHED_CAREFULLY, found.state.room(1).search)
            assertEquals(engine.cost(open, go(search, pace)).turns, found.turns())
            assertEquals(setOf(pace), found.events.filterIsInstance<FightEvent.PersonWalked>().map { it.pace }.toSet())
        }
        // A door at the other end.
        val forced = hall(Place(8, 12)).does(IndoorAction.Force(YOU, way.id))
        assertEquals(DoorState.BROKEN, (forced.state.raid.building.passages.single() as Door).state)
    }

    @Test
    fun `what stops them leaves the goal for the next tap`() {
        val state = hall(Place(8, 12), dead(1, 150, 28), door = DoorState.BROKEN)
        assertFalse(engine.isFight(state))
        val search = IndoorAction.Search(YOU, SearchCare.CAREFUL, room = RoomId(1))
        val walk = FightAction.Walk(YOU, Place(140, 12))
        for ((action, goal) in listOf(go(search) to search, walk to walk)) {
            val step = state.does(action)
            assertNotNull(step.stop())
            assertEquals(goal, step.state.stand().goal)
            assertEquals(emptyList(), step.bites())
        }
    }

    @Test
    fun `when the way becomes much longer they stop and ask`() {
        val state = hall(Place(8, 12))
        // It is somewhere else after the first turn: less than six steps farther away, and more.
        for ((then, stops) in listOf(Place(80, 12) to false, Place(100, 12) to true)) {
            val draft = Draft(state)
            val arrives = draft.goAllTheWay(YOU, Pace.WALK, content, RandomStream(1)) { if (this.state.turn == state.turn) Place(60, 12) else then }
            assertEquals(!stops, arrives)
            assertEquals(if (stops) listOf(Interruption.DETOUR) else emptyList(), draft.events.filterIsInstance<IndoorEvent.Stopped>().map { it.why })
        }
    }

    // Everything together

    /** Everything that somebody could tap: whatever is in view, at any distance. */
    private fun goals(state: GameState, who: SurvivorId, random: RandomStream): List<GoalAction.GoFor> {
        val ground = content.groundOf(state.raid)
        val dead = state.crowd().inView(ground).flatMap { listOf(FightAction.Strike(who, it.id), FightAction.Shove(who, it.id), FightAction.Hold(who, it.id)) + engine.moves(state, who).map { move -> FightAction.Special(who, move.id, it.id) } }
        val doors = state.raid.building.passages.flatMap { listOf(IndoorAction.Force(who, it.id), IndoorAction.Shut(who, it.id), IndoorAction.SmashWindow(who, it.id), IndoorAction.Unlock(who, it.id)) }
        val rooms = state.raid.building.rooms.map { IndoorAction.Search(who, SearchCare.FAST, it.id) }
        val places = engine.ways(state, who).places
        val spots = (1..4).map { FightAction.Walk(who, places[random.nextInt(places.size)]) }
        return (dead + doors + rooms + spots).map { go(it, guarded = random.nextInt(3) == 0, who = who) }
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
        val stands = team.withIndex().associate { (index, id) -> id to Stand(places[index], Facing(0, 1), rules.actions) }
        val people = team.associateWith { state.survivor.copy(id = it) }
        return state.copy(people = people, raid = state.raid.copy(building = building, enemies = emptyList(), nextEnemy = EnemyId(dead.size), crowd = Crowd(stands, dead), team = team))
    }

    @Test
    fun `in 1,000 raids with random goals, no bite lands that was not shown before a choice, and nobody walks in a fight without a tap`() {
        val used = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        val bites = (1L..1_000L).toList().parallelStream().mapToInt { seed ->
            var state = raid(seed)
            val random = RandomStream(seed)
            val streams = RandomStreams.fromSeed(seed)
            var count = 0
            for (move in 1..40) {
                if (state.isOver || state.isAtHome) break
                val who = state.crowd().people.keys.toList().let { it[random.nextInt(it.size)] }
                val goal = state.stand(who).goal
                val keep = goal?.let { if (engine.isLegal(state, it)) it else go(it, who = who).takeIf { way -> engine.isLegal(state, way) } }
                val action = keep.takeIf { random.nextInt(3) > 0 }
                    ?: goals(state, who, random).let { all -> (1..5).map { all[random.nextInt(all.size)] }.firstOrNull { engine.isLegal(state, it) } }
                    ?: engine.legalActions(state).let { it[random.nextInt(it.size)] }
                (action as? GoalAction.GoFor)?.let { used += it.what::class.simpleName!! }
                val name = "Seed $seed, move $move: $action"
                val fights = engine.isFight(state)
                val shown = engine.bitesAfter(state, action)
                val step = engine.reduce(state, action, streams)
                for (bite in step.bites()) assertTrue(shown[bite.by]?.who == bite.who, name)
                if (fights) {
                    assertTrue(step.turns() <= 1, name)
                    val walks = step.events.filterIsInstance<FightEvent.PersonWalked>()
                    assertTrue(walks.size <= 1 && walks.all { it.who == action.doneBy }, name)
                }
                count += step.bites().size
                state = step.state
                // Whatever is still a goal can still be done.
                for (stand in state.raid.crowd?.people.orEmpty().values) stand.goal?.takeIf { state.raid.status == RaidStatus.ACTIVE }?.let { assertTrue(engine.isLegal(state, it) || engine.there(state, it) != null, name) }
            }
            count
        }.sum()
        assertEquals(emptySet(), "Strike Shove Hold Special Force Shut SmashWindow Search Walk".split(" ").toSet() - used)
        assertTrue(bites > 300, "$bites bites")
    }

    @Test
    fun `a raid that is saved in the middle of a goal goes on in the same way`() {
        val streams = RandomStreams.fromSeed(3)
        val state = hall(Place(8, 12), still(1, 90, 12), far)
        val strike = FightAction.Strike(YOU, EnemyId(1))
        val middle = engine.reduce(state, go(strike), streams).state
        assertEquals(strike, middle.stand().goal)
        val opened = GameJson.decodeFromString<Snapshot>(GameJson.encodeToString(Snapshot(middle, streams.positions())))
        assertEquals(middle, opened.state)
        fun onFrom(begin: GameState, random: RandomStreams): Step = (1..3).fold(Step(begin, emptyList())) { step, _ ->
            val next = step.state.stand().goal ?: FightAction.EndTurn
            engine.reduce(step.state, if (engine.isLegal(step.state, next)) next else go(next), random)
        }
        assertEquals(onFrom(middle, streams), onFrom(opened.state, RandomStreams(opened.random)))
    }
}
