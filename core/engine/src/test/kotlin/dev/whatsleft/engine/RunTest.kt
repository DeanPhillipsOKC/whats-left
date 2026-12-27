package dev.whatsleft.engine

import dev.whatsleft.model.*
import kotlin.test.Test
import kotlin.test.assertEquals

class RunTest : RaidTest() {
    private val next = start().raid.let { it.copy(building = it.building.copy(BuildingId(2), BuildingTypeId("building.pharmacy"))) }
    private val choices = listOf(GameAction.GoOn, GameAction.Stop)

    /** Out of the first of two buildings, late, hurt and loud. */
    private val between = start(turn = 40, noise = 60, health = 4, stamina = 3, pack = bat, ahead = listOf(next))
        .after(GameAction.Leave(frontDoor)).state

    @Test
    fun `between buildings the only choices are going on and stopping`() {
        assertEquals(true to false, between.isBetweenBuildings to between.isOver)
        assertEquals(choices, engine.legalActions(between))
        for (choice in choices) {
            assertEquals(null, engine.chance(between, choice))
            assertEquals(0 to 0, engine.cost(between, choice).let { it.turns to it.noise })
        }
    }

    @Test
    fun `going on carries the survivor over and starts the noise again`() {
        val step = between.after(GameAction.GoOn)
        assertEquals(between.survivor, step.state.survivor)
        assertEquals(between.turn, step.state.turn)
        assertEquals(next.copy(startedAt = 41), step.state.raid)
        assertEquals(0, step.state.raid.noise)
        assertEquals(Run(listOf(BuildingTypeId("building.house")), emptyList(), stopped = false), step.state.run)
        assertEquals(listOf<GameEvent>(GameEvent.BuildingEntered(BuildingId(2))), step.events)
    }

    @Test
    fun `the dead drawn by time are counted from the door of each building`() {
        val wanderers = rules.wanderers
        var state = between.after(GameAction.GoOn).state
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
    fun `stopping ends the run with everything carried`() {
        val step = between.after(GameAction.Stop)
        assertEquals(between.copy(run = between.run.copy(stopped = true)), step.state)
        assertEquals(listOf<GameEvent>(GameEvent.RunStopped), step.events)
        assertEquals(true, step.state.isOver)
        assertEquals(emptyList(), engine.legalActions(step.state))
    }

    @Test
    fun `leaving the last building ends the run`() {
        val out = between.after(GameAction.GoOn).state.after(GameAction.Leave(frontDoor)).state
        assertEquals(true, out.isOver)
        assertEquals(emptyList(), engine.legalActions(out))
    }

    @Test
    fun `dying ends the run, whatever is still ahead`() {
        val dead = start(health = 1, enemies = listOf(awake(1, room = 0, waits = 1)), ahead = listOf(next))
            .after(GameAction.Strike(EnemyId(1))).state
        assertEquals(RaidStatus.DIED, dead.raid.status)
        assertEquals(true, dead.isOver)
        assertEquals(emptyList(), engine.legalActions(dead))
    }
}
