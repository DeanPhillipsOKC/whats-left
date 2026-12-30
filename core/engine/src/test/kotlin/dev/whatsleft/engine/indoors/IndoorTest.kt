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
    fun `a turn takes a walk of six steps in a fight or out of it, and two of sneaking`() {
        val alone = rooms(Place(4, 28))
        for ((steps, turns) in listOf(3 to 0, 6 to 1)) assertEquals(turns, alone.does(FightAction.Walk(YOU, Place(4, 28 - 4 * steps))).turns(), "$steps steps")
        assertEquals(3, alone.does(FightAction.Walk(YOU, Place(4, 4), Pace.SNEAK)).turns())
        // What is left of a turn is there for the next walk.
        val half = alone.does(FightAction.Walk(YOU, Place(4, 16))).state
        assertEquals(1, half.crowd().people.getValue(YOU).actions)
        assertEquals(1, half.does(FightAction.Walk(YOU, Place(4, 4))).turns())
        val fight = rooms(Place(4, 28), dead(1, 28, 4))
        assertTrue(engine.isFight(fight))
        assertFalse(engine.isLegal(fight, FightAction.Walk(YOU, Place(60, 12))))
        assertTrue(engine.isLegal(alone, FightAction.Walk(YOU, Place(60, 12))))
    }

    @Test
    fun `it is a fight while one that is after you, and can get to you, is in view`() {
        assertTrue(engine.isFight(rooms(Place(4, 12), dead(1, 60, 12))))
        assertFalse(engine.isFight(rooms(Place(4, 28), dead(1, 60, 28))), "Not in view")
        assertFalse(engine.isFight(rooms(Place(4, 12), dead(1, 60, 12), door = way.copy(state = DoorState.LOCKED))))
        for (mood in listOf(Mood.IDLE, Mood.ASLEEP)) assertFalse(engine.isFight(rooms(Place(4, 12), dead(1, 28, 12, mood = mood))))
    }

    @Test
    fun `the noise falls on the turns in which it is made`() {
        val state = rooms(Place(4, 28)).let { it.copy(raid = it.raid.copy(noise = 20)) }
        val cost = engine.cost(state, careful)
        val done = state.does(careful)
        assertEquals(cost.turns, done.turns())
        assertNull(done.stop())
        // It falls by itself every other turn.
        val falls = (state.turn + 1..done.state.turn).count { it % content.rules.noise.fallsEveryTurns == 0 } * content.rules.noise.fallsBy
        assertEquals(20 + cost.noise - falls, done.state.raid.noise)
        // Broken off, the rest is never made.
        val stopped = rooms(Place(4, 28), dead(1, 40, 12)).does(careful)
        assertTrue(stopped.stop()!!.turnsLeft > 0)
        assertTrue(stopped.state.raid.noise < cost.noise)
        assertEquals(cost.noise - stopped.state.room().searching!!.let { it.noise * (it.turns - it.finds.size) / it.turns }, engine.cost(stopped.state, careful).noise)
    }

    @Test
    fun `walking is heard by those who stand near, also behind a shut door, and sneaking by nobody`() {
        val state = rooms(Place(28, 20), dead(1, 38, 12, mood = Mood.IDLE), door = way.copy(state = DoorState.LOCKED))
        val walked = state.does(FightAction.Walk(YOU, Place(28, 16))).state.does(IndoorAction.Wait)
        assertEquals(Mood.HUNTING, walked.state.dead(1).mood)
        assertEquals(Mood.IDLE, state.does(FightAction.Walk(YOU, Place(28, 16), Pace.SNEAK)).state.dead(1).mood)
        // A stop would tell that there is somebody.
        assertNull(walked.stop()?.by)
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
            val first = state.does(FightAction.Walk(YOU, Place(26, 12), Pace.SNEAK))
            assertEquals(Interruption.CAME_INTO_VIEW, first.stop()?.why)
            val back = first.state.does(FightAction.Walk(YOU, Place(26, 28), Pace.SNEAK))
            assertNull(back.stop())
            val again = back.state.does(FightAction.Walk(YOU, Place(26, 12), Pace.SNEAK))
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
        val state = rooms(Place(4, 28), dead(1, 60, 28), door = shut).let { it.copy(raid = it.raid.copy(noise = content.rules.noise.drawRunner.at - 1)) }
        val step = state.does(IndoorAction.Search(YOU, SearchCare.FAST))
        assertTrue(step.events.any { it is RaidEvent.NoiseThresholdCrossed })
        assertNull(step.stop())
        assertNull(state.does(careful).stop())
    }

    @Test
    fun `with one coming, a search goes one turn at a time`() {
        val state = rooms(Place(4, 28), dead(1, 60, 12)).does(FightAction.Walk(YOU, Place(4, 12))).state
        assertTrue(engine.isFight(state))
        val one = state.does(careful)
        assertEquals(1 to 2, one.turns() to one.stop()?.turnsLeft)
        assertTrue(careful in engine.legalActions(one.state))
        // Half a turn is not enough for it.
        val at = one.state.crowd().people.getValue(YOU).at
        val half = one.state.does(FightAction.Walk(YOU, at.copy(x = if (at.x > 16) at.x - 4 else at.x + 4))).state
        assertFalse(careful in engine.legalActions(half))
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
    fun `a second person can finish what the first began`() {
        val begun = rooms(Place(4, 28), dead(1, 24, 4, EnemyKind.SLEEPER, Mood.ASLEEP), mara = Place(4, 20)).does(careful).state.with { it.copy(dead = emptyList()) }
        val done = begun.does(IndoorAction.Search(MARA, SearchCare.CAREFUL)).state
        assertEquals(SearchState.SEARCHED_CAREFULLY, done.room().search)
        assertEquals(3, listOf(YOU, MARA).sumOf { id -> done.people.getValue(id).pack.filter { it.item == BEANS || it.item == PEACHES }.sumOf { it.count } })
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
        // In a fight it could never be finished.
        assertFalse(use in engine.legalActions(coming.state))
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
        val step = rooms(Place(4, 28), dead(1, 60, 28)).does(IndoorAction.Wait)
        assertEquals(Interruption.CAME_INTO_VIEW, step.stop()?.why)
        // It gives nothing: no better chance to hit, and no guard.
        assertTrue(step.state.crowd().people.getValue(YOU).run { !guards && actions == rules.actions && noise == 0 })
        // In a fight there is the end of the turn instead.
        assertFalse(IndoorAction.Wait in engine.legalActions(step.state))
        assertTrue(FightAction.EndTurn in engine.legalActions(step.state))
        assertFalse(FightAction.EndTurn in engine.legalActions(rooms(Place(4, 28))))
    }

    @Test
    fun `whoever lies low quietly enough is found by nobody, and in all the noise they are`() {
        val quiet = rooms(Place(4, 28), dead(1, 60, 28), search = SearchState.SEARCHED_CAREFULLY)
        val hidden = quiet.does(IndoorAction.LieLow)
        assertNull(hidden.stop())
        assertEquals(content.rules.hour.turns to Place(60, 28), hidden.turns() to hidden.state.dead(1).at)
        val loud = quiet.copy(raid = quiet.raid.copy(noise = 100))
        assertEquals(Interruption.CAME_INTO_VIEW, loud.does(IndoorAction.LieLow).stop()?.why)
        // Only where they know their way around, and while nobody on their feet is in view.
        assertFalse(IndoorAction.LieLow in engine.legalActions(rooms(Place(4, 28))))
        assertFalse(IndoorAction.LieLow in engine.legalActions(rooms(Place(4, 28), dead(1, 24, 4, mood = Mood.IDLE), search = SearchState.SEARCHED_FAST)))
        assertTrue(IndoorAction.LieLow in engine.legalActions(rooms(Place(4, 28), dead(1, 24, 4, EnemyKind.SLEEPER, Mood.ASLEEP), search = SearchState.SEARCHED_FAST)))
    }

    // His two moments of day 14

    @Test
    fun `a slow search with a runner one turn away, and a sneak into a room that one is about to enter`() {
        val search = rooms(Place(4, 28), dead(1, 48, 12, EnemyKind.RUNNER)).does(careful)
        val sneak = rooms(Place(26, 16), dead(1, 60, 28)).does(FightAction.Walk(YOU, Place(44, 12), Pace.SNEAK))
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
        val crowd = Crowd(mapOf(YOU to Stand(door, Facing(0, 1), rules.actions)), dead)
        return state.copy(people = mapOf(YOU to person), raid = state.raid.copy(building = building, enemies = emptyList(), nextEnemy = EnemyId(dead.size), crowd = crowd))
    }

    @Test
    fun `in 1,000 raids with random moves, no bite lands that was not shown before the tap`() {
        val used = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        val counts = (1L..1_000L).toList().parallelStream().map { seed ->
            var state = raid(seed)
            val random = RandomStream(seed)
            val streams = RandomStreams.fromSeed(seed)
            var bites = 0
            var stops = 0
            for (move in 1..60) {
                if (state.isOver || state.isAtHome) break
                val can = engine.legalActions(state)
                val action = if (random.nextInt(2) == 0) {
                    val pace = Pace.entries[random.nextInt(2)]
                    engine.reach(state, YOU, pace).keys.toList().let { if (it.isEmpty()) can.random(random) else FightAction.Walk(YOU, it[random.nextInt(it.size)], pace) }
                } else can.random(random)
                val shown = engine.bitesAfter(state, action).filterValues { it.damage > 0 }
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
                    // Only the last health is less than was shown.
                    if (bite.damage < before.damage) assertEquals(0, step.state.people.getValue(bite.who).health, name)
                    assertTrue(fights && bite.by in seen, name)
                }
                if (fights) assertTrue(step.turns() <= 1, name)
                bites += step.bites().size
                if (step.stop() != null) stops++
                // Whatever goes on by itself ends where a fight begins.
                if (!fights && engine.isFight(step.state) && !step.state.isOver && step.turns() > 0) assertNotNull(step.stop(), name)
                state = step.state
            }
            bites to stops
        }.toList()
        // Everything has come up, but for what needs a key or clothes.
        val everything = "Walk Strike Shove Shoot Guard EndTurn Search Use Make OpenPrize UseFeature Hold Drop PickUp PickLock Force SmashWindow Shut Open BoardUp TakeDownBoards Leave PullOver LieLow Wait"
        assertEquals(emptySet(), everything.split(" ").toSet() - used)
        assertTrue(counts.sumOf { it.first } > 500 && counts.sumOf { it.second } > 1_000, "${counts.sumOf { it.first }} bites, ${counts.sumOf { it.second }} stops")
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
            return state.copy(raid = state.raid.copy(nextEnemy = EnemyId(500), arrivals = listOf(Arrival(ArrivalKind.WANDERER, street.id, state.turn + 1))))
        }
        for ((count, comes) in listOf(0 to 1, 500 to 0)) {
            val step = coming(count).does(IndoorAction.Wait)
            assertTrue(step.events.any { it is RaidEvent.ArrivalReached })
            assertEquals(comes, step.events.count { it is IndoorEvent.DeadCameIn })
        }
    }
}
