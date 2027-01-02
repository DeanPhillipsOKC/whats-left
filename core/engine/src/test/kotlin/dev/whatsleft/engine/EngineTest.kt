package dev.whatsleft.engine

import dev.whatsleft.content.ActionCost
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.gear.GearAction
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.indoors.IndoorEvent
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.model.*
import dev.whatsleft.testing.isDeep
import dev.whatsleft.testing.many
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

    @Test
    fun `each action costs the turns and noise in the content`() {
        val key = listOf(ItemStack(officeKey, 1))
        val actions = rules.actions
        val expected = listOf(
            start() to careful to actions.searchCarefully.let { ActionCost(it.turns, it.noise) },
            start() to fast to actions.searchFast.let { ActionCost(it.turns, it.noise) },
            start(room = 1).at(lockedDoor) to force to actions.forceDoor,
            start(room = 4).at(window) to IndoorAction.SmashWindow(you, window) to actions.breakWindow,
            start(room = 1, pack = key).at(lockedDoor) to IndoorAction.Unlock(you, lockedDoor) to actions.unlockDoor,
            start().at(hallDoor) to IndoorAction.Shut(you, hallDoor) to actions.openDoor,
        )
        for ((what, cost) in expected) {
            val (state, action) = what
            val after = state.after(action).state
            assertEquals(cost, ActionCost(after.turn, after.raid.noise), "$action")
            assertEquals(cost, engine.cost(state, action), "$action")
            assertEquals(Price(10 - after.survivor.energy, 0), engine.price(state, action), "$action")
        }
    }

    /** Nobody hears anybody walk. */
    @Test
    fun `a walk costs a turn for every three steps, and no noise`() {
        val state = start()
        val (from, to) = yourPlace(0) to theirPlace(0)
        assertEquals(4.5, (to.x - from.x) / POINTS_PER_STEP.toDouble())
        val walk = FightAction.Walk(you, to)
        assertEquals(ActionCost(2, 0), engine.cost(state, walk))
        val after = state.after(walk).state
        assertEquals(to, after.crowd().people.getValue(you).at)
        assertEquals(engine.cost(state, walk), ActionCost(after.turn, after.raid.noise))
    }

    @Test
    fun `the noise that is shown ahead is the noise there is, when nothing gets in between`() {
        for (noise in listOf(0, 5, 21, 29, 44, 69, 89, 95)) for (turn in 0..3) {
            val states = listOf(start(noise = noise, turn = turn), start(room = 1, noise = noise, turn = turn).at(lockedDoor), start(noise = noise, turn = turn, lures = listOf(Lure(RoomId(3), 10, turn + 1, turn + 3))))
            for (state in states) for (action in engine.legalActions(state).filter { it !is IndoorAction.Leave && engine.cost(state, it).turns > 0 }) {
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
        val due = start(arrivals = listOf(Arrival(frontDoor, turn = 1)))
        assertEquals(List(rules.noise.draws.size) { frontDoor }, due.after(fast).all<IndoorEvent.DeadCameIn>().map { it.through })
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
        assertTrue(yourPlace(2) !in engine.ways(noKey, you))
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

    /** Done when, W-119. */
    @Test
    fun `lying low lasts until it is quiet, three times as fast as waiting, and about 8 turns from a full bar`() {
        val rules = rules.noise
        assertEquals(3 * rules.falls, rules.fallsLyingLow)
        for (noise in 1..<rules.max) {
            val state = searched(noise)
            val step = state.after(IndoorAction.LieLow)
            assertEquals(0 to engine.cost(state, IndoorAction.LieLow).turns, step.state.raid.noise to step.state.turn, "from $noise")
            assertEquals(engine.noiseAhead(state, IndoorAction.LieLow).to, 0)
        }
        assertTrue(engine.cost(searched(rules.max - 1), IndoorAction.LieLow).turns in 7..9)
        assertEquals(rules.falls, 50 - searched(50).after(IndoorAction.Search(you, SearchCare.CAREFUL)).let { it.state.raid.noise + rules.falls * (it.state.turn - 1) })
    }

    /** Done when, W-119: however loud it was before, and wherever they are. */
    @Test
    fun `lying low works whenever none of the dead sees them`() {
        fun can(state: GameState) = IndoorAction.LieLow in engine.legalActions(state)
        for (noise in listOf(0, 40, 99)) assertTrue(can(start(1, noise = noise)))
        val you = searched(40).crowd().people.getValue(you).at
        val near = you.copy(x = you.x + 6)
        assertTrue(!can(searched(40, dead = listOf(dead(1, room = 1, mood = Mood.IDLE, at = near).copy(facing = Facing(-1, 0))))))
        val away = near.copy(x = near.x + 1)
        assertTrue(can(searched(40, dead = listOf(dead(1, room = 1, mood = Mood.IDLE, at = away).copy(facing = Facing(1, 0))))), "It looks the other way")
        assertTrue(can(searched(40, dead = listOf(sleeper(1, room = 1)))))
    }

    @Test
    fun `noise stops at its maximum, and then it has been heard`() {
        val step = start(room = 1, noise = 95).at(lockedDoor).after(force)
        assertEquals(listOf(95 to rules.noise.max, rules.noise.max to rules.noise.draws.dropsTo), step.all<RaidEvent.NoiseChanged>().map { it.from to it.to })
        assertEquals(rules.noise.draws.dropsTo, step.state.raid.noise)
    }

    @Test
    fun `at its mark, sleepers within two rooms wake`() {
        // From the entry: room 3 is two rooms away, room 4 is three. Shut doors do not muffle noise.
        val mark = rules.noise.wakeSleepers.at
        val state = start(noise = mark - rules.actions.searchFast.noise, dead = listOf(sleeper(1, 3), sleeper(2, 2), sleeper(3, 4), dead(9, 1, mood = Mood.ASLEEP)))
        val after = state.after(fast)
        assertEquals(mark, after.state.raid.noise)
        assertEquals(listOf(mark), after.thresholds())
        assertEquals(setOf(EnemyId(1), EnemyId(2)), after.all<IndoorEvent.DeadHeard>().map { it.target }.toSet())
        assertEquals(setOf(EnemyId(3), EnemyId(9)), after.state.crowd().dead.filter { it.mood == Mood.ASLEEP }.map { it.id }.toSet())
    }

    /** Done when, W-119. */
    @Test
    fun `a full bar draws one group to where the noise was, and drops below the mark`() {
        val draws = rules.noise.draws
        val loud = start(room = 1, noise = draws.at - 10).at(lockedDoor)
        val at = loud.crowd().people.getValue(you).at
        val heard = loud.after(force)
        assertEquals(listOf(draws.at), heard.thresholds())
        assertEquals(draws.dropsTo, heard.state.raid.noise)
        assertTrue(draws.dropsTo < draws.at)
        val coming = heard.state.raid.arrivals.single()
        assertEquals(1 + draws.arrivesInTurns to at, coming.turn to coming.to)
        // Nobody else comes for it, and whoever comes goes there.
        val came = (1..draws.arrivesInTurns).fold(heard) { step, _ -> step.state.passes() }
        assertEquals(1, came.all<RaidEvent.ArrivalReached>().size)
        assertEquals(draws.size, came.all<IndoorEvent.DeadCameIn>().size)
        assertTrue(came.state.crowd().dead.all { it.mood == Mood.HUNTING || it.goes == at }, "${came.state.crowd().dead}")
    }

    /** Done when, W-119. */
    @Test
    fun `time brings nobody, not even in the dark`() {
        for (hour in listOf(1, 14)) {
            var state = start(room = 1, hour = hour)
            repeat(6) {
                val before = state.survivor
                val step = state.after(IndoorAction.Wait)
                assertEquals(rules.hour.turns, step.state.turn - state.turn)
                assertEquals(before.energy + before.health - rules.hour.energy, step.state.survivor.run { energy + health })
                assertTrue(step.all<RaidEvent.ArrivalExpected>().isEmpty() && step.state.crowd().dead.isEmpty())
                state = step.state
            }
        }
    }

    @Test
    fun `replaying a saved action list gives an identical state`() {
        val loot = listOf(ItemStack(officeKey, 1), ItemStack(beans, 3), ItemStack(jug, 1))
        val gear = listOf("kitchen_knife", "leather_jacket", "hammer", "boards", "nails", "screwdriver", "duct_tape", "glass_bottle").map { ItemStack(ItemTypeId("item.$it"), 1) }
        val kinds = mutableSetOf<Class<out GameAction>>()
        val shelf = content.furniture.values.first { it.topples }.id
        for (seed in 1L..400L step many(deep = 1, everyday = 6)) {
            val dead = listOf(sleeper(1, 2), dead(2, 3), dead(3, 4))
            val opening = Snapshot(
                start(room = (seed % 5).toInt(), pack = pistol + gear, worn = setOf(gear[1].item), loot = loot, dead = dead),
                RandomStreams.fromSeed(seed).positions(),
            ).let { it.copy(state = it.state.withFeature("hardware_store", room = 1).withFurniture(shelf).let { state -> state.copy(people = state.people.withPerson(state.survivor.copy(prizes = 1, techniques = if (seed % 4 == 0L) emptyList() else content.moves.keys.toList())), home = state.home.copy(stash = state.home.stash + ItemStack(rules.home.scrap.item, 20))) }.let { state -> if (seed <= 200) state else state.withSomebody() }) }
                .let { it.copy(state = it.state.withFalls(seed)) }
            val bot = Random(seed)
            val actions = mutableListOf<GameAction>()
            val played = play(opening) { state ->
                if (actions.size == 90) return@play null
                val who = state.you.takeIf { !state.isOver && !state.hasFallen && state.isInside }
                val walks = if (who == null) emptyList() else engine.ways(state, who).places
                val action = if (walks.isNotEmpty() && bot.nextInt(3) == 0) walks.random(bot).let { to -> if (bot.nextInt(8) == 0) FightAction.ThrowTo(who!!, gear.last().item, to) else FightAction.Walk(who!!, to) }.takeIf { engine.isLegal(state, it) } else null
                // At home there is so much else to do that nobody would ever eat or dress. Each kind is as likely, however many things there are to put away.
                val gears = if (state.isAtHome && bot.nextInt(3) == 0) engine.legalActions(state).filterIsInstance<GearAction>().groupBy { it.javaClass }.values.randomOrNull(bot)?.random(bot) else null
                // Whoever is with them is weak, and gets up again when there is time for it.
                val help = if (bot.nextInt(2) == 0) engine.legalActions(state).firstOrNull { it is IndoorAction.HelpUp || it is IndoorAction.BringAlong } else null
                val falls = if (state.isAtHome && !state.isOver && bot.nextInt(20) == 0) HomeAction.AllowFalls(rules.falls.choices.random(bot).survives) else null
                (falls ?: gears ?: help ?: action ?: engine.legalActions(state).filter { it !is IndoorAction.Leave || bot.nextInt(5) == 0 }.randomOrNull(bot))?.also { actions += it }
            }
            actions.mapTo(kinds) { it.javaClass }

            val savedOpening = GameJson.decodeFromString<Snapshot>(GameJson.encodeToString(opening))
            val saved = GameJson.decodeFromString<List<GameAction>>(GameJson.encodeToString<List<GameAction>>(actions)).iterator()
            val replayed = play(savedOpening) { if (saved.hasNext()) saved.next() else null }
            assertEquals(played, replayed, "Seed $seed")
        }
        // A few games are too few for everything to come up in them.
        if (isDeep) assertEquals(emptySet<Any>(), everyAction - kinds)
    }

    /** There is a pack in the room where it starts, some are wounded already, and somebody stayed home now and then. */
    private fun GameState.withFalls(seed: Long): GameState = copy(
        raid = raid.copy(packs = listOf(LeftPack("Jonas", died = true, raid.room, content.groundOf(raid).middleOf(raid.building.rooms.first { it.id == raid.room }), listOf(ItemStack(beans, 1)), emptyMap(), null))),
        people = people.withPerson(survivor.copy(wounds = (seed % 2).toInt(), healsIn = 3)).let { if (seed % 3 == 0L) it.withPerson(survivor.copy(id = SurvivorId(9), name = "Lin")) else it },
    )

    /** Somebody waits in the room where it starts. */
    private fun GameState.withSomebody(): GameState {
        val meeting = Meeting(survivor.copy(id = SurvivorId(0), name = "Nora", health = 1), Plight.HIDING, raid.room, "Hello.", isKnown = true)
        val at = engine.ways(this, you).places.last { engine.ground(this).roomAt(it)?.id == raid.room }
        return copy(raid = raid.copy(meeting = meeting, crowd = raid.crowd!!.copy(waiting = at)))
    }
}
