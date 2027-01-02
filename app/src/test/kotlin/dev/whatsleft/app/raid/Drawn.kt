package dev.whatsleft.app.raid

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Insets
import android.view.WindowInsets
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import dev.whatsleft.app.MainActivity
import dev.whatsleft.app.town.TownArt
import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.model.BuildingTypeId
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.worldgen.RaidGenerator
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Two machines can round a blended edge differently. No eye can see this much, out of 255. */
private const val ROUNDING = 3

/** Roughly what the bars take on the phone, in dp. */
internal const val STATUS_BAR = 48
internal const val NAVIGATION_BAR = 24

/** What a test needs to look at a screen of the phone, press its buttons and compare it with its picture in docs/screens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// The shape of a Pixel 10 Pro XL, at two thirds of its pixels to keep the files small.
@Config(sdk = [36], qualifiers = "w448dp-h997dp-xhdpi")
abstract class Drawn {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    protected val content = loadContent()
    protected val engine = Engine(content, RaidGenerator(content))

    protected fun button(name: String) = compose.onNode(hasContentDescription(name, substring = true) and hasTestTag("big"))

    /** Presses one of the big buttons, once it listens again after the last motion. */
    protected fun press(name: String) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        button(name).performClick()
    }

    /** Scrolls to it if it is in a list that scrolls. */
    protected fun chip(words: String) = compose.onNode(hasContentDescription(words, substring = true) and isSelectable()).also { runCatching { it.performScrollTo() } }

    /** Chooses something on the map, as a screen reader does it. */
    protected fun choose(subject: Subject) = compose.waitForIdle().also {
        val map = compose.onNodeWithContentDescription("Floor plan", substring = true)
        val words = listOfNotNull(subject.title.takeIf { subject.pick != Pick.Here } ?: "This room", subject.label, subject.detail).joinToString()
        compose.runOnUiThread { map.fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == words }.action() }
        compose.waitForIdle()
    }

    /** Chooses something on the map of the town, as a screen reader does it. */
    protected fun onMap(name: String) {
        TownArt.read(compose.activity.resources)
        // The screen gets its pictures from another thread, and nothing but the map itself says that they are there.
        compose.waitUntil(10_000) { isSeen("from above.") }
        val map = compose.onNodeWithContentDescription("from above.", substring = true)
        compose.runOnUiThread { map.fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label.startsWith(name) }.action() }
        compose.waitForIdle()
    }

    /** The gesture or the button of the phone. */
    protected fun back() {
        compose.waitForIdle()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    /** What the big buttons say, from left to right. */
    protected fun buttons() = compose.onAllNodes(hasTestTag("big")).fetchSemanticsNodes().map { it.config[SemanticsProperties.ContentDescription].single() }

    protected fun isSeen(words: String) = compose.onAllNodes(hasText(words, substring = true) or hasContentDescription(words, substring = true)).fetchSemanticsNodes().isNotEmpty()

    protected fun tap(words: String) = compose.onNode((hasContentDescription(words, substring = true) or hasText(words, substring = true)) and hasClickAction()).performClick()

    protected fun openPack() = compose.onNode(hasText("Pack ", substring = true) and isSelectable() or (hasContentDescription("Pack ", substring = true) and hasClickAction() and !isSelectable())).performClick()

    protected fun tab(name: String) = compose.onNode(hasText(name, substring = true) and isSelectable()).performClick()

    /** Every moment of one run that is played by tapping any button. They know every technique. The same seed always gives the same run, and it can go on [from] a moment. One that is [careful] always opens the prize, and never pays with health if there is anything else to do. */
    protected fun play(seed: Long, drops: Boolean = true, careful: Boolean = false, from: RaidGame? = null): Sequence<RaidGame> {
        val dice = RandomStream(seed)
        return generateSequence(from ?: RaidGame.start(content, seed).changing(content) { it.copy(techniques = content.moves.keys.toList()) }.goIn()) { game ->
            val view = game.view
            if (game.isBetween) return@generateSequence game.onward(content).goIn()
            fun tap() = game.tap(dice)?.takeIf { drops || it !is IndoorAction.Drop }
            val wise = if (!careful) null else view.subjects.firstOrNull { it.pick == Pick.Prize }?.offer?.deeds.orEmpty().mapNotNull { it.choice?.action }.firstOrNull { it is IndoorAction.OpenPrize }
                ?: generateSequence(::tap).take(8).firstOrNull { engine.price(game.state, it).health == 0 }
            (wise ?: tap() ?: view.choices().firstOrNull { drops || it.action !is IndoorAction.Drop }?.action)?.let(game::after)
        }
    }

    /**
     * The first moment of random runs that is as [wanted]. Searching from seed 1 always ends at the same one, and still finds one after the
     * game's numbers change. It takes long, so where [name] was found is kept in `moments`, and looked at first.
     */
    protected fun firstMoment(name: String, drops: Boolean = true, careful: Boolean = false, from: RaidGame? = null, wanted: (RaidGame) -> Boolean): RaidGame =
        found(name, { play(it, drops, careful, from) }, wanted)

    /** The same in a building of this [type], which random runs seldom come to. */
    protected fun momentIn(type: BuildingTypeId, name: String, wanted: (RaidGame) -> Boolean): RaidGame = found(name, { seed ->
        val random = RandomStreams.fromSeed(seed)
        play(seed, from = RaidGame.enter(engine.withPlaces(RaidGenerator(content).start(seed, type).state, random), random, Tally(), content).goIn()).take(150).takeWhile { !it.isBetween }
    }, wanted)

    /** The same for what comes right after each other. */
    protected fun firstStep(name: String, wanted: (before: RaidGame, after: RaidGame) -> Boolean): Pair<RaidGame, RaidGame> =
        found(name, { play(it).zipWithNext() }) { (before, after) -> wanted(before, after) }

    private fun <T : Any> found(name: String, runs: (Long) -> Sequence<T>, wanted: (T) -> Boolean): T {
        val file = File("src/test/resources/moments/${javaClass.simpleName}.txt")
        val known = if (file.exists()) file.readLines().associate { line -> line.split(' ').let { (one, seed, step) -> one to (seed.toLong() to step.toInt()) } } else emptyMap()
        known[name]?.let { (seed, step) -> runs(seed).drop(step).firstOrNull()?.takeIf(wanted) }?.let { return it }
        val (seed, step, moment) = (1L..5_000L).asSequence().flatMap { seed -> runs(seed).mapIndexed { step, moment -> Triple(seed, step, moment) } }.first { wanted(it.third) }
        if (System.getProperty("screens.draw").toBoolean()) {
            file.parentFile!!.mkdirs()
            file.writeText((known + (name to (seed to step))).toSortedMap().entries.joinToString("") { (one, at) -> "$one ${at.first} ${at.second}\n" })
        } else println("Searched for $name, which is not where moments/${file.name} says. -PdrawScreens writes it down.")
        return moment
    }

    protected fun picture(moment: String, before: () -> Unit = {}, screen: @Composable () -> Unit) {
        show(screen)
        before()
        check(moment, compose.onRoot().captureToImage().asAndroidBitmap())
    }

    /** What is [drawn] is the picture of this [moment] in docs/screens, or becomes it. */
    protected fun check(moment: String, drawn: Bitmap) {
        val file = File(System.getProperty("screens.dir"), "$moment.png")
        if (System.getProperty("screens.draw").toBoolean()) return drawn.save(file)

        val saved = if (file.exists()) BitmapFactory.decodeFile(file.path) else null
        val difference = if (saved == null) "is missing" else differenceBetween(saved, drawn)
        if (difference != null) {
            val now = File("build/screens/$moment.png")
            drawn.save(now)
            throw AssertionError("docs/screens/$moment.png $difference. The screen as it is now: app/$now. If that is right, redraw it: see CLAUDE.md.")
        }
    }

    protected fun show(screen: @Composable () -> Unit) {
        compose.runOnUiThread { compose.activity.setContent(content = screen) }
        compose.waitForIdle()
        compose.runOnUiThread {
            // Robolectric has no clock or navigation bar, and on the phone they take room from the map.
            val density = compose.activity.resources.displayMetrics.density
            val insets = WindowInsets.Builder()
                .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, (STATUS_BAR * density).toInt(), 0, 0))
                .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, (NAVIGATION_BAR * density).toInt()))
                .build()
            compose.activity.window.decorView.dispatchApplyWindowInsets(insets)
        }
        compose.waitForIdle()
    }

    protected fun Bitmap.save(file: File) {
        file.parentFile!!.mkdirs()
        file.outputStream().use { assertTrue(compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    /** What is different, or null when the two look the same. */
    protected fun differenceBetween(saved: Bitmap, drawn: Bitmap): String? {
        if (saved.width != drawn.width || saved.height != drawn.height) {
            return "is ${saved.width} by ${saved.height}, and the screen is ${drawn.width} by ${drawn.height}"
        }
        fun Bitmap.pixels() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
        val before = saved.pixels()
        val now = drawn.pixels()
        val changed = before.indices.filter { at ->
            before[at] != now[at] && listOf(0, 8, 16, 24).any { shift -> abs((before[at] shr shift and 0xFF) - (now[at] shr shift and 0xFF)) > ROUNDING }
        }
        if (changed.isEmpty()) return null
        return "differs in ${changed.size} pixels, between lines ${changed.first() / saved.width} and ${changed.last() / saved.width}"
    }
}
