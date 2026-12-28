package dev.whatsleft.engine

import dev.whatsleft.content.Span
import dev.whatsleft.engine.combat.EnemyMove
import dev.whatsleft.model.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NewKindsTest : RaidTest() {
    private val strike = GameAction.Strike(EnemyId(1))
    private val shoot = GameAction.Shoot(EnemyId(1))

    private fun facing(kind: EnemyKind, pack: List<ItemStack> = emptyList(), enemyHealth: Int = 1, health: Int = 10, waits: Int = 9) =
        start(health = health, pack = pack, enemies = listOf(awake(1, room = 0, kind, waits).copy(health = enemyHealth)))

    /** The first seed for which the attack hits. */
    private fun GameState.hitting(action: GameAction) = (1L..50L).map { after(action, it) }.first { it.all<GameEvent.OddsRolled>().single().success }

    @Test
    fun `a screamer makes noise on every turn that it sees the survivor, and the button says so`() {
        val screams = rules.enemies.screamer.screams
        // Changing weapons is all that a fight leaves time for.
        val state = facing(EnemyKind.SCREAMER, pack = bat + pistol)
        val use = engine.legalActions(state).first { it is GameAction.HoldItem }
        val step = state.after(use)
        assertEquals(engine.cost(state, use).turns, step.all<GameEvent.EnemyScreamed>().size)
        assertEquals(step.state.raid.noise, engine.noiseAhead(state, use).to)
        assertTrue(step.state.raid.noise >= screams)
    }

    @Test
    fun `a screamer is quiet once it is dead, reeling or in another room`() {
        val screamer = facing(EnemyKind.SCREAMER)
        assertEquals(emptyList(), screamer.hitting(strike).all<GameEvent.EnemyScreamed>())
        assertEquals(emptyList(), screamer.hitting(GameAction.Shove(EnemyId(1), hallDoor)).all<GameEvent.EnemyScreamed>())
        assertEquals(emptyList(), screamer.after(GameAction.SprintPast(hallDoor)).all<GameEvent.EnemyScreamed>())
        assertEquals(rules.actions.sprintPast.noise, engine.noiseAhead(screamer, GameAction.SprintPast(hallDoor)).to)
    }

    @Test
    fun `riot armor takes something off every hit, down to nothing`() {
        assertEquals(1, rules.enemies.riotDead.blocks)
        val bare = facing(EnemyKind.RIOT_DEAD, enemyHealth = 5)
        assertEquals(Span(0, 1), engine.damage(bare, strike))
        val stopped = (1L..100L).map { bare.after(strike, it) }.first { step -> step.all<GameEvent.EnemyHurt>().any { it.damage == 0 } }
        assertEquals(5, stopped.state.raid.enemies.single().health)
        val usual = engine.damage(facing(EnemyKind.SHAMBLER, pistol), shoot)!!
        assertEquals(Span(usual.min - 1, usual.max - 1), engine.damage(facing(EnemyKind.RIOT_DEAD, pistol), shoot))
    }

    @Test
    fun `a bloater hurts whoever kills it up close, but not whoever shoots it`() {
        val bursts = rules.enemies.bloater.bursts
        val up = facing(EnemyKind.BLOATER, bat).hitting(strike)
        assertEquals(10 - bursts, up.state.survivor.health)
        assertEquals(listOf(GameEvent.EnemyBurst(EnemyId(1))), up.all<GameEvent.EnemyBurst>())
        assertEquals(10, facing(EnemyKind.BLOATER, pistol).hitting(shoot).state.survivor.health)
        assertEquals(10, facing(EnemyKind.BLOATER, bat, enemyHealth = 9).hitting(strike).state.survivor.health)
    }

    @Test
    fun `a bloater can kill, and then nothing more happens`() {
        val step = facing(EnemyKind.BLOATER, bat, health = 1).hitting(strike)
        assertEquals(RaidStatus.DIED, step.state.raid.status)
        assertEquals(1, step.all<GameEvent.SurvivorDied>().size)
        assertEquals(1, step.state.turn)
        assertEquals(0, step.state.raid.noise)
    }

    @Test
    fun `a crawler shows nowhere until its room is searched, and noise does not bring it out`() {
        val crawler = Enemy(EnemyId(1), EnemyKind.CRAWLER, RoomId(0), health = 2, awake = false, waits = rules.enemies.crawler.turnsPerMove, staggered = false)
        val state = start(enemies = listOf(crawler), pack = bat, noise = rules.noise.wakeSleepers.at - 1)
        assertTrue(crawler.isHidden)
        assertEquals(engine.legalActions(state.copy(raid = state.raid.copy(enemies = emptyList()))), engine.legalActions(state))
        assertEquals(0, engine.wokenBySearch(state))
        val loud = state.after(GameAction.Move(hallDoor, Pace.WALK))
        assertTrue(loud.all<GameEvent.NoiseThresholdCrossed>().isNotEmpty())
        assertTrue(loud.state.raid.enemies.single().isHidden)

        for (search in listOf(GameAction.Search(SearchCare.CAREFUL), GameAction.Search(SearchCare.FAST))) {
            val found = state.after(search)
            assertEquals(listOf(GameEvent.EnemyWoke(EnemyId(1))), found.all<GameEvent.EnemyWoke>())
            // There is always a turn left to do something about it.
            assertEquals(10, found.state.survivor.health)
            assertTrue(engine.nextMoves(found.state).getValue(EnemyId(1)) is EnemyMove.Hit)
        }
    }
}
