package dev.whatsleft.engine

import dev.whatsleft.content.Product
import dev.whatsleft.engine.combat.CombatEvent
import dev.whatsleft.engine.combat.EnemyMove
import dev.whatsleft.engine.gear.GearAction
import dev.whatsleft.engine.gear.GearEvent
import dev.whatsleft.engine.gear.drop
import dev.whatsleft.engine.gear.take
import dev.whatsleft.engine.raid.RaidAction
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.model.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CraftingTest : RaidTest() {
    private fun items(vararg names: String) = names.map { ItemStack(ItemTypeId("item.$it"), 1) }

    private val planks = items("boards", "nails", "hammer")
    private val trap = items("duct_tape", "nails")
    private val kitchenDoor = PassageId(4)
    private val boardUp = RecipeId("recipe.board_up")
    private val rig = GearAction.Craft(RecipeId("recipe.noise_lure"), door = null)
    private val blows = (content.recipes.getValue(boardUp).makes as Product.Barricade).holdsBlows
    private val lure = content.recipes.getValue(rig.recipe).makes as Product.Lure
    private val shambler = rules.enemies.shambler
    private val wait = RaidAction.Search(SearchCare.FAST)

    private fun crafts(state: GameState) = engine.legalActions(state).filterIsInstance<GearAction.Craft>()
    private fun GameState.nextMove() = engine.nextMoves(this).getValue(EnemyId(1))
    private fun GameState.door(id: PassageId) = raid.passage(id) as Door
    private fun GameState.enemyRoom() = raid.enemies.single().room.value

    /** The survivor stays put for [turns], doing something that takes one turn and changes nothing that matters here. */
    private fun GameState.pass(turns: Int): Pair<GameState, List<GameEvent>> =
        (1..turns).fold(this to emptyList()) { (state, events), _ ->
            val searchable = state.copy(
                raid = state.raid.copy(
                    noise = 0,
                    building = state.raid.building.copy(rooms = state.raid.building.rooms.map { it.copy(search = SearchState.UNTOUCHED) }),
                ),
            )
            searchable.after(wait).let { it.state to events + it.events }
        }

    @Test
    fun `only what can be made right now is offered`() {
        fun doors(vararg pack: String, room: Int = 1) = crafts(start(room, pack = items(*pack))).map { it.door }
        // Not on the locked door, which already keeps the dead out.
        assertEquals(listOf<PassageId?>(hallDoor, kitchenDoor), doors("boards", "nails", "hammer"))
        assertEquals(listOf<PassageId?>(hallDoor, kitchenDoor), doors("boards", "nails", "fire_axe"))
        assertEquals(emptyList(), doors("boards", "nails", "screwdriver"))
        assertEquals(emptyList(), doors("boards", "hammer"))
        // Not on the front door either.
        assertEquals(listOf<PassageId?>(hallDoor), doors("boards", "nails", "hammer", room = 0))
        assertEquals(listOf<PassageId?>(null), doors("duct_tape", "nails"))
        assertEquals(emptyList(), crafts(start(1, pack = planks + trap, enemies = listOf(awake(1, room = 1)))))
    }

    @Test
    fun `board armor goes in the pack and takes the room of its boards`() {
        val step = start(1, pack = items("boards", "rope")).after(GearAction.Craft(RecipeId("recipe.board_armor"), door = null))
        assertEquals(items("board_armor"), step.state.survivor.pack)
        assertTrue(GearAction.WearItem(ItemTypeId("item.board_armor")) in engine.legalActions(step.state))
    }

    @Test
    fun `boarding up uses the parts, keeps the tool and shuts the door`() {
        val action = GearAction.Craft(boardUp, hallDoor)
        val step = start(1, pack = planks).after(action)
        assertEquals(planks.drop(2), step.state.survivor.pack)
        assertEquals(planks.take(2).map { it.item }, step.all<GearEvent.ItemUsed>().map { it.item })
        // There was no noise yet to fall while the turns passed.
        assertEquals(content.recipes.getValue(boardUp).let { it.turns to it.noise }, step.state.turn to step.state.raid.noise)
        assertTrue(engine.legalActions(step.state).none { it is RaidAction.Move && it.through == hallDoor })
        assertEquals(emptyList(), crafts(step.state))
    }

    @Test
    fun `the dead pound on the boards until they give way`() {
        val boarded = start(1, pack = planks, enemies = listOf(awake(1, room = 3))).after(GearAction.Craft(boardUp, kitchenDoor)).state
        // Its first blow falls while the last nails go in.
        assertEquals(blows - 1, boarded.door(kitchenDoor).boards)
        assertEquals(EnemyMove.StrikeBoards(kitchenDoor, inTurns = shambler.turnsPerMove), boarded.nextMove())
        val (almost, _) = boarded.pass((blows - 1) * shambler.turnsPerMove - 1)
        assertEquals(1 to 3, almost.door(kitchenDoor).boards to almost.enemyRoom())
        val (through, events) = almost.pass(1)
        assertEquals(listOf(0), events.filterIsInstance<RaidEvent.BoardsStruck>().map { it.left })
        assertEquals(DoorState.BROKEN to 0, through.door(kitchenDoor).let { it.state to it.boards })
        assertEquals(EnemyMove.Walk(kitchenDoor, RoomId(1), inTurns = shambler.turnsPerMove), through.nextMove())
    }

    @Test
    fun `an open way around is taken before the boards`() {
        val around = start(1, enemies = listOf(awake(1, room = 3))).let { state ->
            val passages = state.raid.building.passages.map { if (it.id == kitchenDoor) (it as Door).copy(boards = 4) else it } +
                Door(PassageId(6), RoomId(3), RoomId(0), DoorState.UNLOCKED, key = null, spot)
            state.copy(raid = state.raid.copy(building = state.raid.building.copy(passages = passages)))
        }
        assertEquals(EnemyMove.Walk(PassageId(6), RoomId(0), inTurns = 2), around.nextMove())
    }

    @Test
    fun `boards can always be taken down, even without energy`() {
        val shut = start(3, energy = 0, pack = planks).after(GearAction.Craft(boardUp, kitchenDoor)).state
        val step = shut.after(RaidAction.TakeDownBoards(kitchenDoor))
        assertEquals(listOf(RaidEvent.BoardsTakenDown(kitchenDoor)), step.all<RaidEvent.BoardsTakenDown>())
        assertEquals(DoorState.UNLOCKED to 0, step.state.door(kitchenDoor).let { it.state to it.boards })
        assertTrue(RaidAction.Move(kitchenDoor, Pace.WALK) in engine.legalActions(step.state))
    }

    @Test
    fun `a lure goes off later, in the room it was made in`() {
        val rigged = start(1, pack = trap).after(rig).state
        assertEquals(emptyList(), rigged.survivor.pack)
        val goesOff = rigged.turn + lure.goesOffAfterTurns
        assertEquals(listOf(Lure(RoomId(1), lure.noise, goesOff, goesOff + lure.lastsTurns)), rigged.raid.lures)
        val (before, quiet) = rigged.pass(lure.goesOffAfterTurns - 1)
        assertEquals(emptyList(), quiet.filterIsInstance<RaidEvent.LureWentOff>())
        val (_, loud) = before.pass(1)
        assertEquals(listOf(RaidEvent.LureWentOff(RoomId(1))), loud.filterIsInstance<RaidEvent.LureWentOff>())
        assertTrue(loud.filterIsInstance<RaidEvent.NoiseChanged>().any { it.to - it.from == lure.noise })
    }

    @Test
    fun `the dead go to a lure instead of the survivor, stay for a while and then come back`() {
        // The survivor is in the entry, the lure is in the kitchen, and one of the dead is between them.
        val state = start(0, lures = listOf(Lure(RoomId(3), noise = 0, from = 1, until = 9)), enemies = listOf(awake(1, room = 1)))
        assertEquals(EnemyMove.Walk(kitchenDoor, RoomId(3), inTurns = 2), state.nextMove())
        val (there, _) = state.pass(2)
        assertEquals(3, there.enemyRoom())
        assertEquals(EnemyMove.Listen(turnsLeft = 7), there.nextMove())
        val (over, _) = there.pass(5)
        assertEquals(3, over.enemyRoom())
        assertEquals(EnemyMove.Walk(kitchenDoor, RoomId(1), inTurns = 2), over.nextMove())
        assertEquals(1, over.pass(2).first.enemyRoom())
    }

    @Test
    fun `a lure does not draw what is in front of the survivor, nor what cannot get to it`() {
        val loud = listOf(Lure(RoomId(3), noise = 0, from = 0, until = 9))
        assertEquals(EnemyMove.Hit(inTurns = 2), start(1, lures = loud, enemies = listOf(awake(1, room = 1))).nextMove())
        val shutAway = listOf(Lure(RoomId(4), noise = 0, from = 0, until = 9))
        assertEquals(
            EnemyMove.Walk(kitchenDoor, RoomId(1), inTurns = 2),
            start(0, lures = shutAway, enemies = listOf(awake(1, room = 3))).nextMove(),
        )
    }

    @Test
    fun `a lure wakes the sleepers near it, not those near the survivor`() {
        fun woken(lureRoom: Int, sleeperRoom: Int) = start(
            4, noise = rules.noise.wakeSleepers.at - 1, enemies = listOf(sleeper(1, sleeperRoom)),
            lures = listOf(Lure(RoomId(lureRoom), noise = 5, from = 1, until = 2)),
        ).after(RaidAction.BreakWindow(window)).events.takeWhile { it !is RaidEvent.NoiseChanged || it.from < 30 }
            .filterIsInstance<CombatEvent.EnemyWoke>().size
        assertEquals(1, woken(lureRoom = 0, sleeperRoom = 3))
        assertEquals(0, woken(lureRoom = 0, sleeperRoom = 4))
    }

    /** What the screen promises about the next move has to hold while boards and lures come and go. */
    @Test
    fun `every shown move comes true when the survivor stays`() {
        for (from in 1..5) for (length in 1..6) for (kind in EnemyKind.entries) {
            var state = start(0, health = 1_000, lures = listOf(Lure(RoomId(3), 0, from, from + length)), enemies = listOf(awake(1, 1, kind)))
            repeat(12) {
                // It is here, and only a fight is left.
                if (engine.isFight(state)) return@repeat
                val move = state.nextMove()
                val room = state.enemyRoom()
                val inTurns = (move as? EnemyMove.Walk)?.inTurns ?: return@repeat run { state = state.pass(1).first }
                val (later, _) = state.pass(inTurns - 1)
                assertEquals(room, later.enemyRoom())
                state = later.pass(1).first
                assertEquals(move.to.value, state.enemyRoom(), "$kind, lure from $from for $length")
            }
        }
    }
}
