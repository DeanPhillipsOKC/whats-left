package dev.whatsleft.app.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import dev.whatsleft.app.raid.Drawn
import dev.whatsleft.app.raid.LocalReader
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeScreensTest : Drawn() {
    private val morning by lazy { HomeGame.start(content, 1) }

    private fun HomeGame.with(hour: Int = 0, health: Int = 10, energy: Int = 10, pack: List<String> = emptyList()) = HomeGame(
        content,
        state.copy(
            home = state.home.copy(hour = hour),
            survivor = state.survivor.copy(health = health, energy = energy, pack = pack.map { ItemStack(ItemTypeId("item.$it"), 1) }),
        ),
        tally, news,
    )

    @Composable
    private fun Home(game: HomeGame, onAct: (GameAction) -> Unit = {}, onGoOut: (GameAction.GoOut) -> Unit = {}) = HomeScreen(game, onAct, onGoOut, {}, {})

    @Test
    fun home() = picture("home") { Home(morning) }

    @Test
    fun evening() = picture("home-evening", before = { station("Bed") }) { Home(morning.with(hour = 8, health = 4, energy = 3, pack = listOf("fire_axe", "jerky", "boards"))) }

    @Test
    fun dark() = picture("home-dark") { Home(morning.with(hour = 11, health = 6, energy = 2)) }

    @Test
    fun places() = picture("places", before = { press("Go outside") }) { Home(morning) }

    @Test
    fun stash() = picture("home-pack", before = ::openPack) { Home(morning.with(pack = listOf("fire_axe", "jerky", "boards", "bandage", "leather_jacket"), energy = 4)) }

    /** After a prize, and once in this life before it. */
    private val taught by lazy {
        val raid = firstMoment(careful = true) { it.isOut && HomeGame.back(it, content).view.run { lessons.isNotEmpty() && pack.learned != null } }
        HomeGame.back(raid, content)
    }

    @Test
    fun lesson() = picture("lesson") { Home(taught) }

    private fun station(name: String) = chip(name).performClick()

    @Test
    fun `a day at home can be played by hand`() {
        var game by mutableStateOf(morning.with(health = 5, energy = 4))
        var gone: GameAction? = null
        show { Home(game, { game = game.after(it) }, { gone = it }) }
        station("Stove")
        press("Eat it cold")
        settle()
        assertEquals(7, game.view.energy.value)
        station("Bed")
        press("Sleep")
        settle()
        assertEquals(listOf(2, 10, 5), listOf(game.view.day, game.view.health.value, game.view.energy.value))
        openPack()
        press("Take along")
        assertEquals(1, game.view.pack.items.size)
        openPack()
        station("Go out")
        press("Go outside")
        chip(game.view.places[1].building).performClick()
        press("Go there")
        assertEquals(game.view.places[1].go.choice!!.action, gone)
    }

    private fun settle() {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(8_000)
        compose.waitForIdle()
    }

    @Test
    fun `no words are cut off at home, also when the phone shows them larger`() {
        for (scale in listOf(1f, 1.3f)) {
            val cut = mutableSetOf<String>()
            fun check(before: () -> Unit = {}, screen: @Composable () -> Unit) {
                show { CompositionLocalProvider(LocalReader provides { text, isCut -> if (isCut) cut += text }, LocalDensity provides Density(LocalDensity.current.density, scale), content = screen) }
                before()
                compose.waitForIdle()
            }
            check { Home(morning) }
            for (spot in Spot.entries) check({ station(spot.title) }) { Home(morning.with(hour = 11, health = 4, energy = 3)) }
            check({ press("Go outside") }) { Home(morning) }
            check(::openPack) { Home(morning.with(pack = listOf("fire_axe", "jerky"))) }
            check { Home(taught) }
            assertEquals("At $scale", emptySet<String>(), cut)
        }
    }
}
