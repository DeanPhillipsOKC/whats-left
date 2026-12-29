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

private val YOU = SurvivorId(1)
private val MARA = SurvivorId(2)
private val KNIFE = ItemTypeId("item.kitchen_knife")
private val BANDAGE = ItemTypeId("item.bandage")
private val BEANS = ItemTypeId("item.canned_beans")
private val PEACHES = ItemTypeId("item.canned_peaches")

/** Two rooms side by side, each of 4 by 4 squares, with a door in the middle of the wall between them. */
class IndoorTest {
    private val content: GameContent = loadContent()
    private val rules = content.rules.fight
    private val generator = RaidGenerator(content)
    private val engine = Engine(content, generator, listOf(FightPart, IndoorPart))
    private val built = generator.start(1, BuildingTypeId("building.house")).state
    private val careful = IndoorAction.Search(YOU, SearchCare.CAREFUL)
    private val way = Door(PassageId(0), RoomId(0), RoomId(1), DoorState.UNLOCKED, key = null, WallSpot(3, 1, Side.RIGHT))

    private fun dead(id: Int, x: Int, y: Int, kind: EnemyKind = EnemyKind.SHAMBLER, mood: Mood = Mood.HUNTING, facing: Facing = Facing(-1, 0)) =
        Dead(EnemyId(id), kind, Place(x, y), facing, rules.kinds.getValue(kind).health, mood, YOU.takeIf { mood == Mood.HUNTING })

    /** You are in the room on the left. Everybody of the [dead] who can be seen has been seen. */
    private fun rooms(you: Place, vararg dead: Dead, door: Door = way, loot: List<ItemStack> = listOf(ItemStack(BEANS, 2), ItemStack(PEACHES, 1)), search: SearchState = SearchState.UNTOUCHED, mara: Place? = null): GameState {
        val first = built.raid.building.rooms.first().copy(id = RoomId(0), area = Area(0, 0, 4, 4), furniture = emptyList(), seen = true, loot = loot, search = search)
        val second = first.copy(id = RoomId(1), area = Area(4, 0, 4, 4), seen = false, loot = emptyList())
        val armed = built.survivor.copy(pack = listOf(ItemStack(KNIFE, 1), ItemStack(BANDAGE, 1)), inHand = KNIFE)
        val people = listOfNotNull(armed, mara?.let { armed.copy(id = MARA) }).associateBy { it.id }
        val stands = listOfNotNull(YOU to you, mara?.let { MARA to it }).associate { (id, at) -> id to Stand(at, Facing(1, 0), rules.actions) }
        val building = built.raid.building.copy(rooms = listOf(first, second), passages = listOf(door), prize = built.raid.building.prize.copy(room = second.id))
        val state = built.copy(people = people, raid = built.raid.copy(building = building, room = first.id, enemies = emptyList(), nextEnemy = EnemyId(9), crowd = Crowd(stands, dead.toList()), team = people.keys.toList()))
        val seen = state.crowd().inView(content.groundOf(state.raid)).map { it.id }.toSet()
        return state.with { it.copy(known = seen, met = seen) }
    }

    private fun GameState.crowd() = raid.crowd!!

    private fun GameState.with(change: (Crowd) -> Crowd) = copy(raid = raid.copy(crowd = change(crowd())))

    private fun GameState.dead(id: Int) = crowd().dead.first { it.id == EnemyId(id) }

    private fun GameState.room(id: Int = 0) = raid.building.rooms.first { it.id == RoomId(id) }

    private fun GameState.does(action: GameAction, seed: Long = 1): Step = engine.reduce(this, action, RandomStreams.fromSeed(seed))

    private fun Step.stop() = events.filterIsInstance<IndoorEvent.Stopped>().singleOrNull()

    private fun Step.turns() = events.count { it is RaidEvent.TurnPassed }

    private fun Step.bites() = events.filterIsInstance<FightEvent.PersonBitten>()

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
        val half = one.state.does(FightAction.Walk(YOU, Place(4, 16))).state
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
        val floor = random.shuffled(ground.waysFrom(door).places.filter { ground.fits(it) && ground.roomAt(it)?.id != state.raid.room })
        val places = floor.take(300).fold(listOf(door)) { all, place ->
            if (all.size < 7 && all.none { it.below == place.below && hypot((it.x - place.x).toDouble(), (it.y - place.y).toDouble()) < 3 }) all + place else all
        }
        val kinds = rules.kinds.keys.toList()
        val dead = places.drop(1).mapIndexed { index, at ->
            val kind = kinds[random.nextInt(kinds.size)]
            val mood = Mood.entries[random.nextInt(3)]
            Dead(EnemyId(index), kind, at, Facing(random.nextInt(7) - 3, 1), rules.kinds.getValue(kind).health, mood, YOU.takeIf { mood == Mood.HUNTING })
        }
        val person = state.survivor.copy(pack = listOf(ItemStack(KNIFE, 1), ItemStack(BANDAGE, 2), ItemStack(BEANS, 2)), inHand = KNIFE)
        val crowd = Crowd(mapOf(YOU to Stand(door, Facing(0, 1), rules.actions)), dead)
        return state.copy(people = mapOf(YOU to person), raid = state.raid.copy(building = building, enemies = emptyList(), nextEnemy = EnemyId(dead.size), crowd = crowd))
    }

    @Test
    fun `in 1,000 raids with random moves, no bite lands that was not shown before the tap`() {
        val counts = (1L..1_000L).toList().parallelStream().map { seed ->
            var state = raid(seed)
            val random = RandomStream(seed)
            val streams = RandomStreams.fromSeed(seed)
            var bites = 0
            var stops = 0
            for (move in 1..60) {
                if (state.isOver) break
                val can = engine.legalActions(state)
                val action = if (random.nextInt(2) == 0) {
                    val pace = Pace.entries[random.nextInt(2)]
                    engine.reach(state, YOU, pace).keys.toList().let { if (it.isEmpty()) can.random(random) else FightAction.Walk(YOU, it[random.nextInt(it.size)], pace) }
                } else can.random(random)
                val shown = engine.deadMoves(state).filterValues { it is DeadMove.Bite && it.damage > 0 }
                val fights = engine.isFight(state)
                val ground = content.groundOf(state.raid)
                val seen = state.crowd().inView(ground).map { it.id }
                val step = engine.reduce(state, action, streams)
                val name = "Seed $seed, move $move: $action"
                for (bite in step.bites()) {
                    val before = shown[bite.by] as? DeadMove.Bite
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
        assertTrue(counts.sumOf { it.first } > 500 && counts.sumOf { it.second } > 1_000, "${counts.sumOf { it.first }} bites, ${counts.sumOf { it.second }} stops")
    }

    private fun List<GameAction>.random(random: RandomStream) = this[random.nextInt(size)]
}
