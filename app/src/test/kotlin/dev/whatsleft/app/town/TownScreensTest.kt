package dev.whatsleft.app.town

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import dev.whatsleft.app.home.HomeGame
import dev.whatsleft.app.home.HomeScreen
import dev.whatsleft.app.raid.Drawn
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.town.TownAction
import dev.whatsleft.model.BackgroundId
import dev.whatsleft.model.BuildingId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.Home
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.LeftPack
import dev.whatsleft.model.LeftPlace
import dev.whatsleft.model.Place
import dev.whatsleft.model.RoomId
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TownScreensTest : Drawn() {
    private val morning by lazy { HomeGame.start(content, 1).after(HomeAction.Settle(BackgroundId("background.carpenter"))).let { it.saying(it.news.first()) } }

    private fun game(at: Int? = null, hour: Int = 0, day: Int = 3, news: String = "", change: (Home) -> Home = { it }) =
        HomeGame(content, morning.state.copy(at = at?.let(::BuildingId), home = change(morning.state.home.copy(day = day, hour = hour))), morning.tally, listOf(news))

    @Composable
    private fun Screen(game: HomeGame, onAct: (GameAction) -> Unit = {}, onGoOut: (TownAction.GoOut) -> Unit = {}) = HomeScreen(game, onAct, onGoOut, {}, {}, {})

    /** On the phone they are there before anybody can get to the map. */
    @Before
    fun read() {
        TownArt.read(ApplicationProvider.getApplicationContext<android.app.Application>().resources)
    }

    private fun map(name: String, game: HomeGame, vararg taps: String) = picture(name, before = {
        if (game.state.isAtHome) press("Go outside")
        for (tap in taps) onMap(tap)
        compose.waitForIdle()
    }) { Screen(game) }

    @Test
    fun city() = map("town", game(day = 1))

    @Test
    fun evening() = map("town-evening", game(hour = 9))

    @Test
    fun home() = map("town-willow-bend", game(change = { it.copy(searched = mapOf(BuildingId(3) to 1, BuildingId(2) to 2)) }), "Willow Bend", "Corner pharmacy")

    @Test
    fun downtown() = map("town-copper-square", game(), "Copper Square", "Police station")

    @Test
    fun hospital() = map("town-mercy-hill", game(), "Mercy Hill", "Mercy Hospital")

    @Test
    fun ironside() = map("town-ironside", game(), "Ironside")

    /** Too late to be back before dark, and the light in the window. */
    @Test
    fun light() = map("town-orchard-hollow", game(hour = 6), "Orchard Hollow", "The last house")

    /** In front of a building, where everything in the same neighborhood is next door. */
    @Test
    fun outside() {
        map("town-outside", game(at = 11, hour = 4, news = "That was loud. It will be heard at home too.", change = { it.copy(searched = mapOf(BuildingId(11) to 3)) }))
        onMap("Main Street Grill")
        assertTrue(isSeen("Next door, no time") && isSeen("It’s right here"))
    }

    /** Done when, W-86: where a pack was left is on the map, and that place can be entered though it was searched. */
    @Test
    fun leftBehind() {
        val pack = LeftPack(morning.state.survivor.name, died = false, RoomId(1), Place(8, 8), listOf(ItemStack(ItemTypeId("item.canned_beans"), 1)), emptyMap(), null)
        val game = game(day = 4) { it.copy(searched = mapOf(BuildingId(14) to 3), left = listOf(LeftPlace(BuildingId(14), since = 0, searched = emptySet(), prizeOpened = false, featureUsed = false, dead = 2, packs = listOf(pack)))) }
        map("town-left", game)
        assertEquals(TownAction.GoOut(BuildingId(14)), game.view.town.place(BuildingId(14)).go.choice?.action)
        onMap("Mercy Hill")
        onMap("Lincoln School")
        assertTrue(isSeen("Your pack"))
    }

    /** Done when, W-86: two lights in the whole city. */
    @Test
    fun firstNight() {
        var game by mutableStateOf(morning)
        show { Screen(game, { game = game.after(it) }) }
        chip("Bed").performClick()
        compose.mainClock.autoAdvance = false
        press("Sleep")
        for (wait in 1..80) if (!isSeen("You can’t sleep")) compose.mainClock.advanceTimeBy(100)
        compose.mainClock.advanceTimeBy(1_500)
        check("town-first-night", compose.onRoot().captureToImage().asAndroidBitmap())
        compose.mainClock.autoAdvance = true
        compose.mainClock.advanceTimeBy(5_000)
        compose.waitForIdle()
        assertFalse(isSeen("You can’t sleep"))
        assertEquals(2, game.view.day)
        // Once is enough.
        chip("Bed").performClick()
        press("Sleep")
        compose.mainClock.advanceTimeBy(6_000)
        assertFalse(isSeen("You can’t sleep"))
    }

    /** Halfway there. */
    @Test
    fun onTheWay() {
        var gone: GameAction? = null
        show { Screen(game(), onGoOut = { gone = it }) }
        press("Go outside")
        onMap("Ironside")
        onMap("The mill")
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        compose.mainClock.autoAdvance = false
        press("There at 11 am")
        compose.mainClock.advanceTimeBy(2_000)
        check("town-on-the-way", compose.onRoot().captureToImage().asAndroidBitmap())
        assertNull(gone)
        compose.mainClock.advanceTimeBy(4_000)
        assertEquals(TownAction.GoOut(BuildingId(19)), gone)
    }

    /** Done when, W-86. */
    @Test
    fun `every place of the town is on its pictures, with a road to every other one and between all neighborhoods`() {
        val art = TownArt.read(ApplicationProvider.getApplicationContext<android.app.Application>().resources)
        for (place in content.town.places) for (sight in listOf(Sight.CITY, Sight.of(place.neighborhood))) assertTrue(place.name, art.layout(sight).knows(place.id))
        val view = game().view.town
        val stops = view.places + null
        for (one in stops) for (other in stops) if (one != other) {
            val way = art.way(view, one, other)
            val back = art.way(view, other, one)
            assertTrue("${one?.name} to ${other?.name}", way.points.size > 2)
            assertEquals(way.points, back.points.asReversed().takeIf { way.sight != Sight.CITY } ?: way.points)
            // It never jumps.
            assertTrue("${one?.name} to ${other?.name}", way.points.drop(1).dropLast(1).zipWithNext().all { (a, b) -> (b - a).getDistance() < 0.1f })
        }
    }

    /** The chat changes the city in `docs/town`. Whoever takes new pictures from there has to take this along. */
    @Test
    fun `the app has the same places as the example`() =
        assertEquals(File("../docs/town/places.json").readText(), File("src/main/assets/town/places.json").readText())

    /** Done when, W-86. */
    @Test
    fun `nothing on the map says what is in a building`() {
        val said = game().view.town.places.joinToString { it.detail + it.go.words }
        for (type in content.buildings.values) assertFalse(said, said.contains(type.prize.name, ignoreCase = true))
        for (item in content.items.values) assertFalse("${item.name}: $said", Regex("\\b${Regex.escape(item.name)}\\b", RegexOption.IGNORE_CASE).containsMatchIn(said))
    }
}
