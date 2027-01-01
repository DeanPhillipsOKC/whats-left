package dev.whatsleft.app.raid

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import dev.whatsleft.app.home.HomeGame
import dev.whatsleft.app.home.HomeScreen
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.model.BackgroundId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.withPerson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** W-124: whatever opens can be closed again without choosing anything, by something that can be seen and by the phone. */
class WayOutTest : Drawn() {
    private val chosen = mutableListOf<GameAction>()

    @Composable
    private fun Raid(game: RaidGame) = RaidScreen(game, {}, { chosen += it.action }, {}, {}, {})

    private val calm by lazy { firstMoment("calm") { !it.view.fighting && it.view.status == RaidStatus.ACTIVE && it.view.orders.isEmpty() && it.view.startPick(null) == Pick.Here && it.row(Pick.Here)[3].opens.size == 4 && it.view.subjects.any { thing -> thing.pick is Pick.Way } } }

    @Test
    fun `every way out of tactics works, and nothing is chosen on it`() {
        val fight = firstMoment("every-way-out-of-tactics-works-and-nothing-is-chosen-on-it") { it.view.fighting && it.row(it.view.startPick(null))[4].opens.size >= 3 && it.view.risk < it.view.health.value }
        for ((game, at) in listOf(fight to 4, calm to 3)) {
            show { Raid(game.still()) }
            val before = buttons()
            val tactics = game.row(game.view.startPick(null))[at].opens
            fun closes(how: String, close: () -> Unit) {
                assertEquals("Tactics", before[at])
                press("Tactics")
                assertEquals(tactics.map { it.words }.toMutableList().also { it.add(minOf(at, it.size), "Back") }, buttons())
                close()
                compose.waitForIdle()
                assertEquals(how, before, buttons())
                assertEquals(how, emptyList<GameAction>(), chosen)
            }
            val place = compose.onAllNodes(hasTestTag("big")).fetchSemanticsNodes()[at].boundsInRoot
            closes("the button") {
                assertEquals(place, compose.onAllNodes(hasTestTag("big") and hasContentDescription("Back")).fetchSemanticsNodes().single().boundsInRoot)
                press("Back")
            }
            closes("the phone", ::back)
            // All over the map, on the meters, on a face, and on the paper above the buttons.
            val size = compose.onRoot().fetchSemanticsNode().size
            for (across in 1..7 step 3) for (down in 0..8) {
                val point = Offset(size.width * across / 8f, 100 + (place.top - 104) * down / 8f)
                closes("a tap at $point") { compose.onRoot().performTouchInput { click(point) } }
            }
            press("Tactics")
            press("Wait")
            assertEquals(1, chosen.size)
            chosen.clear()
        }
    }

    /** It opens and closes twice: once by what can be seen, and once by the phone. */
    private fun check(name: String, open: () -> Unit, isOpen: () -> Boolean, close: () -> Unit) {
        fun settle() {
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(1_000)
            compose.waitForIdle()
        }
        val before = buttons()
        for ((way, closes) in listOf("what can be seen" to close, "the phone" to ::back)) {
            assertFalse("$name is open too early", isOpen())
            open()
            settle()
            assertTrue("$name doesn’t open", isOpen())
            closes()
            settle()
            assertFalse("$name stays open after $way", isOpen())
            assertEquals(name, before, buttons())
            assertEquals(name, emptyList<GameAction>(), chosen)
        }
    }

    private val packTab get() = compose.onNode(hasText("Pack ", substring = true) and isSelectable())

    @Test
    fun `everything that opens in a building closes again`() {
        show { Raid(calm.still()) }
        check("the pack", ::openPack, { isSeen("Your pack") }, { tap("Close") })
        check("the pack, by its own button", ::openPack, { isSeen("Your pack") }, { packTab.performClick() })
        check("what can be built", { openPack(); tab("Build") }, { isSeen("Close") }, { tap("Close") })
        check("what can be built, from Tactics", { press("Tactics"); press("Build") }, { isSeen("Close") }, { tap("Close") })
        val door = calm.view.subjects.first { it.pick is Pick.Way }
        check("a thing on the map", { choose(door) }, { isSeen(". Close") }, { tap(". Close") })
        check("the whole building", { tap("See the whole building") }, { isSeen("See the room up close") }, { tap("See the room up close") })
        for (item in listOf("brick", "glass_bottle")) {
            val name = content.items.getValue(ItemTypeId("item.$item")).name
            val game = firstMoment("throwing-$item") { it.view.fighting && it.view.packItems.any { thing -> thing.item == ItemTypeId("item.$item") && thing.offer!!.deeds.any { deed -> deed.name == "Throw" && deed.choice != null } } }
            show { Raid(game.still()) }
            check("aiming with a $item", { openPack(); chip(name).performClick(); press("Throw") }, { isSeen("Not now") }, { press("Not now") })
        }
    }

    @Test
    fun `everything that opens at home closes again`() {
        val home = HomeGame.start(content, 1).after(HomeAction.Settle(BackgroundId("background.cop"))).let { HomeGame(content, it.state.copy(home = it.state.home.copy(things = listOf(ItemTypeId("item.workbench")))), it.tally, it.news) }
        var gone = false
        fun shown(game: HomeGame) = show { HomeScreen(game, { chosen += it }, { gone = true }, {}, {}, {}) }
        shown(home)
        check("where to go", { press("Go outside") }, { isSeen("Where to?") }, { press("Stay home") })
        press("Go outside")
        check("a neighborhood", { onMap("Ironside") }, { isSeen("Whole city") }, { tap("Whole city") })
        onMap("Ironside")
        check("a building", { onMap("The mill") }, { isSeen("Not now") }, { press("Not now") })
        repeat(2) { back() }
        check("the page about you", { tap("About") }, { isSeen("Here for") }, { tap("Close") })
        check("the page about you, by its button", { tap("About") }, { isSeen("Here for") }, { press("Back") })
        check("the pack", ::openPack, { isSeen("Your pack") }, { tap("Close") })
        check("what can be built", { tab("Build") }, { isSeen("Close") }, { tap("Close") })
        val prize = HomeGame(content, home.state.copy(people = home.state.people.withPerson(home.state.survivor.copy(prizes = 1))), home.tally, home.news)
        shown(prize)
        compose.mainClock.advanceTimeBy(1_000)
        // It is there by itself, once for each day.
        press("Not now")
        compose.waitForIdle()
        check("something to learn", { tap("Something to learn") }, { isSeen("You got better") }, { press("Not now") })
        shown(HomeGame.start(content, 1))
        compose.mainClock.advanceTimeBy(1_000)
        press("Not now")
        compose.waitForIdle()
        check("what you were", { tap("About"); press("Before all this") }, { isSeen("do before?") }, { press("Not now") })
        assertFalse(gone)
    }

    /** The app itself, from its first screen. */
    @Test
    fun `the phone leads back to the title, which says where the game was left`() {
        check("the journal", { tab("Journal") }, { isSeen("Close") }, { tap("Close") })
        check("more", { tab("More") }, { isSeen("Close") }, { tap("Close") })
        fun newHome() = button("New home").performSemanticsAction(SemanticsActions.OnClick)
        check("who you are", ::newHome, { isSeen("Who are you?") }, { tap("Not now") })
        newHome()
        press("That’s me")
        assertTrue(isSeen("What did you do before?"))
        // One step back, and not all of them.
        back()
        assertTrue(isSeen("Who are you?"))
        press("That’s me")
        press("Begin")
        compose.waitForIdle()
        check("the journal", { tab("Journal") }, { isSeen("Close") }, { tap("Close") })
        back()
        assertTrue("${buttons()}", "Continue, Day 1, at home" in buttons())
        press("Continue")
        press("Go outside")
        onMap("Willow Bend")
        onMap("The Miller house")
        press("There at 9 am")
        compose.mainClock.advanceTimeBy(8_000)
        compose.waitForIdle()
        press("Go in")
        val inside = buttons()
        // Any building can come first, with or without a fight, and there is always a pack.
        openPack()
        assertTrue(isSeen("Your pack"))
        back()
        assertEquals(inside, buttons())
        back()
        // Somebody who waits in the first room is chosen already, and that closes first.
        if (buttons().none { it.startsWith("Continue") }) {
            assertTrue("${buttons()}", buttons() != inside)
            back()
        }
        assertTrue("${buttons()}", buttons().first().startsWith("Continue, Day 1, "))
        press("Continue")
        assertEquals(inside, buttons())
    }
}
