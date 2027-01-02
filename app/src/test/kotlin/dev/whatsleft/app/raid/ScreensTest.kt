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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.translate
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
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.whatsleft.app.home.HomeGame
import dev.whatsleft.app.journal.Told
import dev.whatsleft.app.journal.scene
import dev.whatsleft.app.people.Figure
import dev.whatsleft.app.people.Gallery
import dev.whatsleft.app.people.Kind
import dev.whatsleft.app.people.Tool
import dev.whatsleft.app.people.Wear
import dev.whatsleft.app.people.of
import dev.whatsleft.app.people.person
import dev.whatsleft.app.people.portrait
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.town.TownAction
import dev.whatsleft.model.BuildingTypeId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.Features
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Mood
import dev.whatsleft.model.Order
import dev.whatsleft.model.Place
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.model.SearchState
import dev.whatsleft.model.withPerson
import dev.whatsleft.testing.many
import java.io.File
import kotlin.math.PI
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
        val game = firstMoment("exploring") { it.view.plan.enemies.isEmpty() && it.view.plan.rooms.size >= 4 && it.view.packItems.size >= 3 && it.view.ways.size >= 3 && it.view.hour.left > 5 }
        picture("exploring") { Raid(game) }
    }

    private val RaidView.ways get() = subjects.filter { it.pick is Pick.Way }
    private val RaidView.dead get() = subjects.filter { it.foe != null }

    /** Two of them on the survivor, one that bites and one that comes, and all that can be done about it. */
    @Test
    fun fight() {
        val game = firstMoment("fight") { it.view.fighting && it.view.risk > 0 && it.view.plan.enemies.any { enemy -> enemy.walks.size > 2 } && it.view.dead.first().foe!!.near }
        picture("fight") { Raid(game) }
    }

    private val crowd by lazy { firstMoment("crowd") { it.view.fighting && it.view.plan.enemies.size >= 4 && it.view.dead.count { dead -> dead.foe!!.near } >= 2 } }

    @Test
    fun fightFull() = picture("fight-full") { Raid(crowd) }

    /** Done when, W-121: next to each is the same moment of the example, which ends in `-example`. */
    @Test
    fun emptyRoom() {
        val game = firstMoment("emptyRoom") { it.view.plan.enemies.isEmpty() && it.view.plan.waiting == null && it.view.people.size == 1 && it.view.startPick(null) == Pick.Here && it.view.plan.rooms.size >= 2 && it.view.hour.left > 5 && it.view.plan.rooms.first { room -> room.here }.search == SearchState.UNTOUCHED }
        picture("empty-room") { Raid(game) }
    }

    /** Done when, W-135: a body fell, and one that slept stirs while another turns around to it. */
    @Test
    fun stirring() {
        val game = firstMoment("stirring") { it.view.plan.enemies.run { size >= 3 && any { dead -> dead.stirs } && any { dead -> dead.hears } && all { dead -> (dead.at.squares() - it.view.plan.you.at.squares()).getDistance() in 0.7f..2.4f } } && it.view.plan.rooms.size >= 2 }
        picture("stirring", before = { choose(game.view.dead.last { one -> one.foe!!.next.startsWith("Turns around") }) }) { Raid(game.still()) }
    }

    /** The turn in which a body fell, and who sleeps next to it stirs. */
    @Test
    fun bodyFalls() {
        val game = firstMoment("bodyFalls") { it.motion?.action is FightAction.Strike && it.news.any { line -> "goes down" in line } && it.view.plan.enemies.run { any { dead -> dead.stirs } && none { dead -> dead.hears || dead.mood == Mood.HUNTING } } }
        picture("body-falls") { Raid(game.still()) }
    }

    /** One that only stood there has heard something and turns around. */
    @Test
    fun turningAround() {
        val game = firstMoment("turningAround") { it.view.plan.enemies.run { size >= 2 && count { dead -> dead.hears } == 1 && none { dead -> dead.stirs || dead.mood == Mood.HUNTING } } && it.view.plan.rooms.size >= 2 }
        picture("turning-around", before = { choose(game.view.dead.last { one -> one.foe!!.next.startsWith("Turns around") }) }) { Raid(game.still()) }
    }

    @Test
    fun crowdOfSix() {
        val game = firstMoment("crowdOfSix") { it.view.fighting && it.view.plan.enemies.count { dead -> dead.mood == Mood.HUNTING } >= 6 }
        picture("crowd-of-six") { Raid(game) }
    }

    @Test
    fun tactics() {
        val game = firstMoment("tactics") { it.view.fighting && it.view.plan.enemies.size >= 2 && it.row(it.view.startPick(null))[4].opens.size >= 4 }
        picture("tactics", before = { press("Tactics") }) { Raid(game) }
    }

    /** Right after somebody hit all of them at once. */
    @Test
    fun crowdDown() {
        val game = firstMoment("crowdDown") { it.view.fighting && it.view.plan.run { val room = rooms.first { room -> room.here }.area; enemies.count { dead -> dead.isDown } >= 3 && enemies.all { dead -> room.holds(dead.at.squares()) } } && it.motion?.action is FightAction.Special }
        picture("crowd-down") { Raid(game.still()) }
    }

    /** The whole building at once, with the same fight in it. */
    @Test
    fun wholeBuilding() = picture("whole-building", before = { compose.onNodeWithContentDescription("See the whole building").performClick() }) { Raid(crowd) }

    /** Whoever waits in a building, with what they say and both answers. */
    @Test
    fun somebody() {
        val game = firstMoment("somebody") { !it.view.fighting && it.view.plan.waiting != null && it.view.plan.rooms.size >= 3 }
        picture("somebody") { Raid(game) }
    }

    /** Somebody has come along. */
    @Test
    fun company() {
        val game = firstMoment("company") { !it.view.fighting && it.view.plan.others.size == 1 && it.view.plan.rooms.size >= 4 && it.view.plan.enemies.isEmpty() && it.view.orders.isNotEmpty() && it.view.plan.run { others.single().at.squares() - you.at.squares() }.run { x in 1f..2.5f && y in -1f..1.5f } }
        picture("company") { Raid(game) }
    }

    /** What you shout, and what they say to it. */
    @Test
    fun shout() {
        val game = firstMoment("shout") { !it.view.fighting && it.view.plan.others.size == 1 && it.view.plan.enemies.isEmpty() && it.view.orders.any { order -> order.isOn && order.deed.name == "Protect me" } && it.view.people.all { person -> person.health.value > LOW } }
        picture("shout") { Raid(game.after(IndoorAction.Shout(Order.SEARCH)).still()) }
    }

    /** They look through the next room by themselves. */
    @Test
    fun searchingAhead() {
        val game = firstMoment("searchingAhead") { game -> !game.view.fighting && game.view.people.any { "Searching" in it.doing } && game.view.plan.run { others.single().at.squares() - you.at.squares() }.getDistance() in 1.5f..3.4f && game.view.plan.run { rooms.none { room -> room.here && room.area.holds(others.single().at.squares()) } } }
        picture("searching-ahead") { Raid(game) }
    }

    /** Two turns beside them, and they stand again. */
    @Test
    fun friendDown() {
        val game = firstMoment("friendDown") { game -> !game.view.fighting && game.view.plan.others.any { it.isDown } && game.view.plan.others.single().let { game.view.offerFor(Pick.Friend(it.id)) }?.left?.choice != null }
        picture("friend-down", before = { choose(game.view.subjects.first { it.pick is Pick.Friend }) }) { Raid(game) }
    }

    /** Done when, W-111: as easy to read as the example, which is in `three-close-example`. When bites can kill, the odds are still there. */
    @Test
    fun threeClose() {
        val game = firstMoment("threeClose") { game ->
            game.view.fighting && game.view.plan.run { others.isEmpty() && waiting == null && enemies.size == 3 && enemies.all { !it.isDown && it.mood == Mood.HUNTING && (it.at.squares() - you.at.squares()).getDistance() < 0.9f } && enemies.any { it.at.x < you.at.x - 2 } && enemies.any { it.at.x > you.at.x + 2 } && enemies.any { it.bites != null } } && game.view.dead.first().offer!!.deeds.count { it.isDeadly && it.choice?.chance != null } >= 2
        }
        picture("three-close") { Raid(game.still()) }
    }

    /** Done when, W-117: one that is far away can be chosen, and the button says how long it takes. */
    @Test
    fun farAway() {
        val far = firstMoment("farAway") { game -> game.view.fighting && game.view.risk == 0 && game.view.dead.any { it.foe!!.away > 3 && it.offer!!.left!!.run { choice?.action is FightAction.Strike && turns > 1 } } }
        picture("far-away", before = { choose(far.view.dead.first { it.foe!!.away > 3 && it.offer!!.left!!.run { choice?.action is FightAction.Strike && turns > 1 } }) }) { Raid(far) }
    }

    private val together by lazy {
        firstMoment("together") { it.view.fighting && it.view.plan.others.size == 1 && it.view.dead.size >= 2 }
    }

    @Test
    fun companyFight() = picture("company-fight") { Raid(together) }

    /** Something came in, and the picture stopped on it. What is left of the search is on the button. */
    @Test
    fun stopped() {
        val game = firstMoment("stopped") { it.isStopped && it.view.status == RaidStatus.ACTIVE && Regex("A [a-z ]+ comes in.").matches(it.news.first()) && it.view.plan.rooms.size >= 3 && it.view.fighting }
        picture("stopped") { Raid(game) }
    }

    @Test
    fun finishSearching() {
        val game = firstMoment("finishSearching") { !it.view.fighting && it.view.status == RaidStatus.ACTIVE && it.view.offerFor(Pick.Here)!!.left?.let { deed -> deed.name == "Finish searching" && deed.choice != null } == true && it.view.plan.rooms.size >= 3 }
        picture("finish-searching", before = { choose(game.view.subjects.first { it.pick == Pick.Here }) }) { Raid(game) }
    }

    /** Shelves that can be pulled over onto somebody. */
    @Test
    fun shelves() {
        val game = firstMoment("shelves") { it.view.fighting && it.view.plan.tall.isNotEmpty() }
        picture("shelves", before = { choose(game.view.subjects.first { it.pick is Pick.Tall }) }) { Raid(game) }
    }

    /** What only this weapon can do has a button of its own. */
    @Test
    fun ownMove() {
        fun RaidGame.move() = view.dead.firstOrNull()?.offer?.deeds?.firstOrNull { it.choice?.action is FightAction.Special }
        val game = firstMoment("ownMove") { it.view.fighting && it.view.plan.enemies.size >= 2 && it.view.dead.first().foe!!.near && it.move()?.let { deed -> ", " in deed.line } == true && it.view.offerFor(it.view.startPick(null))!!.deeds.size == 3 }
        picture("own-move") { Raid(game) }
    }

    /** A fight with a bat in hand, by somebody who has put this many of them down with it. */
    private fun batter(times: Int): RaidGame {
        val bat = ItemTypeId("item.baseball_bat")
        val state = firstMoment("batter") { it.view.fighting && it.view.plan.enemies.size >= 3 && it.view.health.value > 6 && it.state.survivor.inHand == bat && it.view.dead.count { dead -> dead.foe!!.near } >= 2 }.state
        return RaidGame.enter(state.copy(people = state.people.withPerson(state.survivor.copy(techniques = emptyList(), practice = mapOf(bat to times)))), RandomStreams.fromSeed(1), Tally(), content).goIn()
    }

    /** Done when, W-122: dark, with how many are left. */
    @Test
    fun learning() {
        picture("learning") { Raid(batter(3)) }
    }

    /** Done when, W-122: everything stops for a card, and then it is there and free. */
    @Test
    fun learned() {
        val before = batter(content.rules.fight.learnsAfter - 1)
        val strikes = before.view.dead.mapNotNull { before.row(it.pick).first().choice?.action }
        val game = (1L..50L).asSequence().flatMap { seed -> strikes.asSequence().map { RaidGame.enter(before.state, RandomStreams.fromSeed(seed), Tally(), content).goIn().after(it) } }
            .first { it.lesson != null && it.view.fighting && it.row(it.view.startPick(null))[2].choice != null }
        var chosen: GameAction? = null
        picture("learned") { Raid(game, onChoose = { chosen = it.action }) }
        val card = compose.onNodeWithContentDescription("Learned: Home run", substring = true)
        card.assertExists()
        card.performClick()
        compose.waitForIdle()
        card.assertDoesNotExist()
        val technique = game.row(game.view.startPick(null))[2]
        assertEquals(0, engine.price(game.state, technique.choice!!.action).energy)
        press("Home run")
        assertEquals(technique.choice?.action, chosen)
    }

    /** From the pack to the map: tap one of them, and throw. */
    @Test
    fun aiming() {
        val brick = ItemTypeId("item.brick")
        val game = firstMoment("aiming") { it.view.fighting && it.view.plan.enemies.size >= 2 && it.view.risk < it.view.health.value && it.view.packItems.any { item -> item.item == brick && item.offer!!.deeds.any { deed -> deed.choice?.action is FightAction.ThrowAt } } }
        var thrown: GameAction? = null
        picture("aiming", before = {
            openPack()
            chip("Brick").performClick()
            press("Throw")
        }) { Raid(game, onChoose = { thrown = it.action }) }
        press("Throw")
        assertEquals(brick, (thrown as FightAction.ThrowAt).item)
    }

    /** A bottle goes to a place on the floor. Changing your mind costs nothing. */
    @Test
    fun aimingBottle() {
        val bottle = ItemTypeId("item.glass_bottle")
        val game = firstMoment("aimingBottle") { it.view.plan.enemies.size >= 2 && it.view.fighting && it.view.packItems.any { item -> item.item == bottle && item.offer!!.deeds.any { deed -> deed.name == "Throw" && deed.choice != null } } && it.throws(bottle).size > 40 }
        val chosen = mutableListOf<GameAction>()
        fun aim() {
            openPack()
            chip("Glass bottle").performClick()
            press("Throw")
        }
        show { Raid(game, onChoose = { chosen += it.action }) }
        aim()
        press("Not now")
        assertEquals(emptyList<GameAction>(), chosen)
        picture("aiming-bottle", before = {
            aim()
            choose(game.view.dead.last())
        }) { Raid(game, onChoose = { chosen += it.action }) }
        press("Throw")
        assertEquals(bottle, (chosen.single() as FightAction.ThrowTo).item)
    }

    @Test
    fun `every button can be reached, and every target is big enough`() {
        show { Raid(crowd) }
        val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val least = 48 * compose.density.density
        var chosen = crowd.view.startPick(null)
        for (subject in crowd.view.subjects.filter { it.pick != Pick.Here }) {
            // A second tap would do it already.
            if (subject.pick != chosen) choose(subject)
            chosen = subject.pick
            val names = (if (subject.foe != null) crowd.row(subject.pick) else subject.offer!!.deeds).map { it.words }
            for (name in names) button(name).assertIsDisplayed()
            for (target in compose.onAllNodes(hasClickAction() and !isSelectable()).fetchSemanticsNodes()) {
                assertTrue("${target.config}", target.boundsInRoot.height >= least - 1 && target.boundsInRoot.width >= least)
                assertTrue(target.boundsInRoot.bottom <= screen.bottom)
            }
        }
    }

    /** Done when, W-104: tap one of the dead to choose it, and the floor to walk. */
    @Test
    fun `a tap on the map chooses, a tap on the floor walks, and the button acts on the one chosen`() {
        val game = firstMoment("a-tap-on-the-map-chooses-a-tap-on-the-floor-walks-and-the-button-acts-on-the-one-chosen") { it.view.fighting && it.view.plan.enemies.size >= 2 && it.view.dead.count { dead -> dead.offer!!.left!!.choice?.action is FightAction.Strike } >= 2 && it.near.any { place -> it.isHarmless(it.walk(place)) } }
        val chosen = mutableListOf<GameAction>()
        show { RaidScreen(game, onGoIn = {}, onChoose = { chosen += it.action }, onGoHome = {}, onOpenJournal = {}, onOpenMore = {}) }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(5_000)
        compose.onRoot().captureToImage()
        val map = compose.onNodeWithContentDescription("Floor plan", substring = true)
        val size = map.fetchSemanticsNode().size
        val dp = compose.density.density
        val layout = PlanLayout(game.view.plan, size.width / Camera.ACROSS, dp)
        val area = Rect(0f, (STATUS_BAR + 82) * dp, size.width.toFloat(), size.height - 40 * dp)
        val camera = Camera(area, layout.frame)
        fun at(place: Place) = camera.corner + layout.at(place.squares()) * camera.zoom
        for (dead in game.view.dead.filter { it.offer!!.left!!.choice != null }) {
            val feet = game.view.plan.enemies.first { it.id == dead.foe!!.id }.at
            // Whoever stands in front of it is tapped instead.
            if (!area.contains(at(feet)) || game.view.startPick(null) == dead.pick || layout.tapAt(layout.at(feet.squares()), emptySet(), camera.zoom) != Tap.Choose(dead.pick)) continue
            map.performTouchInput { click(at(feet)) }
            button(dead.offer!!.left!!.name).performClick()
            assertEquals((chosen.removeLast() as FightAction.Strike).target, dead.foe!!.id)
        }
        assertEquals(emptyList<GameAction>(), chosen)
        val reach = game.near
        val floor = reach.first { game.isHarmless(game.walk(it)) && layout.tapAt(layout.at(it.squares()), reach, camera.zoom) == Tap.Walk(it) && area.contains(at(it)) }
        map.performTouchInput { click(at(floor)) }
        assertEquals(listOf(FightAction.Walk(game.snapshot.state.you, floor)), chosen)
    }

    /** Done when, W-104: a quick thumb doesn't choose by accident. */
    @Test
    fun `a tap in the first half second after something stopped you does nothing`() {
        val (before, after) = firstStep("a-tap-in-the-first-half-second-after-something-stopped-you-does-nothing") { _, after -> after.isStopped && after.view.fighting && after.view.guard?.choice != null }
        var game by mutableStateOf(before)
        var taps = 0
        show { Raid(game, onChoose = { taps++ }) }
        swap { game = after }
        compose.mainClock.advanceTimeBy(after.motion!!.busy + 400L)
        button("Guard").performTouchInput { click() }
        compose.mainClock.advanceTimeBy(50)
        assertEquals(0, taps)
        compose.mainClock.advanceTimeBy(300)
        button("Guard").performTouchInput { click() }
        compose.mainClock.advanceTimeBy(50)
        assertEquals(1, taps)
    }

    /** Done when, W-121: five buttons that never change their places, and what they are called doesn't either. */
    @Test
    fun `the five buttons always have the same place`() {
        val moments = (1L..many(deep = 25, everyday = 6)).flatMap { seed -> play(seed).toList().filterIndexed { index, _ -> index % 9 == 0 } }.filter { it.view.status == RaidStatus.ACTIVE && it.view.startPick(null).let { pick -> pick == Pick.Here || pick is Pick.Dead } }
        for ((isFight, some) in moments.groupBy { it.view.fighting }) for ((_, same) in some.groupBy { it.view.orders.isEmpty() }) {
            var game by mutableStateOf(same.first())
            show { Raid(game) }
            val places = same.map {
                compose.runOnUiThread { game = it.still() }
                val names = it.row(Pick.Here).map { deed -> deed.name }
                if (isFight) assertEquals(listOf("Strike", "Shove", "Guard", "Tactics"), names - names[2]) else assertEquals("Lie low" to "Tactics", names[1] to names[3])
                compose.onAllNodes(hasTestTag("big")).fetchSemanticsNodes().map { node -> node.boundsInRoot }
            }
            assertEquals(5, places.first().size)
            assertEquals(1, places.distinct().size)
        }
    }

    @Test
    fun `no text is cut off, also in large letters`() {
        val moments = (1L..many(deep = 25, everyday = 6)).flatMap { seed -> play(seed).toList().filterIndexed { index, _ -> index % 9 == 4 } }.filter { it.view.status == RaidStatus.ACTIVE }
        for (scale in listOf(1f, 1.3f)) {
            val cut = mutableSetOf<String>()
            var game by mutableStateOf(moments.first())
            show {
                CompositionLocalProvider(LocalReader provides { text, isCut -> if (isCut) cut += text }, LocalDensity provides Density(LocalDensity.current.density, scale)) { Raid(game) }
            }
            for (moment in moments) {
                compose.runOnUiThread { game = moment.still() }
                compose.waitForIdle()
                for (subject in moment.view.subjects) choose(subject)
            }
            compose.waitForIdle()
            assertEquals("At $scale", emptySet<String>(), cut)
        }
    }

    @Test
    fun boarded() {
        val game = firstMoment("boarded") { game -> game.view.plan.enemies.isEmpty() && game.view.ways.any { it.offer!!.deeds.any { deed -> deed.choice?.action is IndoorAction.TakeDownBoards } } }
        picture("boarded", before = { choose(game.view.ways.first { it.offer!!.deeds.any { deed -> deed.choice?.action is IndoorAction.TakeDownBoards } }) }) { Raid(game) }
    }

    @Test
    fun lockedDoor() {
        fun Subject.isLocked() = offer!!.deeds.any { it.choice?.action is IndoorAction.Unlock || it.choice?.action is IndoorAction.Force }
        val game = firstMoment("lockedDoor") { it.view.status == RaidStatus.ACTIVE && !it.view.fighting && it.view.ways.any { way -> way.isLocked() } }
        picture("locked-door", before = { choose(game.view.ways.first { it.isLocked() }) }) { Raid(game) }
    }

    /** The building is loud, so waiting pays. */
    @Test
    fun lieLow() {
        val game = firstMoment("lieLow") { !it.view.fighting && it.view.noise.value in 20..60 && it.view.plan.rooms.size >= 4 && it.view.offerFor(Pick.Here)?.deeds.orEmpty().any { deed -> deed.name == "Lie low" && deed.choice != null } }
        picture("lie-low", before = { choose(game.view.subjects.first { it.pick == Pick.Here }) }) { Raid(game) }
    }

    /** The clock is red, and says what the hour takes. */
    @Test
    fun hour() {
        val game = firstMoment("hour") { !it.view.fighting && it.view.plan.waiting == null && it.view.hour.left == 2 && it.view.plan.rooms.size >= 4 && it.view.plan.enemies.isEmpty() }
        picture("hour") { Raid(game) }
    }

    @Test
    fun wayOutInAFight() {
        fun Subject.isWay() = pick is Pick.Way && offer!!.deeds.count { it.choice != null } >= 3
        val game = firstMoment("wayOutInAFight") { it.view.fighting && it.view.subjects.any { way -> way.isWay() } }
        picture("way-out-in-a-fight", before = { choose(game.view.subjects.first { it.isWay() }) }) { Raid(game) }
    }

    /** Somebody from every side, every kind of the dead, and everything that can be worn and held. */
    @Test
    fun people() = picture("people") {
        val gallery = remember { Gallery() }
        Canvas(Modifier.fillMaxSize().background(rgb(0xB9A880))) {
            val high = 74 * density
            fun draw(row: Int, column: Int, figure: Figure, angle: Float = PI.toFloat() / 2, step: Int = 0, busy: Boolean = false, lies: Float = 0f) =
                person(gallery, figure, Offset(31f + column * 51, 118f + row * 84) * density, high, angle, step, busy, lies)
            repeat(8) { draw(0, it, Figure(Features.of(3), pack = true), it * PI.toFloat() / 4, step = it % 3 - 1) }
            Kind.entries.forEachIndexed { row, kind ->
                for (column in 0..6) draw(row + 1, column, Figure(Features.of(row * 9L + column), kind, column), column * PI.toFloat() / 4, step = column % 3 - 1)
                draw(row + 1, 7, Figure(Features.of(row * 9L), kind, 1), lies = 1f)
            }
            Tool.entries.forEachIndexed { index, tool -> draw(8, index, Figure(Features.of(index + 20L), holds = tool), busy = index % 2 == 0) }
            Wear.entries.forEachIndexed { index, wear -> draw(9, index, Figure(Features.of(index + 30L), wears = setOf(wear))) }
        }
    }

    /** Done when, W-114: every name with its face, those at home first. */
    @Test
    fun faces() = picture("faces") {
        val text = rememberTextMeasurer()
        Canvas(Modifier.fillMaxSize().background(rgb(0x2A2C33))) {
            content.rules.run { home.names + meetings.names }.forEachIndexed { index, (name, looks) ->
                val corner = Offset(12f + index % 7 * 61, 60f + index / 7 * 98) * density
                translate(corner.x, corner.y) { portrait(Figure(Features.of(name, looks)), side = 54 * density) }
                drawText(text.measure(name, TextStyle(Color.White, 12.sp)), topLeft = corner + Offset(2f, 72f) * density)
            }
        }
    }

    @Test
    fun pack() {
        val game = firstMoment("pack") { it.view.status == RaidStatus.ACTIVE && !it.view.fighting && it.view.packItems.size >= 5 }
        picture("pack", before = ::openPack) { Raid(game) }
    }

    @Test
    fun armor() {
        val game = firstMoment("armor") { game -> game.view.status == RaidStatus.ACTIVE && game.view.packItems.any { item -> item.offer!!.deeds.any { it.choice?.action is IndoorAction.TakeOff } } }
        picture("armor", before = {
            openPack()
            val armor = game.view.packItems.first { item -> item.offer!!.deeds.any { it.choice?.action is IndoorAction.TakeOff } }
            chip(armor.title).performClick()
        }) { Raid(game) }
    }

    @Test
    fun packFull() {
        // Someone who drops things at random never fills the pack.
        val game = firstMoment("packFull", drops = false) { !it.view.fighting && it.view.floorItems.any { item -> item.blocked != null } }
        picture("pack-full", before = {
            openPack()
            // The same thing may be in the pack too, and the floor is below it.
            compose.onAllNodes(hasContentDescription(game.view.floorItems.first().title, substring = true) and isSelectable()).onLast().performScrollTo().performClick()
        }) { Raid(game) }
    }

    @Test
    fun build() {
        val game = firstMoment("build") { it.view.plans.any { plan -> plan.missing == null } && it.view.plans.any { plan -> plan.missing != null } }
        picture("build", before = { openPack(); compose.onNode(hasText("Build") and isSelectable()).performClick() }) { Raid(game) }
    }

    @Test
    fun `the pack stays open while it is sorted out, and closes for anything else`() {
        fun Subject.canBeWorn() = offer!!.left?.choice?.action is IndoorAction.Wear
        val start = firstMoment("the-pack-stays-open-while-it-is-sorted-out-and-closes-for-anything-else") { it.view.status == RaidStatus.ACTIVE && !it.view.fighting && it.view.packItems.size >= 2 && it.view.plan.enemies.isEmpty() && it.view.hour.left > 5 && it.view.floorItems.isEmpty() && it.view.packItems.any { item -> item.canBeWorn() } && it.view.packItems.all { item -> item.tag == null && item.count == 1 && item.offer!!.right!!.choice != null } }
        var game by mutableStateOf(start)
        show { RaidScreen(game, onGoIn = {}, onChoose = { game = game.after(it.action) }, onGoHome = {}, onOpenJournal = {}, onOpenMore = {}) }
        openPack()
        press("Drop")
        assertTrue(game.view.floorItems.isNotEmpty())
        compose.onNodeWithText("Your pack").assertExists()
        chip(game.view.floorItems.first().title).performClick()
        press("Take")
        compose.onNodeWithText("Your pack").assertExists()
        chip(game.view.packItems.first { item -> item.canBeWorn() }.title).performClick()
        press("Wear")
        compose.onNodeWithText("Your pack").assertDoesNotExist()
    }

    /** Out of the building, with the way home to go. */
    @Test
    fun out() {
        val game = firstMoment("out") { it.isOut && it.view.packItems.size >= 4 }
        picture("out") { Raid(game) }
    }

    /** Nothing left: hearts on the buttons, red bolts, and a dot on the pack with food in it. */
    @Test
    fun hungry() {
        val game = firstMoment("hungry") { it.view.status == RaidStatus.ACTIVE && it.view.energy.value == 0 && it.view.health.value > 2 && it.view.hasFood && it.view.plan.enemies.isEmpty() }
        picture("hungry") { Raid(game) }
        compose.onNodeWithContentDescription("Time to eat", substring = true, useUnmergedTree = true).assertExists()
    }

    /** The prize is in this room, and the big button opens it. */
    @Test
    fun prize() {
        val game = firstMoment("prize") { it.view.plan.waiting == null && it.view.offerFor(Pick.Prize)?.left?.choice != null && !it.view.fighting && it.view.plan.rooms.size >= 4 && it.view.hour.left > 5 }
        picture("prize") { Raid(game) }
    }

    /** The first time each new kind shows, with its line of advice. */
    @Test
    fun newKinds() {
        for (kind in listOf(EnemyKind.SCREAMER, EnemyKind.RIOT_DEAD, EnemyKind.BLOATER, EnemyKind.CRAWLER)) {
            val line = content.rules.fight.about(kind)!!
            val game = firstMoment("newKinds-$kind") { game -> line in game.news && game.view.fighting && game.view.plan.enemies.any { it.kind == kind } }
            picture(kind.name.lowercase().replace('_', '-')) { Raid(game) }
        }
    }

    /** What kind of building it is, whatever it is called in the town. */
    private val RaidGame.kind get() = content.buildings.getValue(state.raid.building.type).name

    /** What only one kind of building has, with its chip chosen. Runs with a loaded gun in hand next to the gas are too rare to look for. */
    @Test
    fun features() {
        for ((building, name) in listOf("Church" to "bell", "Police station" to "lever", "Pharmacy" to "alarm", "Hardware store" to "workbench", "Diner" to "gas")) {
            val game = firstMoment("features-$name") { game ->
                game.kind == building && game.view.plan.rooms.size >= 3 && game.view.subjects.any { it.pick == Pick.Feature && (it.offer!!.left!!.choice != null || name == "gas") }
            }
            val feature = game.view.subjects.first { it.pick == Pick.Feature }
            picture(name, before = { choose(feature) }) { Raid(game) }
        }
    }

    /** What only two of the new kinds have to use, W-130. */
    @Test
    fun downtown() {
        for ((building, name) in listOf("freight_hall" to "crane", "barn" to "hayloft")) {
            val game = momentIn(BuildingTypeId("building.$building"), "downtown-$name") { game ->
                !game.view.fighting && game.view.plan.waiting == null && game.view.plan.rooms.size >= (if (name == "crane") 2 else 1) && game.view.subjects.any { it.pick == Pick.Feature && it.offer!!.left!!.choice != null }
            }
            val feature = game.view.subjects.first { it.pick == Pick.Feature }
            picture(name, before = { choose(feature) }) { Raid(game) }
        }
        val below = momentIn(BuildingTypeId("building.barn"), "downtown-ladder") { game -> !game.view.fighting && !game.view.plan.below && game.view.plan.rooms.first { it.here }.type.value == "room.stalls" }
        assertTrue(below.view.subjects.any { it.title == "Hayloft" && it.detail == "Ladder" })
        picture("ladder") { Raid(below) }
    }

    @Test
    fun cellar() {
        val down = firstMoment("cellar") { game -> game.view.plan.below && !game.view.fighting && game.view.plan.enemies.isEmpty() }
        picture("cellar") { Raid(down) }
        fun RaidGame.down() = view.plan.ways.firstOrNull { it.hatch }?.let { hatch -> view.ways.firstOrNull { it.pick == Pick.Way(hatch.id) } }
        val hatch = firstMoment("cellar-2") { game -> game.down() != null && !game.view.plan.below && game.view.plan.enemies.isEmpty() && game.view.plan.rooms.first { it.here }.area.run { width >= 3 && height >= 3 } }
        val way = hatch.down()!!
        picture("hatch", before = { choose(way) }) { Raid(hatch) }
    }

    @Test
    fun ward() {
        val game = firstMoment("ward") { game -> game.kind == "Clinic" && game.view.plan.waiting == null && game.view.plan.enemies.count { it.mood == Mood.ASLEEP } >= 3 && !game.view.fighting }
        picture("ward") { Raid(game) }
    }

    @Test
    fun death() {
        val game = firstMoment("death") { it.summary != null && it.view.status == RaidStatus.DIED }
        picture("death") { Raid(game) }
    }

    /** Done when, W-84. */
    @Test
    fun fall() {
        picture("fall") { Raid(fallen.still()) }
        compose.onNodeWithContentDescription("You, on the floor").assertExists()
    }

    private val fallen by lazy { firstMoment("fallen") { it.fall?.lost.orEmpty().size >= 4 } }

    /** Somebody who still stands brings you home, and your pack with you. */
    @Test
    fun carriedHome() {
        val game = firstMoment("carriedHome") { it.fall != null && it.state.raid.broughtBy != null }
        picture("carried-home") { Raid(game.still()) }
        assertEquals(emptyList<Carried>(), game.fall!!.lost)
        compose.onNodeWithContentDescription("You, carried home").assertExists()
    }

    /** The next fall is the end, and it says so beside the health. */
    @Test
    fun wounded() {
        val game = fallen.goesHome(content).out(content).goIn()
        picture("wounded") { Raid(game) }
        assertTrue(isSeen("Wounded: a fall kills"))
    }

    /** Back at the place where it lies, in the room that they came in through. */
    private fun backFor(died: Boolean): RaidGame {
        val home = fallen.goesHome(content)
        val left = home.state.home.left.single { it.place == fallen.state.raid.building.id }
        val pack = left.packs.maxBy { it.pack.size }.run { if (died) copy(name = "Jonas", died = true, features = null) else this }
        val game = checkNotNull(home.goOut(TownAction.GoOut(left.place)))
        // Nobody else is in the way.
        val inside = game.state.raid.let { it.copy(crowd = it.crowd!!.copy(dead = emptyList())) }
        val state = game.state.copy(raid = inside)
        val at = engine.reach(state, state.you).let { reach -> engine.ways(state, state.you).run { places.filter { lengthTo(it)!! in 3..reach }.maxWith(compareBy({ lengthTo(it) }, { it.x }, { -it.y })) } }
        val here = inside.copy(packs = listOf(pack.copy(room = inside.room, at = at)))
        return RaidGame.at(checkNotNull(game.door).run { copy(snapshot = snapshot.copy(state = snapshot.state.copy(raid = here))) }, content).goIn()
    }

    /** Done when, W-84: the pack lies there with everything in it, until somebody takes it. */
    @Test
    fun lostPack() {
        var game by mutableStateOf(backFor(died = false))
        val lost = game.state.raid.packs.single()
        picture("lost-pack") { Raid(game, onChoose = { game = game.after(it.action) }) }
        // It is chosen already, because there is nothing that matters more.
        compose.mainClock.advanceTimeBy(1_000)
        tap("Take it")
        compose.waitForIdle()
        assertTrue(game.state.survivor.pack.map { it.item }.containsAll(lost.pack.map { it.item }))
        assertEquals(null, game.view.subjects.firstOrNull { it.pick is Pick.Lost })
    }

    @Test
    fun body() {
        val game = backFor(died = true)
        picture("lost-body", before = { choose(game.view.subjects.first { it.pick == Pick.Lost(0) }) }) { Raid(game) }
        assertTrue(isSeen("Jonas’s pack"))
    }

    @Test
    fun runOver() {
        val game = firstMoment("runOver") { it.summary != null && it.view.day >= 4 }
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
            val action = game.view.choices().ifEmpty { return@mapNotNull null }.let { it[dice.nextInt(it.size)].action }
            game = game.after(action)
            before.scene().options[action]?.let { Told("2026-01-0${if (index < 8) 3 else 4}T20:${30 + index}:00", if (index < 8) 1 else 2, it.name, it.odds, game.news) }
        }
        picture("journal") { JournalScreen(moves.asReversed(), runs.take(4), onShare = {}, onClose = {}) }
    }

    private val aRun = Unfinished(4, "Police station")

    @Test
    fun title() = picture("title") { TitleScreen(aRun, best = 4, {}, {}, {}, {}) }

    /** Done when, W-127: each kind of building is dirty in its own way, and you can be found in it at a glance. */
    @Test
    fun insides() {
        for (type in content.buildings.keys) {
            val name = type.value.removePrefix("building.").replace('_', '-')
            // The room that says at a glance where you are.
            val own = mapOf("offices" to "open_office", "bank" to "vault", "hotel" to "corridor", "department-store" to "sales_floor", "freight-hall" to "freight_floor", "barn" to "barn_floor")[name]
            val game = momentIn(type, "insides-$name") { it.view.status == RaidStatus.ACTIVE && !it.view.fighting && it.view.plan.enemies.isEmpty() && it.view.plan.waiting == null && it.view.plan.rooms.size >= 4 && it.view.plan.rooms.first { room -> room.here }.run { if (own == null) area.width * area.height >= 12 && furniture.size >= 2 else this.type.value == "room.$own" && area.width * area.height >= 9 } }
            picture("inside-$name") { Raid(game.still()) }
            assertEquals(type.value, game.view.plan.building)
        }
        assertEquals(content.buildings.size, content.buildings.keys.map { Ruin.of(it.value) }.distinct().size)
    }

    /** All of them, at every hour. */
    @Test
    fun fronts() = Daylight.entries.forEach { light -> picture("fronts-${light.name.lowercase()}") { Fronts(light) } }

    @Composable
    private fun Fronts(light: Daylight) {
        FlowRow(Modifier.fillMaxSize().background(Look.night), maxItemsInEachRow = 3) {
            content.buildings.values.forEach { FrontOf(it.id, it.threats.max, light, Modifier.weight(1f).height(165.dp).padding(3.dp)) }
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
        val moments = (1L..many(deep = 60, everyday = 20)).flatMap { seed -> play(seed).filter { it.isBetween || it.summary != null }.take(6) }
        assertTrue(moments.any { it.isOut } && moments.any { it.fall != null } && moments.any { it.summary != null })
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
    fun more() = picture("more") { MoreScreen(File("src/main/assets/licenses/sounds.txt").readLines(), sound = true, onSound = {}, HomeGame.start(content, 1).falls, onFalls = {}, onClose = {}) }

    @Test
    fun `the map looks the same and stays in place when only the rest changes`() {
        val (before, after) = firstStep("the-map-looks-the-same-and-stays-in-place-when-only-the-rest-changes") { before, after ->
            before.view.plan == after.view.plan && before.view.people == after.view.people && before.traces == after.traces && !before.view.fighting && before.view.noise != after.view.noise && before.view.packItems != after.view.packItems
        }
        val maps = listOf(before, after).map { game ->
            show { Raid(game.still()) }
            val map = compose.onNodeWithContentDescription("Floor plan", substring = true)
            // Without the status on top of it and the news.
            val dp = compose.density.density
            val top = ((STATUS_BAR + 82) * dp).toInt() + 2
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
        // It only gets shorter for the orders.
        assertEquals(1, places.drop(1).distinct().size)
        show { Raid(together) }
        val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
        for (map in places.drop(1) + compose.onNodeWithContentDescription("Floor plan", substring = true).fetchSemanticsNode().boundsInRoot) {
            val high = (map.height / density - STATUS_BAR - 82) / (screen.height / density)
            assertTrue("$high of the screen", high >= 0.55f)
            assertEquals(screen.width, map.width)
        }
    }

    @Test
    fun `a screen reader still gets the words and the numbers`() {
        val game = firstMoment("a-screen-reader-still-gets-the-words-and-the-numbers") { it.view.warning != null && it.view.plan.alarms.isNotEmpty() && !it.view.fighting && it.view.energy.value > 0 }
        val view = game.view
        show { Raid(game) }
        for (words in listOf(
            "health ${view.health.value} of 10", "energy ${view.energy.value} of 10", "Noise: ${view.noise.value} of 100", view.warning!!,
            "Turn ${view.turn}", "The hour strikes in ${turns(view.hour.left)} and takes 1 energy",
        )) {
            compose.onNodeWithContentDescription(words, substring = true).assertExists()
        }
        choose(view.subjects.first { it.pick == Pick.Here })
        val deed = game.row(Pick.Here).first { it.choice != null }
        button(deed.words).assertExists()
        assertTrue(turns(deed.turns) in deed.words)
    }

    /** A walk into a new room while one of the dead can be seen there. */
    private val walk: Pair<RaidGame, RaidGame> by lazy {
        firstStep("walk") { _, after ->
            after.motion?.opened != null && after.view.plan.enemies.isNotEmpty() && !after.isStopped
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

    /** Done when, W-113: what the noise has drawn. */
    @Test
    fun `one noise`() {
        val heard = firstMoment("one-noise", from = together) { game -> game.view.fighting && game.view.people.size > 1 && game.news.any { "was heard" in it && "is coming" in it } }
        picture("noise-heard") { Raid(heard) }
    }

    /** Done when, W-112 and W-110: a search and a long walk, each at a few moments. */
    @Test
    fun `a search and a walk on the way`() {
        fun film(name: String, shares: List<Float>, wanted: (RaidGame, Motion) -> Boolean) {
            val (before, after) = firstStep(name) { _, after -> after.motion?.let { wanted(after, it) } == true }
            var game by mutableStateOf(before)
            compose.mainClock.autoAdvance = true
            show { Raid(game) }
            swap { game = after }
            var passed = 0
            for ((index, share) in shares.withIndex()) {
                val moment = (after.motion!!.busy * share).toInt()
                compose.mainClock.advanceTimeBy((moment - passed).toLong())
                passed = moment
                check(if (shares.size == 1) name else "$name-${index + 1}", screen())
            }
        }
        film("searching", listOf(0.12f, 0.45f, 0.75f)) { after, motion -> motion.action is IndoorAction.Search && motion.strokes.size == 3 && motion.digs.size >= 5 && motion.loot.size > 1 && !after.view.fighting }
        film("lying-low", listOf(0.5f)) { after, motion -> motion.action is IndoorAction.LieLow && motion.before.others.any { (it.at.squares() - motion.before.you.at.squares()).getDistance() in 0.8f..2f } && !after.isStopped }
        film("walking", listOf(0.2f, 0.5f, 0.8f)) { after, motion -> motion.action is FightAction.Walk && motion.strokes.size == 2 && !after.view.fighting && !after.isStopped }
    }

    /** For looking at. What has to be true of any moment is in MotionTest. */
    @Test
    fun `moments in the middle of a motion`() {
        val folder = System.getProperty("screens.look") ?: return
        fun look(name: String, moments: List<Int>, wanted: (RaidGame, Motion) -> Boolean) {
            val (before, after) = firstStep(name) { _, after -> after.motion?.let { wanted(after, it) } == true }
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
        look("search", listOf(200, 800, 1250, 1750, 2700)) { _, motion -> motion.digs.size == 3 && motion.loot.size > 1 }
        look("bites", listOf(200, 410, 700)) { _, motion -> motion.beats.count { it.event is FightEvent.PersonBitten } == 2 }
        look("strike", listOf(80, 150)) { _, motion -> motion.attacks.singleOrNull()?.lands == true && motion.action is FightAction.Strike && motion.beats.none { (it.event as? FightEvent.DeadHurt)?.dies == true } }
        look("kill", listOf(250, 5_000)) { _, motion -> motion.beats.any { (it.event as? FightEvent.DeadHurt)?.dies == true } }
        look("miss", listOf(170)) { _, motion -> motion.attacks.singleOrNull()?.lands == false && motion.action is FightAction.Strike }
        look("shove", listOf(200, 500)) { _, motion -> motion.action is FightAction.Shove && motion.beats.any { it.event is FightEvent.DeadFell } }
        look("walk-far", listOf(200, 600, 1_000)) { _, motion -> motion.action is FightAction.Walk && motion.strokes.size >= 4 }
        look("move", listOf(150, 350, 600)) { _, motion -> motion.action is FightAction.Special && motion.attacks.first().others.isNotEmpty() }
        look("flying", listOf(180, 350, 600)) { _, motion -> motion.beats.any { it.event is FightEvent.DeadHurt } && motion.beats.any { it.event is FightEvent.DeadPushed } }
        look("throw", listOf(80, 180, 420, 700)) { _, motion -> motion.action is FightAction.ThrowAt && motion.attacks.singleOrNull()?.lands == true }
        look("bottle", listOf(80, 180, 420, 700)) { _, motion -> motion.action is FightAction.ThrowTo }
        look("shut", listOf(80, 160, 400)) { _, motion -> motion.action is IndoorAction.Shut && motion.survivor.isEmpty() }
        look("force", listOf(520, 5_000)) { _, motion -> motion.action is IndoorAction.Force }
        look("pull", listOf(150, 400, 5_000)) { _, motion -> motion.action is IndoorAction.PullOver }
        look("stopped", listOf(300, 5_000)) { after, _ -> after.isStopped && after.view.fighting }
        look("leave", listOf(250, 480, 5_000)) { after, _ -> after.view.plan.fate == Fate.OUT }
        look("die", listOf(800, 1_100, 5_000)) { after, _ -> after.view.plan.fate == Fate.DEAD }
    }

    @Test
    fun `a tap while something moves finishes it and does nothing else`() {
        val (before, after) = walk
        show { Raid(after) }
        val still = screen()
        var game by mutableStateOf(before)
        var taps = 0
        show { RaidScreen(game, onGoIn = {}, onChoose = { taps++ }, onGoHome = {}, onOpenJournal = {}, onOpenMore = {}) }
        swap { game = after }
        compose.mainClock.advanceTimeBy(100)
        // Where there is a button that does something once it has stopped.
        val row = after.row(after.view.startPick(null))
        val across = (row.indexOfFirst { it.choice != null && !it.hold && it.aims == null } + 0.5f) / row.size
        fun tap() = compose.onRoot().performTouchInput { click(Offset(width * across, height - (NAVIGATION_BAR + 10 + if (after.view.orders.isEmpty()) 50 else 100) * compose.density.density)) }
        tap()
        compose.mainClock.advanceTimeBy(64)
        assertEquals(0, taps)
        assertNull(differenceBetween(still, screen()))
        compose.mainClock.advanceTimeBy(1_000)
        tap()
        compose.mainClock.advanceTimeBy(64)
        assertEquals(1, taps)
    }

    /** Somebody hits the survivor. */
    private val hurt: Pair<RaidGame, RaidGame> by lazy {
        firstStep("hurt") { _, after -> after.motion?.beats.orEmpty().any { it.event is FightEvent.PersonBitten && it.event.wounds() > 0 && it.at > 500 } }
    }

    private val vibrator get() = compose.activity.getSystemService(VibratorManager::class.java).defaultVibrator

    @Test
    fun `a hit can be felt when it lands and not before`() {
        val (before, after) = hurt
        var game by mutableStateOf(before)
        show { Raid(game) }
        swap { game = after }
        val lands = after.motion!!.beats.first { it.event is FightEvent.PersonBitten && it.event.wounds() > 0 }.at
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
        compose.mainClock.advanceTimeBy(after.motion.busy + 500L)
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
