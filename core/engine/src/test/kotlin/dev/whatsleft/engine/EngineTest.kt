package dev.whatsleft.engine

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.loadContent
import dev.whatsleft.model.*
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * The test building. Room 4 is three rooms from the entry.
 *
 *     street =0= [0 entry] =1= [1 hall] =2 locked= [2 office] =3 braced= [4 store] =5 window= street
 *                                  |=4= [3 kitchen]
 */
class EngineTest {
    private val content = loadContent()
    private val rules = content.rules
    private val engine = Engine(content)

    private val officeKey = ItemTypeId("item.office_key")
    private val beans = ItemTypeId("item.canned_beans")
    private val jug = ItemTypeId("item.water_jug")

    private val frontDoor = PassageId(0)
    private val hallDoor = PassageId(1)
    private val lockedDoor = PassageId(2)
    private val bracedDoor = PassageId(3)
    private val window = PassageId(5)

    /** The rules do not care where a door sits in its wall. */
    private val spot = WallSpot(0, 0, Side.TOP)

    private fun start(
        room: Int = 0,
        noise: Int = 0,
        turn: Int = 0,
        stamina: Int = 10,
        pack: List<ItemStack> = emptyList(),
        loot: List<ItemStack> = emptyList(),
        enemies: List<Enemy> = emptyList(),
    ) = GameState(
        turn = turn,
        survivor = Survivor(SurvivorId(1), "Mara", health = 10, stamina = stamina, pack = pack),
        raid = Raid(
            building = Building(
                BuildingId(1),
                BuildingTypeId("building.house"),
                rooms = listOf("entry_hall", "living_room", "office", "kitchen", "storeroom").mapIndexed { i, type ->
                    Room(RoomId(i), RoomTypeId("room.$type"), seen = i == room, SearchState.UNTOUCHED, loot, Area(i, 0, 1, 1))
                },
                passages = listOf(
                    Door(frontDoor, RoomId(0), null, DoorState.UNLOCKED, key = null, spot),
                    Door(hallDoor, RoomId(0), RoomId(1), DoorState.UNLOCKED, key = null, spot),
                    Door(lockedDoor, RoomId(1), RoomId(2), DoorState.LOCKED, key = officeKey, spot),
                    Door(bracedDoor, RoomId(2), RoomId(4), DoorState.BRACED, key = null, spot),
                    Door(PassageId(4), RoomId(1), RoomId(3), DoorState.UNLOCKED, key = null, spot),
                    Window(window, RoomId(4), null, broken = false, spot),
                ),
                frontDoor = frontDoor,
            ),
            room = RoomId(room),
            noise = noise,
            enemies = enemies,
            arrivals = emptyList(),
            status = RaidStatus.ACTIVE,
        ),
    )

    private fun GameState.after(action: GameAction, seed: Long = 1) =
        engine.reduce(this, action, RandomStreams.fromSeed(seed))

    private fun sleeper(id: Int, room: Int) =
        Enemy(EnemyId(id), EnemyKind.SLEEPER, RoomId(room), health = 3, awake = false)

    private inline fun <reified T : GameEvent> Step.all(): List<T> = events.filterIsInstance<T>()

    private fun Step.thresholds() = all<GameEvent.NoiseThresholdCrossed>().map { it.threshold }

    @Test
    fun `each action costs the turns and noise in the content`() {
        val key = listOf(ItemStack(officeKey, 1))
        val actions = rules.actions
        val expected = listOf(
            Triple(0, GameAction.Move(hallDoor, Pace.SNEAK), actions.sneak),
            Triple(0, GameAction.Move(hallDoor, Pace.WALK), actions.walk),
            Triple(0, GameAction.Search(SearchCare.CAREFUL), actions.searchCarefully.let { ActionCost(it.turns, it.noise) }),
            Triple(0, GameAction.Search(SearchCare.FAST), actions.searchFast.let { ActionCost(it.turns, it.noise) }),
            Triple(1, GameAction.UnlockDoor(lockedDoor), actions.unlockDoor),
            Triple(1, GameAction.ForceDoor(lockedDoor), actions.forceDoor),
            Triple(4, GameAction.BreakWindow(window), actions.breakWindow),
            Triple(0, GameAction.Leave(frontDoor), actions.leave),
        )
        for ((room, action, cost) in expected) {
            val after = start(room, pack = key).after(action).state
            assertEquals(cost, ActionCost(after.turn, after.raid.noise), "$action")
        }
    }

    @Test
    fun `moving works both ways and shows a room once`() {
        val there = start().after(GameAction.Move(hallDoor, Pace.WALK))
        assertEquals(RoomId(1), there.state.raid.room)
        assertEquals(listOf(GameEvent.RoomSeen(RoomId(1))), there.all<GameEvent.RoomSeen>())
        assertEquals(listOf(true, true, false, false, false), there.state.raid.building.rooms.map { it.seen })

        val back = there.state.after(GameAction.Move(hallDoor, Pace.SNEAK))
        assertEquals(RoomId(0), back.state.raid.room)
        assertEquals(emptyList(), back.all<GameEvent.RoomSeen>())
    }

    @Test
    fun `a locked door needs its key or force`() {
        val through = GameAction.Move(lockedDoor, Pace.WALK)
        val noKey = start(room = 1)
        assertTrue(through !in engine.legalActions(noKey))
        assertTrue(GameAction.UnlockDoor(lockedDoor) !in engine.legalActions(noKey))

        val unlocked = start(room = 1, pack = listOf(ItemStack(officeKey, 1))).after(GameAction.UnlockDoor(lockedDoor))
        assertEquals(listOf(GameEvent.DoorChanged(lockedDoor, DoorState.UNLOCKED)), unlocked.all<GameEvent.DoorChanged>())
        assertEquals(RoomId(2), unlocked.state.after(through).state.raid.room)

        val forced = noKey.after(GameAction.ForceDoor(lockedDoor)).state
        assertEquals(10 - rules.staminaCosts.forceDoor, forced.survivor.stamina)
        assertEquals(RoomId(2), forced.after(through).state.raid.room)
    }

    @Test
    fun `a braced door can only be forced, and only with the stamina for it`() {
        val doorActions = { state: GameState ->
            engine.legalActions(state).filter { it == GameAction.ForceDoor(bracedDoor) || it == GameAction.UnlockDoor(bracedDoor) }
        }
        assertEquals(listOf<GameAction>(GameAction.ForceDoor(bracedDoor)), doorActions(start(room = 2)))
        assertEquals(emptyList(), doorActions(start(room = 2, stamina = rules.staminaCosts.forceDoor - 1)))
    }

    @Test
    fun `a window is a way out once broken, and leaving ends the raid`() {
        val state = start(room = 4)
        assertTrue(GameAction.Leave(window) !in engine.legalActions(state))
        val left = state.after(GameAction.BreakWindow(window)).state.after(GameAction.Leave(window))
        assertEquals(RaidStatus.LEFT, left.state.raid.status)
        assertEquals(listOf(GameEvent.SurvivorLeft(window)), left.all<GameEvent.SurvivorLeft>())
        assertEquals(emptyList(), engine.legalActions(left.state))
    }

    @Test
    fun `an action that is not legal is refused and draws nothing`() {
        val random = RandomStreams.fromSeed(1)
        val before = random.positions()
        for (action in listOf(GameAction.Move(bracedDoor, Pace.WALK), GameAction.Leave(window), GameAction.Strike(EnemyId(1)))) {
            assertFailsWith<IllegalArgumentException> { engine.reduce(start(), action, random) }
        }
        assertEquals(before, random.positions())
    }

    @Test
    fun `a careful search finds everything and a fast one finds half`() {
        val state = start(loot = listOf(ItemStack(beans, 10)))
        val careful = state.after(GameAction.Search(SearchCare.CAREFUL))
        assertEquals(listOf(ItemStack(beans, 10)), careful.state.survivor.pack)
        assertEquals(emptyList(), careful.state.raid.room(RoomId(0)).loot)

        val found = (1L..1000L).sumOf { seed ->
            state.after(GameAction.Search(SearchCare.FAST), seed).state.survivor.pack.sumOf { it.count }
        }
        assertTrue(found in 4800..5200, "Found $found of 10000")
    }

    @Test
    fun `a careful search picks up what a fast one missed`() {
        val fast = start(loot = listOf(ItemStack(beans, 10))).after(GameAction.Search(SearchCare.FAST)).state
        val searches = engine.legalActions(fast).filterIsInstance<GameAction.Search>()
        assertEquals(listOf(GameAction.Search(SearchCare.CAREFUL)), searches)
        val careful = fast.after(searches.single()).state
        assertEquals(listOf(ItemStack(beans, 10)), careful.survivor.pack)
        assertTrue(engine.legalActions(careful).none { it is GameAction.Search })
    }

    @Test
    fun `what does not fit in the pack stays in the room`() {
        // 9 of 12 slots are taken, so one jug at 2 slots fits, then one tin.
        val after = start(
            pack = listOf(ItemStack(beans, 9)),
            loot = listOf(ItemStack(jug, 2), ItemStack(beans, 3)),
        ).after(GameAction.Search(SearchCare.CAREFUL))
        assertEquals(listOf(ItemStack(beans, 10), ItemStack(jug, 1)), after.state.survivor.pack)
        assertEquals(listOf(ItemStack(jug, 1), ItemStack(beans, 2)), after.state.raid.room(RoomId(0)).loot)
        assertEquals(listOf(ItemStack(jug, 1), ItemStack(beans, 2)), after.all<GameEvent.ItemLeftBehind>().map { it.left })
    }

    @Test
    fun `searching wakes a sleeper in the room and no other`() {
        val after = start(enemies = listOf(sleeper(1, room = 0), sleeper(2, room = 1)))
            .after(GameAction.Search(SearchCare.CAREFUL))
        assertEquals(listOf(true, false), after.state.raid.enemies.map { it.awake })
    }

    @Test
    fun `noise falls by one every two turns and stops at zero`() {
        // Sneaking takes 2 turns and makes 1 noise, so it holds steady. Walking falls every other time.
        assertEquals(20, start(noise = 20).after(GameAction.Move(hallDoor, Pace.SNEAK)).state.raid.noise)
        val once = start(noise = 20).after(GameAction.Move(hallDoor, Pace.WALK)).state
        assertEquals(23, once.raid.noise)
        assertEquals(25, once.after(GameAction.Move(hallDoor, Pace.WALK)).state.raid.noise)
        assertEquals(1, start(noise = 0).after(GameAction.Move(hallDoor, Pace.SNEAK)).state.raid.noise)
    }

    @Test
    fun `noise stops at its maximum`() =
        assertEquals(rules.noise.max, start(room = 1, noise = 95).after(GameAction.ForceDoor(lockedDoor)).state.raid.noise)

    @Test
    fun `at 30 sleepers within two rooms wake`() {
        // From the entry: room 3 is two rooms away, room 4 is three. Shut doors do not muffle noise.
        val shambler = Enemy(EnemyId(9), EnemyKind.SHAMBLER, RoomId(1), health = 3, awake = false)
        val state = start(noise = 22, enemies = listOf(sleeper(1, 3), sleeper(2, 2), sleeper(3, 4), shambler))
        val after = state.after(GameAction.Search(SearchCare.FAST))
        assertEquals(30, after.state.raid.noise)
        assertEquals(listOf(30), after.thresholds())
        assertEquals(listOf(EnemyId(1), EnemyId(2)), after.all<GameEvent.EnemyWoke>().map { it.enemy })
        assertEquals(listOf(true, true, false, false), after.state.raid.enemies.map { it.awake })
    }

    @Test
    fun `at 60 a group reaches the nearest entrance in 5 turns`() {
        fun groupFrom(room: Int, action: GameAction) = start(room, noise = 59, turn = 10).after(action)
        assertEquals(
            listOf(Arrival(ArrivalKind.GROUP, frontDoor, turn = 16)),
            groupFrom(1, GameAction.ForceDoor(lockedDoor)).state.raid.arrivals,
        )
        assertEquals(
            listOf(Arrival(ArrivalKind.GROUP, window, turn = 16)),
            groupFrom(2, GameAction.ForceDoor(bracedDoor)).state.raid.arrivals,
        )

        var step = groupFrom(1, GameAction.ForceDoor(lockedDoor))
        val reached = (12..17).associateWith {
            step = step.state.after(GameAction.Move(PassageId(4), Pace.WALK))
            step.all<GameEvent.ArrivalReached>().map { it.arrival.at }
        }
        assertEquals(mapOf(16 to listOf(frontDoor)), reached.filterValues { it.isNotEmpty() })
    }

    @Test
    fun `at 90 every exit is contested in 5 turns, once`() {
        val loud = start(room = 1, noise = 89).after(GameAction.ForceDoor(lockedDoor))
        assertEquals(listOf(90), loud.thresholds())
        val swarm = listOf(frontDoor, window).map { Arrival(ArrivalKind.SWARM, it, turn = 6) }
        assertEquals(swarm, loud.state.raid.arrivals)

        // The building is already swarmed, so a second crossing brings nobody new.
        val quieter = loud.state.copy(raid = loud.state.raid.copy(noise = 88, room = RoomId(2)))
        val again = quieter.after(GameAction.ForceDoor(bracedDoor))
        assertEquals(listOf(90), again.thresholds())
        assertEquals(swarm, again.state.raid.arrivals)
    }

    @Test
    fun `a threshold triggers once per crossing`() {
        val walk = GameAction.Move(hallDoor, Pace.WALK)
        val first = start(noise = 28).after(walk)
        assertEquals(31, first.state.raid.noise)
        assertEquals(listOf(30), first.thresholds())
        assertEquals(emptyList(), first.state.after(walk).thresholds())

        // Sneaking lets noise fall by 1 and adds 1. Holding at the threshold is not a new crossing.
        val holding = start(noise = 60).after(GameAction.Move(hallDoor, Pace.SNEAK))
        assertEquals(60, holding.state.raid.noise)
        assertEquals(emptyList(), holding.thresholds())

        val quietAgain = first.state.copy(raid = first.state.raid.copy(noise = 29))
        assertEquals(listOf(30), quietAgain.after(walk).thresholds())
    }

    @Test
    fun `replaying a saved action list gives an identical state`() {
        val loot = listOf(ItemStack(officeKey, 1), ItemStack(beans, 3), ItemStack(jug, 1))
        val kinds = mutableSetOf<Class<out GameAction>>()
        for (seed in 1L..200L) {
            val opening = Snapshot(start(loot = loot, enemies = listOf(sleeper(1, 2))), RandomStreams.fromSeed(seed).positions())
            val bot = Random(seed)
            val actions = mutableListOf<GameAction>()
            val played = play(opening) { state ->
                engine.legalActions(state).randomOrNull(bot).takeIf { actions.size < 60 }?.also { actions += it }
            }
            actions.mapTo(kinds) { it.javaClass }

            val savedOpening = GameJson.decodeFromString<Snapshot>(GameJson.encodeToString(opening))
            val saved = GameJson.decodeFromString<List<GameAction>>(GameJson.encodeToString<List<GameAction>>(actions)).iterator()
            val replayed = play(savedOpening) { if (saved.hasNext()) saved.next() else null }
            assertEquals(played, replayed, "Seed $seed")
        }
        assertEquals(6, kinds.size, "The bots only used $kinds")
    }

    /** Plays until [next] gives no action. Returns where it ended, and everything that happened. */
    private fun play(from: Snapshot, next: (GameState) -> GameAction?): Pair<Snapshot, List<GameEvent>> {
        val random = RandomStreams(from.random)
        val events = mutableListOf<GameEvent>()
        var state = from.state
        while (true) {
            val action = next(state) ?: return Snapshot(state, random.positions()) to events
            val step = engine.reduce(state, action, random)
            state = step.state
            events += step.events
        }
    }
}
