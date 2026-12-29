package dev.whatsleft.engine

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.Alarm
import dev.whatsleft.content.Bell
import dev.whatsleft.content.Bench
import dev.whatsleft.content.FeatureType
import dev.whatsleft.content.Gas
import dev.whatsleft.content.Lever
import dev.whatsleft.content.Span
import dev.whatsleft.engine.combat.CombatAction
import dev.whatsleft.engine.combat.CombatEvent
import dev.whatsleft.engine.combat.EnemyMove
import dev.whatsleft.engine.gear.GearEvent
import dev.whatsleft.engine.raid.RaidAction
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.model.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The rooms are an entry hall, a living room, an office, a kitchen and a storeroom, and some are given another type here. */
class FeaturesTest : RaidTest() {
    private inline fun <reified T : FeatureType> rule(type: String) = content.buildings.getValue(BuildingTypeId("building.$type")).feature as T

    private fun GameState.withRoom(room: Int, type: RoomTypeId, seen: Boolean = false) = copy(
        raid = raid.copy(building = raid.building.copy(rooms = raid.building.rooms.map { if (it.id == RoomId(room)) it.copy(type = type, seen = it.seen || seen) else it })),
    )

    private fun GameState.can() = RaidAction.UseFeature in engine.legalActions(this)

    @Test
    fun `a bell wakes everybody and draws them to one room for a while`() {
        for (type in listOf("church", "school")) {
            val bell = rule<Bell>(type)
            val state = start(enemies = listOf(sleeper(1, 3), awake(2, 3))).withFeature(type, 0).withRoom(1, bell.to)
            val step = state.after(RaidAction.UseFeature)
            assertEquals(bell.use.noise, step.state.raid.noise)
            assertEquals(engine.noiseAhead(state, RaidAction.UseFeature).to, step.state.raid.noise)
            assertTrue(step.state.raid.enemies.all { it.awake })
            val lure = step.state.raid.lures.single()
            assertEquals(RoomId(1) to bell.lastsTurns, lure.room to lure.until - lure.from)
            for (move in engine.nextMoves(step.state).values) assertTrue(move is EnemyMove.Walk || move is EnemyMove.Listen, "$move")
            assertTrue(!step.state.can())
            assertTrue(!start(room = 1).withFeature(type, 0).withRoom(1, bell.to).can())
        }
    }

    @Test
    fun `a lever makes the prize easy to open, and lets some of the dead out`() {
        val lever = rule<Lever>("police_station")
        val prize = Prize(RoomId(0), listOf(ItemStack(jug, 1)))
        val state = start().withFeature("police_station", 0, prize).withRoom(3, lever.frees)
        // It opens without the lever too, at a price.
        assertEquals(lever.forced, engine.cost(state, RaidAction.OpenPrize))
        assertTrue(RaidAction.OpenPrize in engine.legalActions(state))
        val step = state.after(RaidAction.UseFeature)
        assertEquals(List(lever.cells) { RoomId(3) }, step.state.raid.enemies.map { it.room })
        assertEquals(lever.cells, step.all<CombatEvent.EnemyFreed>().size)
        assertTrue(step.state.raid.enemies.none { it.awake })
        assertEquals(step.state.raid.enemies.size, step.state.raid.enemies.map { it.id }.toSet().size)
        assertEquals(rules.actions.openPrize, engine.cost(step.state, RaidAction.OpenPrize))
    }

    @Test
    fun `an alarm rings from when the prize is opened until it is smashed`() {
        val alarm = rule<Alarm>("pharmacy")
        val state = start().withFeature("pharmacy", 0, Prize(RoomId(0), listOf(ItemStack(jug, 1))))
        assertTrue(!state.can() && !engine.alarmRings(state))
        val open = state.after(RaidAction.OpenPrize)
        assertEquals(rules.actions.openPrize.turns, open.all<RaidEvent.AlarmRang>().size)
        assertEquals(engine.noiseAhead(state, RaidAction.OpenPrize).to, open.state.raid.noise)
        val search = RaidAction.Search(SearchCare.CAREFUL)
        val ringing = open.state.after(search)
        assertEquals(engine.cost(open.state, search).turns, ringing.all<RaidEvent.AlarmRang>().size)
        assertEquals(engine.noiseAhead(open.state, search).to, ringing.state.raid.noise)
        val smashed = open.state.after(RaidAction.UseFeature)
        assertEquals(alarm.use, engine.cost(open.state, RaidAction.UseFeature))
        assertEquals(engine.noiseAhead(open.state, RaidAction.UseFeature).to, smashed.state.raid.noise)
        assertEquals(emptyList(), smashed.state.after(search).all<RaidEvent.AlarmRang>())
        // It can be left ringing.
        assertTrue(RaidAction.Leave(frontDoor) in engine.legalActions(open.state))
    }

    @Test
    fun `a bench makes one weapon hit harder for as long as it is carried`() {
        val bench = rule<Bench>("hardware_store")
        fun Span.more() = Span(min + bench.moreDamage, max + bench.moreDamage)
        val state = start(pack = bat + pistol).withFeature("hardware_store", 0)
        val item = bat.single().item
        val step = state.after(RaidAction.UseFeature)
        assertEquals(mapOf(item to 1), step.state.survivor.honed)
        assertEquals(engine.attackWith(state, item).damage.more(), engine.attackWith(step.state, item).damage)
        assertEquals(engine.attackWith(state, pistol.first().item), engine.attackWith(step.state, pistol.first().item))
        assertTrue(!step.state.can())
        assertTrue(!start(pack = pistol).withFeature("hardware_store", 0).can() && !start().withFeature("hardware_store", 0).can())
        assertTrue(!state.copy(people = state.people.withPerson(state.survivor.copy(honed = mapOf(item to rules.home.bench.mostTimes)))).can())
    }

    @Test
    fun `a shot into the gas from the next room clears it`() {
        val gas = rule<Gas>("diner")
        // The living room is next to the entry hall.
        val state = start(pack = pistol, enemies = listOf(awake(1, 1), sleeper(2, 1), awake(3, 3))).withFeature("diner", 1)
        assertTrue(!state.can(), "it has not been seen")
        val sight = state.withRoom(1, gas.room, seen = true)
        assertEquals(ActionCost(engine.attackWith(sight, pistol.first().item).turns, gas.noise), engine.cost(sight, RaidAction.UseFeature))
        val step = sight.after(RaidAction.UseFeature)
        assertEquals(listOf(EnemyId(3)), step.state.raid.enemies.map { it.id })
        assertEquals(RaidStatus.ACTIVE to 10, step.state.raid.status to step.state.survivor.health)
        assertEquals(1, step.all<GearEvent.ItemUsed>().size)
        assertNull(engine.feature(step.state))
        assertTrue(!start(enemies = listOf(awake(1, 1))).withFeature("diner", 1).withRoom(1, gas.room, seen = true).can(), "without a gun")
    }

    @Test
    fun `a shot in the middle of the gas kills everybody, whether or not it hits`() {
        val state = start(pack = pistol, enemies = listOf(awake(1, 0, waits = 9), awake(2, 0, waits = 9), awake(3, 3))).withFeature("diner", 0)
        for (seed in 1L..20L) {
            val step = state.after(CombatAction.Shoot(EnemyId(1)), seed)
            assertEquals(RaidStatus.DIED to 0, step.state.raid.status to step.state.survivor.health)
            assertEquals(listOf(EnemyId(3)), step.state.raid.enemies.map { it.id })
            assertEquals(1, step.all<RaidEvent.SurvivorDied>().size)
        }
        assertEquals(RaidStatus.ACTIVE, state.after(CombatAction.Strike(EnemyId(1))).state.raid.status)
    }

    @Test
    fun `nothing is used in a fight`() {
        for ((type, room) in listOf("church" to 0, "police_station" to 0, "hardware_store" to 0)) {
            assertTrue(!start(pack = bat, enemies = listOf(awake(1, 0))).withFeature(type, room).can(), type)
        }
    }
}
