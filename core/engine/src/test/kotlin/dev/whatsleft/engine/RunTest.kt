package dev.whatsleft.engine

import dev.whatsleft.model.*
import kotlin.test.Test
import kotlin.test.assertEquals

class RunTest : RaidTest() {
    private val run = rules.run
    private val usual = building(2, "pharmacy")
    private val risky = building(3, "clinic", risky = true)
    private val goOn = GameAction.GoOn(BuildingId(2))
    private val jerky = ItemTypeId("item.jerky")

    /** Out of the first building, late, hurt and loud. */
    private fun between(health: Int = 4, pack: List<ItemStack> = bat, searched: Int = 0): GameState {
        val inside = start(turn = 40, noise = 60, health = health, stamina = 3, pack = pack, ahead = listOf(usual, risky))
        val rooms = inside.raid.building.rooms.mapIndexed { index, room -> if (index < searched) room.copy(search = SearchState.SEARCHED_FAST) else room }
        return inside.copy(raid = inside.raid.copy(building = inside.raid.building.copy(rooms = rooms))).after(GameAction.Leave(frontDoor)).state
    }

    @Test
    fun `between buildings the only choice is where to go, and it takes no time`() {
        val between = between()
        assertEquals(true to false, between.isBetweenBuildings to between.isOver)
        assertEquals(listOf<GameAction>(goOn, GameAction.GoOn(BuildingId(3))), engine.legalActions(between))
        assertEquals(null, engine.chance(between, goOn))
        assertEquals(0 to 0, engine.cost(between, goOn).let { it.turns to it.noise })
    }

    @Test
    fun `going on carries the survivor over, starts the noise again and has two more ahead`() {
        val between = between(pack = bat + ItemStack(beans, 1))
        val step = between.after(GameAction.GoOn(BuildingId(3)))
        assertEquals(between.turn, step.state.turn)
        assertEquals(risky.copy(startedAt = 41), step.state.raid)
        assertEquals(listOf(BuildingTypeId("building.house")), step.state.run.behind)
        assertEquals(listOf(4, 5), step.state.run.ahead.map { it.building.id.value })
        assertEquals(bat to bat.single().item, step.state.survivor.let { it.pack to it.inHand })
        assertEquals(GameEvent.BuildingEntered(BuildingId(3)), step.events.last())
    }

    @Test
    fun `a meal on the way gives back health and stamina, and the least useful food goes first`() {
        val between = between(pack = listOf(ItemStack(beans, 2), ItemStack(jerky, 2)))
        assertEquals(jerky, engine.meal(between))
        val step = between.after(goOn)
        assertEquals(listOf(ItemStack(beans, 2), ItemStack(jerky, 1)), step.state.survivor.pack)
        assertEquals(4 + run.mealHealth to 3 + run.mealStamina, step.state.survivor.let { it.health to it.stamina })
        assertEquals(emptyList(), step.all<GameEvent.SurvivorWentHungry>())
    }

    @Test
    fun `without food going on costs health`() {
        val step = between(pack = listOf(ItemStack(jug, 1))).after(goOn)
        assertEquals(4 - run.hungryDamage to 3, step.state.survivor.let { it.health to it.stamina })
        assertEquals(listOf(GameEvent.SurvivorWentHungry(run.hungryDamage)), step.all<GameEvent.SurvivorWentHungry>())
        assertEquals(BuildingId(2), step.state.raid.building.id)
    }

    @Test
    fun `hunger stops at 1 health, so a run ends in a room`() {
        for (health in 1..run.hungryDamage) {
            val step = between(health = health).after(goOn)
            assertEquals(1 to BuildingId(2), step.state.survivor.health to step.state.raid.building.id)
            assertEquals(listOf(GameEvent.SurvivorWentHungry(health - 1)), step.all<GameEvent.SurvivorWentHungry>())
            assertEquals(RaidStatus.ACTIVE, step.state.raid.status)
        }
    }

    @Test
    fun `a building counts once enough rooms were searched, and only for one who got out`() {
        assertEquals(0, between(searched = run.roomsToCount - 1).run.score)
        val out = between(searched = run.roomsToCount)
        assertEquals(1, out.run.score)
        val on = out.after(goOn).state
        assertEquals(1, on.run.score)
        assertEquals(1, on.after(GameAction.Leave(frontDoor)).state.run.score)
    }

    @Test
    fun `the prize holds what it says, teaches something once the survivor is out, and counts double in a risky building`() {
        for (risky in listOf(false, true)) {
            val before = start(room = 3, ahead = listOf(usual, this.risky)).let { it.copy(raid = it.raid.copy(risky = risky)) }
            assertEquals(rules.actions.openPrize, engine.cost(before, GameAction.OpenPrize))
            val step = before.after(GameAction.OpenPrize)
            assertEquals(before.raid.building.prize.holds, step.state.survivor.pack)
            assertEquals(Prize(RoomId(3), emptyList(), opened = true), step.state.raid.building.prize)
            assertEquals(false, GameAction.OpenPrize in engine.legalActions(step.state))
            val worth = if (risky) run.risky.prizeCounts else 1
            assertEquals(worth to 0, engine.worth(step.state) to step.state.run.prizes)
            val out = step.state.after(GameAction.Move(PassageId(4), Pace.WALK)).state.after(GameAction.Move(hallDoor, Pace.WALK)).state.after(GameAction.Leave(frontDoor)).state
            assertEquals(worth to 1, out.run.score to out.run.prizes)
            assertEquals(run.lessonsOffered, engine.legalActions(out).count { it is GameAction.Learn })
        }
        assertEquals(false, GameAction.OpenPrize in engine.legalActions(start(room = 1)))
    }

    @Test
    fun `what does not fit in the pack stays on the floor beside the prize, and whoever sleeps there wakes`() {
        val full = start(room = 3, pack = listOf(ItemStack(beans, rules.pack.slots - 2)), enemies = listOf(sleeper(1, 3), sleeper(2, 1)))
        assertEquals(1, engine.wokenBySearch(full))
        val step = full.after(GameAction.OpenPrize)
        assertEquals(listOf(ItemStack(ItemTypeId("item.shotgun_shells"), 4)), step.state.raid.building.rooms[3].floor)
        assertEquals(listOf(true, false), step.state.raid.enemies.map { it.awake })
    }

    @Test
    fun `the dead drawn by time are counted from the door of each building`() {
        val wanderers = rules.wanderers
        var state = between().after(goOn).state
        val due = 41 + wanderers.firstAtTurn
        assertEquals(due, engine.nextWanderer(state))
        while (state.turn < due) {
            val step = state.after(GameAction.Move(hallDoor, Pace.WALK))
            val expected = if (step.state.turn == due - wanderers.noticedTurnsAhead) 1 else 0
            assertEquals(expected, step.all<GameEvent.ArrivalExpected>().size, "turn ${step.state.turn}")
            assertEquals(if (step.state.turn == due) 1 else 0, step.all<GameEvent.ArrivalReached>().size)
            state = step.state.copy(raid = step.state.raid.copy(noise = 0))
        }
        assertEquals(due + wanderers.everyTurns, engine.nextWanderer(state))
    }

    @Test
    fun `dying ends the run, whatever is still ahead`() {
        val dead = start(health = 1, enemies = listOf(awake(1, room = 0, waits = 1)), ahead = listOf(usual, risky))
            .after(GameAction.Strike(EnemyId(1))).state
        assertEquals(RaidStatus.DIED, dead.raid.status)
        assertEquals(true to 0, dead.isOver to dead.run.score)
        assertEquals(emptyList(), engine.legalActions(dead))
    }
}
