package dev.whatsleft.engine.fight

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.SharedEvent
import dev.whatsleft.engine.Step
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.walking.waysFrom
import dev.whatsleft.model.*
import dev.whatsleft.worldgen.RaidGenerator
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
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
    private val engine = Engine(content, generator, listOf(FightPart))
    private val built = generator.start(1, BuildingTypeId("building.house")).state

    private fun dead(id: Int, x: Int, y: Int, kind: EnemyKind = EnemyKind.SHAMBLER, mood: Mood = Mood.HUNTING, facing: Facing = Facing(-1, 0)) =
        Dead(EnemyId(id), kind, Place(x, y), facing, rules.kinds.getValue(kind).health, mood, YOU.takeIf { mood == Mood.HUNTING })

    private fun room(you: Place, vararg dead: Dead, mara: Place? = null, furniture: List<Furniture> = emptyList()): GameState {
        val room = built.raid.building.rooms.first().copy(id = RoomId(0), area = Area(0, 0, 4, 4), furniture = furniture, seen = true)
        val armed = built.survivor.copy(pack = listOf(ItemStack(KNIFE, 1)), inHand = KNIFE)
        val people = listOfNotNull(armed, mara?.let { armed.copy(id = MARA, name = "Mara") }).associateBy { it.id }
        val stands = listOfNotNull(YOU to you, mara?.let { MARA to it }).associate { (id, at) -> id to Stand(at, Facing(1, 0), rules.actions) }
        val building = built.raid.building.copy(rooms = listOf(room), passages = emptyList(), prize = built.raid.building.prize.copy(room = room.id))
        return built.copy(people = people, raid = built.raid.copy(building = building, room = room.id, enemies = emptyList(), crowd = Crowd(stands, dead.toList(), known = dead.map { it.id }.toSet()), team = people.keys.toList()))
    }

    private fun GameState.crowd() = raid.crowd!!

    private fun GameState.dead(id: Int) = crowd().dead.first { it.id == EnemyId(id) }

    private fun GameState.does(action: FightAction, seed: Long = 1): Step = engine.reduce(this, action, RandomStreams.fromSeed(seed))

    /** A seed with which this works, or doesn't. */
    private fun GameState.does(action: FightAction, works: Boolean): Step =
        (1L..200L).map { does(action, it) }.first { step -> step.events.any { it is SharedEvent.OddsRolled && it.success == works } }

    private fun GameState.can(action: FightAction) = engine.isLegal(this, action)

    private val end = FightAction.EndTurn

    @Test
    fun `a walk of three steps takes one action, and six take both`() {
        val state = room(Place(4, 4), dead(1, 28, 28))
        assertEquals(1, state.does(FightAction.Walk(YOU, Place(16, 4))).state.crowd().people.getValue(YOU).actions)
        val far = state.does(FightAction.Walk(YOU, Place(28, 4)))
        // Nothing is left of this turn, so it is over, and the next one begins with all actions again.
        assertEquals(1, far.events.count { it is RaidEvent.TurnPassed })
        assertEquals(Stand(Place(28, 4), Facing(1, 0), rules.actions), far.state.crowd().people.getValue(YOU))
        assertEquals(rules.walkNoise, far.state.raid.noise)
        assertFalse(state.can(FightAction.Walk(YOU, Place(29, 4))) || state.can(FightAction.Walk(YOU, Place(4, 4))))
        // Sneaking is a third as fast, and quiet.
        assertFalse(state.can(FightAction.Walk(YOU, Place(13, 4), Pace.SNEAK)))
        val quiet = state.does(FightAction.Walk(YOU, Place(12, 4), Pace.SNEAK))
        assertEquals(1 to 0, quiet.events.count { it is RaidEvent.TurnPassed } to quiet.state.raid.noise)
    }

    @Test
    fun `whoever has one on them needs a whole turn to get away`() {
        val state = room(Place(8, 16), dead(1, 12, 16))
        val away = state.does(FightAction.Walk(YOU, Place(4, 16)))
        assertEquals(1, away.events.count { it is RaidEvent.TurnPassed })
        assertFalse(state.does(FightAction.Shove(YOU, EnemyId(1)), works = false).state.can(FightAction.Walk(YOU, Place(4, 16))))
        // On the floor it holds nobody.
        val down = state.copy(raid = state.raid.copy(crowd = state.crowd().copy(dead = listOf(state.dead(1).copy(isDown = true)))))
        assertEquals(1, down.does(FightAction.Walk(YOU, Place(4, 16))).state.crowd().people.getValue(YOU).actions)
    }

    @Test
    fun `out of reach, a strike walks there first and takes both actions`() {
        val state = room(Place(4, 16), dead(1, 18, 16))
        val step = state.does(FightAction.Strike(YOU, EnemyId(1)), works = true)
        assertIs<FightEvent.PersonWalked>(step.events.first { it !is RaidEvent.NoiseMade })
        assertEquals(1, step.events.count { it is RaidEvent.TurnPassed })
        assertEquals(state.dead(1).health - content.items.getValue(KNIFE).attack!!.hits, step.state.dead(1).health)
        val tired = state.does(FightAction.Walk(YOU, Place(4, 12))).state
        assertFalse(tired.can(FightAction.Strike(YOU, EnemyId(1))) || room(Place(4, 16), dead(1, 28, 16)).can(FightAction.Shove(YOU, EnemyId(1))))
    }

    @Test
    fun `one on the floor, asleep or hit from behind is hit for sure, and harder`() {
        fun blow(dead: Dead) = engine.blow(room(Place(12, 16), dead), FightAction.Strike(YOU, EnemyId(1))) as Blow.Hit
        val usual = blow(dead(1, 16, 16))
        assertTrue(usual.chance < 100 && usual.opening == null)
        val open = listOf(
            dead(1, 16, 16).copy(isDown = true) to Opening.ON_THE_FLOOR,
            dead(1, 16, 16, EnemyKind.SLEEPER, Mood.ASLEEP) to Opening.ASLEEP,
            dead(1, 16, 16, mood = Mood.IDLE, facing = Facing(1, 0)) to Opening.FROM_BEHIND,
            dead(1, 16, 16, facing = Facing(1, 0)).copy(after = MARA) to Opening.FROM_BEHIND,
        )
        for ((dead, why) in open) assertEquals(Blow.Hit(100, dead.health, 0, why), blow(dead))
        // One that looks at you, or is after you, sees it coming.
        for (dead in listOf(dead(1, 16, 16, mood = Mood.IDLE), dead(1, 16, 16, facing = Facing(1, 0)))) assertEquals(usual, blow(dead))
        // Nothing is left to chance then, not even the random numbers.
        val random = RandomStreams.fromSeed(5)
        engine.reduce(room(Place(12, 16), open.first().first), FightAction.Strike(YOU, EnemyId(1)), random)
        assertEquals(RandomStreams.fromSeed(5).positions(), random.positions())
    }

    @Test
    fun `a shove moves it back, and into something it falls`() {
        val shove = FightAction.Shove(YOU, EnemyId(1))
        val free = room(Place(8, 16), dead(1, 12, 16)).does(shove, works = true).state
        assertEquals(Place(17, 16) to false, free.dead(1).run { at to isDown })
        // Into the wall.
        val wall = room(Place(25, 16), dead(1, 29, 16)).does(shove, works = true).state
        assertEquals(Place(30, 16) to true, wall.dead(1).run { at to isDown })
        // Over a table.
        val table = Furniture(content.furniture.keys.first(), Box(16, 12, 4, 8), Side.RIGHT)
        assertTrue(room(Place(8, 16), dead(1, 12, 16), furniture = listOf(table)).does(shove, works = true).state.dead(1).isDown)
        // Into another one, and both fall. A heavy one stays up, and can't be shoved itself.
        val both = room(Place(8, 16), dead(1, 12, 16), dead(2, 17, 16)).does(shove, works = true).state
        assertTrue(both.dead(1).isDown && both.dead(2).isDown)
        val heavy = room(Place(8, 16), dead(1, 12, 16), dead(2, 17, 16, EnemyKind.RIOT_DEAD)).does(shove, works = true).state
        assertTrue(heavy.dead(1).isDown && !heavy.dead(2).isDown)
        assertFalse(room(Place(8, 16), dead(1, 12, 16, EnemyKind.RIOT_DEAD)).can(shove))
        // Never into a friend.
        assertFalse(room(Place(8, 16), dead(1, 12, 16), mara = Place(17, 16)).can(shove))
    }

    @Test
    fun `one that fell gets up in its turn, and does nothing else`() {
        val fallen = room(Place(25, 16), dead(1, 29, 16)).does(FightAction.Shove(YOU, EnemyId(1)), works = true).state
        assertEquals(mapOf(EnemyId(1) to DeadMove.GetUp), engine.deadMoves(fallen))
        val after = fallen.does(end)
        assertEquals(listOf(FightEvent.DeadGotUp(EnemyId(1))), after.events.filterIsInstance<FightEvent>())
        assertEquals(fallen.survivor.health, after.state.survivor.health)
    }

    @Test
    fun `a bite always lands for what the content says, less armor`() {
        val state = room(Place(8, 16), dead(1, 12, 16))
        val bite = rules.kinds.getValue(EnemyKind.SHAMBLER).bite
        assertEquals(mapOf(EnemyId(1) to DeadMove.Bite(YOU, bite)), engine.deadMoves(state))
        for (seed in 1L..20L) assertEquals(state.survivor.health - bite, state.does(end, seed).state.survivor.health)
        val jacket = ItemTypeId("item.leather_jacket")
        val dressed = state.copy(people = mapOf(YOU to state.survivor.copy(pack = state.survivor.pack + ItemStack(jacket, 1), worn = setOf(jacket))))
        assertEquals(FightEvent.PersonBitten(YOU, EnemyId(1), bite - 1, blocked = 1), dressed.does(end).events.filterIsInstance<FightEvent>().single())
    }

    @Test
    fun `a guard throws off the first one, costs energy and is over after the turn`() {
        val state = room(Place(8, 16), dead(1, 12, 16), dead(2, 8, 20))
        val ready = state.does(FightAction.Guard(YOU)).state
        assertEquals(state.survivor.energy - rules.guardEnergy, ready.survivor.energy)
        assertFalse(ready.can(FightAction.Guard(YOU)))
        val after = ready.does(end).state
        assertTrue(after.dead(1).isDown && !after.dead(2).isDown && !after.crowd().people.getValue(YOU).guards)
        assertEquals(state.survivor.health - rules.kinds.getValue(EnemyKind.SHAMBLER).bite, after.survivor.health)
        // It lies there for the whole next turn, and then gets up.
        assertEquals(DeadMove.GetUp, engine.deadMoves(after)[EnemyId(1)])
        // A heavy one is stopped, and stays on its feet.
        val heavy = room(Place(8, 16), dead(1, 12, 16, EnemyKind.RIOT_DEAD)).does(FightAction.Guard(YOU)).state.does(end).state
        assertFalse(heavy.dead(1).isDown)
        assertEquals(10, heavy.survivor.health)
    }

    @Test
    fun `whoever walks doesn't bite, and whoever only just notices somebody does neither`() {
        val coming = room(Place(4, 16), dead(1, 12, 16)).does(end)
        assertEquals(10, coming.state.survivor.health)
        assertIs<DeadMove.Bite>(engine.deadMoves(coming.state)[EnemyId(1)])
        val idle = room(Place(8, 16), dead(1, 12, 16, mood = Mood.IDLE))
        assertEquals(mapOf(EnemyId(1) to DeadMove.Notice(YOU)), engine.deadMoves(idle))
        assertEquals(Mood.HUNTING, idle.does(end).state.dead(1).mood)
        // Behind its back it notices nobody who is quiet.
        val behind = room(Place(8, 16), dead(1, 14, 16, mood = Mood.IDLE, facing = Facing(1, 0)))
        assertEquals(emptyMap(), engine.deadMoves(behind))
        assertEquals(emptyMap(), engine.deadMoves(behind.does(FightAction.Walk(YOU, Place(10, 16), Pace.SNEAK)).state))
        assertEquals(mapOf(EnemyId(1) to DeadMove.Notice(YOU)), engine.deadMoves(behind.does(FightAction.Walk(YOU, Place(10, 16))).state))
        assertEquals(emptyMap(), engine.deadMoves(room(Place(8, 16), dead(1, 14, 16, EnemyKind.SLEEPER, Mood.ASLEEP))))
    }

    @Test
    fun `a turn can always be ended, and what was left of it gives nothing`() {
        val state = room(Place(4, 4), dead(1, 28, 28))
        assertTrue(state.can(end))
        assertEquals(state.does(end).state.crowd(), state.does(FightAction.Guard(YOU)).state.does(end).state.crowd())
        assertEquals(state.does(end).state.survivor, state.survivor)
    }

    @Test
    fun `everybody has actions of their own, and the dead go for the nearest`() {
        val state = room(Place(4, 4), dead(1, 28, 16), mara = Place(20, 16))
        val struck = state.does(FightAction.Strike(MARA, EnemyId(1)), works = false).state
        assertEquals(listOf(rules.actions, 0), listOf(YOU, MARA).map { struck.crowd().people.getValue(it).actions })
        assertEquals(MARA, struck.does(end).state.dead(1).after)
        // Whoever falls is out of it, and the other goes on.
        val weak = struck.does(end).state.let { it.copy(people = it.people.withPerson(it.people.getValue(MARA).copy(health = 1))) }
        val fallen = weak.does(end)
        assertTrue(FightEvent.PersonFell(MARA) in fallen.events)
        assertEquals(RaidStatus.ACTIVE to setOf(YOU), fallen.state.raid.status to fallen.state.crowd().people.keys)
        assertEquals(YOU, fallen.state.dead(1).after)
    }

    @Test
    fun `when nobody is left, it is over`() {
        val state = room(Place(8, 16), dead(1, 12, 16)).let { it.copy(people = it.people.withPerson(it.survivor.copy(health = 1))) }
        val over = state.does(end).state
        assertTrue(over.isOver)
        assertEquals(RaidStatus.DIED, over.raid.status)
    }

    @Test
    fun `what isn't possible is refused`() {
        val state = room(Place(4, 4), dead(1, 28, 28))
        for (action in listOf(FightAction.Walk(YOU, Place(0, 0)), FightAction.Walk(MARA, Place(8, 8)), FightAction.Strike(YOU, EnemyId(1)), FightAction.Strike(YOU, EnemyId(9)))) {
            assertFailsWith<IllegalArgumentException> { state.does(action) }
        }
        assertNull(engine.blow(state, FightAction.Strike(YOU, EnemyId(1))))
    }

    /** One to three people and up to six of the dead, somewhere in a real building with all doors open. */
    private fun fightIn(seed: Long): GameState {
        val random = RandomStream(seed)
        val type = content.buildings.keys.toList()[random.nextInt(content.buildings.size)]
        val state = generator.start(seed, type).state
        val building = state.raid.building.run { copy(passages = passages.map { if (it is Door) it.copy(state = DoorState.BROKEN) else it }) }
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
        val stands = team.withIndex().associate { (index, id) -> id to Stand(places[index], Facing(0, 1), rules.actions) }
        return state.copy(people = people, raid = state.raid.copy(building = building, enemies = emptyList(), nextEnemy = EnemyId(dead.size), crowd = Crowd(stands, dead, known = dead.map { it.id }.toSet()), team = team))
    }

    @Test
    fun `in 1,000 fights, the dead do exactly what was shown, and nobody ends inside of anything`() {
        val counts = (1L..1_000L).toList().parallelStream().map { seed ->
            var state = fightIn(seed)
            val random = RandomStream(seed)
            val streams = RandomStreams.fromSeed(seed)
            var bites = 0
            var walks = 0
            for (move in 1..60) {
                if (state.isOver || state.crowd().people.isEmpty()) break
                val crowd = state.crowd()
                val ground = content.groundOf(state.raid)
                val can = engine.legalActions(state).ifEmpty { listOf(FightAction.EndTurn) }
                val who = crowd.people.entries.filter { it.value.actions > 0 }.map { it.key }
                val action = if (who.isNotEmpty() && random.nextInt(3) == 0) {
                    val walker = who[random.nextInt(who.size)]
                    val pace = Pace.entries[random.nextInt(2)]
                    engine.reach(state, walker, pace).keys.toList().let { if (it.isEmpty()) FightAction.EndTurn else FightAction.Walk(walker, it[random.nextInt(it.size)], pace) }
                } else can[random.nextInt(can.size)]
                val shown = engine.deadMoves(state)
                val ahead = engine.bitesAfter(state, action)
                val step = engine.reduce(state, action, streams)
                if (action == FightAction.EndTurn) {
                    // Everything that happened was shown, and everything that was shown happened.
                    val lost = crowd.people.keys.associateWith { id -> step.events.filterIsInstance<FightEvent.PersonBitten>().filter { it.who == id }.sumOf { it.damage } }
                    val expected = shown.values.filterIsInstance<DeadMove.Bite>().groupBy { it.who }.mapValues { (who, all) -> all.sumOf { it.damage }.coerceAtMost(state.people.getValue(who).health) }
                    assertEquals(expected.filterValues { it > 0 }, lost.filterValues { it > 0 }, "Seed $seed, move $move")
                    for (dead in step.state.crowd().dead) {
                        // One that came in just now is not in the fight yet.
                        val before = crowd.dead.firstOrNull { it.id == dead.id } ?: continue
                        val walk = shown[dead.id] as? DeadMove.Walk
                        assertEquals(walk?.path?.last() ?: before.at, dead.at, "Seed $seed, move $move")
                        if (walk != null) assertFalse(shown[dead.id] is DeadMove.Bite)
                    }
                    bites += expected.size
                    walks += shown.values.count { it is DeadMove.Walk }
                } else if (engine.isFight(state)) {
                    // The turn can be over with it. Then the button has said who bites.
                    for (bite in step.events.filterIsInstance<FightEvent.PersonBitten>()) assertEquals(bite.who, ahead[bite.by]?.who, "Seed $seed, move $move: $action")
                }
                state = step.state
                val everybody = state.crowd().run { dead.filter { !it.isHidden }.map { it.at } + people.values.map { it.at } }
                val now = content.groundOf(state.raid)
                assertTrue(everybody.all(now::fits), "Seed $seed, move $move: in a wall")
                for ((index, one) in everybody.withIndex()) for (other in everybody.drop(index + 1)) {
                    assertTrue(one.below != other.below || hypot((one.x - other.x).toDouble(), (one.y - other.y).toDouble()) >= 3, "Seed $seed, move $move: $one in $other after $action")
                }
            }
            bites to walks
        }.toList()
        assertTrue(counts.sumOf { it.first } > 1_000 && counts.sumOf { it.second } > 2_000, "${counts.sumOf { it.first }} bites, ${counts.sumOf { it.second }} walks")
    }

    @Test
    fun `the same moves always give the same fight`() {
        for (seed in 1L..20L) {
            fun play(): GameState {
                val random = RandomStream(seed)
                val streams = RandomStreams.fromSeed(seed)
                return (1..30).fold(fightIn(seed)) { state, _ ->
                    if (state.isOver) state else engine.legalActions(state).ifEmpty { listOf(FightAction.EndTurn) }.let { engine.reduce(state, it[random.nextInt(it.size)], streams).state }
                }
            }
            assertEquals(play(), play())
        }
        assertNotNull(fightIn(1).raid.crowd)
    }
}
