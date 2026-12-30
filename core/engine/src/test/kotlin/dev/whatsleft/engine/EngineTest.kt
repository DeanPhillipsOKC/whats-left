package dev.whatsleft.engine

import dev.whatsleft.content.ActionCost
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.gear.GearAction
import dev.whatsleft.engine.goal.GoalAction
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.indoors.IndoorEvent
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.model.*
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class EngineTest : RaidTest() {
    private val careful = IndoorAction.Search(you, SearchCare.CAREFUL)
    private val fast = IndoorAction.Search(you, SearchCare.FAST)
    private val force = IndoorAction.Force(you, lockedDoor)

    private fun Step.thresholds() = all<RaidEvent.NoiseThresholdCrossed>().map { it.threshold }

    /** Done with a whole turn of its own, so that nothing is still to come of it. */
    private fun GameState.afterTurn(action: GameAction) = after(action).let { if (it.state.turn > turn) it else it.state.after(IndoorAction.Wait).let { next -> Step(next.state, it.events + next.events) } }

    @Test
    fun `each action costs the turns and noise in the content`() {
        val key = listOf(ItemStack(officeKey, 1))
        val actions = rules.actions
        val expected = listOf(
            start() to careful to actions.searchCarefully.let { ActionCost(it.turns, it.noise) },
            start() to fast to actions.searchFast.let { ActionCost(it.turns, it.noise) },
            start(room = 1).at(lockedDoor) to force to actions.forceDoor,
            start(room = 4).at(window) to IndoorAction.SmashWindow(you, window) to actions.breakWindow,
        )
        for ((what, cost) in expected) {
            val (state, action) = what
            val after = state.after(action).state
            assertEquals(cost, ActionCost(after.turn, after.raid.noise), "$action")
            assertEquals(cost, engine.cost(state, action), "$action")
            assertEquals(Price(10 - after.survivor.energy, 0), engine.price(state, action), "$action")
        }
        // These take one of two actions, and no whole turn.
        for ((state, action, noise) in listOf(
            Triple(start(room = 1, pack = key).at(lockedDoor), IndoorAction.Unlock(you, lockedDoor), actions.unlockDoor.noise),
            Triple(start().at(hallDoor), IndoorAction.Shut(you, hallDoor), actions.openDoor.noise),
        )) {
            val after = state.after(action).state
            assertEquals(ActionCost(0, noise), engine.cost(state, action))
            assertEquals(listOf(0, rules.fight.actions - 1, noise), listOf(after.turn, after.crowd().people.getValue(you).actions, after.crowd().people.getValue(you).noise))
        }
    }

    /** A walk is heard on each of its turns, and a sneak never. */
    @Test
    fun `a walk costs a turn for every six steps, and a sneak one for every two`() {
        val state = start()
        val (from, to) = yourPlace(0) to theirPlace(0)
        val steps = (to.x - from.x) / POINTS_PER_STEP.toDouble()
        assertEquals(4.5, steps)
        // Four and a half take two actions of three steps, or five of one. Then one of the third turn is left.
        assertEquals(ActionCost(1, rules.fight.walkNoise), engine.cost(state, FightAction.Walk(you, to)))
        assertEquals(ActionCost(2, 0), engine.cost(state, FightAction.Walk(you, to, Pace.SNEAK)))
        for (pace in Pace.entries) {
            val walk = FightAction.Walk(you, to, pace)
            val after = state.after(walk).state
            assertEquals(to, after.crowd().people.getValue(you).at)
            assertEquals(engine.cost(state, walk), ActionCost(after.turn, after.raid.noise))
            assertEquals(engine.noiseAhead(state, walk).to, after.raid.noise)
        }
    }

    @Test
    fun `the noise that is shown ahead is the noise there is, when nothing gets in between`() {
        for (noise in listOf(0, 5, 21, 29, 44, 69, 89, 95)) for (turn in 0..3) {
            val states = listOf(start(noise = noise, turn = turn), start(room = 1, noise = noise, turn = turn).at(lockedDoor), start(noise = noise, turn = turn, lures = listOf(Lure(RoomId(3), 10, turn + 1, turn + 3))))
            for (state in states) for (action in engine.legalActions(state).filter { engine.cost(state, it).turns > 0 }) {
                val step = state.after(action)
                if (step.all<IndoorEvent.Stopped>().isNotEmpty()) continue
                val ahead = engine.noiseAhead(state, action)
                assertEquals(ahead.to to ahead.passes, step.state.raid.noise to step.thresholds().maxOrNull(), "$action on turn $turn with $noise noise")
            }
        }
    }

    @Test
    fun `every turn is marked`() {
        val searched = start().after(careful).events
        assertEquals(listOf(1, 2, 3), searched.filterIsInstance<RaidEvent.TurnPassed>().map { it.turn })
        val dropped = start(pack = listOf(ItemStack(officeKey, 1))).after(IndoorAction.Drop(you, officeKey))
        assertEquals(emptyList(), dropped.all<RaidEvent.TurnPassed>())
    }

    @Test
    fun `whoever comes in says through what`() {
        val due = start(arrivals = listOf(Arrival(ArrivalKind.WANDERER, frontDoor, turn = 1)))
        assertEquals(listOf(frontDoor), due.after(fast).all<IndoorEvent.DeadCameIn>().map { it.through })
    }

    @Test
    fun `a room is seen by going in, and only once`() {
        val there = start().at(hallDoor).walking(yourPlace(1))
        assertEquals(RoomId(1), there.state.raid.room)
        assertEquals(listOf(RaidEvent.RoomSeen(RoomId(1))), there.all<RaidEvent.RoomSeen>())
        assertEquals(listOf(true, true, false, false, false), there.state.raid.building.rooms.map { it.seen })
        val back = there.state.walking(yourPlace(0))
        assertEquals(RoomId(0), back.state.raid.room)
        assertEquals(emptyList(), back.all<RaidEvent.RoomSeen>())
    }

    @Test
    fun `a flashlight shows every room behind an open door, and nothing behind a shut one`() {
        val pack = listOf(ItemStack(ItemTypeId("item.flashlight"), 1))
        fun seen(state: GameState) = state.raid.building.rooms.filter { it.seen }.map { it.id.value }
        assertEquals(listOf(0, 1), seen(start().walking(yourPlace(1)).state))
        val lit = start(pack = pack).walking(yourPlace(1)).state
        assertEquals(listOf(0, 1, 3), seen(lit))
        assertEquals(listOf(0, 1, 2, 3), seen(lit.at(lockedDoor).after(force).state))
    }

    @Test
    fun `a locked door needs its key or force`() {
        val noKey = start(room = 1)
        assertTrue(yourPlace(2) !in engine.reach(noKey, you, Pace.WALK))
        assertTrue(IndoorAction.Unlock(you, lockedDoor) !in engine.legalActions(noKey))
        val unlocked = start(room = 1, pack = listOf(ItemStack(officeKey, 1))).after(IndoorAction.Unlock(you, lockedDoor))
        assertEquals(listOf(RaidEvent.DoorChanged(lockedDoor, DoorState.UNLOCKED)), unlocked.all<RaidEvent.DoorChanged>())
        assertEquals(RoomId(2), unlocked.state.walking(yourPlace(2)).state.raid.room)
        val forced = noKey.after(force).state
        assertEquals(10 - rules.energyCosts.forceDoor, forced.survivor.energy)
        assertEquals(RoomId(2), forced.walking(yourPlace(2)).state.raid.room)
    }

    @Test
    fun `a braced door can only be forced, and never with the last health`() {
        fun atDoor(state: GameState) = engine.legalActions(state).filter { it is IndoorAction.AtDoor && it.door == bracedDoor }
        assertEquals(listOf<GameAction>(IndoorAction.Force(you, bracedDoor)), atDoor(start(room = 2)))
        assertEquals(emptyList(), atDoor(start(room = 2, energy = rules.energyCosts.forceDoor - 1, health = 1)))
    }

    @Test
    fun `an action that is not legal is refused and draws nothing`() {
        val random = RandomStreams.fromSeed(1)
        val before = random.positions()
        for (action in listOf(FightAction.Walk(you, yourPlace(2)), IndoorAction.Leave(you, window), FightAction.Strike(you, EnemyId(1)), GearAction.UseItem(beans))) {
            assertFailsWith<IllegalArgumentException> { engine.reduce(start(), action, random) }
        }
        assertEquals(before, random.positions())
    }

    @Test
    fun `a careful search finds everything and a fast one finds half`() {
        val state = start(loot = listOf(ItemStack(beans, 10)))
        val all = state.after(careful)
        assertEquals(listOf(ItemStack(beans, 10)), all.state.survivor.pack)
        assertEquals(emptyList(), all.state.raid.room(RoomId(0)).loot)
        val found = (1L..1000L).sumOf { seed -> state.after(fast, seed).state.survivor.pack.sumOf { it.count } }
        assertTrue(found in 4800..5200, "Found $found of 10000")
    }

    @Test
    fun `a careful search picks up what a fast one missed`() {
        val quick = start(loot = listOf(ItemStack(beans, 10))).after(fast).state
        assertEquals(listOf(careful), engine.legalActions(quick).filterIsInstance<IndoorAction.Search>())
        val done = quick.after(careful).state
        assertEquals(listOf(ItemStack(beans, 10)), done.survivor.pack)
        assertTrue(engine.legalActions(done).none { it is IndoorAction.Search })
    }

    @Test
    fun `what does not fit in the pack lies on the floor`() {
        // 9 of 12 slots are taken, so there is room for one jug at 2 slots and one tin, or for three tins.
        val after = start(pack = listOf(ItemStack(beans, 9)), loot = listOf(ItemStack(jug, 2), ItemStack(beans, 3))).after(careful)
        val (pack, floor) = after.state.survivor.pack to after.state.raid.room(RoomId(0)).floor
        assertTrue(engine.slotsUsed(after.state) >= rules.pack.slots - 1)
        for ((item, count) in listOf(jug to 2, beans to 12)) assertEquals(count, (pack + floor).filter { it.item == item }.sumOf { it.count })
        assertEquals(emptyList(), after.state.raid.room(RoomId(0)).loot)
        assertEquals(floor.sumOf { it.count }, after.all<RaidEvent.ItemLeftBehind>().sumOf { it.left.count })
    }

    @Test
    fun `using an item gives back what it says, up to the limit, and uses one up`() {
        val bandage = ItemTypeId("item.bandage")
        val pack = listOf(ItemStack(bandage, 2), ItemStack(beans, 1), ItemStack(officeKey, 1))
        val use = checkNotNull(content.items.getValue(bandage).use)
        val once = start(health = 10 - use.health - 1, pack = pack).after(IndoorAction.Use(you, bandage))
        assertEquals(9, once.state.survivor.health)
        assertEquals(use.turns, once.state.turn)
        assertEquals(listOf(ItemStack(bandage, 1)) + pack.drop(1), once.state.survivor.pack)
        assertEquals(listOf(SharedEvent.SurvivorRestored(use.health, 0, you)), once.all<SharedEvent.SurvivorRestored>())
        val twice = once.state.after(IndoorAction.Use(you, bandage))
        assertEquals(10, twice.state.survivor.health)
        assertEquals(pack.drop(1), twice.state.survivor.pack)
        assertEquals(listOf(SharedEvent.SurvivorRestored(1, 0, you)), twice.all<SharedEvent.SurvivorRestored>())
        val fed = start(energy = 1, pack = pack).after(IndoorAction.Use(you, beans)).state.survivor
        assertEquals(1 + checkNotNull(content.items.getValue(beans).use).energy, fed.energy)
    }

    @Test
    fun `an item is only offered when it helps`() {
        val pack = listOf(ItemStack(ItemTypeId("item.bandage"), 1), ItemStack(beans, 1), ItemStack(officeKey, 1))
        fun uses(state: GameState) = engine.legalActions(state).filterIsInstance<IndoorAction.Use>().map { it.item }
        assertEquals(emptyList(), uses(start(pack = pack)))
        assertEquals(listOf(pack[0].item), uses(start(health = 5, pack = pack)))
        assertEquals(listOf(beans), uses(start(energy = 5, pack = pack)))
    }

    /** Every room was seen and searched. */
    private fun searched(noise: Int, turn: Int = 0, room: Int = 1, dead: List<Dead> = emptyList(), arrivals: List<Arrival> = emptyList(), lures: List<Lure> = emptyList()) =
        start(room, noise, turn, dead = dead, arrivals = arrivals, lures = lures).let { state ->
            state.copy(raid = state.raid.copy(building = state.raid.building.copy(rooms = state.raid.building.rooms.map { it.copy(seen = true, search = SearchState.SEARCHED_FAST) })))
        }

    @Test
    fun `lying low lasts until the hour strikes, and quietens the building much faster than waiting`() {
        val hour = rules.hour
        for (turn in 0..25) {
            val state = searched(noise = 90, turn = turn)
            val takes = hour.turns - turn % hour.turns
            // One who is found stops, and by the third hour somebody comes.
            val step = state.after(IndoorAction.LieLow)
            val falls = (turn + takes) / rules.noise.fallsEveryTurns - turn / rules.noise.fallsEveryTurns + takes * rules.noise.fallsLyingLow
            assertEquals(turn + takes, step.state.turn)
            assertEquals(90 - falls, step.state.raid.noise)
            assertEquals(engine.noiseAhead(state, IndoorAction.LieLow).to, step.state.raid.noise)
        }
        assertEquals(0, searched(noise = 2).after(IndoorAction.LieLow).state.raid.noise)
    }

    @Test
    fun `lying low takes a searched room, and none of the dead awake where they can be seen`() {
        fun can(state: GameState) = IndoorAction.LieLow in engine.legalActions(state)
        assertTrue(!can(start(1, noise = 40)), "The room was never searched")
        assertTrue(can(searched(noise = 0)), "It is quiet, but the hour still brings somebody")
        assertTrue(!can(searched(noise = 40, dead = listOf(dead(1, room = 1, mood = Mood.IDLE)))))
        assertTrue(can(searched(noise = 40, dead = listOf(sleeper(1, room = 1)))))
        // Nobody can know about one that nobody sees, and it doesn't find anybody who is hidden.
        val unseen = searched(noise = 0, dead = listOf(dead(1, room = 3)))
        assertTrue(can(unseen))
        assertEquals(unseen.crowd().dead.map { it.at }, unseen.after(IndoorAction.LieLow).state.crowd().dead.map { it.at })
    }

    @Test
    fun `nobody walks in on one who lies low, whoever is on the way, as long as it is quiet by the hour`() {
        var hidden = 0
        var found = 0
        for (noise in 0..100) for (turn in 10..29) for (kind in ArrivalKind.entries) {
            val strikes = turn / 10 * 10 + 10
            val coming = listOf(Arrival(ArrivalKind.WANDERER, frontDoor, strikes), Arrival(kind, frontDoor, turn + 1))
            val state = searched(noise, turn, arrivals = coming)
            val step = state.after(IndoorAction.LieLow)
            val cameIn = step.all<IndoorEvent.DeadCameIn>()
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
    fun `an alarm or a lure counts for whether lying low hides anybody`() {
        assertTrue(!engine.hides(searched(noise = 25, lures = listOf(Lure(RoomId(3), noise = 50, from = 9, until = 12)))))
        assertTrue(engine.hides(searched(noise = 25)))
    }

    @Test
    fun `noise stops at its maximum`() =
        assertEquals(rules.noise.max, start(room = 1, noise = 95).at(lockedDoor).after(force).state.raid.noise)

    @Test
    fun `at 30 sleepers within two rooms wake`() {
        // From the entry: room 3 is two rooms away, room 4 is three. Shut doors do not muffle noise.
        val state = start(noise = 22, dead = listOf(sleeper(1, 3), sleeper(2, 2), sleeper(3, 4), dead(9, 1, mood = Mood.ASLEEP)))
        val after = state.after(fast)
        assertEquals(30, after.state.raid.noise)
        assertEquals(listOf(30), after.thresholds())
        assertEquals(setOf(EnemyId(1), EnemyId(2)), after.all<IndoorEvent.DeadHeard>().map { it.target }.toSet())
        assertEquals(setOf(EnemyId(3), EnemyId(9)), after.state.crowd().dead.filter { it.mood == Mood.ASLEEP }.map { it.id }.toSet())
    }

    @Test
    fun `at 45 one runner reaches the nearest entrance in 5 turns`() {
        val heard = start(room = 1, noise = 30).at(lockedDoor).after(force)
        assertEquals(listOf(45), heard.thresholds())
        assertEquals(listOf(Arrival(ArrivalKind.RUNNER, frontDoor, turn = 6)), heard.state.raid.arrivals)
        val due = start(room = 1, arrivals = listOf(Arrival(ArrivalKind.RUNNER, frontDoor, turn = 1)))
        assertEquals(listOf(EnemyKind.RUNNER to frontDoor), due.after(fast).all<IndoorEvent.DeadCameIn>().map { it.kind to it.through })
    }

    @Test
    fun `at 70 a group reaches the nearest entrance in 5 turns`() {
        val front = start(room = 1, noise = 55).at(lockedDoor).after(force).state
        assertEquals(listOf(Arrival(ArrivalKind.GROUP, frontDoor, turn = 6)), front.raid.arrivals)
        val back = start(room = 2, noise = 55).at(bracedDoor).after(IndoorAction.Force(you, bracedDoor)).state
        assertEquals(listOf(Arrival(ArrivalKind.GROUP, window, turn = 6)), back.raid.arrivals)
        val came = front.after(IndoorAction.Wait)
        assertEquals(6, came.all<RaidEvent.ArrivalReached>().single().arrival.turn)
        assertEquals(rules.noise.drawGroup.size, came.all<IndoorEvent.DeadCameIn>().size)
    }

    @Test
    fun `from the second hour on, the hour brings in one of the dead, and says so ahead`() {
        val hour = rules.hour
        val due = listOf(20, 30, 40)
        assertEquals(due.first(), hour.deadFrom * hour.turns)
        var state = start(room = 1)
        val expected = mutableListOf<Arrival>()
        val reached = mutableListOf<Int>()
        while (state.turn < due.last()) {
            val strikes = state.turn / hour.turns * hour.turns + hour.turns
            assertEquals(strikes, engine.nextHour(state))
            assertEquals(if (strikes in due) hour.dead else 0, engine.deadWithTheHour(state))
            val step = state.after(IndoorAction.Wait)
            expected += step.all<RaidEvent.ArrivalExpected>().map { it.arrival }
            reached += step.all<RaidEvent.ArrivalReached>().map { it.arrival.turn }
            assertEquals(step.all<RaidEvent.ArrivalReached>().size, step.all<IndoorEvent.DeadCameIn>().size)
            // Perfectly quiet, with the dead taken away as they come.
            state = step.state.changed { it.copy(dead = emptyList()) }.let { it.copy(raid = it.raid.copy(noise = 0)) }
        }
        assertEquals(due, reached)
        assertEquals(due.map { Arrival(ArrivalKind.WANDERER, frontDoor, it) }, expected)
    }

    @Test
    fun `at 90 every exit is swarmed in 5 turns, once`() {
        val loud = start(room = 1, noise = 89).at(lockedDoor).after(force)
        assertEquals(listOf(90), loud.thresholds())
        val swarm = listOf(frontDoor, window).map { Arrival(ArrivalKind.SWARM, it, turn = 6) }
        assertEquals(swarm, loud.state.raid.arrivals)
        // The building is already swarmed, so a second crossing brings nobody new.
        val again = start(room = 2, noise = 88, arrivals = swarm).at(bracedDoor).after(IndoorAction.Force(you, bracedDoor))
        assertEquals(listOf(90), again.thresholds())
        assertEquals(swarm, again.state.raid.arrivals)
    }

    @Test
    fun `a threshold triggers once per crossing`() {
        val first = start(noise = 28).after(fast)
        assertEquals(listOf(30), first.thresholds())
        assertEquals(emptyList(), first.state.after(careful).thresholds())
        val quietAgain = start(noise = 29).after(careful)
        assertEquals(listOf(30), quietAgain.thresholds())
    }

    @Test
    fun `replaying a saved action list gives an identical state`() {
        val loot = listOf(ItemStack(officeKey, 1), ItemStack(beans, 3), ItemStack(jug, 1))
        val gear = listOf("kitchen_knife", "leather_jacket", "hammer", "boards", "nails", "screwdriver", "duct_tape", "glass_bottle").map { ItemStack(ItemTypeId("item.$it"), 1) }
        val kinds = mutableSetOf<Class<out GameAction>>()
        val shelf = content.furniture.values.first { it.topples }.id
        for (seed in 1L..260L) {
            val dead = listOf(sleeper(1, 2), dead(2, 3), dead(3, 4))
            val opening = Snapshot(
                start(room = (seed % 5).toInt(), pack = pistol + gear, worn = setOf(gear[1].item), loot = loot, dead = dead, places = listOf(building(2, "pharmacy"), building(3, "clinic", risky = true))),
                RandomStreams.fromSeed(seed).positions(),
            ).let { it.copy(state = it.state.withFeature("hardware_store", room = 1).withFurniture(shelf).let { state -> state.copy(people = state.people.withPerson(state.survivor.copy(prizes = 1)), home = state.home.copy(stash = state.home.stash + ItemStack(rules.home.scrap.item, 20))) }.let { state -> if (seed <= 200) state else state.withSomebody() }) }
            val bot = Random(seed)
            val actions = mutableListOf<GameAction>()
            val played = play(opening) { state ->
                if (actions.size == 90) return@play null
                val who = if (state.isOver || state.isAtHome) null else state.raid.crowd?.people?.keys?.let { it.singleOrNull() ?: it.random(bot) }
                val walks = if (who == null) emptyList() else engine.reach(state, who, Pace.entries.random(bot)).keys.toList()
                val action = if (walks.isNotEmpty() && bot.nextInt(3) == 0) walks.random(bot).let { to -> if (bot.nextInt(8) == 0) FightAction.ThrowTo(who!!, gear.last().item, to) else FightAction.Walk(who!!, to) }.takeIf { engine.isLegal(state, it) } else null
                // Something that is too far away for now, or not wanted any more.
                val dead = if (who == null || state.isAtHome) emptyList() else engine.deadInView(state).map { FightAction.Strike(who, it.id) }
                val goal = if (who != null && bot.nextInt(5) == 0) (dead.map { GoalAction.GoFor(who, it) } + GoalAction.GiveUp(who)).filter { engine.isLegal(state, it) }.randomOrNull(bot) else null
                // At home there is so much else to do that nobody would ever eat or dress.
                val gears = if (state.isAtHome && bot.nextInt(3) == 0) engine.legalActions(state).filterIsInstance<GearAction>().randomOrNull(bot) else null
                (gears ?: goal ?: action ?: engine.legalActions(state).filter { it !is IndoorAction.Leave || bot.nextInt(5) == 0 }.randomOrNull(bot))?.also { actions += it }
            }
            actions.mapTo(kinds) { it.javaClass }

            val savedOpening = GameJson.decodeFromString<Snapshot>(GameJson.encodeToString(opening))
            val saved = GameJson.decodeFromString<List<GameAction>>(GameJson.encodeToString<List<GameAction>>(actions)).iterator()
            val replayed = play(savedOpening) { if (saved.hasNext()) saved.next() else null }
            assertEquals(played, replayed, "Seed $seed")
        }
        assertEquals(emptySet<Any>(), everyAction - kinds)
    }

    /** Somebody waits in the room where it starts. */
    private fun GameState.withSomebody(): GameState {
        val meeting = Meeting(survivor.copy(id = SurvivorId(0), name = "Nora"), Plight.HIDING, raid.room, "Hello.", isKnown = true)
        val at = engine.reach(this, you, Pace.WALK).keys.last { engine.ground(this).roomAt(it)?.id == raid.room }
        return copy(raid = raid.copy(meeting = meeting, crowd = raid.crowd!!.copy(waiting = at)))
    }
}
