package dev.whatsleft.app.raid

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Insets
import android.view.WindowInsets
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.whatsleft.app.MainActivity
import dev.whatsleft.content.loadContent
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStream
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Two machines can round a blended edge differently. No eye can see this much, out of 255. */
private const val ROUNDING = 3

/** Roughly what the bars take on the phone, in dp. */
private const val STATUS_BAR = 48
private const val NAVIGATION_BAR = 24

/**
 * Draws fixed moments of the game and compares them with the pictures in docs/screens.
 * After changing a screen, redraw them with -PdrawScreens (see CLAUDE.md) and look at them.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// The shape of a Pixel 10 Pro XL, at two thirds of its pixels to keep the files small.
@Config(sdk = [36], qualifiers = "w448dp-h997dp-xhdpi")
open class ScreensTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val content = loadContent()

    @Test
    fun opening() = picture("opening") { Raid(RaidGame.start(content, seed = 1)) }

    @Test
    fun exploring() {
        val game = firstMoment { it.view.plan.enemies.isEmpty() && it.view.plan.rooms.size >= 4 && it.view.pack.size >= 3 && it.view.ways.size >= 3 }
        picture("exploring") { Raid(game) }
    }

    @Test
    fun fight() {
        val game = firstMoment { game ->
            val here = game.view.plan.rooms.first { it.here }.area
            game.view.fighting && game.view.plan.enemies.count { it.room == here } == 4
        }
        picture("fight") { Raid(game) }
    }

    @Test
    fun crafting() {
        val game = firstMoment { game ->
            val view = game.view
            view.ways.any { way -> way.choices.any { it.action is GameAction.Craft } } && view.ways.size >= 3 &&
                view.subjects.any { it.choices.size == 3 && it.choices.any { choice -> choice.action is GameAction.Craft } }
        }
        picture("crafting") { Raid(game) }
    }

    @Test
    fun boarded() {
        val game = firstMoment { game ->
            val doors = game.view.plan.ways.filter { it.look == WayLook.BOARDED_DOOR && it.label != null }.map { it.spot }
            !game.view.fighting && game.view.plan.enemies.any { it.heading in doors }
        }
        picture("boarded") { Raid(game) }
    }

    @Test
    fun pack() {
        val game = firstMoment { !it.view.fighting && it.view.packItems.size >= 5 }
        picture("pack", before = { compose.onNodeWithText("Open pack", substring = true).performClick() }) { Raid(game) }
    }

    @Test
    fun packFull() {
        // Someone who drops things at random never fills the pack.
        val game = firstMoment(drops = false) { !it.view.fighting && it.view.floorItems.any { item -> item.blocked != null } }
        picture("pack-full", before = { compose.onNodeWithText("Open pack", substring = true).performClick() }) { Raid(game) }
    }

    @Test
    fun `the pack stays open while it is sorted out, and closes for anything else`() {
        val start = firstMoment { !it.view.fighting && it.view.packItems.any { item -> item.choices.any { c -> c.action is GameAction.WearItem } } }
        var game by mutableStateOf(start)
        show { RaidScreen(game, onGoIn = {}, onChoose = { game = game.after(it.action) }, onNewRun = {}, onOpenLog = {}) }
        compose.onNodeWithText("Open pack", substring = true).performClick()
        compose.onAllNodesWithText("Drop").onFirst().performClick()
        assertTrue(game.view.floorItems.isNotEmpty())
        compose.onNodeWithText("Close pack").assertExists()
        compose.onAllNodesWithText("Take").onFirst().performClick()
        compose.onNodeWithText("Close pack").assertExists()
        compose.onAllNodesWithText("Wear").onFirst().performScrollTo().performClick()
        compose.onNodeWithText("Close pack").assertDoesNotExist()
    }

    @Test
    fun between() {
        val game = firstMoment { it.view.next != null && it.view.pack.size >= 2 }
        picture("between") { Raid(game) }
    }

    @Test
    fun death() {
        val game = firstMoment { it.summary != null && it.view.status == RaidStatus.DIED }
        picture("death") { Raid(game) }
    }

    @Test
    fun runOver() {
        val game = firstMoment { it.summary != null && it.view.status != RaidStatus.DIED && it.view.place == Meter(3, 3) }
        picture("run-over") { Raid(game) }
    }

    @Test
    fun log() {
        val ended = (1L..6L).map { seed -> play(seed).first { it.record != null }.record!! }
        val runs = ended.mapIndexed { index, record -> "2026-01-0${index + 1} 20:15 · $record" }
        picture("log") { LogScreen(runs, onShare = {}, onClose = {}) }
    }

    @Test
    fun `the map looks the same and stays in place when only the rest changes`() {
        val (before, after) = (1L..5_000L).asSequence().flatMap { play(it).zipWithNext() }.first { (before, after) ->
            before.view.plan == after.view.plan && before.view.noise != after.view.noise && before.view.stats != after.view.stats
        }
        val maps = listOf(before, after).map { game ->
            show { Raid(game) }
            val map = compose.onNodeWithContentDescription("Floor plan", substring = true)
            map.fetchSemanticsNode().boundsInRoot to map.captureToImage().asAndroidBitmap()
        }
        assertEquals(maps[0].first, maps[1].first)
        assertNull(differenceBetween(maps[0].second, maps[1].second))
    }

    @Composable
    private fun Raid(game: RaidGame) = RaidScreen(game, onGoIn = {}, onChoose = {}, onNewRun = {}, onOpenLog = {})

    /** Every moment of one run that is played by tapping any button. The same seed always gives the same run. */
    private fun play(seed: Long, drops: Boolean = true): Sequence<RaidGame> {
        val dice = RandomStream(seed)
        return generateSequence(RaidGame.start(content, seed).goIn()) { game ->
            val view = game.view
            val choices = (view.subjects + view.ways + view.packItems + view.floorItems).flatMap { it.choices }.filter { drops || it.action !is GameAction.DropItem } +
                view.next?.choices.orEmpty()
            if (choices.isEmpty()) null else game.after(choices[dice.nextInt(choices.size)].action).goIn()
        }
    }

    /** Searching from seed 1 always ends at the same moment, and still finds one after the game's numbers change. */
    private fun firstMoment(drops: Boolean = true, wanted: (RaidGame) -> Boolean): RaidGame =
        (1L..5_000L).asSequence().flatMap { play(it, drops) }.first(wanted)

    private fun picture(moment: String, before: () -> Unit = {}, screen: @Composable () -> Unit) {
        show(screen)
        before()
        val drawn = compose.onRoot().captureToImage().asAndroidBitmap()
        val name = if (compose.activity.resources.configuration.isNightModeActive) "$moment-dark" else moment
        val file = File(System.getProperty("screens.dir"), "$name.png")
        if (System.getProperty("screens.draw").toBoolean()) return drawn.save(file)

        val saved = if (file.exists()) BitmapFactory.decodeFile(file.path) else null
        val difference = if (saved == null) "is missing" else differenceBetween(saved, drawn)
        if (difference != null) {
            val now = File("build/screens/$name.png")
            drawn.save(now)
            throw AssertionError("docs/screens/$name.png $difference. The screen as it is now: app/$now. If that is right, redraw it: see CLAUDE.md.")
        }
    }

    private fun show(screen: @Composable () -> Unit) {
        compose.runOnUiThread { compose.activity.setContent(content = screen) }
        compose.waitForIdle()
        compose.runOnUiThread {
            // Robolectric has no clock or navigation bar, and on the phone they take room from the map.
            val density = compose.activity.resources.displayMetrics.density
            val bars = Insets.of(0, (STATUS_BAR * density).toInt(), 0, (NAVIGATION_BAR * density).toInt())
            val insets = WindowInsets.Builder().setInsets(WindowInsets.Type.systemBars(), bars).build()
            compose.activity.window.decorView.dispatchApplyWindowInsets(insets)
        }
        compose.waitForIdle()
    }

    private fun Bitmap.save(file: File) {
        file.parentFile!!.mkdirs()
        file.outputStream().use { assertTrue(compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    /** What is different, or null when the two look the same. */
    private fun differenceBetween(saved: Bitmap, drawn: Bitmap): String? {
        if (saved.width != drawn.width || saved.height != drawn.height) {
            return "is ${saved.width} by ${saved.height}, and the screen is ${drawn.width} by ${drawn.height}"
        }
        fun Bitmap.pixels() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
        val before = saved.pixels()
        val now = drawn.pixels()
        val changed = before.indices.filter { at ->
            listOf(0, 8, 16, 24).any { shift -> abs((before[at] shr shift and 0xFF) - (now[at] shr shift and 0xFF)) > ROUNDING }
        }
        if (changed.isEmpty()) return null
        return "differs in ${changed.size} pixels, between lines ${changed.first() / saved.width} and ${changed.last() / saved.width}"
    }
}

/** The same moments with the phone set to dark. */
@Config(qualifiers = "+night")
class DarkScreensTest : ScreensTest()
