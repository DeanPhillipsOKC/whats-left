package dev.whatsleft.app.home

import dev.whatsleft.app.raid.Deed
import dev.whatsleft.app.raid.RaidGame
import dev.whatsleft.app.raid.lineAfter
import dev.whatsleft.app.raid.resume
import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.model.Defense
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.Way
import dev.whatsleft.worldgen.RaidGenerator
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class HomeGameTest {
    private val content = loadContent()
    private val engine = Engine(content, RaidGenerator(content))

    /** A life that is played from the buttons alone, saved and opened again at every turn. [check] sees each moment at home. */
    private fun live(seed: Long, days: Int, check: (HomeGame) -> Unit = {}): Pair<HomeGame, RaidGame?> {
        val dice = RandomStream(seed)
        var home = HomeGame.start(content, seed)
        while (home.view.day <= days) {
            check(home)
            home = assertNotNull(openHome(home.saved(), content))
            val deeds = home.view.deeds.filter { it.choice != null }
            val action = deeds.filter { it.choice!!.action !is GameAction.PutAway || dice.nextInt(4) == 0 }.let { it[dice.nextInt(it.size)] }.choice!!.action
            if (action !is GameAction.GoOut) {
                home = home.after(action)
                continue
            }
            var raid = assertNotNull(home.goOut(action))
            val lines = mutableListOf(raid.lineAfter(null))
            while (!raid.isOut) {
                if (raid.summary != null) return home to raid
                val choices = (raid.view.subjects + raid.view.ways + raid.view.packItems).flatMap { it.choices }
                // Somebody who tries everything, but goes when they can and it hurts.
                val leave = choices.firstOrNull { it.action is GameAction.Leave }?.takeIf { raid.view.health.value < 9 || raid.view.turn % 3 == 0 }
                val next = (leave ?: choices[dice.nextInt(choices.size)]).action
                raid = raid.after(next)
                lines += raid.lineAfter(next)
            }
            home = HomeGame.back(assertNotNull(resume(lines, content)), content)
        }
        return home to null
    }

    /** Done when, W-76: ten days can be played in a row. */
    @Test
    fun `ten days can be played from the buttons, with the home saved and opened again at each of them`() {
        val lives = (1L..300L).map { live(it, days = 10) }
        assertTrue(lives.any { it.second == null && it.first.view.day == 11 })
        assertTrue(lives.any { it.second?.view?.status == RaidStatus.DIED })
    }

    @Test
    fun `everything that is allowed at home has a button, and what is not says why`() {
        for (seed in 1L..150L) live(seed, days = 6) { home ->
            val deeds = home.view.deeds
            // Dropping something at home would only lose it.
            fun hasButton(actions: Collection<GameAction>) = actions.filter { it !is GameAction.Cook }.toSet() to actions.any { it is GameAction.Cook }
            // Every meal is as good, so the stove takes the first.
            assertEquals(hasButton(engine.legalActions(home.state)), hasButton(deeds.mapNotNull { it.choice?.action }))
            assertTrue(deeds.all { it.choice != null || it.line.isNotBlank() })
            assertTrue(home.view.places.all { it.dead.first in 1..it.dead.last })
        }
    }

    @Test
    fun `saving a home and opening it again changes nothing`() {
        for (seed in 1L..100L) live(seed, days = 6) { home ->
            val again = assertNotNull(openHome(home.saved(), content))
            assertEquals(home.state.home, again.state.home)
            assertEquals(home.state.survivor, again.state.survivor)
            assertEquals(home.state.turn to home.tally.copy(lastHitBy = null), again.state.turn to again.tally)
            assertEquals(home.view, again.view)
        }
    }

    /** Done when, W-75. A file is added for each version that is installed, and never changed after that. */
    @Test
    fun `a home saved by each earlier version still opens with everything in it`() {
        val files = File("src/test/resources/homes").listFiles()!!.sortedBy { it.name }
        assertEquals(List(files.size) { "version-${it + 1}.json" }, files.map { it.name })
        for (file in files) {
            val home = assertNotNull(openHome(file.readText(), content), file.name)
            assertEquals(5 to 4, home.view.day to home.view.light.value, file.name)
            assertEquals(7 to 6, home.view.health.value to home.view.energy.value)
            assertEquals(listOf("Kitchen knife", "Bandage", "Jerky"), home.view.pack.items.map { it.title.substringBefore(" (") }, file.name)
            assertEquals(listOf("Canned beans ×3", "Boards"), home.view.pack.others.map { it.title }, file.name)
            assertEquals(1, home.state.survivor.skills.size)
            assertEquals(2, home.state.survivor.prizes)
        }
    }

    @Test
    fun `a home saved before there was noise starts quiet with a whole fence, and a later one keeps all of it`() {
        fun open(version: Int) = assertNotNull(openHome(File("src/test/resources/homes/version-$version.json").readText(), content))
        val rules = content.rules.home
        assertEquals(listOf(0, rules.garden.start), open(1).view.run { listOf(noise.value, garden.value) })
        assertEquals(List(4) { rules.fence.boards }, open(1).view.fence.map { it.value })
        val second = open(2)
        assertEquals(listOf(55, 3), second.view.run { listOf(noise.value, garden.value) })
        assertEquals(listOf(3, 2, 0, 3), second.view.fence.map { it.value })
        assertEquals(HomeLook.Fire.GRILL to listOf(FenceSide.FRONT), second.view.fire to second.view.inYard)
        assertEquals("Learned", second.after(GameAction.Defend(Defense.STRIKE)).view.stations.first { it.spot == Spot.BOOKS }.offer.right!!.line)
    }

    private fun HomeGame.with(noise: Int = 0, things: List<String> = emptyList(), energy: Int = 3) = HomeGame(
        content, state.copy(survivor = state.survivor.copy(energy = energy), home = state.home.copy(noise = noise, things = things.map { ItemTypeId("item.$it") })), tally, emptyList(),
    )

    private fun HomeGame.deeds(spot: Spot) = view.stations.first { it.spot == spot }.offer.let { listOf(it.left!!, it.right!!) }

    /** Done when, W-77. */
    @Test
    fun `quiet work is on the left and says so, loud work is on the right with its noise, and a hot plate is silent`() {
        val home = HomeGame.start(content, 1).with()
        val (tend, pump) = home.deeds(Spot.GARDEN)
        assertEquals(Triple(2, 0, true) to Triple(1, 20, false), Triple(tend.hours, tend.noise, tend.quiet) to Triple(pump.hours, pump.noise, pump.quiet))
        assertContains(pump.words, "20 noise")
        val cooking = listOf(emptyList(), listOf("propane_grill"), listOf("propane_grill", "hot_plate")).map { home.with(things = it).deeds(Spot.STOVE)[1] }
        assertEquals(listOf(25 to false, 8 to false, 0 to true), cooking.map { it.noise to it.quiet })
    }

    /** Done when, W-77. */
    @Test
    fun `the bar says who will come before the player goes to bed`() {
        val home = HomeGame.start(content, 1)
        for (noise in 0..100) {
            val evening = home.with(noise)
            val come = if (noise < 40) 0 else if (noise < 75) 2 else 4
            assertEquals(come, evening.view.visitors.size)
            assertEquals(if (come == 0) "nobody hears you" else "$come come tonight", evening.view.tonight)
            val morning = evening.after(GameAction.Sleep)
            assertContains(morning.news.single(), if (come == 0) "Nobody came" else "$come came")
        }
        assertContains(home.with(noise = 30).after(GameAction.Tend(Way.LOUD)).news, "Something has turned this way.")
    }

    /** Done when, W-78. */
    @Test
    fun `the price, the hours and the noise are on every button for building, and all of it is said aloud`() {
        fun check(home: HomeGame, deed: Deed, hours: Int, noise: Int, scrap: Int) {
            assertEquals(listOf(hours, noise, scrap), listOf(deed.hours, deed.noise, deed.scrap), deed.name)
            assertEquals(noise == 0, deed.quiet)
            assertContains(deed.words, "takes $scrap scrap")
            assertEquals(home.view.scrap >= scrap, deed.choice != null)
            if (home.view.scrap < scrap) assertEquals("Not enough scrap", deed.line)
        }
        val home = HomeGame.start(content, 1)
        assertEquals(2, home.view.scrap)
        home.deeds(Spot.BENCH).let { (slow, fast) -> check(home, slow, 4, 0, 3); check(home, fast, 2, 30, 3) }
        home.deeds(Spot.FENCE).let { (slow, fast) -> check(home, slow, 3, 0, 1); check(home, fast, 1, 30, 1) }
        val drill = home.with(things = listOf("hand_drill"))
        drill.deeds(Spot.FENCE).let { (slow, _) -> check(drill, slow, 1, 0, 1); assertEquals("Use the drill", slow.name) }
        val built = home.with(things = listOf("workbench"))
        built.deeds(Spot.BENCH).let { (slow, fast) -> check(built, slow, 4, 0, 1); check(built, fast, 1, 35, 1) }
        built.view.plans.last().offer.let { check(built, it.left!!, 4, 0, 3); check(built, it.right!!, 1, 35, 3) }
        assertEquals(emptyList(), home.view.plans)
    }

    @Test
    fun `work at the bench is still there after the app was closed`() {
        var home = HomeGame.start(content, 1).with(things = listOf("workbench"))
        home = home.after(GameAction.Improve(ItemTypeId("item.kitchen_knife"), Way.LOUD)).after(GameAction.Improve(ItemTypeId("item.kitchen_knife"), Way.LOUD))
        val again = openHome(home.saved(), content)!!
        assertEquals(mapOf(ItemTypeId("item.kitchen_knife") to 2), again.state.survivor.honed)
        assertEquals(true to 0, again.view.hasBench to again.view.scrap)
    }

    @Test
    fun `what the game no longer knows is left out of a saved home, and everything else stays`() {
        val home = HomeGame.start(content, 3)
        val text = home.saved()
        val gone = openHome(text.replace("item.bandage", "item.gone").replace("\"day\":1", "\"day\":4,\"later\":[1]").replace("\"health\":10", "\"health\":99"), content)!!
        assertEquals(home.view.pack.others.size - 1, gone.view.pack.others.size)
        assertEquals(4 to 10, gone.view.day to gone.view.health.value)
        assertEquals(1, openHome("{\"seed\":3}", content)!!.view.day)
        for (damaged in listOf("", "{}", "no home", text.dropLast(5))) assertNull(openHome(damaged, content))
    }

    @Test
    fun `eating at home takes from the stash first, and every item can be put away and taken along`() {
        var home = HomeGame.start(content, 1)
        val beans = home.view.pack.others.first { ItemTag.FOOD in content.items.getValue(it.item!!).tags }.item!!
        // Nobody is hungry on the first morning.
        assertEquals("Not hungry", home.view.stations.first { it.spot == Spot.STOVE }.offer.left!!.line)
        for (item in home.view.pack.others.map { it.item!! }) home = home.after(GameAction.TakeAlong(item))
        assertTrue(home.view.pack.items.size >= 4)
        while (home.view.pack.items.isNotEmpty()) home = home.after(home.view.pack.items.first().offer!!.right!!.choice!!.action)
        home = home.after(GameAction.Sleep).after(GameAction.Sleep)
        assertEquals(3 to 6, home.view.day to home.view.energy.value)
        val fed = home.after(home.view.stations.first { it.spot == Spot.STOVE }.offer.left!!.choice!!.action)
        assertEquals(9, fed.view.energy.value)
        assertEquals(1, fed.state.home.stash.first { it.item == beans }.count)
    }

    @Test
    fun `an old button does nothing, and nobody goes out in the dark`() {
        val home = HomeGame.start(content, 1)
        val out = home.view.places.first().go.choice!!.action as GameAction.GoOut
        assertSame(home, home.after(GameAction.PutAway(home.view.pack.others.first().item!!)))
        val late = HomeGame(content, home.state.copy(home = home.state.home.copy(hour = 10)), home.tally, emptyList())
        assertNull(late.goOut(out))
        assertEquals(emptyList(), late.view.places)
        assertContains(late.view.stations.first { it.spot == Spot.GATE }.offer.line, "Too dark")
    }

    @Test
    fun `there is a way through the doors between any two things at home`() {
        for (from in Spot.entries) for (to in Spot.entries) assertEquals(to.stand, pathTo(from.stand, to.stand).last())
    }
}
