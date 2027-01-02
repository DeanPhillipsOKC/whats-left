package dev.whatsleft.engine.fight

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.SharedEvent
import dev.whatsleft.engine.Step
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.indoors.IndoorEvent
import dev.whatsleft.engine.indoors.IndoorPart
import dev.whatsleft.engine.indoors.Interruption
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.walking.waysFrom
import dev.whatsleft.model.*
import dev.whatsleft.testing.many
import dev.whatsleft.worldgen.RaidGenerator
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val YOU = SurvivorId(1)
private val MARA = SurvivorId(2)
private val KNIFE = ItemTypeId("item.kitchen_knife")

/** An empty room of 4 by 4 squares, and whoever a test puts in it. */
class FightTest {
    private val content: GameContent = loadContent()
    private val rules = content.rules.fight
    private val generator = RaidGenerator(content)
    private val engine = Engine(content, generator, listOf(FightPart, IndoorPart))
    private val built = generator.start(1, BuildingTypeId("building.house")).state

    private fun dead(id: Int, x: Int, y: Int, kind: EnemyKind = EnemyKind.SHAMBLER, mood: Mood = Mood.HUNTING, facing: Facing = Facing(-1, 0)) =
        Dead(EnemyId(id), kind, Place(x, y), facing, rules.kinds.getValue(kind).health, mood, YOU.takeIf { mood == Mood.HUNTING })

    private fun room(you: Place, vararg dead: Dead, mara: Place? = null, furniture: List<Furniture> = emptyList()): GameState {
        val room = built.raid.building.rooms.first().copy(id = RoomId(0), area = Area(0, 0, 4, 4), furniture = furniture, seen = true)
        val armed = built.survivor.copy(pack = listOf(ItemStack(KNIFE, 1)), inHand = KNIFE)
        val people = listOfNotNull(armed, mara?.let { armed.copy(id = MARA, name = "Mara") }).associateBy { it.id }
        val stands = listOfNotNull(YOU to you, mara?.let { MARA to it }).associate { (id, at) -> id to Stand(at, Facing(1, 0)) }
        val building = built.raid.building.copy(rooms = listOf(room), passages = emptyList(), prize = built.raid.building.prize.copy(room = room.id))
        return built.copy(people = people, raid = built.raid.copy(building = building, room = room.id, enemies = emptyList(), crowd = Crowd(stands, dead.toList(), met = dead.map { it.id }.toSet()), team = people.keys.toList()))
    }

    private fun GameState.crowd() = raid.crowd!!

    private fun GameState.dead(id: Int) = crowd().dead.first { it.id == EnemyId(id) }

    private fun GameState.does(action: GameAction, seed: Long = 1): Step = engine.reduce(this, action, RandomStreams.fromSeed(seed))

    /** A seed with which this works, or doesn't. */
    private fun GameState.does(action: GameAction, works: Boolean): Step =
        (1L..200L).map { does(action, it) }.first { step -> step.events.filterIsInstance<SharedEvent.OddsRolled>().firstOrNull()?.success == works }

    private fun GameState.can(action: GameAction) = engine.isLegal(this, action)

    private fun Step.turns() = events.count { it is RaidEvent.TurnPassed }

    private fun Step.bites() = events.filterIsInstance<FightEvent.PersonBitten>()

    private fun GameState.at(who: SurvivorId = YOU) = crowd().people.getValue(who).at

    /** Nobody does anything in this turn. */
    private val wait = IndoorAction.Wait

    // One choice a turn

    @Test
    fun `three steps and a strike are one turn`() {
        val strike = FightAction.Strike(YOU, EnemyId(1))
        val state = room(Place(4, 16), dead(1, 20, 16))
        assertEquals(1, engine.cost(state, strike).turns)
        val step = state.does(strike, works = true)
        assertEquals(1, step.turns())
        assertTrue(step.events.any { it is FightEvent.PersonWalked } && step.events.any { it is FightEvent.DeadHurt })
        // It comes along just as they do, and bites nobody who has only just got there.
        assertEquals(emptyList(), step.bites())
    }

    @Test
    fun `what is farther away takes more turns, which run by themselves`() {
        val strike = FightAction.Strike(YOU, EnemyId(1))
        val state = room(Place(4, 16), dead(1, 29, 16, EnemyKind.SLEEPER, Mood.ASLEEP))
        val said = engine.cost(state, strike).turns
        assertEquals(2, said)
        val step = state.does(strike)
        assertEquals(said, step.turns())
        assertTrue(step.state.crowd().dead.isEmpty() && step.events.none { it is IndoorEvent.Stopped })
        val walk = FightAction.Walk(YOU, Place(28, 4))
        assertEquals(engine.cost(state, walk).turns, state.does(walk).turns())
        assertEquals(Place(28, 4), state.does(walk).state.at())
        assertEquals(1, engine.cost(state, FightAction.Walk(YOU, Place(4, 12))).turns)
    }

    @Test
    fun `one of the dead that gets hold of them on the way stops them, and hasn't bitten yet`() {
        val state = room(Place(4, 4), dead(1, 24, 6))
        val step = state.does(FightAction.Walk(YOU, Place(28, 28)))
        val stop = step.events.filterIsInstance<IndoorEvent.Stopped>().singleOrNull()
        if (stop != null) assertEquals(Interruption.CAUGHT to EnemyId(1), stop.why to stop.by)
        assertEquals(emptyList(), step.bites())
        // This one is in the way for sure.
        val near = room(Place(4, 16), dead(1, 20, 16)).does(FightAction.Walk(YOU, Place(4, 29)))
        assertEquals(emptyList(), near.bites())
        assertEquals(IndoorEvent.Stopped(Interruption.CAUGHT, EnemyId(1), turnsLeft = 2), room(Place(8, 16), dead(1, 16, 16, EnemyKind.RUNNER)).does(FightAction.Walk(YOU, Place(29, 29))).events.last())
    }

    @Test
    fun `whoever has some of the dead on them gets away more slowly, and not at all from three`() {
        fun reach(vararg dead: Dead) = engine.reach(room(Place(16, 16), *dead), YOU)
        val all = arrayOf(dead(1, 20, 16), dead(2, 12, 16), dead(3, 16, 20))
        assertEquals(listOf(rules.walk) + rules.held + 0, (0..3).map { reach(*all.take(it).toTypedArray()) / 10 })
        assertEquals(rules.walk, reach(dead(1, 20, 16).copy(down = 1), dead(2, 12, 16, mood = Mood.IDLE)) / 10)
        val stuck = room(Place(16, 16), *all)
        assertFalse(stuck.can(FightAction.Walk(YOU, Place(16, 12))))
        assertTrue(stuck.can(FightAction.Strike(YOU, EnemyId(1))) && stuck.can(wait))
    }

    @Test
    fun `one that can't see it coming is hit for sure, and harder, and hardly makes a sound`() {
        fun blow(dead: Dead) = engine.blow(room(Place(12, 16), dead), FightAction.Strike(YOU, EnemyId(1))) as Blow.Hit
        val usual = blow(dead(1, 16, 16, EnemyKind.BLOATER))
        assertTrue(usual.chance < 100 && usual.opening == null)
        val open = listOf(
            dead(1, 16, 16, EnemyKind.BLOATER).copy(down = 1) to Opening.ON_THE_FLOOR,
            dead(1, 16, 16, EnemyKind.SLEEPER, Mood.ASLEEP) to Opening.ASLEEP,
            dead(1, 16, 16, mood = Mood.IDLE, facing = Facing(1, 0)) to Opening.UNAWARE,
            dead(1, 16, 16).copy(isSurprised = true) to Opening.SURPRISED,
        )
        val strike = FightAction.Strike(YOU, EnemyId(1))
        for ((dead, why) in open) {
            assertEquals(Blow.Hit(100, dead.health, 0, why, blow(dead).bursts), blow(dead))
            assertEquals(rules.quietNoise, engine.cost(room(Place(12, 16), dead), strike).noise)
        }
        assertTrue(engine.cost(room(Place(12, 16), dead(1, 16, 16)), strike).noise > rules.quietNoise)
        // Nothing is left to chance then, not even the random numbers.
        val random = RandomStreams.fromSeed(5)
        engine.reduce(room(Place(12, 16), open[1].first), strike, random)
        assertEquals(RandomStreams.fromSeed(5).positions(), random.positions())
    }

    @Test
    fun `a shove sends it back onto the floor, and whoever it runs into goes down too`() {
        val shove = FightAction.Shove(YOU, EnemyId(1))
        val free = room(Place(8, 16), dead(1, 12, 16)).does(shove, works = true).state
        assertEquals(Place(12 + rules.shoves, 16) to true, free.dead(1).run { at to isDown })
        // Into the wall.
        assertEquals(Place(30, 16) to true, room(Place(25, 16), dead(1, 29, 16)).does(shove, works = true).state.dead(1).run { at to isDown })
        val both = room(Place(8, 16), dead(1, 12, 16), dead(2, 17, 16)).does(shove, works = true).state
        assertTrue(both.dead(1).isDown && both.dead(2).isDown)
        // A heavy one stays up, and can't be shoved itself.
        val heavy = room(Place(8, 16), dead(1, 12, 16), dead(2, 17, 16, EnemyKind.RIOT_DEAD)).does(shove, works = true).state
        assertTrue(heavy.dead(1).isDown && !heavy.dead(2).isDown)
        assertFalse(room(Place(8, 16), dead(1, 12, 16, EnemyKind.RIOT_DEAD)).can(shove))
        // A friend is never knocked over.
        val beside = room(Place(8, 16), dead(1, 12, 16), mara = Place(17, 16)).does(shove, works = true)
        assertTrue(FightEvent.DeadFell(EnemyId(1)) in beside.events && beside.events.filterIsInstance<FightEvent.DeadPushed>().all { it.to.x <= 17 - 3 })
    }

    @Test
    fun `one that fell lies there while you do one more thing, and then gets up`() {
        val fallen = room(Place(25, 16), dead(1, 29, 16)).does(FightAction.Shove(YOU, EnemyId(1)), works = true)
        assertTrue(fallen.bites().isEmpty() && fallen.state.dead(1).isDown)
        val after = fallen.state.does(wait)
        assertTrue(FightEvent.DeadGotUp(EnemyId(1)) in after.events && !after.state.dead(1).isDown)
        assertEquals(emptyList(), after.bites())
    }

    @Test
    fun `a bite always lands for what the content says, less what the armor still stops`() {
        val state = room(Place(8, 16), dead(1, 12, 16))
        val bite = rules.kinds.getValue(EnemyKind.SHAMBLER).bite
        assertEquals(mapOf(EnemyId(1) to DeadMove.Bite(YOU, bite)), engine.deadMoves(state))
        for (seed in 1L..20L) assertEquals(state.survivor.health - bite, state.does(wait, seed).state.survivor.health)
        val jacket = ItemTypeId("item.leather_jacket")
        val stops = content.items.getValue(jacket).armor!!.blocks
        val dressed = state.copy(people = mapOf(YOU to state.survivor.copy(pack = state.survivor.pack + ItemStack(jacket, 1), worn = setOf(jacket))))
        val steps = generateSequence(dressed.does(wait)) { it.state.does(wait) }.take(stops + 1).toList()
        assertEquals(List(stops) { FightEvent.PersonBitten(YOU, EnemyId(1), 0, blocked = bite) } + FightEvent.PersonBitten(YOU, EnemyId(1), bite), steps.flatMap { it.bites() })
    }

    @Test
    fun `whoever is on guard has nobody bite them, and the first one that tries falls`() {
        val state = room(Place(8, 16), dead(1, 12, 16), dead(2, 8, 20))
        val after = state.does(FightAction.Guard(YOU))
        assertEquals(state.survivor.energy - rules.guardEnergy, after.state.survivor.energy)
        assertEquals(state.survivor.health, after.state.survivor.health)
        assertEquals(1, after.state.crowd().dead.count { it.isDown })
        assertFalse(after.state.crowd().people.getValue(YOU).guards)
        // A heavy one is stopped, and stays on its feet.
        val heavy = room(Place(8, 16), dead(1, 12, 16, EnemyKind.RIOT_DEAD)).does(FightAction.Guard(YOU)).state
        assertFalse(heavy.dead(1).isDown)
        assertEquals(10, heavy.survivor.health)
        // There has to be somebody to guard against.
        assertFalse(room(Place(8, 16)).can(FightAction.Guard(YOU)))
    }

    @Test
    fun `whoever walks doesn't bite, and whoever only just notices somebody does neither`() {
        val coming = room(Place(4, 16), dead(1, 12, 16)).does(wait)
        assertEquals(10, coming.state.survivor.health)
        assertIs<DeadMove.Bite>(engine.deadMoves(coming.state)[EnemyId(1)])
        val idle = room(Place(8, 16), dead(1, 12, 16, mood = Mood.IDLE))
        assertEquals(mapOf(EnemyId(1) to DeadMove.Notice(YOU)), engine.deadMoves(idle))
        // Behind its back it notices only who is right there, and nobody hears them walk.
        val behind = room(Place(8, 16), dead(1, 18, 16, mood = Mood.IDLE, facing = Facing(1, 0)))
        assertEquals(emptyMap(), engine.deadMoves(behind))
        assertEquals(Mood.IDLE, behind.does(FightAction.Walk(YOU, Place(11, 16))).state.dead(1).mood)
        assertEquals(emptyMap(), engine.deadMoves(room(Place(8, 16), dead(1, 14, 16, EnemyKind.SLEEPER, Mood.ASLEEP))))
    }

    @Test
    fun `when you fall it is over, and when somebody else does you go on`() {
        fun GameState.weak(who: SurvivorId) = copy(people = people.withPerson(people.getValue(who).copy(health = 1)))
        val over = room(Place(8, 16), dead(1, 12, 16), mara = Place(28, 28)).weak(YOU).let { it.copy(home = it.home.copy(falls = 0)) }.does(wait).state
        assertTrue(over.isOver)
        assertEquals(RaidStatus.DIED, over.raid.status)
        // She has two on her, and can't be rid of both.
        val state = room(Place(4, 4), dead(1, 28, 24).copy(after = MARA), dead(2, 24, 28).copy(after = MARA), mara = Place(28, 28)).weak(MARA)
        val fallen = state.does(wait)
        assertTrue(FightEvent.PersonFell(MARA) in fallen.events)
        assertEquals(RaidStatus.ACTIVE to setOf(YOU), fallen.state.raid.status to fallen.state.crowd().people.keys)
        assertTrue(fallen.state.crowd().dead.all { it.after == YOU })
    }

    @Test
    fun `what isn't possible is refused`() {
        val state = room(Place(4, 4), dead(1, 28, 28), mara = Place(8, 28))
        for (action in listOf(FightAction.Walk(YOU, Place(0, 0)), FightAction.Walk(YOU, Place(4, 4)), FightAction.Walk(MARA, Place(8, 8)), FightAction.Strike(MARA, EnemyId(1)), FightAction.Strike(YOU, EnemyId(9)))) {
            assertFailsWith<IllegalArgumentException>("$action") { state.does(action) }
        }
        assertNull(engine.blow(state, FightAction.Strike(YOU, EnemyId(9))))
    }

    /** One to three people and up to six of the dead, somewhere in a real building with all doors open. */
    private fun fightIn(seed: Long): GameState {
        val random = RandomStream(seed)
        val type = content.buildings.keys.toList()[random.nextInt(content.buildings.size)]
        val state = generator.start(seed, type).state
        val building = state.raid.building.run { copy(passages = passages.map { if (it is Door) it.copy(state = DoorState.BROKEN) else it }, rooms = rooms.map { it.copy(seen = true) }) }
        val ground = content.groundOf(state.raid.copy(building = building))
        val floor = ground.waysFrom(building.passages.first { it.id == building.frontDoor }.spot.doorstep()).places
        val places = random.shuffled(floor.filterIndexed { index, _ -> index % 5 == 0 }.take(300)).fold(emptyList<Place>()) { all, place ->
            if (all.size < 9 && all.none { it.below == place.below && hypot((it.x - place.x).toDouble(), (it.y - place.y).toDouble()) < 3 }) all + place else all
        }
        val team = (1..1 + random.nextInt(3)).map(::SurvivorId)
        val weapons = content.items.values.filter { it.attack != null && it.ammo == null }.map { it.id }
        val people = team.associateWith { id -> weapons[random.nextInt(weapons.size)].let { state.survivor.copy(id = id, pack = listOf(ItemStack(it, 1)), inHand = it) } }
        val kinds = rules.kinds.keys.toList()
        val dead = (0..random.nextInt(6)).map { index ->
            val kind = kinds[random.nextInt(kinds.size)]
            val mood = Mood.entries[random.nextInt(3)]
            Dead(EnemyId(index), kind, places[index + 3], Facing(random.nextInt(7) - 3, 1), rules.kinds.getValue(kind).health, mood, team.first().takeIf { mood == Mood.HUNTING })
        }
        val stands = team.withIndex().associate { (index, id) -> id to Stand(places[index], Facing(0, 1)) }
        return state.copy(people = people, raid = state.raid.copy(building = building, enemies = emptyList(), nextEnemy = EnemyId(dead.size), crowd = Crowd(stands, dead, met = dead.map { it.id }.toSet()), team = team))
    }

    /** Anything that could be tapped: one of the buttons, one of the dead, or a place to walk to. */
    private fun GameState.anything(random: RandomStream): GameAction {
        val places = engine.ways(this, YOU).places
        val walk = FightAction.Walk(YOU, places[random.nextInt(places.size)])
        if (random.nextInt(3) == 0 && can(walk)) return walk
        return engine.legalActions(this).filter { it !is IndoorAction.Leave }.let { it[random.nextInt(it.size)] }
    }

    @Test
    fun `in 1,000 fights, only what was shown bites, and nobody ends inside of anything`() {
        val counts = (1L..many(deep = 1_000, everyday = 150)).toList().parallelStream().map { seed ->
            var state = fightIn(seed)
            val random = RandomStream(seed)
            val streams = RandomStreams.fromSeed(seed)
            var bites = 0
            var walks = 0
            for (move in 1..40) {
                // A jump from the hayloft ends it too, like leaving does.
                if (state.raid.status != RaidStatus.ACTIVE) break
                val action = state.anything(random)
                val name = "Seed $seed, move $move: $action"
                val shown = engine.bitesAfter(state, action)
                val moves = engine.deadMoves(state)
                val step = engine.reduce(state, action, streams)
                for (bite in step.bites()) {
                    // Whoever is with you may help, so it can be less than was shown, and never more.
                    assertEquals(bite.who, shown[bite.by]?.who, name)
                    assertTrue(bite.damage <= shown.getValue(bite.by).damage, name)
                }
                if (action == wait && state.crowd().people.size == 1 && step.turns() == 1) {
                    // Then everything that was shown happens.
                    val expected = moves.values.filterIsInstance<DeadMove.Bite>().sumOf { it.damage }.coerceAtMost(state.survivor.health)
                    assertEquals(expected, step.bites().sumOf { it.damage }, name)
                    if (!step.state.isOver && !step.state.hasFallen) for (dead in step.state.crowd().dead) {
                        val before = state.crowd().dead.firstOrNull { it.id == dead.id } ?: continue
                        assertEquals((moves[dead.id] as? DeadMove.Walk)?.path?.last() ?: before.at, dead.at, name)
                    }
                }
                bites += step.bites().size
                walks += step.events.count { it is FightEvent.DeadWalked }
                state = step.state
                val everybody = state.crowd().run { dead.filter { !it.isHidden }.map { it.at } + people.values.map { it.at } }
                val now = content.groundOf(state.raid)
                assertTrue(everybody.all(now::fits), "$name: in a wall")
                for ((index, one) in everybody.withIndex()) for (other in everybody.drop(index + 1)) {
                    assertTrue(one.below != other.below || hypot((one.x - other.x).toDouble(), (one.y - other.y).toDouble()) >= 3, "$name: $one in $other")
                }
            }
            bites to walks
        }.toList()
        assertTrue(counts.sumOf { it.first } > counts.size && counts.sumOf { it.second } > 2 * counts.size, "${counts.sumOf { it.first }} bites, ${counts.sumOf { it.second }} walks")
    }

    @Test
    fun `the same moves always give the same fight`() {
        for (seed in 1L..20L) {
            fun play(): GameState {
                val random = RandomStream(seed)
                val streams = RandomStreams.fromSeed(seed)
                return (1..30).fold(fightIn(seed)) { state, _ -> if (state.isOver || state.hasFallen) state else engine.reduce(state, state.anything(random), streams).state }
            }
            assertEquals(play(), play())
        }
    }
}
