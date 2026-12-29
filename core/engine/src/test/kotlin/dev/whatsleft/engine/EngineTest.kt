package dev.whatsleft.engine

import dev.whatsleft.content.ActionCost
import dev.whatsleft.engine.combat.CombatAction
import dev.whatsleft.engine.combat.CombatEvent
import dev.whatsleft.engine.gear.GearAction
import dev.whatsleft.engine.gear.drop
import dev.whatsleft.engine.movement.isOpen
import dev.whatsleft.engine.raid.RaidAction
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.model.*
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class EngineTest : RaidTest() {
    private fun Step.thresholds() = all<RaidEvent.NoiseThresholdCrossed>().map { it.threshold }

    @Test
    fun `each action costs the turns and noise in the content`() {
        val key = listOf(ItemStack(officeKey, 1))
        val actions = rules.actions
        val expected = listOf(
            Triple(0, RaidAction.Move(hallDoor, Pace.SNEAK), actions.sneak),
            Triple(0, RaidAction.Move(hallDoor, Pace.WALK), actions.walk),
            Triple(0, RaidAction.Search(SearchCare.CAREFUL), actions.searchCarefully.let { ActionCost(it.turns, it.noise) }),
            Triple(0, RaidAction.Search(SearchCare.FAST), actions.searchFast.let { ActionCost(it.turns, it.noise) }),
            Triple(1, RaidAction.UnlockDoor(lockedDoor), actions.unlockDoor),
            Triple(1, RaidAction.ForceDoor(lockedDoor), actions.forceDoor),
            Triple(4, RaidAction.BreakWindow(window), actions.breakWindow),
            Triple(0, RaidAction.Leave(frontDoor), actions.leave),
        )
        for ((room, action, cost) in expected) {
            val after = start(room, pack = key).after(action).state
            assertEquals(cost, ActionCost(after.turn, after.raid.noise), "$action")
            assertEquals(cost, engine.cost(start(room, pack = key), action), "$action")
            assertEquals(Price(10 - after.survivor.energy, 0), engine.price(start(room, pack = key), action), "$action")
        }
    }

    @Test
    fun `every turn is marked, and what an action does at once comes before the first`() {
        val far = start(enemies = listOf(awake(1, room = 3)))
        val searched = far.after(RaidAction.Search(SearchCare.CAREFUL)).events
        assertEquals(listOf(1, 2, 3), searched.filterIsInstance<RaidEvent.TurnPassed>().map { it.turn })
        // A shambler moves on its second turn.
        val marks = searched.takeWhile { it !is CombatEvent.EnemyMoved }.filterIsInstance<RaidEvent.TurnPassed>()
        assertEquals(2, marks.last().turn)
        assertTrue(searched.indexOfFirst { it is RaidEvent.RoomSearched } < searched.indexOfFirst { it is RaidEvent.TurnPassed })
        val dropped = start(pack = listOf(ItemStack(officeKey, 1))).after(GearAction.DropItem(officeKey))
        assertEquals(emptyList(), dropped.all<RaidEvent.TurnPassed>())
    }

    @Test
    fun `whoever goes between rooms or comes in says through what`() {
        val moved = start().after(RaidAction.Move(hallDoor, Pace.WALK))
        assertEquals(listOf(hallDoor), moved.all<RaidEvent.SurvivorMoved>().map { it.through })
        val due = start().let { it.copy(raid = it.raid.copy(arrivals = listOf(Arrival(ArrivalKind.WANDERER, frontDoor, turn = 1)))) }
        assertEquals(listOf(frontDoor), due.after(RaidAction.Search(SearchCare.FAST)).all<CombatEvent.EnemyAppeared>().map { it.through })
    }

    @Test
    fun `moving works both ways and shows a room once`() {
        val there = start().after(RaidAction.Move(hallDoor, Pace.WALK))
        assertEquals(RoomId(1), there.state.raid.room)
        assertEquals(listOf(RaidEvent.RoomSeen(RoomId(1))), there.all<RaidEvent.RoomSeen>())
        assertEquals(listOf(true, true, false, false, false), there.state.raid.building.rooms.map { it.seen })

        val back = there.state.after(RaidAction.Move(hallDoor, Pace.SNEAK))
        assertEquals(RoomId(0), back.state.raid.room)
        assertEquals(emptyList(), back.all<RaidEvent.RoomSeen>())
    }

    @Test
    fun `a screwdriver opens a lock slowly and almost silently, and a key is still better`() {
        val unlock = RaidAction.UnlockDoor(lockedDoor)
        val screwdriver = ItemStack(ItemTypeId("item.screwdriver"), 1)
        val picking = start(room = 1, pack = listOf(screwdriver))
        assertEquals(rules.actions.pickLock, engine.cost(picking, unlock))
        assertEquals(listOf(RaidEvent.DoorChanged(lockedDoor, DoorState.UNLOCKED)), picking.after(unlock).all<RaidEvent.DoorChanged>())
        assertEquals(rules.actions.unlockDoor, engine.cost(start(room = 1, pack = listOf(screwdriver, ItemStack(officeKey, 1))), unlock))
    }

    @Test
    fun `a flashlight shows every room behind an open door, and nothing behind a shut one`() {
        val pack = listOf(ItemStack(ItemTypeId("item.flashlight"), 1))
        fun seen(state: GameState) = state.raid.building.rooms.filter { it.seen }.map { it.id.value }
        val dark = start().after(RaidAction.Move(hallDoor, Pace.WALK)).state
        val lit = start(pack = pack).after(RaidAction.Move(hallDoor, Pace.WALK)).state
        assertEquals(listOf(0, 1), seen(dark))
        val open = lit.raid.building.passages.filter { it.isOpen() }.mapNotNull { if (it.from.value == 1) it.to else it.from.takeIf { _ -> it.to?.value == 1 } }
        assertEquals((listOf(0, 1) + open.map { it.value }).distinct().sorted(), seen(lit))
        assertTrue(2 !in seen(lit))
        assertTrue(2 in seen(lit.after(RaidAction.ForceDoor(lockedDoor)).state))
    }

    @Test
    fun `a locked door needs its key or force`() {
        val through = RaidAction.Move(lockedDoor, Pace.WALK)
        val noKey = start(room = 1)
        assertTrue(through !in engine.legalActions(noKey))
        assertTrue(RaidAction.UnlockDoor(lockedDoor) !in engine.legalActions(noKey))

        val unlocked = start(room = 1, pack = listOf(ItemStack(officeKey, 1))).after(RaidAction.UnlockDoor(lockedDoor))
        assertEquals(listOf(RaidEvent.DoorChanged(lockedDoor, DoorState.UNLOCKED)), unlocked.all<RaidEvent.DoorChanged>())
        assertEquals(RoomId(2), unlocked.state.after(through).state.raid.room)

        val forced = noKey.after(RaidAction.ForceDoor(lockedDoor)).state
        assertEquals(10 - rules.energyCosts.forceDoor, forced.survivor.energy)
        assertEquals(RoomId(2), forced.after(through).state.raid.room)
    }

    @Test
    fun `a braced door can only be forced, and never with the last health`() {
        val doorActions = { state: GameState ->
            engine.legalActions(state).filter { it == RaidAction.ForceDoor(bracedDoor) || it == RaidAction.UnlockDoor(bracedDoor) }
        }
        assertEquals(listOf<GameAction>(RaidAction.ForceDoor(bracedDoor)), doorActions(start(room = 2)))
        assertEquals(emptyList(), doorActions(start(room = 2, energy = rules.energyCosts.forceDoor - 1, health = 1)))
    }

    @Test
    fun `a window is a way out once broken, and leaving ends the raid`() {
        val state = start(room = 4)
        assertTrue(RaidAction.Leave(window) !in engine.legalActions(state))
        val left = state.after(RaidAction.BreakWindow(window)).state.after(RaidAction.Leave(window))
        assertEquals(RaidStatus.LEFT, left.state.raid.status)
        assertEquals(listOf(RaidEvent.SurvivorLeft(window)), left.all<RaidEvent.SurvivorLeft>())
        assertEquals(true, left.state.isAtHome)
    }

    @Test
    fun `an action that is not legal is refused and draws nothing`() {
        val random = RandomStreams.fromSeed(1)
        val before = random.positions()
        for (action in listOf(RaidAction.Move(bracedDoor, Pace.WALK), RaidAction.Leave(window), CombatAction.Strike(EnemyId(1)))) {
            assertFailsWith<IllegalArgumentException> { engine.reduce(start(), action, random) }
        }
        assertEquals(before, random.positions())
    }

    @Test
    fun `a careful search finds everything and a fast one finds half`() {
        val state = start(loot = listOf(ItemStack(beans, 10)))
        val careful = state.after(RaidAction.Search(SearchCare.CAREFUL))
        assertEquals(listOf(ItemStack(beans, 10)), careful.state.survivor.pack)
        assertEquals(emptyList(), careful.state.raid.room(RoomId(0)).loot)

        val found = (1L..1000L).sumOf { seed ->
            state.after(RaidAction.Search(SearchCare.FAST), seed).state.survivor.pack.sumOf { it.count }
        }
        assertTrue(found in 4800..5200, "Found $found of 10000")
    }

    @Test
    fun `a careful search picks up what a fast one missed`() {
        val fast = start(loot = listOf(ItemStack(beans, 10))).after(RaidAction.Search(SearchCare.FAST)).state
        val searches = engine.legalActions(fast).filterIsInstance<RaidAction.Search>()
        assertEquals(listOf(RaidAction.Search(SearchCare.CAREFUL)), searches)
        val careful = fast.after(searches.single()).state
        assertEquals(listOf(ItemStack(beans, 10)), careful.survivor.pack)
        assertTrue(engine.legalActions(careful).none { it is RaidAction.Search })
    }

    @Test
    fun `what does not fit in the pack lies on the floor`() {
        // 9 of 12 slots are taken, so one jug at 2 slots fits, then one tin.
        val after = start(
            pack = listOf(ItemStack(beans, 9)),
            loot = listOf(ItemStack(jug, 2), ItemStack(beans, 3)),
        ).after(RaidAction.Search(SearchCare.CAREFUL))
        assertEquals(listOf(ItemStack(beans, 10), ItemStack(jug, 1)), after.state.survivor.pack)
        assertEquals(listOf(ItemStack(jug, 1), ItemStack(beans, 2)), after.state.raid.room(RoomId(0)).floor)
        assertEquals(emptyList(), after.state.raid.room(RoomId(0)).loot)
        assertEquals(listOf(ItemStack(jug, 1), ItemStack(beans, 2)), after.all<RaidEvent.ItemLeftBehind>().map { it.left })
    }

    @Test
    fun `using an item gives back what it says, up to the limit, and uses one up`() {
        val bandage = ItemTypeId("item.bandage")
        val pack = listOf(ItemStack(bandage, 2), ItemStack(beans, 1), ItemStack(officeKey, 1))
        val use = checkNotNull(content.items.getValue(bandage).use)
        val hurt = start(health = 10 - use.health - 1, pack = pack)
        val once = hurt.after(GearAction.UseItem(bandage))
        assertEquals(9, once.state.survivor.health)
        assertEquals(use.turns, once.state.turn)
        assertEquals(listOf(ItemStack(bandage, 1)) + pack.drop(1), once.state.survivor.pack)
        assertEquals(listOf(SharedEvent.SurvivorRestored(use.health, 0, SurvivorId(1))), once.all<SharedEvent.SurvivorRestored>())

        val twice = once.state.after(GearAction.UseItem(bandage))
        assertEquals(10, twice.state.survivor.health)
        assertEquals(pack.drop(1), twice.state.survivor.pack)
        assertEquals(listOf(SharedEvent.SurvivorRestored(1, 0, SurvivorId(1))), twice.all<SharedEvent.SurvivorRestored>())

        val fed = start(energy = 1, pack = pack).after(GearAction.UseItem(beans)).state.survivor
        assertEquals(1 + checkNotNull(content.items.getValue(beans).use).energy, fed.energy)
    }

    @Test
    fun `an item is only offered when it helps and nothing is in the way`() {
        val pack = listOf(ItemStack(ItemTypeId("item.bandage"), 1), ItemStack(beans, 1), ItemStack(officeKey, 1))
        fun uses(state: GameState) = engine.legalActions(state).filterIsInstance<GearAction.UseItem>().map { it.item }
        assertEquals(emptyList(), uses(start(pack = pack)))
        assertEquals(listOf(pack[0].item), uses(start(health = 5, pack = pack)))
        assertEquals(listOf(beans), uses(start(energy = 5, pack = pack)))

        assertEquals(emptyList(), uses(start(health = 5, pack = pack, enemies = listOf(awake(1, room = 0)))))
        val shoved = awake(1, room = 0).copy(staggered = true)
        assertEquals(listOf(pack[0].item), uses(start(health = 5, pack = pack, enemies = listOf(shoved))))
    }

    @Test
    fun `searching wakes a sleeper in the room and no other`() {
        val after = start(enemies = listOf(sleeper(1, room = 0), sleeper(2, room = 1)))
            .after(RaidAction.Search(SearchCare.CAREFUL))
        assertEquals(listOf(true, false), after.state.raid.enemies.map { it.awake })
    }

    @Test
    fun `noise falls by one every two turns and stops at zero`() {
        // Sneaking takes 3 turns and makes 1 noise, so from an even turn it holds steady. Walking falls every other time.
        assertEquals(20, start(noise = 20).after(RaidAction.Move(hallDoor, Pace.SNEAK)).state.raid.noise)
        val once = start(noise = 20).after(RaidAction.Move(hallDoor, Pace.WALK)).state
        assertEquals(23, once.raid.noise)
        assertEquals(25, once.after(RaidAction.Move(hallDoor, Pace.WALK)).state.raid.noise)
        assertEquals(1, start(noise = 0).after(RaidAction.Move(hallDoor, Pace.SNEAK)).state.raid.noise)
    }

    /** Every room was seen and searched. */
    private fun searched(noise: Int, turn: Int = 0, room: Int = 1, enemies: List<Enemy> = emptyList(), arrivals: List<Arrival> = emptyList(), lures: List<Lure> = emptyList()) =
        start(room, noise, turn, enemies = enemies, arrivals = arrivals, lures = lures).let { state ->
            state.copy(raid = state.raid.copy(building = state.raid.building.copy(rooms = state.raid.building.rooms.map { it.copy(seen = true, search = SearchState.SEARCHED_FAST) })))
        }

    @Test
    fun `lying low lasts until the hour strikes, and quietens the building much faster than waiting`() {
        val hour = rules.hour
        for (turn in 0..25) {
            val state = searched(noise = 90, turn = turn)
            val takes = hour.turns - turn % hour.turns
            val step = state.after(RaidAction.LieLow)
            assertEquals(turn + takes, step.state.turn)
            val falls = (turn + takes) / rules.noise.fallsEveryTurns - turn / rules.noise.fallsEveryTurns + takes * rules.noise.fallsLyingLow
            assertEquals(90 - falls, step.state.raid.noise)
            assertEquals(engine.noiseAhead(state, RaidAction.LieLow).to, step.state.raid.noise)
        }
        assertEquals(0, searched(noise = 2).after(RaidAction.LieLow).state.raid.noise)
    }

    @Test
    fun `lying low takes a searched room, and none of the dead awake where they can be seen`() {
        fun can(state: GameState) = RaidAction.LieLow in engine.legalActions(state)
        assertTrue(!can(start(1, noise = 40)), "The room was never searched")
        assertTrue(can(searched(noise = 0)), "It is quiet, but the hour still brings somebody")
        assertTrue(!can(searched(noise = 40, enemies = listOf(awake(1, room = 1)))))
        assertTrue(!can(searched(noise = 40, enemies = listOf(awake(1, room = 3)))))
        assertTrue(can(searched(noise = 40, enemies = listOf(sleeper(1, room = 3)))))
        // Nobody can know about one in a room that was never seen.
        val unseen = searched(noise = 0, enemies = listOf(awake(1, room = 3))).let { state ->
            state.copy(raid = state.raid.copy(building = state.raid.building.copy(rooms = state.raid.building.rooms.map { it.copy(seen = it.id != RoomId(3)) })))
        }
        assertTrue(can(unseen))
        val after = unseen.after(RaidAction.LieLow)
        assertEquals(emptyList(), after.all<CombatEvent.EnemyMoved>() + after.all<CombatEvent.SurvivorHurt>())
    }

    @Test
    fun `nobody walks in on one who lies low, whoever is on the way, as long as it is quiet by the hour`() {
        var hidden = 0
        var found = 0
        for (noise in 0..100) for (turn in 10..29) for (kind in ArrivalKind.entries) {
            val strikes = turn / 10 * 10 + 10
            val coming = listOf(Arrival(ArrivalKind.WANDERER, frontDoor, strikes), Arrival(kind, frontDoor, turn + 1))
            val state = searched(noise, turn, arrivals = coming)
            val step = state.after(RaidAction.LieLow)
            val cameIn = step.all<CombatEvent.EnemyAppeared>()
            assertEquals(engine.hides(state), step.state.turn == strikes && step.state.raid.noise < rules.hour.hidesUnder && cameIn.isEmpty(), "$noise noise on turn $turn, $kind")
            if (engine.hides(state)) {
                hidden++
                assertEquals(coming.toSet(), step.all<RaidEvent.ArrivalPassed>().map { it.arrival }.toSet())
            } else {
                found++
                assertTrue(cameIn.isNotEmpty())
            }
        }
        assertTrue(hidden > 100 && found > 100, "$hidden hidden, $found found")
    }

    @Test
    fun `one who is found stops lying low as soon as somebody stands in the room`() {
        val step = searched(noise = 90, turn = 10, room = 0, arrivals = listOf(Arrival(ArrivalKind.RUNNER, frontDoor, 12))).after(RaidAction.LieLow)
        assertEquals(12, step.state.turn)
        assertEquals(1, step.state.raid.enemies.size)
        assertEquals(90 - 1 - 2 * rules.noise.fallsLyingLow, step.state.raid.noise)
    }

    @Test
    fun `an alarm or a lure counts for whether lying low hides anybody`() {
        val lure = searched(noise = 25, lures = listOf(Lure(RoomId(3), noise = 50, from = 9, until = 12)))
        assertTrue(!engine.hides(lure))
        assertTrue(engine.hides(searched(noise = 25)))
    }

    @Test
    fun `noise stops at its maximum`() =
        assertEquals(rules.noise.max, start(room = 1, noise = 95).after(RaidAction.ForceDoor(lockedDoor)).state.raid.noise)

    @Test
    fun `at 30 sleepers within two rooms wake`() {
        // From the entry: room 3 is two rooms away, room 4 is three. Shut doors do not muffle noise.
        val shambler = Enemy(EnemyId(9), EnemyKind.SHAMBLER, RoomId(1), health = 3, awake = false, waits = 2, staggered = false)
        val state = start(noise = 22, enemies = listOf(sleeper(1, 3), sleeper(2, 2), sleeper(3, 4), shambler))
        val after = state.after(RaidAction.Search(SearchCare.FAST))
        assertEquals(30, after.state.raid.noise)
        assertEquals(listOf(30), after.thresholds())
        assertEquals(listOf(EnemyId(1), EnemyId(2)), after.all<CombatEvent.EnemyWoke>().map { it.enemy })
        assertEquals(listOf(true, true, false, false), after.state.raid.enemies.map { it.awake })
    }

    @Test
    fun `at 45 one runner reaches the nearest entrance in 5 turns`() {
        val heard = start(room = 1, noise = 30).after(RaidAction.ForceDoor(lockedDoor))
        assertEquals(listOf(45), heard.thresholds())
        assertEquals(listOf(Arrival(ArrivalKind.RUNNER, frontDoor, turn = 6)), heard.state.raid.arrivals)

        val due = start(room = 1).let { it.copy(raid = it.raid.copy(arrivals = listOf(Arrival(ArrivalKind.RUNNER, frontDoor, turn = 1)))) }
        val came = due.after(RaidAction.Move(PassageId(4), Pace.WALK)).all<CombatEvent.EnemyAppeared>()
        assertEquals(listOf(EnemyKind.RUNNER to RoomId(0)), came.map { it.kind to it.room })
    }

    @Test
    fun `at 70 a group reaches the nearest entrance in 5 turns`() {
        fun groupFrom(room: Int, action: GameAction) = start(room, noise = 55).after(action)
        assertEquals(
            listOf(Arrival(ArrivalKind.GROUP, frontDoor, turn = 6)),
            groupFrom(1, RaidAction.ForceDoor(lockedDoor)).state.raid.arrivals,
        )
        assertEquals(
            listOf(Arrival(ArrivalKind.GROUP, window, turn = 6)),
            groupFrom(2, RaidAction.ForceDoor(bracedDoor)).state.raid.arrivals,
        )

        var step = groupFrom(1, RaidAction.ForceDoor(lockedDoor))
        val reached = (2..7).associateWith {
            step = step.state.after(RaidAction.Move(PassageId(4), Pace.WALK))
            step.all<RaidEvent.ArrivalReached>().map { it.arrival.at }
        }
        assertEquals(mapOf(6 to listOf(frontDoor)), reached.filterValues { it.isNotEmpty() })
    }

    @Test
    fun `from the second hour on, the hour brings in one of the dead, and says so ahead`() {
        val hour = rules.hour
        val due = listOf(20, 30, 40)
        assertEquals(due.first(), hour.deadFrom * hour.turns)
        var state = start(room = 1)
        val expected = mutableListOf<Pair<Int, Arrival>>()
        val reached = mutableListOf<Int>()
        while (state.turn < due.last()) {
            val strikes = state.turn / hour.turns * hour.turns + hour.turns
            assertEquals(strikes, engine.nextHour(state))
            assertEquals(if (strikes in due) hour.dead else 0, engine.deadWithTheHour(state))
            val step = state.after(RaidAction.Move(PassageId(4), Pace.WALK))
            step.all<RaidEvent.ArrivalExpected>().forEach { expected += step.state.turn to it.arrival }
            step.all<RaidEvent.ArrivalReached>().forEach { _ -> reached += step.state.turn }
            assertEquals(step.all<RaidEvent.ArrivalReached>().size, step.all<CombatEvent.EnemyAppeared>().size)
            // Perfectly quiet, with the dead taken away as they come.
            state = step.state.copy(raid = step.state.raid.copy(enemies = emptyList(), noise = 0))
        }
        assertEquals(due, reached)
        assertEquals(due.map { it - hour.noticedTurnsAhead to Arrival(ArrivalKind.WANDERER, frontDoor, it) }, expected)
    }

    @Test
    fun `at 90 every exit is contested in 5 turns, once`() {
        val loud = start(room = 1, noise = 89).after(RaidAction.ForceDoor(lockedDoor))
        assertEquals(listOf(90), loud.thresholds())
        val swarm = listOf(frontDoor, window).map { Arrival(ArrivalKind.SWARM, it, turn = 6) }
        assertEquals(swarm, loud.state.raid.arrivals)

        // The building is already swarmed, so a second crossing brings nobody new.
        val quieter = loud.state.copy(raid = loud.state.raid.copy(noise = 88, room = RoomId(2)))
        val again = quieter.after(RaidAction.ForceDoor(bracedDoor))
        assertEquals(listOf(90), again.thresholds())
        assertEquals(swarm, again.state.raid.arrivals)
    }

    @Test
    fun `a threshold triggers once per crossing`() {
        val walk = RaidAction.Move(hallDoor, Pace.WALK)
        val first = start(noise = 28).after(walk)
        assertEquals(31, first.state.raid.noise)
        assertEquals(listOf(30), first.thresholds())
        assertEquals(emptyList(), first.state.after(walk).thresholds())

        // Sneaking lets noise fall by 1 and adds 1. Holding at the threshold is not a new crossing.
        val holding = start(noise = 60).after(RaidAction.Move(hallDoor, Pace.SNEAK))
        assertEquals(60, holding.state.raid.noise)
        assertEquals(emptyList(), holding.thresholds())

        val quietAgain = first.state.copy(raid = first.state.raid.copy(noise = 29))
        assertEquals(listOf(30), quietAgain.after(walk).thresholds())
    }

    @Test
    fun `replaying a saved action list gives an identical state`() {
        val loot = listOf(ItemStack(officeKey, 1), ItemStack(beans, 3), ItemStack(jug, 1))
        val gear = listOf("kitchen_knife", "leather_jacket", "hammer", "boards", "nails").map { ItemStack(ItemTypeId("item.$it"), 1) }
        val kinds = mutableSetOf<Class<out GameAction>>()
        for (seed in 1L..200L) {
            val enemies = listOf(sleeper(1, 2), awake(2, 3), awake(3, 4))
            val opening = Snapshot(
                start(room = (seed % 5).toInt(), pack = pistol + gear, loot = loot, enemies = enemies, places = listOf(building(2, "pharmacy"), building(3, "clinic", risky = true))),
                RandomStreams.fromSeed(seed).positions(),
            ).let { it.copy(state = it.state.withFeature("hardware_store", room = 1).let { state -> state.copy(home = state.home.copy(stash = state.home.stash + ItemStack(rules.home.scrap.item, 20))) }) }
            val bot = Random(seed)
            val actions = mutableListOf<GameAction>()
            val played = play(opening) { state ->
                engine.legalActions(state).randomOrNull(bot).takeIf { actions.size < 90 }?.also { actions += it }
            }
            actions.mapTo(kinds) { it.javaClass }

            val savedOpening = GameJson.decodeFromString<Snapshot>(GameJson.encodeToString(opening))
            val saved = GameJson.decodeFromString<List<GameAction>>(GameJson.encodeToString<List<GameAction>>(actions)).iterator()
            val replayed = play(savedOpening) { if (saved.hasNext()) saved.next() else null }
            assertEquals(played, replayed, "Seed $seed")
        }
        assertEquals<Set<Any>>(everyAction, kinds)
    }
}
