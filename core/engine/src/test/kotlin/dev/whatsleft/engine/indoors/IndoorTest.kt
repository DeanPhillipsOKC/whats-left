package dev.whatsleft.engine.indoors

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.Step
import dev.whatsleft.engine.fight.DeadMove
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.engine.fight.FightPart
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.walking.isFree
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.walking.waysFrom
import dev.whatsleft.model.*
import dev.whatsleft.testing.many
import dev.whatsleft.worldgen.RaidGenerator
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IndoorTest : TwoRooms() {
    // One clock

    @Test
    fun `a turn takes a walk of three steps, in a fight or out of it`() {
        val alone = rooms(Place(4, 28))
        for ((steps, turns) in listOf(3 to 1, 4 to 2, 6 to 2)) assertEquals(turns, alone.does(FightAction.Walk(YOU, Place(4, 28 - 4 * steps))).turns(), "$steps steps")
        val fight = rooms(Place(4, 28), dead(1, 28, 4))
        assertTrue(engine.isFight(fight))
        assertTrue(engine.isLegal(fight, FightAction.Walk(YOU, Place(60, 12))) && engine.isLegal(alone, FightAction.Walk(YOU, Place(60, 12))))
    }

    @Test
    fun `it is a fight while one that is after you, and can get to you, is in view`() {
        assertTrue(engine.isFight(rooms(Place(4, 12), dead(1, 60, 12))))
        assertFalse(engine.isFight(rooms(Place(4, 28), dead(1, 60, 28))), "Not in view")
        assertFalse(engine.isFight(rooms(Place(4, 12), dead(1, 60, 12), door = way.copy(state = DoorState.LOCKED))))
        for (mood in listOf(Mood.IDLE, Mood.ASLEEP)) assertFalse(engine.isFight(rooms(Place(4, 12), dead(1, 28, 12, mood = mood))))
    }

    @Test
    fun `the noise falls on the turns in which nobody makes any`() {
        val state = rooms(Place(4, 28)).let { it.copy(raid = it.raid.copy(noise = 20)) }
        val cost = engine.cost(state, careful)
        val done = state.does(careful)
        assertEquals(cost.turns, done.turns())
        assertNull(done.stop())
        assertEquals(20 + cost.noise, done.state.raid.noise + if (cost.noise == 0) cost.turns * content.rules.noise.falls else 0)
        // Broken off, the rest is never made.
        val boards = IndoorAction.TakeDownBoards(YOU, way.id)
        val boarded = rooms(Place(28, 14), door = way.copy(state = DoorState.LOCKED, boards = 4))
        val noise = engine.cost(boarded, boards).noise
        assertEquals(noise, boarded.does(boards).state.raid.noise)
        val stopped = boarded.with { it.copy(dead = listOf(dead(1, 24, 4, mood = Mood.IDLE, facing = Facing(0, 1)))) }.does(boards)
        assertTrue(stopped.stop()!!.turnsLeft > 0)
        assertTrue(stopped.state.raid.noise in 1..<noise)
    }

    @Test
    fun `nobody hears anybody walk, and a blow is heard behind a shut door`() {
        val state = rooms(Place(30, 14), dead(1, 36, 12, mood = Mood.IDLE), dead(2, 26, 14), door = way.copy(state = DoorState.LOCKED))
        assertEquals(Mood.IDLE, state.with { crowd -> crowd.copy(dead = crowd.dead.take(1)) }.does(FightAction.Walk(YOU, Place(28, 16))).state.dead(1).mood)
        val struck = state.does(FightAction.Strike(YOU, EnemyId(2)))
        // It goes to where that was, without knowing who.
        assertEquals(Mood.IDLE to Place(30, 14), struck.state.dead(1).run { mood to goes })
        // A stop would tell that there is somebody.
        assertNull(struck.stop()?.by)
    }

    // What stops you

    @Test
    fun `one that comes into view stops a search`() {
        val step = rooms(Place(4, 28), dead(1, 48, 12)).does(careful)
        val stop = step.stop()!!
        assertEquals(Interruption.CAME_INTO_VIEW to EnemyId(1), stop.why to stop.by)
        assertTrue(step.bites().isEmpty() && engine.isFight(step.state))
    }

    @Test
    fun `one that is asleep or stands still stops you only the first time`() {
        for (mood in listOf(Mood.IDLE, Mood.ASLEEP)) {
            // It looks away, and nobody makes a noise.
            val state = rooms(Place(26, 28), dead(1, 60, 12, mood = mood, facing = Facing(1, 0)))
            val first = state.does(FightAction.Walk(YOU, Place(26, 12)))
            assertEquals(Interruption.CAME_INTO_VIEW, first.stop()?.why)
            val back = first.state.does(FightAction.Walk(YOU, Place(26, 28)))
            assertNull(back.stop())
            val again = back.state.does(FightAction.Walk(YOU, Place(26, 12)))
            assertNull(again.stop())
            assertEquals(Place(26, 12), again.state.crowd().people.getValue(YOU).at)
        }
    }

    @Test
    fun `one in view that wakes, notices you or gets a way to you stops you`() {
        val woken = rooms(Place(4, 28), dead(1, 24, 4, EnemyKind.SLEEPER, Mood.ASLEEP)).does(careful)
        assertEquals(Interruption.WOKE to 2, woken.stop()?.run { why to turnsLeft })
        val noticed = rooms(Place(4, 28), dead(1, 24, 4, mood = Mood.IDLE)).does(careful)
        assertEquals(Interruption.COMES to 2, noticed.stop()?.run { why to turnsLeft })
        assertTrue(woken.bites().isEmpty() && noticed.bites().isEmpty())
    }

    @Test
    fun `losing health stops you, whatever the reason`() {
        val state = rooms(Place(4, 28)).let { it.copy(turn = it.raid.startedAt + content.rules.hour.turns - 1, people = it.people.withPerson(it.survivor.copy(energy = 0))) }
        val step = state.does(careful)
        assertEquals(Interruption.HURT to null, step.stop()?.run { why to by })
        assertEquals(1, step.turns())
    }

    @Test
    fun `what nobody sees stops nobody, and is not told`() {
        val shut = way.copy(state = DoorState.LOCKED)
        val state = rooms(Place(4, 28), dead(1, 60, 28), door = shut).let { it.copy(raid = it.raid.copy(noise = content.rules.noise.wakeSleepers.at - 1)) }
        val step = state.does(IndoorAction.Search(YOU, SearchCare.FAST))
        assertTrue(step.events.any { it is RaidEvent.NoiseThresholdCrossed })
        assertNull(step.stop())
        assertNull(state.does(careful).stop())
    }

    @Test
    fun `with one coming, a search goes on until it has hold of them`() {
        val state = rooms(Place(4, 4), dead(1, 28, 28, EnemyKind.CRAWLER))
        assertTrue(engine.isFight(state))
        val step = state.does(careful)
        assertEquals(3, step.turns())
        assertNull(step.stop())
        // One that is there before they are done stops them.
        val near = rooms(Place(4, 12), dead(1, 16, 12)).does(careful)
        assertEquals(Interruption.CAUGHT, near.stop()?.why)
        assertTrue(near.stop()!!.turnsLeft > 0 && near.bites().isEmpty(), "${near.stop()} ${near.bites()}")
        assertTrue(careful in engine.legalActions(near.state))
    }

    // What is left of it

    @Test
    fun `a search that was broken off keeps what was found, and is finished later with the turns that are left`() {
        for (seed in 1L..30L) {
            val whole = rooms(Place(4, 28)).does(careful, seed).state
            val stopped = rooms(Place(4, 28), dead(1, 24, 4, EnemyKind.SLEEPER, Mood.ASLEEP)).does(careful, seed)
            assertEquals(2, stopped.stop()?.turnsLeft)
            assertEquals(2, engine.cost(stopped.state, careful).turns)
            // Nothing else can be searched for here until this is done.
            assertEquals(listOf<GameAction>(careful), engine.legalActions(stopped.state).filterIsInstance<IndoorAction.Search>())
            // In another room, and back again. Another person finds the same.
            val later = stopped.state.with { it.copy(dead = emptyList()) }.does(FightAction.Walk(YOU, Place(60, 12))).state.does(FightAction.Walk(YOU, Place(4, 4))).state
            val finished = later.does(careful, seed + 99)
            assertEquals(whole.survivor.pack.toSet(), finished.state.survivor.pack.toSet(), "Seed $seed")
            assertEquals(SearchState.SEARCHED_CAREFULLY to null, finished.state.room().run { search to searching })
            assertEquals(emptyList(), finished.state.room().loot)
        }
    }

    @Test
    fun `whoever is stopped on the way stands on the spot they had reached`() {
        val step = rooms(Place(4, 28), dead(1, 60, 28)).does(FightAction.Walk(YOU, Place(60, 4)))
        val stop = assertNotNull(step.stop())
        val at = step.state.crowd().people.getValue(YOU).at
        assertTrue(at != Place(60, 4) && stop.turnsLeft > 0)
        assertEquals(at, step.events.filterIsInstance<FightEvent.PersonWalked>().last().path.last())
        assertTrue(step.bites().isEmpty())
    }

    @Test
    fun `a bandage works in its last turn, and when it is broken off nothing is used up`() {
        val hurt = rooms(Place(4, 28)).let { it.copy(people = it.people.withPerson(it.survivor.copy(health = 4))) }
        val use = IndoorAction.Use(YOU, BANDAGE)
        val done = hurt.does(use).state
        val heals = content.items.getValue(BANDAGE).use!!.health
        assertEquals(4 + heals, done.survivor.health)
        assertTrue(done.survivor.pack.none { it.item == BANDAGE })
        val coming = hurt.with { it.copy(dead = listOf(dead(1, 40, 12))) }.does(use)
        assertNotNull(coming.stop())
        assertEquals(hurt.survivor, coming.state.survivor)
        // In a fight there is only time for what takes a turn.
        assertEquals(engine.cost(hurt, use).turns <= 1, use in engine.legalActions(coming.state))
    }

    // Waiting

    @Test
    fun `waiting is possible in every room, and lasts until something stops it or the hour strikes`() {
        for (search in SearchState.entries) {
            val state = rooms(Place(4, 28), search = search)
            assertTrue(IndoorAction.Wait in engine.legalActions(state))
            val step = state.does(IndoorAction.Wait)
            assertEquals(content.rules.hour.turns, step.turns())
        }
        val step = rooms(Place(4, 28), dead(1, 60, 28, EnemyKind.RUNNER)).does(IndoorAction.Wait)
        assertEquals(Interruption.CAME_INTO_VIEW, step.stop()?.why)
        // In a fight it is one turn, for when nothing else makes sense.
        assertTrue(engine.isFight(step.state))
        assertEquals(1, step.state.does(IndoorAction.Wait).turns())
    }

    @Test
    fun `whoever lies low is only found from close by, and it goes on until then or until it is quiet`() {
        val loud = rooms(Place(4, 28), dead(1, 60, 28, EnemyKind.RUNNER)).let { it.copy(raid = it.raid.copy(noise = 90)) }
        val low = loud.does(IndoorAction.LieLow)
        assertNull(low.stop())
        assertEquals(0, low.state.raid.noise)
        // One that comes to look right where they are finds them.
        val found = loud.with { crowd -> crowd.copy(dead = crowd.dead.map { it.copy(mood = Mood.IDLE, after = null, goes = Place(4, 28)) }) }.does(IndoorAction.LieLow)
        assertTrue(found.stop()?.why in setOf(Interruption.FOUND, Interruption.CAUGHT), "${found.stop()}")
        assertTrue(found.state.raid.noise > 0)
        assertEquals(emptyList(), found.bites())
    }

    // His two moments of day 14

    @Test
    fun `a slow search with a runner one turn away, and a walk into a room that one is about to enter`() {
        val search = rooms(Place(4, 28), dead(1, 48, 12, EnemyKind.RUNNER)).does(careful)
        val sneak = rooms(Place(26, 16), dead(1, 60, 28)).does(FightAction.Walk(YOU, Place(44, 12)))
        for (step in listOf(search, sneak)) {
            assertNotNull(step.stop())
            assertEquals(emptyList(), step.bites())
            assertEquals(content.rules.survivor.health, step.state.survivor.health)
            assertTrue(engine.isFight(step.state))
            assertTrue(engine.legalActions(step.state).any { it is FightAction.Guard })
        }
    }

    /** A whole raid with everybody where the generator put them, and any doors open that could be. */
    private fun raid(seed: Long): GameState {
        val random = RandomStream(seed)
        val type = content.buildings.keys.toList()[random.nextInt(content.buildings.size)]
        val state = generator.start(seed, type).state
        val building = state.raid.building.run { copy(passages = passages.map { if (it is Door && random.nextInt(4) > 0) it.copy(state = DoorState.BROKEN) else it }) }
        val ground = content.groundOf(state.raid.copy(building = building)) { true }
        val door = building.passages.first { it.id == building.frontDoor }.spot.doorstep()
        val floor = random.shuffled(ground.waysFrom(door).places.filter { place -> building.passages.none { ground.isInDoorway(place, it) } }.filter { ground.fits(it) && ground.roomAt(it)?.id != state.raid.room })
        val places = floor.take(300).fold(listOf(door)) { all, place ->
            if (all.size < 7 && all.none { it.below == place.below && hypot((it.x - place.x).toDouble(), (it.y - place.y).toDouble()) < 3 }) all + place else all
        }
        val kinds = rules.kinds.keys.toList()
        val dead = places.drop(1).mapIndexed { index, at ->
            val kind = kinds[random.nextInt(kinds.size)]
            val mood = Mood.entries[random.nextInt(3)]
            Dead(EnemyId(index), kind, at, Facing(random.nextInt(7) - 3, 1), rules.kinds.getValue(kind).health, mood, YOU.takeIf { mood == Mood.HUNTING })
        }
        val person = state.survivor.copy(pack = PACK, inHand = KNIFE)
        val crowd = Crowd(mapOf(YOU to Stand(door, Facing(0, 1))), dead)
        return state.copy(people = mapOf(YOU to person), raid = state.raid.copy(building = building, enemies = emptyList(), nextEnemy = EnemyId(dead.size), crowd = crowd))
    }

    @Test
    fun `in 1,000 raids with random moves, no bite lands that was not shown before the tap`() {
        val used = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        val counts = (1L..many(deep = 1_000, everyday = 200)).toList().parallelStream().map { seed ->
            var state = raid(seed)
            val random = RandomStream(seed)
            val streams = RandomStreams.fromSeed(seed)
            var bites = 0
            var stops = 0
            for (move in 1..60) {
                if (state.isOver || state.hasFallen || !state.isInside) break
                val can = engine.legalActions(state)
                val action = if (random.nextInt(2) == 0) {
                    val places = engine.ways(state, YOU).places
                    FightAction.Walk(YOU, places[random.nextInt(places.size)]).takeIf { engine.isLegal(state, it) } ?: can.random(random)
                } else can.random(random)
                val shown = engine.bitesAfter(state, action)
                val fights = engine.isFight(state)
                val ground = content.groundOf(state.raid)
                val seen = state.crowd().inView(ground).map { it.id }
                // Nothing may tell that there is a crawler.
                assertEquals(can, engine.legalActions(state.with { crowd -> crowd.copy(dead = crowd.dead.filter { !it.isHidden }) }), "Seed $seed, move $move")
                val step = engine.reduce(state, action, streams)
                used += action::class.simpleName!!
                val name = "Seed $seed, move $move: $action"
                for (bite in step.bites()) {
                    val before = shown[bite.by]
                    assertTrue(before != null && before.who == bite.who && bite.damage <= before.damage, name)
                    // What is shown is the worst of a hit and a miss. What armor stopped comes off it, and nothing else but the last health.
                    if (bite.damage + bite.blocked < before.damage) assertEquals(0, step.state.people.getValue(bite.who).health, name)
                    assertTrue(fights && bite.by in seen, name)
                }
                bites += step.bites().size
                if (step.stop() != null) stops++
                // Whatever goes on by itself ends where a fight begins.
                if (!fights && action !is FightAction.Blow && !step.state.isOver && engine.isFight(step.state) && step.turns() > 0) {
                    // One that they have met before only stops what takes both hands.
                    // One that has lost them walks past whoever lies low.
                    val finds = action !is IndoorAction.LieLow || step.state.crowd().inView(content.groundOf(step.state.raid)).any { it.mood == Mood.HUNTING && it.lost == 0 }
                    val new = step.state.crowd().inView(content.groundOf(step.state.raid)).any { it.mood == Mood.HUNTING && it.id !in state.crowd().met }
                    if (finds) if (new || action !is FightAction.Walk && action !is IndoorAction.AtDoor && action !is IndoorAction.PullOver) assertNotNull(step.stop(), name)
                }
                state = step.state
            }
            bites to stops
        }.toList()
        // Everything has come up, but for what needs a key or clothes.
        val everything = "Walk Strike Shove Shoot Guard Search Use Make OpenPrize UseFeature Hold Drop PickUp PickLock Force SmashWindow Shut Open BoardUp TakeDownBoards Leave PullOver LieLow Wait"
        assertEquals(emptySet(), everything.split(" ").toSet() - used)
        assertTrue(counts.sumOf { it.first } > counts.size / 2 && counts.sumOf { it.second } > counts.size, "${counts.sumOf { it.first }} bites, ${counts.sumOf { it.second }} stops")
    }

    /** Something for everything that can be done. */
    private val PACK = listOf("kitchen_knife" to 1, "bandage" to 2, "canned_beans" to 2, "pistol" to 1, "pistol_rounds" to 4, "hammer" to 1, "boards" to 2, "nails" to 3, "duct_tape" to 1, "screwdriver" to 1, "rope" to 1)
        .map { (id, count) -> ItemStack(ItemTypeId("item.$id"), count) }

    private fun List<GameAction>.random(random: RandomStream) = this[random.nextInt(size)]

    /** It happened once in the first 12,000 lives of the simulator (W-108): a small room by a way in, packed with the dead. */
    @Test
    fun `whoever finds the way in packed stays outside`() {
        val street = way.copy(to = null, spot = WallSpot(7, 1, Side.RIGHT), from = RoomId(1))
        fun coming(count: Int): GameState {
            // As close as they can stand, all of them asleep in the other room and in the way in.
            val ground = engine.ground(rooms(Place(8, 12), door = street.copy(state = DoorState.BROKEN)))
            val places = (33..66).flatMap { x -> (0..32).map { y -> Place(x, y) } }.fold(emptyList<Place>()) { all, place -> if (ground.isFree(place, all)) all + place else all }
            val state = rooms(Place(8, 12), *places.take(count).mapIndexed { index, at -> dead(index + 10, at.x, at.y, mood = Mood.ASLEEP) }.toTypedArray(), door = street)
            return state.copy(raid = state.raid.copy(nextEnemy = EnemyId(500), arrivals = listOf(Arrival(street.id, state.turn + 1))))
        }
        for ((count, comes) in listOf(0 to content.rules.noise.draws.size, 500 to 0)) {
            val step = coming(count).does(IndoorAction.Wait)
            assertTrue(step.events.any { it is RaidEvent.ArrivalReached })
            assertEquals(comes, step.events.count { it is IndoorEvent.DeadCameIn })
        }
    }
}
