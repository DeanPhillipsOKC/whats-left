package dev.whatsleft.engine

import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.Span
import dev.whatsleft.engine.combat.CombatAction
import dev.whatsleft.engine.combat.CombatEvent
import dev.whatsleft.engine.combat.EnemyMove
import dev.whatsleft.engine.combat.enemy
import dev.whatsleft.engine.gear.GearAction
import dev.whatsleft.engine.gear.GearEvent
import dev.whatsleft.engine.gear.drop
import dev.whatsleft.engine.gear.take
import dev.whatsleft.engine.movement.isOpen
import dev.whatsleft.engine.raid.RaidAction
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.model.*
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CombatTest : RaidTest() {
    private val kitchenDoor = PassageId(4)
    private val enemy = EnemyId(1)
    private val strike = CombatAction.Strike(enemy)
    private val shove = CombatAction.Shove(enemy)
    private val shoot = CombatAction.Shoot(enemy)
    private val wait = RaidAction.Search(SearchCare.FAST)

    private fun GameState.nextMove(id: Int = 1) = engine.nextMoves(this).getValue(EnemyId(id))

    private fun Step.enemy(id: Int = 1) = state.raid.enemies.first { it.id == EnemyId(id) }

    /** The first seed whose roll goes the way the test needs. */
    private fun GameState.afterRoll(success: Boolean, action: GameAction): Step =
        (1L..1000L).map { after(action, it) }.first { it.all<SharedEvent.OddsRolled>().single().success == success }

    /** The first seed where the enemy's blow lands or misses, as the test needs. */
    private fun GameState.afterHit(lands: Boolean, action: GameAction): Step =
        (1L..1000L).map { after(action, it) }.first { step -> step.events.any { if (lands) it is CombatEvent.SurvivorHurt else it is CombatEvent.EnemyMissed } }

    @Test
    fun `the dead hit as often and as hard as their rules say`() {
        for ((kind, rule) in listOf(EnemyKind.SHAMBLER to rules.enemies.shambler.run { chance to hit }, EnemyKind.RUNNER to rules.enemies.runner.run { chance to hit })) {
            val state = start(enemies = listOf(awake(1, room = 0, kind, waits = 1)))
            val random = RandomStreams.fromSeed(4)
            val hits = (1..10_000).flatMap { engine.reduce(state, strike, random).all<CombatEvent.SurvivorHurt>() }
            val shown = rule.first
            // A runner can be killed before its blow.
            val chances = (1..10_000).count { engine.reduce(state, strike, random).events.any { it is CombatEvent.SurvivorHurt || it is CombatEvent.EnemyMissed } } / 100.0
            assertTrue(abs(hits.size / chances - shown) <= 2, "$kind hit ${hits.size / chances}% and not $shown%")
            assertEquals((rule.second.min..rule.second.max).toSet(), hits.map { it.damage }.toSet(), "$kind")
        }
    }

    private fun swarmAt(exit: PassageId) = listOf(Arrival(ArrivalKind.SWARM, exit, turn = 0))

    @Test
    fun `a shambler moves a room every 2 turns and then hits`() {
        // Two rooms away, while the survivor stays put and searches.
        val far = start(enemies = listOf(awake(1, room = 3)))
        assertEquals(EnemyMove.Walk(kitchenDoor, RoomId(1), inTurns = 2), far.nextMove())
        val searched = far.after(RaidAction.Search(SearchCare.CAREFUL))
        assertEquals(listOf(CombatEvent.EnemyMoved(enemy, RoomId(3), RoomId(1), kitchenDoor)), searched.all<CombatEvent.EnemyMoved>())
        assertEquals(EnemyMove.Walk(hallDoor, RoomId(0), inTurns = 1), searched.state.nextMove())

        val close = start(enemies = listOf(awake(1, room = 0)))
        assertEquals(EnemyMove.Hit(inTurns = 2), close.nextMove())
        val missed = close.afterRoll(false, strike)
        assertEquals(EnemyMove.Hit(inTurns = 1), missed.state.nextMove())
        assertEquals(10, missed.state.survivor.health)
        val hurt = missed.state.afterHit(true, strike)
        assertEquals(10 - hurt.all<CombatEvent.SurvivorHurt>().single().damage, hurt.state.survivor.health)
        val spared = missed.state.afterHit(false, strike)
        assertEquals(listOf(CombatEvent.EnemyMissed(enemy)), spared.all<CombatEvent.EnemyMissed>())
        assertEquals(10, spared.state.survivor.health)
        // Either way it needs its full pace for the next try.
        assertEquals(EnemyMove.Hit(inTurns = 2), spared.state.nextMove())
    }

    @Test
    fun `a runner moves every turn`() {
        val far = start(enemies = listOf(awake(1, room = 3, EnemyKind.RUNNER, waits = 1)))
        val after = far.after(RaidAction.Search(SearchCare.CAREFUL))
        assertEquals(listOf(RoomId(1), RoomId(0)), after.all<CombatEvent.EnemyMoved>().map { it.to })
        assertEquals(1, after.events.count { it is CombatEvent.SurvivorHurt || it is CombatEvent.EnemyMissed })
    }

    @Test
    fun `a sleeper lies still until it wakes, then acts like a shambler`() {
        val state = start(enemies = listOf(sleeper(1, room = 0), sleeper(2, room = 1)))
        assertEquals(EnemyMove.LieStill, state.nextMove())
        // It is not in the way, so everything else is still possible.
        assertTrue(RaidAction.Leave(frontDoor) in engine.legalActions(state))
        assertTrue(shove !in engine.legalActions(state))

        val searched = state.after(wait)
        assertEquals(EnemyMove.Hit(inTurns = 1), searched.state.nextMove())
        assertEquals(EnemyMove.LieStill, searched.state.nextMove(2))
        for (success in listOf(true, false)) {
            val tough = state.copy(raid = state.raid.copy(enemies = listOf(sleeper(1, room = 0).copy(health = 9))))
            assertEquals(listOf(CombatEvent.EnemyWoke(enemy)), tough.afterRoll(success, strike).all<CombatEvent.EnemyWoke>())
        }
    }

    @Test
    fun `shut doors keep the dead out until they are opened`() {
        val state = start(room = 1, enemies = listOf(awake(1, room = 2)))
        assertEquals(EnemyMove.Wait, state.nextMove())
        val searched = state.after(RaidAction.Search(SearchCare.CAREFUL))
        assertEquals(RoomId(2), searched.enemy().room)
        val opened = searched.state.after(RaidAction.ForceDoor(lockedDoor))
        assertEquals(EnemyMove.Walk(lockedDoor, RoomId(1), inTurns = 1), opened.state.nextMove())
    }

    @Test
    fun `an enemy in the way leaves only fighting and getting past`() {
        val state = start(room = 1, enemies = listOf(awake(1, room = 1)))
        assertEquals(
            setOf(strike, CombatAction.Strike(enemy, sure = true), shove) + listOf(hallDoor, kitchenDoor).flatMap { listOf(CombatAction.SlipPast(it), CombatAction.SprintPast(it)) },
            engine.legalActions(state).toSet(),
        )
        // Health pays for a shove, but never the last of it.
        fun weak(health: Int) = engine.legalActions(start(room = 3, energy = 1, health = health, enemies = listOf(awake(1, room = 3))))
        assertEquals(listOf(false, true), listOf(1, 2).map { shove in weak(it) })
    }

    @Test
    fun `strikes hurt more with a weapon, and an enemy at zero is gone`() {
        val enemies = listOf(awake(1, room = 0))
        val fist = start(enemies = enemies).afterRoll(true, strike)
        assertEquals(3 - fist.all<CombatEvent.EnemyHurt>().single().damage, fist.enemy().health)
        fun hits(pack: List<ItemStack>) = (1L..300L).flatMap { start(enemies = enemies, pack = pack).after(strike, it).all<CombatEvent.EnemyHurt>() }.map { it.damage }.toSet()
        assertEquals(setOf(1, 2), hits(emptyList()))
        assertEquals(setOf(1, 2, 3), hits(bat))

        // Never more damage than it has health left.
        val last = start(enemies = enemies.map { it.copy(health = 1) }, pack = bat).afterRoll(true, strike)
        assertEquals(emptyList(), last.state.raid.enemies)
        assertEquals(listOf(CombatEvent.EnemyHurt(enemy, 1)), last.all<CombatEvent.EnemyHurt>())
        assertEquals(listOf(CombatEvent.EnemyDied(enemy)), last.all<CombatEvent.EnemyDied>())
    }

    @Test
    fun `a strike at a sleeper does more, and only the first one`() {
        val asleep = start(enemies = listOf(sleeper(1, room = 0).copy(health = 9)))
        val plain = rules.combat.strikeUnarmed.damage
        val more = rules.combat.ambush.moreDamage
        val shown = engine.damage(asleep, strike)!!
        assertEquals(plain.min + more to plain.max + more, shown.min to shown.max)
        assertEquals((shown.min..shown.max).toSet(), (1L..300L).flatMap { asleep.after(strike, it).all<CombatEvent.EnemyHurt>() }.map { it.damage }.toSet())
        for (success in listOf(true, false)) assertEquals(plain, engine.damage(asleep.afterRoll(success, strike).state, strike))
        // A shot does not need the help.
        val armed = start(pack = pistol, enemies = asleep.raid.enemies)
        assertEquals(engine.damage(armed.copy(raid = armed.raid.copy(enemies = listOf(awake(1, room = 0)))), shoot), engine.damage(armed, shoot))
    }

    @Test
    fun `sneaking in can catch one that is awake off guard, for one strike`() {
        val sneak = RaidAction.Move(hallDoor, Pace.SNEAK)
        for (kind in listOf(EnemyKind.SHAMBLER, EnemyKind.RUNNER)) {
            val state = start(enemies = listOf(awake(1, room = 1, kind, waits = 1)))
            val step = (1L..100L).map { state.after(sneak, it) }.first { it.all<CombatEvent.SneakedUpOn>().single().caught }
            assertEquals(10, step.state.survivor.health)
            assertTrue(!engine.isFight(step.state))
            assertEquals(EnemyMove.Recover(inTurns = 1), step.state.nextMove())
            assertEquals(rules.combat.strikeUnarmed.damage.max + rules.combat.ambush.moreDamage, engine.damage(step.state, strike)!!.max)
            // It may do nothing to the survivor before the strike, and has a full pace to go after it.
            val missed = step.state.afterRoll(false, strike)
            assertEquals(10, missed.state.survivor.health)
            assertEquals(rules.combat.strikeUnarmed.damage, engine.damage(missed.state, strike))
            assertTrue(engine.isFight(missed.state))
        }
    }

    @Test
    fun `the odds of catching somebody come true, and stealth helps`() {
        val sneak = RaidAction.Move(hallDoor, Pace.SNEAK)
        fun odds(stealth: Int, action: GameAction = sneak): Pair<GameState, Int?> {
            val state = start(enemies = listOf(awake(1, room = 1), sleeper(2, room = 1), awake(3, room = 3)))
                .let { it.copy(people = it.people.withPerson(it.survivor.copy(stats = Stats(3, 3, stealth)))) }
            return state to engine.ambushChance(state, action)
        }
        for ((stealth, chance) in listOf(3 to 60, 4 to 70, 1 to 40)) {
            val (state, shown) = odds(stealth)
            assertEquals(chance, shown)
            val random = RandomStreams.fromSeed(2)
            val caught = (1..10_000).count { engine.reduce(state, sneak, random).all<CombatEvent.SneakedUpOn>().single().caught } / 100.0
            assertTrue(abs(caught - chance) <= 2, "$chance% shown and $caught% caught")
        }
        // Walking in surprises nobody, and sleepers do not count.
        assertEquals(null, odds(3, RaidAction.Move(hallDoor, Pace.WALK)).second)
        assertEquals(null, engine.ambushChance(start(enemies = listOf(sleeper(1, room = 1))), sneak))
    }

    @Test
    fun `a shot needs the gun and its own ammo, and uses one up either way`() {
        val enemies = listOf(awake(1, room = 0))
        fun canShoot(pack: List<ItemStack>) = shoot in engine.legalActions(start(pack = pack, enemies = enemies))
        assertTrue(!canShoot(pistol.take(1)) && !canShoot(pistol.drop(1)))
        assertTrue(!canShoot(pistol.take(1) + ItemStack(ItemTypeId("item.shotgun_shells"), 1)))

        val hit = start(pack = pistol, enemies = enemies).afterRoll(true, shoot)
        assertEquals(emptyList(), hit.state.raid.enemies)
        assertEquals(listOf(pistol[0], ItemStack(rounds, 1)), hit.state.survivor.pack)
        assertEquals(listOf(GearEvent.ItemUsed(rounds)), hit.all<GearEvent.ItemUsed>())
        assertEquals(content.items.getValue(pistol[0].item).attack!!.noise, hit.state.raid.noise)

        val once = start(pack = pistol, enemies = enemies).afterRoll(false, shoot).state
        assertEquals(pistol.take(1), once.afterRoll(false, shoot).state.survivor.pack)
    }

    @Test
    fun `a shove costs energy and buys time to walk away`() {
        val state = start(room = 3, enemies = listOf(awake(1, room = 3, waits = 1)))
        val shoved = state.afterRoll(true, shove)
        assertEquals(10 - rules.energyCosts.shove, shoved.state.survivor.energy)
        assertEquals(10, shoved.state.survivor.health)
        assertEquals(EnemyMove.Recover(inTurns = 1), shoved.state.nextMove())
        val away = shoved.state.after(RaidAction.Move(kitchenDoor, Pace.WALK))
        assertEquals(EnemyMove.Walk(kitchenDoor, RoomId(1), inTurns = 2), away.state.nextMove())

        val failed = state.afterRoll(false, shove)
        assertEquals(10 - rules.energyCosts.shove, failed.state.survivor.energy)
        assertEquals(8, failed.state.survivor.health)
    }

    @Test
    fun `a shove that works stops the next hit of every kind`() {
        for (kind in EnemyKind.entries) {
            val state = start(room = 3, enemies = listOf(awake(1, room = 3, kind, waits = 1)))
            val shoved = state.afterRoll(true, shove)
            assertEquals(emptyList(), shoved.all<CombatEvent.SurvivorHurt>(), "$kind")
            assertEquals(emptyList(), shoved.state.after(RaidAction.Search(SearchCare.FAST)).all<CombatEvent.SurvivorHurt>(), "$kind")
        }
    }

    private fun GameState.withRooms(change: (Room) -> Room) =
        copy(raid = raid.copy(building = raid.building.copy(rooms = raid.building.rooms.map(change))))

    private fun GameState.withDoor(id: PassageId, change: (Door) -> Door) =
        copy(raid = raid.copy(building = raid.building.copy(passages = raid.building.passages.map { if (it.id == id) change(it as Door) else it })))

    @Test
    fun `one that is shoved through a door stands on the other side of it, and the door holds for a while`() {
        val out = CombatAction.Shove(enemy, kitchenDoor)
        val state = start(room = 1, enemies = listOf(awake(1, room = 1, waits = 1)), noise = 30, pack = bat + pistol).let { it.withRooms { room -> room.copy(seen = true, search = SearchState.SEARCHED_CAREFULLY) } }
        val step = state.afterRoll(true, out)
        assertEquals(10 - rules.energyCosts.shove, step.state.survivor.energy)
        assertEquals(RoomId(3) to true, step.state.raid.enemies.single().let { it.room to it.awake })
        val door = step.state.raid.building.passages.first { it.id == kitchenDoor } as Door
        assertTrue(door.shut && !door.isOpen() && door.boards == rules.combat.shove.doorHoldsBlows)
        assertEquals(listOf(CombatEvent.EnemyMoved(enemy, RoomId(1), RoomId(3), kitchenDoor)), step.all<CombatEvent.EnemyMoved>())
        assertEquals(listOf(RaidEvent.DoorShut(kitchenDoor)), step.all<RaidEvent.DoorShut>())

        // It pounds its way back in, and breaks the door.
        var now = step.state
        while (now.raid.enemies.single().room == RoomId(3)) {
            // Anything but lying low, which would hide the survivor from it.
            now = now.after(engine.legalActions(now).first { it is RaidAction.Search || it is GearAction.HoldItem }).state
        }
        assertTrue(now.turn - step.state.turn in 4..6, "${now.turn - step.state.turn} turns")
        assertEquals(DoorState.BROKEN to false, (now.raid.building.passages.first { it.id == kitchenDoor } as Door).let { it.state to it.shut })
        assertEquals(emptyList(), engine.legalActions(now).filter { it is CombatAction.Shove && it.through != null })

        val failed = state.afterRoll(false, out)
        assertEquals(RoomId(1), failed.state.raid.enemies.single().room)
        assertEquals(emptyList(), failed.all<RaidEvent.DoorShut>())
    }

    @Test
    fun `nobody is shoved through the only way out, a broken or boarded door, or into the street`() {
        fun doors(state: GameState) = engine.legalActions(state).filterIsInstance<CombatAction.Shove>().map { it.through }
        val here = listOf(awake(1, room = 1))
        val state = start(room = 1, enemies = here).withRooms { it.copy(seen = true) }
        // Somebody who has not seen the way out can't know which door leads to it.
        assertEquals(listOf<PassageId?>(null), doors(state.withRooms { it.copy(seen = it.id == RoomId(1)) }))
        // The way out is by the hall.
        assertEquals(listOf<PassageId?>(kitchenDoor), doors(state))
        assertEquals(listOf<PassageId?>(null), doors(state.withDoor(kitchenDoor) { it.copy(state = DoorState.BROKEN) }))
        assertEquals(listOf<PassageId?>(null), doors(state.withDoor(kitchenDoor) { it.copy(boards = 2) }))
        assertEquals(listOf<PassageId?>(null), doors(start(room = 3, enemies = listOf(awake(1, room = 3)))))
        // In the hall the front door is a way out of its own, so the door to the rest of the house can be shut.
        assertEquals(listOf<PassageId?>(hallDoor), doors(start(enemies = listOf(awake(1, room = 0)))))
    }

    @Test
    fun `a door that was only shut is opened again without a sound worth hearing`() {
        val shut = start(room = 1).withDoor(kitchenDoor) { it.copy(boards = 2, shut = true) }
        val open = RaidAction.TakeDownBoards(kitchenDoor)
        assertEquals(rules.actions.openDoor, engine.cost(shut, open))
        assertTrue(RaidAction.Move(kitchenDoor, Pace.WALK) !in engine.legalActions(shut))
        val after = shut.after(open).state
        assertTrue(RaidAction.Move(kitchenDoor, Pace.WALK) in engine.legalActions(after))
        assertEquals(false, (after.raid.building.passages.first { it.id == kitchenDoor } as Door).shut)
    }

    @Test
    fun `a sure strike never misses, does the most the weapon can, and takes more energy`() {
        val sure = CombatAction.Strike(enemy, sure = true)
        val weapons = content.items.values.filter { ItemTag.MELEE in it.tags }.map { it.id } + listOf(null)
        for (weapon in weapons) for (awake in listOf(true, false)) {
            val foe = awake(1, room = 1).copy(health = 50, awake = awake)
            val state = start(room = 1, pack = listOfNotNull(weapon?.let { ItemStack(it, 1) }), enemies = listOf(foe))
            assertEquals(null, engine.chance(state, sure))
            val most = engine.damage(state, strike)!!.max
            assertEquals(Span(most, most), engine.damage(state, sure))
            assertEquals(engine.price(state, strike).energy + rules.energyCosts.sureStrike, engine.price(state, sure).energy)
            assertEquals(engine.cost(state, strike), engine.cost(state, sure))
            for (seed in 1L..30L) assertEquals(listOf(most), state.after(sure, seed).all<CombatEvent.EnemyHurt>().map { it.damage })
        }
    }

    @Test
    fun `sprinting always gets past, at a price in energy`() {
        val sprint = CombatAction.SprintPast(kitchenDoor)
        val crowd = start(room = 1, enemies = (1..5).map { awake(it, room = 1) })
        assertEquals(null, engine.chance(crowd, sprint))
        assertEquals(Price(rules.energyCosts.sprintPast, 0), engine.price(crowd, sprint))
        for (seed in 1L..50L) {
            val step = crowd.after(sprint, seed)
            assertEquals(RoomId(3), step.state.raid.room)
            assertEquals(10 - rules.energyCosts.sprintPast, step.state.survivor.energy)
        }
        assertEquals(RaidStatus.LEFT, start(enemies = crowd.raid.enemies.map { it.copy(room = RoomId(0)) }).after(CombatAction.SprintPast(frontDoor)).state.raid.status)
        // Not without anybody to get past.
        assertTrue(engine.legalActions(start(room = 1)).none { it is CombatAction.SprintPast })
    }

    @Test
    fun `walking outruns the slow and not the runner`() {
        for (kind in EnemyKind.entries) {
            // From the kitchen through the living room to the entry, with one close behind.
            val met = start(room = 3, enemies = listOf(awake(1, room = 3, kind)))
            val away = met.afterRoll(true, CombatAction.SlipPast(kitchenDoor)).state
            val behind = if (engine.walkingOutruns(kind)) {
                away.after(RaidAction.Move(hallDoor, Pace.WALK)).state
            } else {
                assertTrue(engine.isFight(away), "$kind")
                continue
            }
            assertTrue(behind.raid.enemies.none { it.room == behind.raid.room }, "$kind")
        }
        assertEquals(EnemyKind.entries - EnemyKind.RUNNER, EnemyKind.entries.filter(engine::walkingOutruns))
    }

    @Test
    fun `slipping past gets away, and failing leaves the survivor to be hit`() {
        val state = start(room = 1, enemies = listOf(awake(1, room = 1, waits = 1)))
        val slip = CombatAction.SlipPast(kitchenDoor)
        val away = state.afterRoll(true, slip)
        assertEquals(RoomId(3), away.state.raid.room)
        assertEquals(10, away.state.survivor.health)
        assertEquals(EnemyMove.Walk(kitchenDoor, RoomId(3), inTurns = 1), away.state.nextMove())

        val stuck = state.afterRoll(false, slip)
        assertEquals(RoomId(1), stuck.state.raid.room)
        assertEquals(8, stuck.state.survivor.health)

        val out = start(enemies = listOf(awake(1, room = 0))).afterRoll(true, CombatAction.SlipPast(frontDoor))
        assertEquals(RaidStatus.LEFT, out.state.raid.status)
    }

    @Test
    fun `walking in on an enemy never brings a hit early`() {
        val state = start(enemies = listOf(awake(1, room = 1, waits = 1)))
        val met = state.after(RaidAction.Move(hallDoor, Pace.WALK))
        assertEquals(10, met.state.survivor.health)
        assertEquals(EnemyMove.Hit(inTurns = 1), met.state.nextMove())
    }

    @Test
    fun `death ends the raid at once`() {
        val enemies = listOf(awake(1, room = 0, waits = 1), awake(2, room = 0, waits = 1))
        val died = start(health = 1, enemies = enemies).afterHit(true, strike)
        assertEquals(RaidStatus.DIED, died.state.raid.status)
        assertEquals(0, died.state.survivor.health)
        assertEquals(listOf(CombatEvent.SurvivorHurt(enemy, 1)), died.all<CombatEvent.SurvivorHurt>())
        assertEquals(RaidEvent.SurvivorDied(SurvivorId(1), RoomId(0)), died.events.last())
        assertEquals(emptyList(), engine.legalActions(died.state))
    }

    @Test
    fun `a group comes in through its entrance, with runners only while it is loud`() {
        val runnerNoise = rules.enemies.runner.appearsAtNoise
        fun arrivals(noise: Int, at: PassageId = window) = (1L..200L).map {
            start(noise = noise, arrivals = listOf(Arrival(ArrivalKind.GROUP, at, turn = 1))).after(wait, it)
        }
        val quiet = arrivals(runnerNoise - 1)
        assertTrue(quiet.all { step -> step.state.raid.enemies.all { it.kind == EnemyKind.SHAMBLER } })
        val loud = arrivals(runnerNoise).flatMap { it.state.raid.enemies }
        val runners = loud.count { it.kind == EnemyKind.RUNNER } * 100 / loud.size
        assertTrue(abs(runners - rules.enemies.runner.percentOfArrivals) < 10, "$runners% were runners")

        val one = quiet.first()
        assertEquals(rules.noise.drawGroup.size, one.state.raid.enemies.size)
        assertEquals(setOf(RoomId(4)), one.state.raid.enemies.map { it.room }.toSet())
        assertEquals(listOf(RaidEvent.WindowBroken(window)), one.all<RaidEvent.WindowBroken>())
        assertEquals(EnemyId(100 + rules.noise.drawGroup.size), one.state.raid.nextEnemy)
        // The street door was open already, and the group does not hold it.
        val front = arrivals(noise = 0, at = frontDoor).first()
        assertEquals(emptyList(), front.all<RaidEvent.DoorChanged>())
        assertTrue(CombatAction.SlipPast(frontDoor) in engine.legalActions(front.state))
    }

    @Test
    fun `a swarm comes in and holds every exit`() {
        val due = listOf(frontDoor, window).map { Arrival(ArrivalKind.SWARM, it, turn = 1) }
        val before = start(room = 1, arrivals = due.map { it.copy(turn = 5) })
        assertTrue(RaidAction.Leave(frontDoor) in engine.legalActions(before.copy(raid = before.raid.copy(room = RoomId(0)))))
        val swarmed = start(room = 1, arrivals = due).after(wait).state
        assertEquals(listOf(RoomId(0), RoomId(4)), swarmed.raid.enemies.map { it.room })

        val atDoor = start(arrivals = swarmAt(frontDoor))
        val slip = CombatAction.SlipPast(frontDoor)
        assertTrue(RaidAction.Leave(frontDoor) !in engine.legalActions(atDoor) && slip in engine.legalActions(atDoor))
        assertEquals(RaidStatus.LEFT, atDoor.afterRoll(true, slip).state.raid.status)
        val pushedBack = atDoor.afterRoll(false, slip)
        assertEquals(RaidStatus.ACTIVE, pushedBack.state.raid.status)
        assertEquals(listOf(RoomId(0)), pushedBack.state.raid.enemies.map { it.room })
    }

    @Test
    fun `every fight choice that can fail shows its odds, and nothing else has any`() {
        val state = start(room = 0, pack = pistol, enemies = listOf(awake(1, room = 0)))
        fun isCertain(action: GameAction) = action is CombatAction.SprintPast || action is CombatAction.Strike && action.sure
        for (action in engine.legalActions(state)) if (!isCertain(action)) assertTrue(engine.chance(state, action) in 1..100, "$action")
        val calm = start(pack = pistol, enemies = listOf(awake(1, room = 3)))
        for (action in engine.legalActions(calm)) assertNull(engine.chance(calm, action), "$action")
        assertFailsWith<IllegalArgumentException> { engine.chance(calm, strike) }

        fun slipChance(enemies: Int, swarm: Boolean = false) = engine.chance(
            start(enemies = (1..enemies).map { awake(it, room = 0) }, arrivals = if (swarm) swarmAt(frontDoor) else emptyList()),
            CombatAction.SlipPast(frontDoor),
        )
        assertEquals(listOf<Int?>(75, 60, 45, 60, 45, 10), listOf(slipChance(1), slipChance(2), slipChance(3), slipChance(0, true), slipChance(1, true), slipChance(9)))
    }

    @Test
    fun `hit rates over 10,000 rolls match the odds shown`() {
        fun crowd(size: Int) = (1..size).map { awake(it, room = 0) }
        val hurt = { step: Step -> step.all<CombatEvent.EnemyHurt>().isNotEmpty() }
        val staggered = { step: Step -> step.all<CombatEvent.EnemyStaggered>().isNotEmpty() }
        val left = { step: Step -> step.state.raid.status == RaidStatus.LEFT }
        val slip = CombatAction.SlipPast(frontDoor)
        val cases = listOf(
            Triple(start(enemies = crowd(1)), strike, hurt),
            Triple(start(enemies = crowd(1), pack = bat), strike, hurt),
            Triple(start(enemies = crowd(1), pack = pistol), shoot, hurt),
            Triple(start(room = 3, enemies = listOf(awake(1, room = 3))), shove, staggered),
            Triple(start(enemies = crowd(1)), slip, left),
            Triple(start(enemies = crowd(3)), slip, left),
            Triple(start(enemies = crowd(9)), slip, left),
            Triple(start(arrivals = swarmAt(frontDoor)), slip, left),
        )
        val random = RandomStreams.fromSeed(7)
        for ((state, action, worked) in cases) {
            val shown = checkNotNull(engine.chance(state, action))
            val observed = (1..10_000).count { worked(engine.reduce(state, action, random)) } / 100.0
            assertTrue(abs(observed - shown) <= 2, "$action showed $shown% and gave $observed%")
        }
    }

    /** Plays random raids and checks every step, so odd mixes of enemies and swarms are covered too. */
    @Test
    fun `shown moves come true, and a raid never runs out of choices`() {
        val finished = mutableSetOf<RaidStatus>()
        var acted = 0
        for (seed in 1L..500L) {
            val random = RandomStreams.fromSeed(seed)
            val bot = Random(seed)
            var state = start(
                room = 1,
                noise = bot.nextInt(95),
                pack = pistol + listOf("hammer", "boards", "nails", "duct_tape").map { ItemStack(ItemTypeId("item.$it"), 3) },
                enemies = listOf(sleeper(1, 2), awake(2, 3), awake(3, 4), awake(4, 0, EnemyKind.RUNNER, waits = 1)),
            )
            while (state.raid.status == RaidStatus.ACTIVE && state.turn < 300) {
                val actions = engine.legalActions(state)
                assertTrue(actions.isNotEmpty(), "No choices in $state")
                val action = actions.random(bot)
                val shown = engine.nextMoves(state)
                val step = engine.reduce(state, action, random)
                if (action.leavesPlansAlone() && step.state.turn == state.turn + 1 &&
                    step.state.raid.room == state.raid.room && step.state.raid.status == RaidStatus.ACTIVE &&
                    // The one who breaks through lets in those who strike after it.
                    step.all<RaidEvent.BoardsStruck>().none { it.left == 0 }
                ) {
                    val woken = step.all<CombatEvent.EnemyWoke>().map { it.enemy }
                    val target = action.target()
                    val watched = shown.filterKeys { it != target && it !in woken }
                    assertEquals(watched.mapNotNull { (id, move) -> move.asEvent(id, state) }, step.events.filter { it.actor() in watched }.map(::plainly))
                    acted += watched.count { (id, move) -> move.asEvent(id, state) != null }
                }
                state = step.state
            }
            finished += state.raid.status
        }
        assertTrue(finished.containsAll(listOf(RaidStatus.LEFT, RaidStatus.DIED)), "Raids only ended in $finished")
        assertTrue(acted > 1000, "Only checked $acted moves")
    }

    /** Opening or shutting a way through gives the dead a new route, and going through one changes where they head. */
    private fun GameAction.leavesPlansAlone() =
        this !is RaidAction.TakeDownBoards && this !is RaidAction.UnlockDoor && this !is RaidAction.ForceDoor && this !is RaidAction.BreakWindow &&
            (this as? CombatAction.Shove)?.through == null

    private fun GameAction.target() = when (this) {
        is CombatAction.Strike -> enemy
        is CombatAction.Shove -> enemy
        is CombatAction.Shoot -> enemy
        else -> null
    }

    private fun EnemyMove.asEvent(id: EnemyId, before: GameState): GameEvent? = when (this) {
        is EnemyMove.Walk -> CombatEvent.EnemyMoved(id, before.raid.enemies.first { it.id == id }.room, to, through).takeIf { inTurns == 1 }
        is EnemyMove.Hit -> CombatEvent.EnemyMissed(id).takeIf { inTurns == 1 }
        is EnemyMove.Recover -> CombatEvent.EnemyRecovered(id).takeIf { inTurns == 1 }
        is EnemyMove.StrikeBoards -> RaidEvent.BoardsStruck(door, id, left = 0).takeIf { inTurns == 1 }
        EnemyMove.LieStill, EnemyMove.Wait, is EnemyMove.Listen -> null
    }

    /** Several can strike the same boards in one turn, so none of them knows how many will be left. */
    private fun plainly(event: GameEvent) = when (event) {
        is RaidEvent.BoardsStruck -> event.copy(left = 0)
        // Whether a blow lands is not known before.
        is CombatEvent.SurvivorHurt -> CombatEvent.EnemyMissed(event.by)
        else -> event
    }

    private fun GameEvent.actor(): EnemyId? = when (this) {
        is CombatEvent.EnemyMoved -> enemy
        is CombatEvent.SurvivorHurt -> by
        is CombatEvent.EnemyMissed -> by
        is RaidEvent.BoardsStruck -> by
        is CombatEvent.EnemyRecovered -> enemy
        else -> null
    }
}
