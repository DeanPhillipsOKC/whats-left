package dev.whatsleft.engine.indoors

import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.model.DoorState
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.Facing
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Mood
import dev.whatsleft.model.Place
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Done when, W-118: what the dead notice, how long they remember it, and whom they take along. */
class SensesTest : TwoRooms() {
    private val senses = rules.senses

    @Test
    fun `one that stands around sees only in front of it, and not across a large room`() {
        fun notices(you: Place, facing: Facing) = rooms(you, dead(1, 16, 16, mood = Mood.IDLE, facing = facing)).passes().events.any { it is FightEvent.DeadNoticed }
        assertTrue(notices(Place(28, 16), Facing(1, 0)))
        assertTrue(notices(Place(28, 20), Facing(1, 0)))
        // Beside it and behind it.
        assertTrue(!notices(Place(16, 28), Facing(1, 0)))
        assertTrue(!notices(Place(6, 16), Facing(1, 0)))
        assertEquals(5.5, senses.sees / 4.0)
        assertTrue(!rooms(Place(2, 28), dead(1, 28, 28, mood = Mood.IDLE, facing = Facing(-1, 0))).passes().events.any { it is FightEvent.DeadNoticed })
    }

    @Test
    fun `whoever is out of sight for five turns is forgotten, and until then it goes to where it saw them last`() {
        val shut = way.copy(state = DoorState.LOCKED)
        var state = rooms(Place(4, 4), dead(1, 50, 28).copy(goes = Place(38, 12)), door = shut)
        for (turn in 1..<senses.forgets) {
            state = state.passes().state
            assertEquals(Mood.HUNTING to turn, state.dead(1).run { mood to lost })
        }
        assertTrue(state.dead(1).at.squares(Place(38, 12)) <= 36, "${state.dead(1).at}")
        val last = state.passes()
        assertEquals(listOf(EnemyId(1)), last.events.filterIsInstance<FightEvent.DeadLost>().map { it.target })
        assertEquals(Mood.IDLE to null, last.state.dead(1).run { mood to after })
    }

    @Test
    fun `one that is after you takes along whoever stands right beside it, and nobody else`() {
        val back = Facing(1, 0)
        val state = rooms(Place(4, 16), dead(1, 24, 16), dead(2, 19, 20, mood = Mood.IDLE, facing = back), dead(3, 28, 30, mood = Mood.IDLE, facing = back)).passes().state
        assertEquals(Place(4, 16), state.dead(2).goes)
        assertEquals(null, state.dead(3).goes)
        // It doesn't know why it goes there, until it sees somebody for itself.
        assertEquals(Mood.IDLE, state.dead(2).mood)
        assertTrue(state.passes().state.dead(2).at.x < 19)
    }

    @Test
    fun `shamblers go less than half as fast as you, die from one good hit with a bat, and take 1 of 10 health`() {
        val shambler = rules.kinds.getValue(EnemyKind.SHAMBLER)
        assertTrue(2 * shambler.points < rules.walk)
        assertEquals(1 to 10, shambler.bite to content.rules.survivor.health)
        assertTrue(content.items.getValue(ItemTypeId("item.baseball_bat")).attack!!.hits >= shambler.health)
        assertTrue(rooms(Place(4, 16), dead(1, 8, 16)).let { engine.isLegal(it, FightAction.Strike(YOU, EnemyId(1))) })
    }

    private fun Place.squares(to: Place) = (x - to.x) * (x - to.x) + (y - to.y) * (y - to.y)
}
