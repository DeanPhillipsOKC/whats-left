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
import dev.whatsleft.model.Defense
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.Hold
import dev.whatsleft.model.Home
import dev.whatsleft.model.Intruder
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeScreensTest : Drawn() {
    private val morning by lazy { HomeGame.start(content, 1) }

    private fun HomeGame.with(hour: Int = 0, health: Int = 10, energy: Int = 10, pack: List<String> = emptyList(), change: (Home) -> Home = { it }) = HomeGame(
        content,
        state.copy(
            home = change(state.home.copy(hour = hour)),
            survivor = state.survivor.copy(health = health, energy = energy, pack = pack.map { ItemStack(ItemTypeId("item.$it"), 1) }),
        ),
        tally, news,
    )

    @Composable
    private fun Screen(game: HomeGame, onAct: (GameAction) -> Unit = {}, onGoOut: (GameAction.GoOut) -> Unit = {}) = HomeScreen(game, onAct, onGoOut, {}, {}, {})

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

    @Test
    fun yard() = picture("home-yard") {
        Screen(morning.with(health = 7, energy = 4, pack = listOf("baseball_bat"), change = { loud(it).copy(noise = 48, inYard = listOf(Intruder(FenceSide.LEFT, 2), Intruder(FenceSide.LEFT, 2))) }).after(GameAction.Defend(Defense.BREATHE)))
    }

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
        assertEquals(emptyMap<Spot, String>(), morning.after(GameAction.Sleep).view.hints)
    }

    private val herdDay = { home: Home -> loud(home).copy(day = 7, danger = 7, noise = 45, boards = mapOf(FenceSide.BACK to 4, FenceSide.RIGHT to 2, FenceSide.FRONT to 3, FenceSide.LEFT to 1), stash = home.stash + ItemStack(ItemTypeId("item.propane_tank"), 1) + ItemStack(ItemTypeId("item.duct_tape"), 1) + ItemStack(ItemTypeId("item.nails"), 1)) }

    @Test
    fun herdDay() = picture("herd-day", before = { station("Bed") }) { Screen(morning.with(hour = 9, health = 9, energy = 7, change = herdDay)) }

    private val night by lazy { morning.with(hour = 9, health = 8, energy = 6, pack = listOf("fire_axe"), change = herdDay).after(GameAction.FaceHerd) }

    private fun HomeGame.hold(turns: Int): HomeGame = (1..turns).fold(this) { game, _ -> game.after(GameAction.HoldFence(FenceSide.BACK, Hold.BREATHE)) }

    @Test
    fun herd() = picture("herd") { Screen(night) }

    @Test
    fun herdLater() = picture("herd-later") { Screen(night.hold(3)) }

    private val dead by lazy { generateSequence(night) { it.hold(1) }.first { it.summary != null } }

    @Test
    fun deathAtHome() = picture("death-home", before = { compose.mainClock.advanceTimeBy(1_000) }) { Screen(dead) }

    @Test
    fun stranger() = picture("stranger") { Screen(dead.after(GameAction.MoveIn)) }

    private val lost by lazy { dead.after(GameAction.MoveIn).with(change = { it.copy(day = 15, danger = 15, herdDay = 15, things = emptyList(), boards = emptyMap()) }).after(GameAction.FaceHerd).after(GameAction.Flee) }

    @Test
    fun lost() = picture("home-lost", before = { compose.mainClock.advanceTimeBy(1_000) }) { Screen(lost) }

    @Test
    fun places() = picture("places", before = { press("Go outside") }) { Screen(offered) }

    /** The first morning on which a building has something for the home. */
    private val offered by lazy { generateSequence(1L) { it + 1 }.map { HomeGame.start(content, it) }.first { home -> home.view.places.any { it.forHome != null } } }

    @Test
    fun stash() = picture("home-pack", before = ::openPack) { Screen(morning.with(pack = listOf("fire_axe", "jerky", "boards", "bandage", "leather_jacket"), energy = 4)) }

    /** After a prize, and once in this life before it. */
    private val taught by lazy {
        val raid = firstMoment(careful = true) { it.isOut && HomeGame.back(it, content).view.run { lessons.isNotEmpty() && pack.learned != null } }
        HomeGame.back(raid, content)
    }

    @Test
    fun lesson() = picture("lesson") { Screen(taught) }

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

    @Test
    fun `the night of the herd can be played by hand`() {
        var game by mutableStateOf(night)
        show { Screen(game, { game = game.after(it) }) }
        settle()
        val first = game.view.herd!!.sides.first { it.here.isNotEmpty() }
        chip(first.name).performClick()
        press(first.strike.name)
        settle()
        assertEquals(9, game.view.herd!!.turnsLeft)
        chip("Choose: Catch breath").performClick()
        press("Catch breath")
        settle()
        assertEquals(8, game.view.herd!!.turnsLeft)
        chip("Choose: Back door").performClick()
        press("Back door")
        settle()
        assertEquals(null to 8, game.view.herd to game.view.day)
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
            check { Screen(morning) }
            for (spot in Spot.entries) check({ station(spot.title) }) { Screen(morning) }
            for (spot in Spot.entries) check({ station(spot.title) }) { Screen(morning.with(hour = 11, health = 4, energy = 3)) }
            check({ press("Go outside") }) { Screen(morning) }
            for (spot in Spot.entries) check({ station(spot.title) }) { Screen(morning.with(hour = 3, health = 4, energy = 3, change = loud)) }
            for (spot in listOf("Bench", "Fence")) check({ station(spot) }) { Screen(morning.with(change = workshop)) }
            check({ tab("Build") }) { Screen(morning.with(change = workshop)) }
            for (thing in listOf("propane_grill", "hot_plate")) check({ station("Stove") }) { Screen(morning.with(energy = 3, change = { it.copy(things = listOf(ItemTypeId("item.$thing"))) })) }
            check { Screen(morning.with(change = { it.copy(inYard = List(4) { Intruder(FenceSide.LEFT, 2) }) })) }
            check({ station("Bed") }) { Screen(morning.with(hour = 9, change = herdDay)) }
            for (turns in listOf(0, 3)) for (way in listOf("Nail boards", "Catch breath", "Use boards", "Blow the tank", "Rig a lure", "Back door")) check({ chip("Choose: $way").performClick() }) { Screen(night.hold(turns).with(health = 6, energy = 6, pack = listOf("boards"))) }
            check { Screen(dead) }
            check { Screen(dead.after(GameAction.MoveIn)) }
            check { Screen(lost) }
            check(::openPack) { Screen(morning.with(pack = listOf("fire_axe", "jerky"))) }
            check { Screen(taught) }
            assertEquals("At $scale", emptySet<String>(), cut)
        }
    }
}
