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
import dev.whatsleft.app.raid.Tally
import dev.whatsleft.app.raid.goesHome
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.town.TownAction
import dev.whatsleft.model.BackgroundId
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.Home
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.SkillId
import dev.whatsleft.model.withPerson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeScreensTest : Drawn() {
    private val morning by lazy { HomeGame.start(content, 1).was("carpenter") }

    private fun HomeGame.was(what: String) = after(HomeAction.Settle(BackgroundId("background.$what"))).saying(news.first())

    private fun HomeGame.with(hour: Int = 0, health: Int = 10, energy: Int = 10, pack: List<String> = emptyList(), change: (Home) -> Home = { it }) = HomeGame(
        content,
        state.copy(
            home = change(state.home.copy(hour = hour)),
            people = state.people.withPerson(state.survivor.copy(health = health, energy = energy, inHand = null, pack = pack.map { ItemStack(ItemTypeId("item.$it"), 1) })),
        ),
        tally, news,
    )

    @Composable
    private fun Screen(game: HomeGame, onAct: (GameAction) -> Unit = {}, onGoOut: (TownAction.GoOut) -> Unit = {}) = HomeScreen(game, onAct, onGoOut, {}, {}, {})

    @Test
    fun home() = picture("home") { Screen(morning) }

    @Test
    fun evening() = picture("home-evening", before = { station("Bed") }) { Screen(morning.with(hour = 8, health = 4, energy = 3, pack = listOf("fire_axe", "jerky", "boards"))) }

    @Test
    fun dark() = picture("home-dark") { Screen(morning.with(hour = 11, health = 6, energy = 2)) }

    private val loud = { home: Home ->
        home.copy(noise = 78, garden = 4, things = listOf(ItemTypeId("item.propane_grill")), boards = mapOf(FenceSide.BACK to 3, FenceSide.RIGHT to 1, FenceSide.FRONT to 2, FenceSide.LEFT to 0))
    }

    @Test
    fun loud() = picture("home-loud", before = { station("Stove") }) { Screen(morning.with(hour = 6, health = 7, energy = 4, change = loud)) }

    /** The morning after somebody came to a side without boards. */
    @Test
    fun visited() = picture("home-visited") { Screen(morning.with(health = 7, energy = 4, change = { loud(it).copy(day = 3, noise = 48, boards = emptyMap()) }).after(HomeAction.Sleep)) }

    @Test
    fun garden() = picture("home-garden", before = { station("Garden") }) { Screen(morning.with(hour = 2, health = 7, energy = 4, change = { it.copy(noise = 22, garden = 2, things = listOf(ItemTypeId("item.hot_plate"))) })) }

    private val workshop = { home: Home ->
        home.copy(things = listOf(ItemTypeId("item.workbench"), ItemTypeId("item.hand_drill")), stash = home.stash + ItemStack(ItemTypeId("item.crowbar"), 1), boards = FenceSide.entries.associateWith { 5 })
    }

    @Test
    fun bench() = picture("home-bench", before = { station("Bench") }) { Screen(morning.with(change = workshop)) }

    @Test
    fun fence() = picture("home-fence", before = { station("Fence") }) { Screen(morning.with(change = workshop)) }

    @Test
    fun build() = picture("home-build", before = { tab("Build") }) { Screen(morning.with(change = workshop)) }

    @Test
    fun firstDay() = picture("home-first-day", before = { station("Fence") }) { Screen(morning) }

    @Test
    fun `everything at home has one line on the first day, and none after it`() {
        assertEquals(Spot.entries.toSet(), morning.view.hints.keys)
        assertEquals(emptyMap<Spot, String>(), morning.after(HomeAction.Sleep).view.hints)
    }

    @Test
    fun stranger() = picture("stranger") { Screen(dead.after(HomeAction.MoveIn)) }

    private val dead by lazy { morning.with(health = 0, change = { loud(it).copy(day = 7, danger = 7) }) }

    /** All about you, behind the face on the picture. */
    @Test
    fun person() = picture("home-person", before = { tap("About") }) { Screen(HomeGame(content, stranger.state, Tally(damage = 3, buildings = 4, killed = 17), stranger.news)) }

    private val stranger by lazy { dead.after(HomeAction.MoveIn).let { HomeGame(content, it.state.copy(home = it.state.home.copy(day = 12), people = it.state.people.withPerson(it.state.survivor.copy(prizes = 2, skills = listOf(SkillId("skill.tough"), SkillId("skill.tough"))))), it.tally, it.news) } }

    /** Done when, W-88: in a home from before this, it is asked once. */
    @Test
    fun before() {
        var chosen: GameAction? = null
        picture("home-before") { Screen(HomeGame.start(content, 1), onAct = { chosen = it }) }
        press("Not now")
        compose.waitForIdle()
        tap("About")
        press("Before all this")
        chip("Nurse").performClick()
        press("That was me")
        assertEquals(HomeAction.Settle(BackgroundId("background.nurse")), chosen)
    }

    /** Done when, W-84: wounded, on the morning after a fall. */
    @Test
    fun wounded() {
        picture("home-wounded") { Screen(hurt) }
        assertTrue(isSeen("a fall kills"))
    }

    /** Where to go with a wound, and one more card for the pack. */
    @Test
    fun leftBehind() {
        picture("places-left", before = { press("Go outside") }) { Screen(hurt) }
        assertTrue(isSeen("You are wounded. If you fall today, you die."))
        assertTrue(isSeen("Your pack, in the"))
    }

    private val hurt by lazy { firstMoment("hurt") { it.fall?.lost.orEmpty().size >= 4 }.goesHome(content).was("cop") }

    @Test
    fun places() = picture("places", before = { press("Go outside") }) { Screen(offered) }

    /** The first morning on which a building has something for the home. */
    private val offered by lazy { generateSequence(1L) { it + 1 }.map { HomeGame.start(content, it).was("carpenter") }.first { home -> home.view.places.any { it.forHome != null } } }

    @Test
    fun stash() = picture("home-pack", before = ::openPack) { Screen(morning.with(pack = listOf("fire_axe", "jerky", "boards", "bandage", "leather_jacket"), energy = 4)) }

    /** After a prize, and once in this life before it. */
    private val taught: HomeGame
        get() = found ?: HomeGame.back(firstMoment("taught", careful = true) { it.isOut && HomeGame.back(it, content).view.run { lessons.isNotEmpty() && pack.learned != null } }, content).was("nurse").also { found = it }

    @Test
    fun lesson() {
        // Found before anything is drawn, because it takes a while.
        val home = taught
        picture("lesson") { Screen(home) }
    }

    private fun station(name: String) = chip(name).performClick()

    @Test
    fun `a day at home can be played by hand`() {
        var game by mutableStateOf(morning.with(health = 5, energy = 4))
        var gone: GameAction? = null
        show { Screen(game, { game = game.after(it) }, { gone = it }) }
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
        // Found before anything is drawn, because it takes a while, and a busy machine gives up on a screen that isn't ready in time.
        val lesson = taught
        val wounded = hurt
        for (scale in listOf(1f, 1.3f)) {
            val cut = mutableSetOf<String>()
            fun check(before: () -> Unit = {}, screen: @Composable () -> Unit) {
                show { CompositionLocalProvider(LocalReader provides { text, isCut -> if (isCut) cut += text }, LocalDensity provides Density(LocalDensity.current.density, scale), content = screen) }
                before()
                compose.waitForIdle()
            }
            check { Screen(morning) }
            for (spot in Spot.entries) check({ station(spot.title) }) { Screen(morning) }
            for (spot in Spot.entries) check({ station(spot.title) }) { Screen(morning.with(hour = 11, health = 4, energy = 3)) }
            check({ press("Go outside") }) { Screen(morning) }
            check { Screen(wounded) }
            check({ press("Go outside") }) { Screen(wounded) }
            for (spot in Spot.entries) check({ station(spot.title) }) { Screen(morning.with(hour = 3, health = 4, energy = 3, change = loud)) }
            for (spot in listOf("Bench", "Fence")) check({ station(spot) }) { Screen(morning.with(change = workshop)) }
            check({ tab("Build") }) { Screen(morning.with(change = workshop)) }
            for (thing in listOf("propane_grill", "hot_plate")) check({ station("Stove") }) { Screen(morning.with(energy = 3, change = { it.copy(things = listOf(ItemTypeId("item.$thing"))) })) }
            check { Screen(morning.with(energy = 4, change = { loud(it).copy(boards = emptyMap(), garden = 0) }).after(HomeAction.Sleep)) }
            check { Screen(dead) }
            check { Screen(dead.after(HomeAction.MoveIn)) }
            check { Screen(dead.after(HomeAction.MoveIn).with(health = 0, change = { it.copy(day = 15, things = emptyList(), boards = emptyMap()) })) }
            check(::openPack) { Screen(morning.with(pack = listOf("fire_axe", "jerky"))) }
            check { Screen(lesson) }
            assertEquals("At $scale", emptySet<String>(), cut)
        }
    }

    private companion object {
        /** Kept for the next test, because finding it takes most of a minute. */
        var found: HomeGame? = null
    }
}
