package dev.whatsleft.app.raid

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.os.Looper
import android.os.VibratorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.whatsleft.app.journal.Told
import dev.whatsleft.app.journal.scene
import dev.whatsleft.engine.SharedEvent
import dev.whatsleft.engine.combat.CombatAction
import dev.whatsleft.engine.combat.CombatEvent
import dev.whatsleft.engine.gear.GearAction
import dev.whatsleft.engine.raid.RaidAction
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.model.Area
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStream
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/**
 * Draws fixed moments of the game and compares them with the pictures in docs/screens.
 * After changing a screen, redraw them with -PdrawScreens (see CLAUDE.md) and look at them.
 */
class ScreensTest : Drawn() {
    @Test
    fun opening() = picture("opening") { Raid(RaidGame.start(content, seed = 1)) }

    @Test
    fun exploring() {
        val game = firstMoment { it.view.plan.enemies.isEmpty() && it.view.plan.rooms.size >= 4 && it.view.packItems.size >= 3 && it.view.ways.size >= 3 }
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

    /** The most that has to fit: four of the dead within reach, and six ways out to slip or sprint through. */
    private val crowd by lazy { firstMoment { it.view.within.size == 4 && it.view.ways.size == 6 } }

    /** The dead who can be hit. */
    private val RaidView.within get() = subjects.filter { it.foe != null && it.choices.isNotEmpty() }

    private fun Subject.said() = if (pick == Pick.Here) "This room, " else listOfNotNull(title, label).joinToString(postfix = ", ")

    @Test
    fun fightFull() = picture("fight-full") { Raid(crowd) }

    @Test
    fun `four of the dead and every way out can be reached, and every target is big enough`() {
        show { Raid(crowd) }
        val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val least = 48 * compose.density.density
        for (chip in crowd.view.chips) {
            val node = chip(chip.said())
            node.assertIsDisplayed().performClick()
            val offer = chip.offer!!
            for (deed in offer.deeds.filter { it.choice != null && (it == offer.left || it == offer.right) }) button(deed.words).assertIsDisplayed()
            for (target in compose.onAllNodes(hasClickAction() and !isSelectable()).fetchSemanticsNodes()) {
                assertTrue("${target.config}", target.boundsInRoot.height >= least - 1 && target.boundsInRoot.width >= least)
                assertTrue(target.boundsInRoot.bottom <= screen.bottom)
            }
        }
    }

    @Test
    fun `a chip only chooses, and the button acts on the one chosen`() {
        val game = firstMoment { it.view.fighting && it.view.within.size == 3 }
        val chosen = mutableListOf<GameAction>()
        show { RaidScreen(game, onGoIn = {}, onChoose = { chosen += it.action }, onGoHome = {}, onOpenJournal = {}, onOpenMore = {}) }
        val urgent = game.view.within.minBy { it.foe!!.wait }
        val other = game.view.within.first { it != urgent }
        button("Strike").performClick()
        chip("${other.title}, ${other.label}").performClick()
        assertEquals(1, chosen.size)
        button("Strike").performClick()
        assertEquals(listOf(urgent, other).map { CombatAction.Strike(it.foe!!.id) }, chosen)
    }

    @Test
    fun `a tap on the map chooses a room, a way or one of the dead, and never takes a turn`() {
        val game = firstMoment { it.view.fighting && it.view.within.size == 2 && it.view.ways.size >= 2 }
        var acted = 0
        show { RaidScreen(game, onGoIn = {}, onChoose = { acted++ }, onGoHome = {}, onOpenJournal = {}, onOpenMore = {}) }
        // The first tap would only end the motion, and a tap is looked up in what was drawn last.
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(5_000)
        compose.onRoot().captureToImage()
        val map = compose.onNodeWithContentDescription("Floor plan", substring = true)
        val size = map.fetchSemanticsNode().size
        val dp = compose.density.density
        val layout = PlanLayout(game.view.plan, Rect(0f, (STATUS_BAR + 104) * dp, size.width.toFloat(), size.height - 66 * dp), dp) { name, letters ->
            androidx.compose.ui.geometry.Size(name.length * letters * 1.1f, letters * 2.4f)
        }
        for (letter in layout.letters.filter { letter -> game.view.ways.any { it.label == letter.label } }) {
            map.performTouchInput { click(letter.at) }
            compose.onNode(isSelected() and hasContentDescription(", ${letter.label}, ", substring = true)).assertExists()
        }
        for (dead in layout.dead.filter { it.enemy.room == layout.here }) {
            map.performTouchInput { click(dead.at) }
            compose.onNode(isSelected() and hasContentDescription(", ${dead.enemy.label}, ", substring = true)).assertExists()
        }
        assertEquals(0, acted)
    }

    @Test
    fun `the big buttons always have the same place and size`() {
        val moments = (1L..25L).flatMap { seed -> play(seed).toList().filterIndexed { index, _ -> index % 9 == 0 } }
        var game by mutableStateOf(moments.first())
        show { Raid(game) }
        val places = moments.flatMap {
            compose.runOnUiThread { game = it.still() }
            compose.onAllNodes(hasTestTag("big")).fetchSemanticsNodes().also { assertTrue(it.size <= 2) }.map { node -> node.boundsInRoot }
        }
        assertEquals(1, places.map { it.top to it.bottom }.distinct().size)
        // Two halves, and the one as wide as both.
        assertTrue("${places.distinct()}", places.map { it.left to it.right }.distinct().size <= 3)
    }

    @Test
    fun `no text is cut off, also in large letters`() {
        val moments = (1L..25L).flatMap { seed -> play(seed).toList().filterIndexed { index, _ -> index % 9 == 4 } }
        for (scale in listOf(1f, 1.3f)) {
            val cut = mutableSetOf<String>()
            var game by mutableStateOf(moments.first())
            show {
                CompositionLocalProvider(LocalReader provides { text, isCut -> if (isCut) cut += text }, LocalDensity provides Density(LocalDensity.current.density, scale)) { Raid(game) }
            }
            for (moment in moments) {
                compose.runOnUiThread { game = moment.still() }
                compose.waitForIdle()
                for (chip in moment.view.chips) if (moment.view.status == RaidStatus.ACTIVE) {
                    chip(chip.said()).performClick()
                }
            }
            compose.waitForIdle()
            assertEquals("At $scale", emptySet<String>(), cut)
        }
    }

    @Test
    fun `with a loaded gun a switch changes the strike to a shot`() {
        val game = firstMoment { it.view.fighting && it.view.within.any { dead -> dead.offer?.lefts.orEmpty().any { it.kind == Swap.Kind.SHOOT } } }
        var chosen: GameAction? = null
        show { RaidScreen(game, onGoIn = {}, onChoose = { chosen = it.action }, onGoHome = {}, onOpenJournal = {}, onOpenMore = {}) }
        compose.onNodeWithContentDescription("Shoot instead").performClick()
        button("Shoot").performClick()
        assertTrue(chosen is CombatAction.Shoot)
    }

    @Test
    fun `a switch changes the strike to a sure one, and only for one strike`() {
        val start = firstMoment { it.view.fighting && it.view.energy.value > 5 && it.view.within.first().offer?.lefts.orEmpty().size == 2 }
        var game by mutableStateOf(start)
        show { Raid(game, onChoose = { game = game.after(it.action) }) }
        compose.onNodeWithContentDescription("Sure strike instead").performClick()
        button("Sure strike").performClick()
        assertEquals(true, (game.motion?.action as? CombatAction.Strike)?.sure)
        compose.onNodeWithContentDescription("Strike instead").assertDoesNotExist()
    }

    @Test
    fun `the shove names its door, and a switch goes to the next one`() {
        val game = firstMoment { it.view.fighting && it.view.within.first().offer?.rights.orEmpty().run { size >= 2 && all { "by door" in it.deed.line } } }
        var chosen: GameAction? = null
        picture("shove", { compose.onNodeWithContentDescription("Out by door", substring = true).performClick() }) { Raid(game, onChoose = { chosen = it.action }) }
        button("Shove").performClick()
        val doors = game.view.within.first().offer!!.rights
        assertEquals(doors[1].deed.choice!!.action, chosen)
        assertTrue(doors[1].deed.line.endsWith("by door ${doors[1].letter}"))
    }

    @Test
    fun crafting() {
        val game = firstMoment { game ->
            val view = game.view
            view.ways.any { way -> way.choices.any { it.action is GearAction.Craft } } && view.ways.size >= 3 &&
                view.subjects.any { it.choices.size == 3 && it.choices.any { choice -> choice.action is GearAction.Craft } }
        }
        picture("crafting") { Raid(game) }
    }

    /** One of the dead is within reach and does not know it, or can be surprised next door. */
    @Test
    fun sneak() {
        val game = firstMoment { game -> !game.view.fighting && game.view.ways.any { way -> way.choices.any { it.effect.orEmpty().endsWith("to surprise") } } && game.view.subjects.any { it.foe != null && it.choices.isNotEmpty() } }
        picture("sneak") { Raid(game) }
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
    fun lockedDoor() {
        val game = firstMoment { it.view.status == RaidStatus.ACTIVE && !it.view.fighting && it.view.ways.any { way -> way.offer?.deeds?.count { deed -> deed.choice?.action is RaidAction.UnlockDoor || deed.choice?.action is RaidAction.ForceDoor } ?: 0 > 0 } }
        val way = game.view.ways.first { way -> way.offer!!.deeds.any { it.choice?.action is RaidAction.UnlockDoor || it.choice?.action is RaidAction.ForceDoor } }
        picture("locked-door", before = { chip("${way.title}, ${way.label}").performClick() }) { Raid(game) }
    }

    /** The room is searched and the building is loud, so waiting pays. */
    @Test
    fun lieLow() {
        val game = firstMoment { !it.view.fighting && it.view.noise.value in 25..60 && it.view.plan.rooms.size >= 4 && it.view.offerFor(Pick.Here)?.right?.let { deed -> deed.name == "Lie low" && deed.choice != null } == true }
        picture("lie-low", before = { chip("This room, ").performClick() }) { Raid(game) }
    }

    /** The clock is red, and says what the hour brings. */
    @Test
    fun hour() {
        val game = firstMoment { !it.view.fighting && it.view.hour.left == 2 && it.view.hour.dead > 0 && it.view.plan.rooms.size >= 4 && it.view.plan.alarms.isNotEmpty() && it.view.offerFor(Pick.Here)?.right?.let { deed -> deed.name == "Lie low" && !deed.warning && deed.choice != null } == true }
        picture("hour", before = { chip("This room, ").performClick() }) { Raid(game) }
    }

    @Test
    fun wayOutInAFight() {
        val game = firstMoment { it.view.fighting && it.view.ways.any { way -> way.offer?.left?.choice != null && way.offer?.right?.choice != null } }
        val way = game.view.ways.first { it.offer?.left?.choice != null && it.offer?.right?.choice != null }
        picture("way-out-in-a-fight", before = { chip("${way.title}, ${way.label}").performClick() }) { Raid(game) }
    }

    private fun one(draw: DrawScope.(Pose) -> Unit) = draw

    private val everybody = Outfit.entries.map { outfit -> one { survivorFigure(it, outfit) } } +
        (EnemyKind.entries.map { it to true } + (EnemyKind.SLEEPER to false)).map { (kind, awake) -> one { deadFigure(it, PlanEnemy(EnemyId(1), "1", Area(0, 0, 1, 1), awake, null, kind)) } }

    /** Everybody there is, large and as small as they get. */
    @Test
    fun people() = picture("people") {
        Canvas(Modifier.fillMaxSize().background(rgb(0xCBC6B6))) {
            everybody.forEachIndexed { index, draw ->
                val row = 70 + index / 2 * 100f
                val left = if (index % 2 == 0) 0f else 210f
                for ((x, radius) in listOf(60f to 36f, 130f to 18f, 175f to 6f)) draw(Pose(Offset(left + x, row) * density, radius * density, -0.5f, 1f))
            }
        }
    }

    @Test
    fun `the survivor and every kind of the dead can be told apart without color, as small as they get`() {
        val side = 36
        val grays = everybody.drop(Outfit.entries.size - 1).map { draw ->
            val picture = ImageBitmap(side, side)
            CanvasDrawScope().draw(Density(2f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(picture), androidx.compose.ui.geometry.Size(side.toFloat(), side.toFloat())) {
                drawRect(rgb(0xCBC6B6))
                draw(Pose(Offset(18f, 18f), 12f, 0f, 1f))
            }
            val pixels = IntArray(side * side).also { picture.asAndroidBitmap().getPixels(it, 0, side, 0, 0, side, side) }
            pixels.map { ((it shr 16 and 255) * 3 + (it shr 8 and 255) * 6 + (it and 255)) / 10 }
        }
        for (one in grays.indices) for (other in one + 1 until grays.size) {
            val different = grays[one].zip(grays[other]).count { (a, b) -> kotlin.math.abs(a - b) > 40 }
            assertTrue("$one and $other differ in $different pixels", different > 45)
        }
    }

    @Test
    fun pack() {
        val game = firstMoment { it.view.status == RaidStatus.ACTIVE && !it.view.fighting && it.view.packItems.size >= 5 }
        picture("pack", before = ::openPack) { Raid(game) }
    }

    @Test
    fun armor() {
        val game = firstMoment { game -> game.view.status == RaidStatus.ACTIVE && game.view.packItems.any { item -> item.choices.any { it.action is GearAction.TakeOffItem } } }
        picture("armor", before = {
            openPack()
            val armor = game.view.packItems.first { item -> item.choices.any { it.action is GearAction.TakeOffItem } }
            chip(armor.title).performClick()
        }) { Raid(game) }
    }

    @Test
    fun packFull() {
        // Someone who drops things at random never fills the pack.
        val game = firstMoment(drops = false) { !it.view.fighting && it.view.floorItems.any { item -> item.blocked != null } }
        picture("pack-full", before = {
            openPack()
            // The same thing may be in the pack too, and the floor is below it.
            compose.onAllNodes(hasContentDescription(game.view.floorItems.first().title, substring = true) and isSelectable()).onLast().performScrollTo().performClick()
        }) { Raid(game) }
    }

    @Test
    fun build() {
        val game = firstMoment { it.view.plans.any { plan -> plan.missing == null } && it.view.plans.any { plan -> plan.missing != null } }
        picture("build", before = { compose.onNode(hasText("Build") and isSelectable()).performClick() }) { Raid(game) }
    }

    @Test
    fun `the pack stays open while it is sorted out, and closes for anything else`() {
        val start = firstMoment { it.view.status == RaidStatus.ACTIVE && !it.view.fighting && it.view.packItems.size >= 2 && it.view.plan.enemies.isEmpty() && it.view.hour.left > 5 && it.view.floorItems.isEmpty() && it.view.packItems.any { item -> item.choices.any { c -> c.action is GearAction.WearItem } } && it.view.packItems.all { item -> item.tag == null && item.count == 1 } &&
            it.view.packItems.first().pick.let { pick -> pick is Pick.Thing && !it.after(GearAction.DropItem(pick.item)).after(GearAction.TakeItem(pick.item)).view.fighting } }
        var game by mutableStateOf(start)
        show { RaidScreen(game, onGoIn = {}, onChoose = { game = game.after(it.action) }, onGoHome = {}, onOpenJournal = {}, onOpenMore = {}) }
        openPack()
        press("Drop")
        assertTrue(game.view.floorItems.isNotEmpty())
        compose.onNodeWithText("Your pack").assertExists()
        chip(game.view.floorItems.first().title).performClick()
        press("Take")
        compose.onNodeWithText("Your pack").assertExists()
        chip(game.view.packItems.first { item -> item.choices.any { it.action is GearAction.WearItem } }.title).performClick()
        press("Wear")
        compose.onNodeWithText("Your pack").assertDoesNotExist()
    }

    /** Out of the building, with the way home to go. */
    @Test
    fun out() {
        val game = firstMoment { it.isOut && it.view.packItems.size >= 4 }
        picture("out") { Raid(game) }
    }

    /** Nothing left: hearts on the buttons, red bolts, and a dot on the pack with food in it. */
    @Test
    fun hungry() {
        val game = firstMoment { it.view.energy.value == 0 && it.view.health.value > 2 && it.view.hasFood && it.view.fighting }
        picture("hungry") { Raid(game) }
        compose.onNodeWithContentDescription("Time to eat", substring = true, useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription("Shove", substring = true).assertExists()
    }

    /** The prize is in this room, and the big button opens it. */
    @Test
    fun prize() {
        val game = firstMoment { it.view.prize?.choices?.isNotEmpty() == true && !it.view.fighting && it.view.plan.rooms.size >= 4 && it.view.hour.left > 5 }
        picture("prize") { Raid(game) }
    }

    /** The first time each new kind shows, with its line of advice. */
    @Test
    fun newKinds() {
        for (kind in listOf(EnemyKind.SCREAMER, EnemyKind.RIOT_DEAD, EnemyKind.BLOATER, EnemyKind.CRAWLER)) {
            val advice = content.rules.enemies.advice(kind)!!
            val game = firstMoment { game ->
                val here = game.view.plan.rooms.first { it.here }.area
                advice in game.news && game.view.fighting && game.view.plan.enemies.any { it.kind == kind && it.room == here }
            }
            picture(kind.name.lowercase().replace('_', '-')) { Raid(game) }
        }
    }

    /** What only one kind of building has, with its chip chosen. Runs with a loaded gun in hand next to the gas are too rare to look for. */
    @Test
    fun features() {
        for ((building, name) in listOf("Church" to "bell", "Police station" to "lever", "Pharmacy" to "alarm", "Hardware store" to "workbench", "Diner" to "gas")) {
            val game = firstMoment { game ->
                game.view.building == building && game.view.plan.rooms.size >= 3 && game.view.subjects.any { it.pick == Pick.Feature && (it.choices.isNotEmpty() || name == "gas") }
            }
            val feature = game.view.subjects.first { it.pick == Pick.Feature }
            picture(name, before = { chip(feature.title).performClick() }) { Raid(game) }
        }
    }

    @Test
    fun cellar() {
        val down = firstMoment { game -> game.view.plan.below && !game.view.fighting && game.view.plan.enemies.isEmpty() }
        picture("cellar") { Raid(down) }
        val hatch = firstMoment { game -> game.view.plan.ways.any { it.hatch && it.label != null } && !game.view.plan.below && game.view.plan.enemies.isEmpty() && game.view.plan.rooms.first { it.here }.area.run { width >= 3 && height >= 3 } }
        val way = hatch.view.ways.first { it.detail == "Hatch" }
        picture("hatch", before = { chip("${way.title}, ${way.label}").performClick() }) { Raid(hatch) }
    }

    @Test
    fun ward() {
        val game = firstMoment { game -> game.view.building == "Clinic" && game.view.plan.enemies.count { !it.awake } >= 3 && !game.view.fighting }
        picture("ward") { Raid(game) }
    }

    @Test
    fun death() {
        val game = firstMoment { it.summary != null && it.view.status == RaidStatus.DIED }
        picture("death") { Raid(game) }
    }

    @Test
    fun runOver() {
        val game = firstMoment { it.summary != null && it.view.day >= 2 }
        picture("run-over") { Raid(game) }
    }

    @Test
    fun journal() {
        val ended = (1L..6L).map { seed -> play(seed).first { it.record != null }.record!! }
        val runs = ended.mapIndexed { index, record -> "2026-01-0${index + 1} 20:15 · $record" }
        // As it stands an hour after the fourth life ended.
        var game = RaidGame.start(content, 2).goIn()
        val moves = (0..13).mapNotNull { index ->
            val before = game
            val dice = RandomStream(index.toLong())
            val action = (game.view.subjects + game.view.ways).flatMap { it.choices }.ifEmpty { return@mapNotNull null }.let { it[dice.nextInt(it.size)].action }
            game = game.after(action)
            before.scene().options.getValue(action).let { Told("2026-01-0${if (index < 8) 3 else 4}T20:${30 + index}:00", if (index < 8) 1 else 2, it.name, it.odds, game.news) }
        }
        picture("journal") { JournalScreen(moves.asReversed(), runs.take(4), onShare = {}, onClose = {}) }
    }

    private val aRun = Unfinished(4, "Police station")

    @Test
    fun title() = picture("title") { TitleScreen(aRun, best = 4, {}, {}, {}, {}) }

    /** All eight, as large as in the choice of the next one. */
    @Test
    fun fronts() = picture("fronts") {
        FlowRow(Modifier.fillMaxSize().background(Look.night), maxItemsInEachRow = 2) {
            content.buildings.values.forEach { FrontOf(it.id, it.threats.max, Modifier.weight(1f).height(230.dp).padding(3.dp)) }
        }
    }

    @Test
    fun `no screen around the raid has more than 25 words, and none of them is cut off`() {
        val names = (content.items.values.map { it.name } + content.buildings.values.map { it.name } + content.rooms.values.map { it.name } + content.skills.values.map { it.name } +
            content.recipes.values.map { it.name } + EnemyKind.entries.map { it.title } + "What’s Left").sortedByDescending { it.length }
        fun count(texts: List<String>) = texts.sumOf { text ->
            Regex("[A-Za-z’]+").findAll(names.fold(text) { rest, name -> rest.replace(name, "", ignoreCase = true) }).count { it.value != "s" }
        }
        val runs = (1L..6L).map { seed -> "2026-01-01 20:15 · " + play(seed).first { it.record != null }.record!! }
        val moments = (1L..60L).flatMap { seed -> play(seed).filter { it.isOut || it.summary != null }.take(6) }
        assertTrue(moments.any { it.isOut } && moments.any { it.summary != null })
        for (scale in listOf(1f, 1.3f)) {
            val texts = mutableListOf<String>()
            val cut = mutableSetOf<String>()
            fun check(name: String, most: Int = 25, before: () -> Unit = {}, screen: @Composable () -> Unit) {
                show { CompositionLocalProvider(LocalReader provides { text, isCut -> texts += text; if (isCut) cut += text }, LocalDensity provides Density(LocalDensity.current.density, scale), content = screen) }
                before()
                texts.clear()
                // Everything is laid out once more, and only what is on the screen now.
                show { CompositionLocalProvider(LocalReader provides { text, isCut -> texts += text; if (isCut) cut += text }, LocalDensity provides Density(LocalDensity.current.density, scale), content = screen) }
                before()
                compose.waitForIdle()
                val seen = texts.distinct()
                assertTrue("$name has ${count(seen)} words: $seen", count(seen) <= most)
            }
            check("title") { TitleScreen(aRun, 4, {}, {}, {}, {}) }
            check("title without a run") { TitleScreen(null, 0, {}, {}, {}, {}) }
            for (moment in moments) check("out") { Raid(moment.still()) }
            check("journal") { JournalScreen(listOf(Told("2026-01-02T20:15:00", 2, "Shambler 1: Strike", 65, listOf("The shambler goes down."))), runs.take(1), {}, {}) }
            assertEquals("At $scale", emptySet<String>(), cut)
        }
    }

    @Test
    fun `a new home instead of the one that goes on takes a longer press`() {
        var began = 0
        show { TitleScreen(aRun, 4, onContinue = {}, onNewHome = { began++ }, {}, {}) }
        button("New home").performTouchInput { click() }
        assertEquals(0, began)
        button("New home").performTouchInput { longClick(durationMillis = HOLD + 100) }
        assertEquals(1, began)
        // One tap is enough with a screen reader.
        button("New home").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(2, began)
    }

    @Test
    fun more() = picture("more") { MoreScreen(File("src/main/assets/licenses/sounds.txt").readLines(), sound = true, onSound = {}, onClose = {}) }

    @Test
    fun `the map looks the same and stays in place when only the rest changes`() {
        val (before, after) = (1L..5_000L).asSequence().flatMap { play(it).zipWithNext() }.first { (before, after) ->
            before.view.plan == after.view.plan && before.view.noise != after.view.noise && before.view.stats != after.view.stats
        }
        val maps = listOf(before, after).map { game ->
            show { Raid(game) }
            val map = compose.onNodeWithContentDescription("Floor plan", substring = true)
            // Without the status on top of it and the news.
            val dp = compose.density.density
            val top = ((STATUS_BAR + 104) * dp).toInt()
            map.fetchSemanticsNode().boundsInRoot to map.captureToImage().asAndroidBitmap().let { Bitmap.createBitmap(it, 0, top, it.width, it.height - top - (66 * dp).toInt()) }
        }
        assertEquals(maps[0].first, maps[1].first)
        assertNull(differenceBetween(maps[0].second, maps[1].second))
    }

    @Test
    fun `the map comes first and never moves`() {
        val moments = listOf<(RaidGame) -> Boolean>({ it.opening != null }, { it.view.fighting }, { it.opening == null && !it.view.fighting })
        val density = compose.activity.resources.displayMetrics.density
        val places = moments.map { wanted ->
            val game = (1L..100L).firstNotNullOf { seed -> (sequenceOf(RaidGame.start(content, seed)) + play(seed)).firstOrNull(wanted) }
            show { Raid(game) }
            compose.onNodeWithContentDescription("Floor plan", substring = true).fetchSemanticsNode().boundsInRoot
        }
        assertEquals(1, places.distinct().size)
        val map = places.first()
        assertTrue("${map.height / density} dp", map.height / density > 400)
        assertTrue(map.width / density > 420)
    }

    @Test
    fun `a screen reader still gets the words and the numbers`() {
        val game = firstMoment { it.view.warning != null && it.view.plan.alarms.isNotEmpty() && !it.view.fighting && it.view.energy.value > 0 }
        val view = game.view
        show { Raid(game) }
        for (words in listOf(
            "Health ${view.health.value} of 10", "Energy ${view.energy.value} of 10", "Noise ${view.noise.value} of 100", view.warning!!,
            "Turn ${view.turn}", "The hour strikes in ${turns(view.hour.left)}: ${if (view.hour.dead > 0) "1 more dead and " else ""}takes 1 energy",
        )) {
            compose.onNodeWithContentDescription(words, substring = true).assertExists()
        }
        val way = view.ways.first { it.offer?.right?.choice != null }
        chip("${way.title}, ${way.label}").performClick()
        val choice = way.offer!!.right!!.choice!!
        compose.onNodeWithContentDescription("${turns(choice.turns)}, ${choice.noise} noise", substring = true).assertExists()
    }

    /** A walk into a new room while one of the dead can be seen there. */
    private val walk: Pair<RaidGame, RaidGame> by lazy {
        (1L..5_000L).asSequence().flatMap { play(it).zipWithNext() }.first { (_, after) ->
            after.motion?.opened != null && after.view.plan.enemies.any { it.room == after.view.plan.rooms.first { room -> room.here }.area }
        }
    }

    /** Changes the game and stops the clock on the first moment of its motion. */
    private fun swap(change: () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread {
            change()
            Snapshot.sendApplyNotifications()
        }
        shadowOf(Looper.getMainLooper()).idle()
        repeat(2) { compose.mainClock.advanceTimeByFrame() }
    }

    private fun screen() = compose.onRoot().captureToImage().asAndroidBitmap()

    @Test
    fun `a motion passes through other pictures and ends as the still one`() {
        val (before, after) = walk
        show { Raid(after) }
        val still = screen()
        var game by mutableStateOf(before)
        show { Raid(game) }
        val first = screen()
        swap { game = after }
        compose.mainClock.advanceTimeBy(200)
        val halfway = screen()
        System.getProperty("screens.look")?.let { halfway.save(File(it, "walk.png")) }
        assertTrue(differenceBetween(still, halfway) != null)
        assertTrue(differenceBetween(first, halfway) != null)
        compose.mainClock.advanceTimeBy(5_000)
        assertNull(differenceBetween(still, screen()))
    }

    /** For looking at. What has to be true of any moment is in MotionTest. */
    @Test
    fun `moments in the middle of a motion`() {
        val folder = System.getProperty("screens.look") ?: return
        fun look(name: String, moments: List<Int>, wanted: (RaidGame, Motion) -> Boolean) {
            val (before, after) = (1L..5_000L).asSequence().flatMap { play(it).zipWithNext() }.first { (_, after) -> after.motion?.let { wanted(after, it) } == true }
            var game by mutableStateOf(before)
            compose.mainClock.autoAdvance = true
            show { Raid(game) }
            swap { game = after }
            var passed = 0
            for (moment in moments) {
                compose.mainClock.advanceTimeBy((moment - passed).toLong())
                passed = moment
                screen().save(File(folder, "$name-$moment.png"))
            }
        }
        look("search", listOf(200, 800, 1250, 1750, 2700)) { _, motion ->
            motion.digs.size == 3 && motion.loot.size > 1 && motion.beats.any { it.event is RaidEvent.ItemFound }
        }
        fun Motion.rolled(success: Boolean, action: (GameAction) -> Boolean) =
            beats.any { beat -> (beat.event as? SharedEvent.OddsRolled)?.let { it.success == success && action(it.action) } == true }
        look("hits", listOf(410, 700)) { after, motion -> after.view.health.value in 1..3 && motion.beats.count { it.event is CombatEvent.SurvivorHurt } == 2 }
        look("strike", listOf(80, 150)) { _, motion -> motion.rolled(true) { it is CombatAction.Strike } && motion.beats.none { it.event is CombatEvent.EnemyDied } }
        look("kill", listOf(250, 5_000)) { _, motion -> motion.beats.any { it.event is CombatEvent.EnemyDied } }
        look("miss", listOf(170)) { _, motion -> motion.rolled(false) { it is CombatAction.Strike } }
        look("missed", listOf(330, 400, 460)) { _, motion -> motion.action is CombatAction.Strike && motion.beats.any { it.event is CombatEvent.EnemyMissed } }
        look("shove", listOf(290)) { _, motion -> motion.rolled(true) { it is CombatAction.Shove } }
        look("force", listOf(520, 5_000)) { after, motion -> motion.action is RaidAction.ForceDoor && after.view.plan.dread == Dread.GROUP }
        look("loot", listOf(500, 1_500)) { _, motion -> motion.loot.isNotEmpty() && motion.action is RaidAction.Search && motion.digs.isEmpty() }
        look("leave", listOf(250, 480, 5_000)) { after, motion -> after.view.plan.fate == Fate.OUT && motion.action is RaidAction.Leave }
        look("die", listOf(800, 1_100, 5_000)) { after, _ -> after.view.plan.fate == Fate.DEAD }
        look("swarm", listOf(5_000)) { after, _ -> after.view.plan.dread == Dread.SWARM && after.view.plan.alarms.isNotEmpty() }
    }

    @Test
    fun `a tap while something moves finishes it and does nothing else`() {
        val (before, after) = walk
        show { Raid(after) }
        val still = screen()
        var game by mutableStateOf(before)
        var taps = 0
        show { RaidScreen(game, onGoIn = {}, onChoose = { taps++ }, onGoHome = {}, onOpenJournal = {}, onOpenMore = { taps++ }) }
        swap { game = after }
        compose.mainClock.advanceTimeBy(100)
        val more = compose.onNodeWithText("More")
        more.performTouchInput { click() }
        compose.mainClock.advanceTimeBy(64)
        assertEquals(0, taps)
        assertNull(differenceBetween(still, screen()))
        more.performTouchInput { click() }
        compose.mainClock.advanceTimeBy(64)
        assertEquals(1, taps)
    }

    /** Somebody hits the survivor. */
    private val hurt: Pair<RaidGame, RaidGame> by lazy {
        (1L..5_000L).asSequence().flatMap { play(it).zipWithNext() }.first { (_, after) -> after.motion?.beats.orEmpty().any { it.event is CombatEvent.SurvivorHurt && it.at > 500 } }
    }

    private val vibrator get() = compose.activity.getSystemService(VibratorManager::class.java).defaultVibrator

    @Test
    fun `a hit can be felt when it lands and not before`() {
        val (before, after) = hurt
        var game by mutableStateOf(before)
        show { Raid(game) }
        swap { game = after }
        val lands = after.motion!!.beats.first { it.event is CombatEvent.SurvivorHurt }.at
        compose.mainClock.advanceTimeBy(lands - 100L)
        assertTrue(shadowOf(vibrator).milliseconds < 60)
        compose.mainClock.advanceTimeBy(150)
        assertEquals(60L, shadowOf(vibrator).milliseconds)
    }

    @Test
    fun `with animations turned off the result is there at once`() {
        val (before, after) = walk
        show { Raid(after) }
        val still = screen()
        val scale = ValueAnimator::class.java.getMethod("setDurationScale", Float::class.java)
        scale.invoke(null, 0f)
        try {
            var game by mutableStateOf(before)
            val speaker = Listener()
            show { Raid(game, speaker) }
            swap { game = after }
            assertNull(differenceBetween(still, screen()))
            assertEquals(1, speaker.heard.size)
            // Nothing shakes, not even the phone.
            swap { game = hurt.first }
            swap { game = hurt.second }
            assertFalse(shadowOf(vibrator).isVibrating)
        } finally {
            scale.invoke(null, 1f)
        }
    }

    /** Writes down what is played and when, on the clock of the pictures. */
    private inner class Listener : Speaker {
        val heard = mutableListOf<Pair<Cue, Long>>()
        var hushed = 0

        override fun play(cue: Cue) {
            heard += cue to compose.mainClock.currentTime
        }

        override fun hush() {
            hushed++
        }
    }

    @Test
    fun `every sound starts with its picture, and skipping stops the rest`() {
        val (before, after) = hurt
        val cues = soundsOf(after.motion!!, after.view.noiseMarks)
        val speaker = Listener()
        var game by mutableStateOf(before)
        show { Raid(game, speaker) }
        val start = compose.mainClock.currentTime
        swap { game = after }
        compose.mainClock.advanceTimeBy(after.motion!!.busy + 500L)
        assertEquals(cues, speaker.heard.map { it.first })
        // The first frames go to starting, so the times are counted from the first sound.
        val first = speaker.heard.first().second - cues.first().at
        assertTrue(first - start < 100)
        for ((cue, at) in speaker.heard) assertTrue("$cue came at ${at - first}", at - first - cue.at in -50..50)
        assertEquals(0, speaker.hushed)

        swap { game = before }
        speaker.heard.clear()
        swap { game = after }
        compose.onRoot().performTouchInput { click() }
        compose.mainClock.advanceTimeBy(5_000)
        assertEquals(1, speaker.hushed)
        assertTrue(speaker.heard.size < cues.size)
    }

    @Test
    fun `the switch for sound is remembered`() {
        val app = compose.activity.application
        val speaker = PhoneSpeaker(app)
        assertTrue(speaker.on)
        speaker.turn(false)
        assertFalse(PhoneSpeaker(app).on)
        speaker.play(Cue(0, Moment.STEP))
        speaker.turn(true)
        assertTrue(PhoneSpeaker(app).on)
    }

    @Composable
    private fun Raid(game: RaidGame, speaker: Speaker = Silence, onChoose: (Choice) -> Unit = {}) = RaidScreen(game, onGoIn = {}, onChoose, {}, {}, {}, speaker)
}
