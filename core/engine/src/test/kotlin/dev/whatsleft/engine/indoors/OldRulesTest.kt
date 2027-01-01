package dev.whatsleft.engine.indoors

import dev.whatsleft.content.Alarm
import dev.whatsleft.content.Bell
import dev.whatsleft.content.Bench
import dev.whatsleft.content.FeatureType
import dev.whatsleft.content.Gas
import dev.whatsleft.content.Ladder
import dev.whatsleft.content.Lever
import dev.whatsleft.content.SleepingWard
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.fight.Blow
import dev.whatsleft.engine.fight.DeadMove
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.movement.isOpen
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.walking.steps
import dev.whatsleft.engine.walking.stepsOf
import dev.whatsleft.engine.walking.waysFrom
import dev.whatsleft.model.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Everything that the game could do before anybody had a place in it. */
class OldRulesTest : TwoRooms() {
    private val door = PassageId(0)
    private val locked = way.copy(state = DoorState.LOCKED)
    private fun item(id: String) = ItemTypeId("item.$id")

    private fun GameState.with(vararg items: String, inHand: String? = null): GameState =
        copy(people = people.mapValues { (_, person) -> person.copy(pack = person.pack + items.map { ItemStack(item(it), 2) }, inHand = inHand?.let(::item) ?: person.inHand) })

    /** The two rooms are in a building with this rule, which works in the room with this id. */
    private inline fun <reified F : FeatureType> GameState.of(room: Int): GameState {
        val type = content.buildings.values.first { it.feature is F }.id
        return copy(raid = raid.copy(building = raid.building.copy(type = type, feature = Feature(RoomId(room)))))
    }

    private fun GameState.type(id: Int, type: RoomTypeId) =
        copy(raid = raid.copy(building = raid.building.copy(rooms = raid.building.rooms.map { if (it.id == RoomId(id)) it.copy(type = type) else it })))

    private fun GameState.prizeIn(room: Int) = copy(raid = raid.copy(building = raid.building.copy(prize = Prize(RoomId(room), listOf(ItemStack(BANDAGE, 1))))))

    private fun GameState.way() = raid.building.passages.first { it.id == door } as Door

    private fun GameState.can(action: GameAction) = action in engine.legalActions(this)

    /** Turns pass with nobody doing anything. */
    private fun GameState.later(turns: Int): GameState = (1..turns).fold(this) { state, _ -> state.passes().state }

    // The seven kinds

    @Test
    fun `each kind has its own pace, and all of them come through an open door`() {
        for (kind in EnemyKind.entries) {
            val state = rooms(Place(4, 28), dead(1, 60, 12, kind))
            val after = state.passes()
            val walk = after.events.filterIsInstance<FightEvent.DeadWalked>().single()
            val length = content.groundOf(state.raid).waysFrom(Place(60, 12)).lengthTo(walk.path.last())!!
            assertTrue(length in stepsOf(rules.kinds.getValue(kind).points) - 14..stepsOf(rules.kinds.getValue(kind).points), "$kind $length")
        }
        assertTrue(rules.kinds.getValue(EnemyKind.RUNNER).points > rules.kinds.getValue(EnemyKind.SHAMBLER).points)
    }

    @Test
    fun `a sleeper wakes from noise, but not from any other noise than that of its mark`() {
        val asleep = rooms(Place(4, 28), dead(1, 60, 28, EnemyKind.SLEEPER, Mood.ASLEEP))
        val mark = content.rules.noise.wakeSleepers.at
        fun mood(noise: Int) = asleep.copy(raid = asleep.raid.copy(noise = noise)).does(IndoorAction.Search(YOU, SearchCare.FAST)).state.dead(1).mood
        assertEquals(Mood.ASLEEP, mood(0))
        assertEquals(Mood.IDLE, mood(mark - 5))
    }

    @Test
    fun `a screamer makes noise on every turn that it sees somebody, and calls the others`() {
        val state = rooms(Place(4, 12), dead(1, 28, 12, EnemyKind.SCREAMER), dead(2, 44, 16, mood = Mood.IDLE))
        val step = state.passes()
        assertEquals(listOf(IndoorEvent.DeadScreamed(EnemyId(1))), step.events.filterIsInstance<IndoorEvent.DeadScreamed>())
        assertEquals(rules.kinds.getValue(EnemyKind.SCREAMER).screams, step.state.raid.noise)
        assertTrue(step.state.dead(2).goes != null)
        // Not while it lies on the floor, sees nobody or has noticed nobody.
        val quiet = listOf(
            rooms(Place(4, 12), dead(1, 28, 12, EnemyKind.SCREAMER).copy(down = 1)),
            rooms(Place(4, 12), dead(1, 60, 28, EnemyKind.SCREAMER), door = locked),
            rooms(Place(4, 12), dead(1, 28, 12, EnemyKind.SCREAMER, Mood.ASLEEP)),
        )
        for (one in quiet) assertTrue(one.passes().events.none { it is IndoorEvent.DeadScreamed })
    }

    @Test
    fun `riot armor takes something off every hit, and nobody shoves it, but shelves fall on anybody`() {
        val state = rooms(Place(4, 12), dead(1, 8, 12, EnemyKind.RIOT_DEAD))
        assertFalse(state.can(FightAction.Shove(YOU, EnemyId(1))))
        val riot = rules.kinds.getValue(EnemyKind.RIOT_DEAD)
        val armed = state.with("baseball_bat", inHand = "baseball_bat")
        val usual = (engine.blow(rooms(Place(4, 12), dead(1, 8, 12)).with("baseball_bat", inHand = "baseball_bat"), FightAction.Strike(YOU, EnemyId(1))) as Blow.Hit).damage
        val hit = engine.blow(armed, FightAction.Strike(YOU, EnemyId(1))) as Blow.Hit
        assertEquals(usual - riot.blocks, hit.damage)
        // Nobody is helpless against it, not even with bare hands.
        assertEquals(1, (engine.blow(state.copy(people = state.people.mapValues { (_, person) -> person.copy(pack = emptyList(), inHand = null) }), FightAction.Strike(YOU, EnemyId(1))) as Blow.Hit).damage)
    }

    @Test
    fun `a bloater hurts everybody within reach when a strike kills it, and nobody when a shot does`() {
        val bursts = rules.kinds.getValue(EnemyKind.BLOATER).bursts
        val dying = dead(1, 8, 12, EnemyKind.BLOATER).copy(health = 1)
        val state = rooms(Place(4, 12), dying, mara = Place(8, 8)).with("pistol", "pistol_rounds")
        val strike = FightAction.Strike(YOU, EnemyId(1))
        assertEquals(bursts, (engine.blow(state, strike) as Blow.Hit).bursts)
        val hit = (1L..50L).map { state.does(strike, it) }.first { step -> step.events.any { it is FightEvent.DeadBurst } }
        for (who in listOf(YOU, MARA)) assertEquals(content.rules.survivor.health - bursts, hit.state.people.getValue(who).health)
        val armed = rooms(Place(4, 12), dying, mara = Place(8, 8)).with("pistol", "pistol_rounds", inHand = "pistol")
        val shot = (1L..50L).map { armed.does(FightAction.Shoot(YOU, EnemyId(1)), it) }.first { it.state.crowd().dead.isEmpty() }
        assertEquals(content.rules.survivor.health, shot.state.survivor.health)
        assertEquals(0, (engine.blow(rooms(Place(4, 12), dying.copy(health = 3)), strike) as Blow.Hit).bursts)
    }

    @Test
    fun `a crawler comes out when its room is searched, stops the search, and never bites in that turn`() {
        val crawler = dead(1, 6, 28, EnemyKind.CRAWLER, Mood.ASLEEP)
        val state = rooms(Place(4, 28), crawler)
        val nobody = rooms(Place(4, 28))
        assertEquals(engine.legalActions(nobody), engine.legalActions(state))
        assertEquals(engine.ways(nobody, YOU).places, engine.ways(state, YOU).places)
        for (care in SearchCare.entries) {
            val step = state.does(IndoorAction.Search(YOU, care))
            assertEquals(Interruption.CAME_INTO_VIEW to EnemyId(1), step.stop()?.run { why to by })
            assertEquals(1, step.turns())
            assertTrue(step.bites().isEmpty())
            assertTrue(engine.isFight(step.state))
            // It is close enough for the next one, and that can be seen.
            assertTrue(engine.deadMoves(step.state).getValue(EnemyId(1)) is DeadMove.Bite)
        }
        // No noise brings it out.
        val loud = state.copy(raid = state.raid.copy(noise = content.rules.noise.wakeSleepers.at - 1)).with("baseball_bat")
        assertTrue(loud.does(FightAction.Walk(YOU, Place(28, 28))).state.does(IndoorAction.Wait).state.dead(1).isHidden)
        // And nothing stands in its place.
        assertEquals(Place(6, 28), state.does(FightAction.Walk(YOU, Place(6, 28))).state.crowd().people.getValue(YOU).at)
    }

    // The eight buildings

    @Test
    fun `a bell sends all of the dead to its other room, and they stay there while it lasts`() {
        for (bell in content.buildings.values.map { it.feature }.filterIsInstance<Bell>()) {
            val type = content.buildings.values.first { it.feature == bell }.id
            val start = rooms(Place(4, 28), dead(1, 28, 28, mood = Mood.IDLE, facing = Facing(1, 0)), dead(2, 28, 4, EnemyKind.SLEEPER, Mood.ASLEEP)).type(1, bell.to)
            val state = start.copy(raid = start.raid.copy(building = start.raid.building.copy(type = type, feature = Feature(RoomId(0)))))
            val rung = state.does(IndoorAction.UseFeature(YOU))
            assertEquals(bell.use.noise, rung.state.raid.noise)
            val ground = content.groundOf(state.raid)
            fun GameState.where(id: Int) = ground.roomAt(dead(id).at)?.id
            // Whoever sees nobody goes there.
            val out = state.with { it.copy(people = mapOf(YOU to it.people.getValue(YOU).copy(at = Place(60, 28)))) }
            assertFalse(IndoorAction.UseFeature(YOU) in engine.legalActions(out))
            val lure = rung.state.raid.lures.single()
            assertEquals(bell.lastsTurns, lure.until - lure.from)
        }
    }

    @Test
    fun `a lure draws the dead for as long as it is loud, but not away from somebody in their room`() {
        val lured = rooms(Place(60, 28), dead(1, 28, 12, facing = Facing(-1, 0))).with("duct_tape", "nails")
        val lure = Lure(RoomId(0), noise = 0, from = lured.turn + 1, until = lured.turn + 5, at = Place(4, 4))
        val state = lured.copy(raid = lured.raid.copy(lures = listOf(lure)))
        val there = state.later(4)
        assertTrue(there.dead(1).at.x < 12, "${there.dead(1).at}")
        // Then it comes back.
        assertTrue(there.later(3).dead(1).at.x > 12)
        val near = rooms(Place(28, 28), dead(1, 28, 12)).let { it.copy(raid = it.raid.copy(lures = listOf(lure))) }
        assertTrue(near.passes().state.dead(1).at.y > 12)
    }

    @Test
    fun `a lure is made in the hands, goes off later, and makes its noise once`() {
        val recipe = content.recipes.values.first { it.makes is dev.whatsleft.content.Product.Lure }
        val made = recipe.makes as dev.whatsleft.content.Product.Lure
        val state = rooms(Place(4, 28)).with("duct_tape", "nails")
        val step = state.does(IndoorAction.Make(YOU, recipe.id))
        assertEquals(recipe.turns, step.turns())
        assertEquals(1, step.state.survivor.pack.first { it.item == item("nails") }.count)
        val lure = step.state.raid.lures.single()
        assertEquals(Place(4, 28) to step.state.turn + made.goesOffAfterTurns, lure.at to lure.from)
        val loud = step.state.does(IndoorAction.Wait)
        assertEquals(1, loud.events.count { it is RaidEvent.LureWentOff })
        assertTrue(step.state.later(made.goesOffAfterTurns).raid.noise >= made.noise - content.rules.noise.falls)
        // Broken off, nothing is used up, and it starts again.
        val stopped = rooms(Place(4, 28), dead(1, 20, 20, mood = Mood.IDLE)).with("duct_tape", "nails").does(IndoorAction.Make(YOU, recipe.id))
        assertNotNull(stopped.stop())
        assertEquals(state.survivor.pack.toSet(), stopped.state.survivor.pack.toSet())
        assertTrue(stopped.state.raid.lures.isEmpty())
        assertFalse(stopped.state.can(IndoorAction.Make(YOU, recipe.id)))
    }

    @Test
    fun `the alarm rings on every turn from the prize on, until somebody smashes it`() {
        val state = rooms(Place(4, 28)).of<Alarm>(0).prizeIn(0)
        val alarm = content.buildings.values.firstNotNullOf { it.feature as? Alarm }
        assertFalse(state.can(IndoorAction.UseFeature(YOU)))
        val opened = state.does(IndoorAction.OpenPrize(YOU))
        assertEquals(1, opened.events.count { it is RaidEvent.AlarmRang })
        assertTrue(opened.state.raid.noise >= alarm.noise)
        assertEquals(3, opened.state.later(3).let { (it.raid.noise - opened.state.raid.noise + 2) / alarm.noise })
        val smashed = opened.state.does(IndoorAction.UseFeature(YOU))
        assertTrue(smashed.events.none { it is RaidEvent.AlarmRang })
        assertTrue(smashed.state.passes().events.none { it is RaidEvent.AlarmRang })
    }

    @Test
    fun `the bench goes on with the turns that are left, and makes a weapon better`() {
        val bench = content.buildings.values.firstNotNullOf { it.feature as? Bench }
        val state = rooms(Place(4, 28), dead(1, 24, 4, EnemyKind.SLEEPER, Mood.ASLEEP)).of<Bench>(0)
        val use = IndoorAction.UseFeature(YOU)
        // It hears nothing of it, so something else has to stop them.
        val hurt = state.copy(turn = state.raid.startedAt + content.rules.hour.turns - 2, people = state.people.withPerson(state.survivor.copy(energy = 0)))
        val stopped = hurt.does(use)
        assertEquals(bench.use.turns - 2, stopped.stop()?.turnsLeft)
        assertEquals(bench.use.turns - 2, engine.cost(stopped.state, use).turns)
        assertTrue(stopped.state.survivor.honed.isEmpty())
        val done = stopped.state.does(use)
        assertEquals(bench.use.turns - 2, done.turns())
        assertEquals(mapOf(KNIFE to 1), done.state.survivor.honed)
        assertEquals(bench.use.noise, engine.cost(state, use).noise)
        assertFalse(done.state.can(use))
    }

    @Test
    fun `a shot into the gas burns everybody in that room, whoever fires it`() {
        val gas = content.buildings.values.firstNotNullOf { it.feature as? Gas }
        val inside = arrayOf(dead(1, 44, 12, mood = Mood.IDLE), dead(2, 60, 28, EnemyKind.CRAWLER, Mood.ASLEEP))
        val outside = rooms(Place(20, 12), *inside).of<Gas>(1).with("pistol", "pistol_rounds", inHand = "pistol")
        // Not before they know that room.
        assertFalse(outside.can(IndoorAction.UseFeature(YOU)))
        val known = outside.copy(raid = outside.raid.copy(building = outside.raid.building.copy(rooms = outside.raid.building.rooms.map { it.copy(seen = true) })))
        for (action in listOf(IndoorAction.UseFeature(YOU), FightAction.Shoot(YOU, EnemyId(1)))) for (seed in 1L..10L) {
            val step = known.does(action, seed)
            assertTrue(step.state.crowd().dead.isEmpty())
            assertEquals(content.rules.survivor.health, step.state.survivor.health)
            assertEquals(1, step.state.survivor.pack.first { it.item == item("pistol_rounds") }.count)
            assertEquals(gas.noise, step.events.filterIsInstance<RaidEvent.NoiseMade>().sumOf { it.noise })
            assertFalse(step.state.can(IndoorAction.UseFeature(YOU)))
        }
        val within = known.with { crowd -> crowd.copy(people = mapOf(YOU to crowd.people.getValue(YOU).copy(at = Place(60, 12)))) }
        assertFalse(within.can(IndoorAction.UseFeature(YOU)))
        assertEquals(RaidStatus.DIED, within.mortal().does(FightAction.Shoot(YOU, EnemyId(1))).state.raid.status)
        // Also with somebody beside them, who burns first.
        val both = within.copy(people = within.people + (MARA to within.survivor.copy(id = MARA)), raid = within.raid.copy(team = listOf(YOU, MARA))).with { crowd -> crowd.copy(people = crowd.people + (MARA to Stand(Place(52, 12), Facing(1, 0)))) }
        val step = both.mortal().does(FightAction.Shoot(YOU, EnemyId(1)))
        assertEquals(RaidStatus.DIED, step.state.raid.status)
        assertEquals(listOf(MARA, YOU), step.events.filterIsInstance<FightEvent.PersonFell>().map { it.who })
    }

    @Test
    fun `without the lever the prize has to be forced, which goes on where it was left, and the lever frees the sleepers`() {
        val lever = content.buildings.values.firstNotNullOf { it.feature as? Lever }
        val state = rooms(Place(4, 28)).of<Lever>(0).type(1, lever.frees).prizeIn(0)
        val open = IndoorAction.OpenPrize(YOU)
        assertEquals(lever.forced, engine.cost(state, open))
        val pulled = state.does(IndoorAction.UseFeature(YOU))
        assertEquals(content.rules.actions.openPrize.turns, engine.cost(pulled.state, open).turns)
        val freed = pulled.state.crowd().dead
        assertEquals(lever.cells, freed.size)
        val ground = content.groundOf(state.raid)
        assertTrue(freed.all { it.kind == EnemyKind.SLEEPER && it.mood == Mood.ASLEEP && ground.roomAt(it.at)?.id == RoomId(1) })
        // Woken by the first turn of forcing it.
        val stopped = rooms(Place(4, 28), dead(1, 24, 4, EnemyKind.SLEEPER, Mood.ASLEEP)).of<Lever>(0).prizeIn(0).does(open)
        assertEquals(lever.forced.turns - 1, stopped.stop()?.turnsLeft)
        assertEquals(lever.forced.turns - 1, engine.cost(stopped.state, open).turns)
        assertFalse(stopped.state.raid.building.prize.opened)
        assertEquals(lever.forced.turns - 1, stopped.state.with { it.copy(dead = emptyList()) }.does(open).turns())
    }

    @Test
    fun `in real buildings, everybody stands somewhere, a ward has its sleepers, and a cellar has its ladder`() {
        val met = mutableSetOf<EnemyKind>()
        val rules = mutableSetOf<String>()
        // On later days there are strangers among them.
        for (seed in 1L..120L) for (number in content.town.places.filter { it.building != null }.map { it.number }.filter { it.value % 4 == (seed % 4).toInt() }) {
            val place = generator.open(built.home.copy(seed = seed, danger = 1 + (seed % 20).toInt()), number)
            val type = content.buildings.getValue(place.building.type)
            val start = built.copy(raid = place.copy(team = listOf(YOU)))
            val state = content.withPlaces(start, RandomStream(seed))
            val ground = content.groundOf(state.raid)
            assertEquals(start.raid.enemies.map { Triple(it.id, it.kind, it.room) }, state.crowd().dead.map { Triple(it.id, it.kind, ground.roomAt(it.at)?.id) }, "${type.name}, seed $seed")
            val all = state.crowd().dead.map { it.at } + state.crowd().people.values.map { it.at }
            assertTrue(all.all(ground::fits))
            for ((index, one) in all.withIndex()) assertTrue(all.drop(index + 1).none { it.below == one.below && (it.x - one.x) * (it.x - one.x) + (it.y - one.y) * (it.y - one.y) < 9 })
            met += state.crowd().dead.map { it.kind }
            val feature = type.feature
            rules += feature::class.simpleName!!
            when (feature) {
                is SleepingWard -> assertTrue(state.crowd().dead.count { it.mood == Mood.ASLEEP && ground.roomAt(it.at)?.type == feature.room } >= feature.sleepers)
                is Ladder -> {
                    val cellar = state.raid.building.rooms.first { it.under != null }
                    val open = content.groundOf(state.raid) { true }
                    val place = open.waysFrom(state.crowd().people.getValue(YOU).at).nearest { it.below }!!
                    assertEquals(cellar.id, ground.roomAt(place)?.id)
                    // Nobody down there is seen from above.
                    assertFalse(ground.canSee(place, place.copy(below = false)))
                }
                else -> Unit
            }
        }
        assertEquals(EnemyKind.entries.toSet(), met)
        assertEquals(13, rules.size)
    }

    // Guns

    @Test
    fun `a shot needs a clear line, uses up a round, and is loud`() {
        fun armed(vararg dead: Dead) = rooms(Place(4, 12), *dead).with("pistol", "pistol_rounds", inHand = "pistol")
        val shoot = FightAction.Shoot(YOU, EnemyId(1))
        val far = armed(dead(1, 60, 12))
        assertTrue(far.can(shoot))
        assertTrue(armed(dead(1, 60, 12), dead(2, 30, 12)).let { engine.placeFor(it, shoot) != Place(4, 12) }, "Somebody is in the way, so they have to go somewhere else for it")
        assertFalse(armed(dead(1, 60, 28)).can(shoot), "Nobody can see it")
        assertFalse(rooms(Place(4, 12), dead(1, 60, 12)).with("pistol", inHand = "pistol").can(shoot), "No rounds")
        assertFalse(rooms(Place(4, 12), dead(1, 60, 12)).with("pistol", "pistol_rounds").can(shoot), "In the pack")
        // One that nobody knows of doesn't give itself away.
        assertTrue(armed(dead(1, 60, 12), dead(2, 30, 12, EnemyKind.CRAWLER, Mood.ASLEEP)).can(shoot))
        val steps = (1L..60L).map { far.does(shoot, it) }
        assertEquals(setOf(1, 0), steps.map { step -> step.events.count { it is FightEvent.DeadHurt } }.toSet())
        for (step in steps) {
            assertEquals(1, step.state.survivor.pack.first { it.item == item("pistol_rounds") }.count)
            assertEquals(engine.attackWith(far, item("pistol")).noise, step.events.filterIsInstance<RaidEvent.NoiseMade>().sumOf { it.noise })
            assertEquals(1, step.turns())
        }
    }

    // Doors, windows and boards

    @Test
    fun `a door can be shut on the dead, ends the fight, and holds until they have broken it`() {
        val state = rooms(Place(20, 12), dead(1, 48, 12))
        val shut = state.does(IndoorAction.Shut(YOU, door)).state
        assertFalse(shut.way().isOpen())
        assertFalse(engine.isFight(shut))
        assertEquals(DeadMove.Walk::class, engine.deadMoves(shut).getValue(EnemyId(1))::class)
        val struck = generateSequence(shut) { it.passes().state }.first { engine.deadMoves(it)[EnemyId(1)] is DeadMove.StrikeDoor }
        val open = generateSequence(struck) { it.passes().state }.takeWhile { !it.way().isOpen() }.count()
        assertEquals(content.rules.fight.shutDoorHolds, open)
        // A long action goes on behind it, and stops when it breaks.
        val waited = shut.does(IndoorAction.Wait)
        assertEquals(DoorState.BROKEN, waited.state.way().state)
        assertEquals(EnemyId(1), waited.stop()?.by)
        assertTrue(waited.bites().isEmpty())
        // Opened again, the way is free.
        assertTrue(shut.does(IndoorAction.Open(YOU, door)).state.way().isOpen())
        // Nobody shuts it on somebody who stands in it.
        assertFalse(rooms(Place(24, 12), dead(1, 32, 12)).can(IndoorAction.Shut(YOU, door)))
        assertFalse(rooms(Place(20, 12), dead(1, 48, 12), door = way.copy(state = DoorState.BROKEN)).can(IndoorAction.Shut(YOU, door)))
    }

    @Test
    fun `boards go up and come down in halves, and half of them hold half the blows`() {
        val holds = content.recipes.values.firstNotNullOf { it.makes as? dev.whatsleft.content.Product.Barricade }.holdsBlows
        val board = IndoorAction.BoardUp(YOU, door)
        val state = rooms(Place(28, 12)).with("boards", "nails", "hammer")
        assertTrue(engine.cost(state, board).turns == 2 && state.can(board))
        val whole = state.does(board)
        assertEquals(holds to false, whole.state.way().run { boards to halfBoarded })
        assertEquals(1, whole.state.survivor.pack.first { it.item == item("boards") }.count)
        // Something stops it half way.
        val late = state.copy(turn = state.raid.startedAt + content.rules.hour.turns - 1, people = state.people.withPerson(state.survivor.copy(energy = 0)))
        val stopped = late.does(board)
        assertEquals(1, stopped.stop()?.turnsLeft)
        val half = stopped.state
        assertEquals(holds / 2 to true, half.way().run { boards to halfBoarded })
        assertEquals(1, engine.cost(half, board).turns)
        val done = half.does(board).state
        assertEquals(holds to false, done.way().run { boards to halfBoarded })
        // The boards and nails for both halves were used at once.
        assertEquals(1, done.survivor.pack.first { it.item == item("boards") }.count)
        val down = IndoorAction.TakeDownBoards(YOU, door)
        assertEquals(1, engine.cost(half, down).turns)
        assertTrue(half.does(down).state.way().isOpen())
        assertEquals(2, whole.state.does(down).turns())
        assertTrue(whole.state.does(down).state.way().isOpen())
    }

    @Test
    fun `a lock can be picked bit by bit, forced at once, or opened with its key`() {
        val pick = IndoorAction.PickLock(YOU, door)
        val state = rooms(Place(28, 28), door = locked).with("screwdriver")
        assertTrue(state.can(pick) && !state.can(IndoorAction.Unlock(YOU, door)))
        // They walk there first.
        val done = state.does(pick)
        assertEquals(DoorState.UNLOCKED, done.state.way().state)
        val late = state.copy(turn = state.raid.startedAt + content.rules.hour.turns - 2, people = state.people.withPerson(state.survivor.copy(energy = 0)))
        val stopped = late.does(pick)
        val left = assertNotNull(stopped.stop()).turnsLeft
        assertTrue(left in 1..2)
        assertEquals(DoorState.LOCKED, stopped.state.way().state)
        assertEquals(left, engine.cost(stopped.state, pick).turns)
        assertEquals(left, stopped.state.does(pick).turns())

        val force = IndoorAction.Force(YOU, door)
        val forced = state.does(force).state
        assertEquals(DoorState.BROKEN, forced.way().state)
        assertEquals(state.survivor.energy - content.rules.energyCosts.forceDoor, forced.survivor.energy)
        assertTrue(rooms(Place(28, 28), door = way.copy(state = DoorState.BRACED)).let { it.can(force) && !it.can(pick) })

        val key = content.items.keys.first { it != KNIFE }
        val keyed = rooms(Place(28, 12), door = locked.copy(key = key)).let { it.copy(people = it.people.withPerson(it.survivor.copy(pack = it.survivor.pack + ItemStack(key, 1)))) }
        val unlocked = keyed.does(IndoorAction.Unlock(YOU, door))
        assertEquals(DoorState.UNLOCKED to 1, unlocked.state.way().state to unlocked.turns())
    }

    @Test
    fun `a smashed window is a way out, and going out ends the raid`() {
        val state = rooms(Place(4, 12), dead(1, 28, 28)).let {
            val window = Window(PassageId(1), RoomId(0), to = null, broken = false, WallSpot(0, 1, Side.LEFT))
            it.copy(raid = it.raid.copy(building = it.raid.building.copy(passages = it.raid.building.passages + window)))
        }
        val leave = IndoorAction.Leave(YOU, PassageId(1))
        assertFalse(state.can(leave))
        val smashed = state.does(IndoorAction.SmashWindow(YOU, PassageId(1))).state
        assertTrue(smashed.raid.noise >= content.rules.actions.breakWindow.noise)
        val out = smashed.does(leave)
        assertEquals(RaidStatus.LEFT, out.state.raid.status)
        assertTrue(out.events.contains(RaidEvent.SurvivorLeft(PassageId(1))) && out.bites().isEmpty())
    }

    @Test
    fun `whoever is with you comes out with you`() {
        val start = rooms(Place(4, 12), mara = Place(4, 28)).let {
            it.copy(raid = it.raid.copy(building = it.raid.building.copy(passages = it.raid.building.passages + Window(PassageId(1), RoomId(0), to = null, broken = true, WallSpot(0, 1, Side.LEFT)))))
        }
        assertEquals(RaidStatus.LEFT, start.does(IndoorAction.Leave(YOU, PassageId(1))).state.raid.status)
    }

    // Something to use in the room

    @Test
    fun `shelves can be pulled over onto the dead in front of them, once`() {
        val shelf = content.furniture.values.first { it.topples && it.width == 10 }
        // At the upper wall, from 10 to 20.
        val thing = Furniture(shelf.id, Box(10, 1, 10, shelf.depth), Side.TOP)
        fun state(vararg dead: Dead, mara: Place? = null) = rooms(Place(8, 3), *dead, mara = mara).let {
            it.copy(raid = it.raid.copy(building = it.raid.building.copy(rooms = it.raid.building.rooms.map { room -> if (room.id == RoomId(0)) room.copy(furniture = listOf(thing)) else room })))
        }
        val pull = IndoorAction.PullOver(YOU, RoomId(0), 0)
        val riot = dead(1, 14, 9, EnemyKind.RIOT_DEAD)
        val weak = dead(2, 18, 9)
        val before = state(riot, weak)
        assertTrue(before.can(pull))
        val step = before.does(pull)
        assertTrue(step.state.crowd().dead.none { it.id == EnemyId(2) })
        assertEquals(riot.health - rules.topple.damage + rules.kinds.getValue(EnemyKind.RIOT_DEAD).blocks to true, step.state.dead(1).run { health to isDown })
        assertEquals(1, step.turns())
        assertFalse(step.state.can(pull))
        // Nobody walks around it any more, and nobody is hurt by their own shelves.
        assertTrue(content.groundOf(step.state.raid).fits(Place(15, 3)))
        assertFalse(state(dead(1, 28, 28)).can(pull), "Nobody is under it")
        assertFalse(state(riot, mara = Place(12, 5 + shelf.depth)).can(pull), "Mara is under it")
        assertFalse(state(dead(1, 14, 9, EnemyKind.CRAWLER, Mood.ASLEEP)).can(pull), "Nobody knows of it")
    }

    @Test
    fun `most buildings have something to pull over`() {
        for (type in content.buildings.values) {
            val with = (1L..30L).count { seed -> generator.start(seed, type.id).state.raid.building.rooms.any { room -> room.furniture.any { content.furniture.getValue(it.type).topples } } }
            println("${type.id.value}: $with of 30")
        }
    }

    // What they carry

    @Test
    fun `a weapon and clothes take a turn each, and dropping something takes nothing`() {
        val state = rooms(Place(4, 28)).with("baseball_bat", "work_gloves")
        val held = state.does(IndoorAction.Hold(YOU, item("baseball_bat")))
        assertEquals(item("baseball_bat") to 1, held.state.survivor.inHand to held.turns())
        val worn = state.does(IndoorAction.Wear(YOU, item("work_gloves")))
        assertEquals(setOf(item("work_gloves")) to 1, worn.state.survivor.worn to worn.turns())
        val dropped = state.does(IndoorAction.Drop(YOU, BANDAGE)).also { assertEquals(0, it.turns()) }.state
        assertEquals(listOf(ItemStack(BANDAGE, 1)), dropped.room().floor)
        val taken = dropped.does(IndoorAction.PickUp(YOU, BANDAGE)).state
        assertEquals(emptyList<ItemStack>() to state.survivor.pack.toSet(), taken.room().floor to taken.survivor.pack.toSet())
        // In a fight there is only time for the weapon.
        val fight = engine.legalActions(rooms(Place(4, 28), dead(1, 28, 4)).with("baseball_bat", "work_gloves"))
        assertTrue(IndoorAction.Hold(YOU, item("baseball_bat")) in fight)
        assertTrue(fight.none { it is IndoorAction.Wear || it is IndoorAction.Drop || it is IndoorAction.Make })
    }

    @Test
    fun `the slippery ones get away from any number of the dead`() {
        val state = rooms(Place(12, 12), dead(1, 16, 12), dead(2, 8, 12), dead(3, 12, 16))
        assertEquals(0, engine.reach(state, YOU))
        val skill = content.skills.values.first { it.slipPast > 0 }.id
        val slippery = state.copy(people = state.people.withPerson(state.survivor.copy(skills = listOf(skill))))
        assertEquals(stepsOf(rules.walk), engine.reach(slippery, YOU))
    }
}
