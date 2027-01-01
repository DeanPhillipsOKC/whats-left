package dev.whatsleft.app.home

import dev.whatsleft.app.raid.Deed
import dev.whatsleft.app.raid.HomeEnd
import dev.whatsleft.app.raid.RaidGame
import dev.whatsleft.app.raid.choices
import dev.whatsleft.app.raid.goesHome
import dev.whatsleft.app.raid.isBetween
import dev.whatsleft.app.raid.lineAfter
import dev.whatsleft.app.raid.resume
import dev.whatsleft.app.raid.tap
import dev.whatsleft.app.who.canBeDrawn
import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.gear.GearAction
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.town.TownAction
import dev.whatsleft.model.BackgroundId
import dev.whatsleft.model.BuildingId
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.JobId
import dev.whatsleft.model.Life
import dev.whatsleft.model.MoveId
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.SkillId
import dev.whatsleft.model.SurvivorId
import dev.whatsleft.model.Task
import dev.whatsleft.model.withPerson
import dev.whatsleft.testing.many
import dev.whatsleft.worldgen.RaidGenerator
import java.io.File
import java.util.stream.LongStream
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
            if (home.summary != null) {
                val next = home.after(HomeAction.MoveIn)
                if (next === home) return home to null
                home = next
                continue
            }
            val deeds = home.view.deeds.filter { it.choice != null }
            val action = (if (home.state.isOutside && dice.nextInt(2) == 0) deeds.filter { it.choice!!.action is TownAction.GoHome } else deeds).filter { it.choice!!.action !is GearAction.PutAway || dice.nextInt(4) == 0 }.let { it[dice.nextInt(it.size)] }.choice!!.action
            if (action !is TownAction.GoOut) {
                home = home.after(action)
                continue
            }
            var raid = assertNotNull(home.goOut(action))
            val lines = mutableListOf(raid.lineAfter(null))
            while (!raid.isBetween && raid.summary == null) {
                // Somebody who tries everything, but goes when they can and it hurts.
                val leave = raid.view.choices().firstOrNull { it.action is IndoorAction.Leave }?.takeIf { seed % 4 != 0L && (raid.view.health.value < 9 || raid.view.turn % 3 == 0) }
                val next = leave?.action ?: checkNotNull(raid.tap(dice, leaves = seed % 4 != 0L))
                raid = raid.after(next)
                lines += raid.lineAfter(next)
            }
            val again = assertNotNull(resume(lines, content))
            home = if (raid.summary == null || again.morning != null) again.goesHome(content) else return home to raid
        }
        return home to null
    }

    /** Done when, W-76, and W-80: ten days can be played in a row. */
    @Test
    fun `ten days can be played from the buttons, with the home saved and opened again at each of them`() {
        val lives = LongStream.rangeClosed(1, many(deep = 300, everyday = 20)).parallel().mapToObj { live(it, days = 10) }.toList()
        assertTrue(lives.any { it.first.view.day == 11 })
        assertTrue(lives.any { it.second?.view?.status == RaidStatus.DIED })
        // Some homes go through several people, and some are lost.
        assertTrue(lives.any { it.first.state.home.former.size >= 2 })
        assertTrue(lives.any { (home, raid) -> (raid?.summary ?: home.summary)?.home != null })
    }

    @Test
    fun `everything that is allowed at home has a button, and what is not says why`() {
        LongStream.rangeClosed(1, many(deep = 150, everyday = 8)).parallel().forEach { seed -> live(seed, days = 8) { home ->
            if (home.summary != null) return@live
            val deeds = home.view.deeds
            // Dropping something at home would only lose it.
            fun hasButton(actions: Collection<GameAction>) = actions.partition { (it as? HomeAction.Work)?.job == JobId("job.cook") }.let { (meals, others) -> others.toSet() to meals.isNotEmpty() }
            // Every meal is as good, so the stove takes the first.
            assertEquals(hasButton(engine.legalActions(home.state)), hasButton(deeds.mapNotNull { it.choice?.action }))
            assertTrue(deeds.all { it.choice != null || it.line.isNotBlank() })
        } }
    }

    @Test
    fun `saving a home and opening it again changes nothing`() {
        LongStream.rangeClosed(1, many(deep = 100, everyday = 6)).parallel().forEach { seed -> live(seed, days = 8) { home ->
            val again = assertNotNull(openHome(home.saved(), content))
            assertEquals(home.state.home, again.state.home)
            assertEquals(home.state.survivor, again.state.survivor)
            assertEquals(home.state.turn to home.tally.copy(lastHitBy = null), again.state.turn to again.tally)
            assertEquals(home.view, again.view)
        } }
    }

    @Test
    fun `everybody who lives here is saved, and you are still you`() {
        val alone = HomeGame.start(content, 1)
        val jonas = alone.state.survivor.copy(id = SurvivorId(2), name = "Jonas", health = 4, skills = listOf(SkillId("skill.tough")), movedIn = 3, task = Task(JobId("job.improve_quiet"), ItemTypeId("item.crowbar")))
        val home = HomeGame(content, alone.state.copy(people = alone.state.people.withPerson(jonas), you = jonas.id), alone.tally, emptyList())
        val again = assertNotNull(openHome(home.saved(), content)).state
        assertEquals(home.state.people to home.state.you, again.people to again.you)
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
            // In version 8 there was a pack in a building. It came home, because that building isn't in the town.
            assertEquals(if (file.name == "version-8.json") listOf("Canned beans ×5", "Boards", "Baseball bat") else listOf("Canned beans ×3", "Boards"), home.view.pack.others.map { it.title.substringBefore(" (") }, file.name)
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
        assertEquals(HomeLook.Fire.GRILL, second.view.fire)
        assertEquals("Learned", second.view.stations.first { it.spot == Spot.BOOKS }.offer.right!!.line)
    }

    @Test
    fun `a later home keeps who lived there, and how loud the day was`() {
        for (version in 3..5) {
            val home = assertNotNull(openHome(File("src/test/resources/homes/version-$version.json").readText(), content)).state
            assertEquals(listOf(Life("Jonas", 2)) to 3, home.home.former to home.survivor.movedIn)
            assertEquals(if (version == 3) 0 else 1, home.home.loudRaids)
        }
    }

    @Test
    fun `everybody in a home with others is still there, and it is written down as it was`() {
        val text = File("src/test/resources/homes/version-5.json").readText()
        val home = assertNotNull(openHome(text, content))
        assertEquals(listOf("Mara" to null, "Lin" to Task(JobId("job.tend"))), home.state.people.values.map { it.name to it.task })
        // It is from before there were techniques, so whatever is in hand is known.
        assertEquals(listOf(listOf(MoveId("move.throw_knife")), listOf(MoveId("move.hook_leg"))), home.state.people.values.map { it.techniques })
        // When this fails, the format has changed: add a file for the new one, and leave this one as it is.
        val newest = File("src/test/resources/homes/version-9.json").readText()
        assertEquals(newest.trim(), assertNotNull(openHome(newest, content)).saved())
        assertNull(openHome(newest.replaceFirst("\"version\":9", "\"version\":10"), content))
    }

    /** Done when, W-88. */
    @Test
    fun `whoever lives in an old home keeps their name and looks, and says once what they were`() {
        for (version in 1..6) {
            val old = assertNotNull(openHome(File("src/test/resources/homes/version-$version.json").readText(), content))
            assertEquals(4, old.view.pasts.size)
            assertEquals("Woman", old.view.person.who)
            val after = old.after(HomeAction.Settle(BackgroundId("background.nurse")))
            assertEquals(old.view.person.name to old.view.figure.features, after.view.person.name to after.view.figure.features)
            assertEquals("Woman, was a nurse" to emptyList(), after.view.person.who to after.view.pasts)
            assertEquals(after.view.person, assertNotNull(openHome(after.saved(), content)).view.person)
        }
        val newest = assertNotNull(openHome(File("src/test/resources/homes/version-7.json").readText(), content))
        assertEquals(emptyList(), newest.view.pasts)
        assertEquals(newest.state.survivor.features, newest.view.figure.features)
        assertEquals("3, and 2 prizes out of them" to "11 of the dead", newest.view.person.facts.toMap().run { get("Buildings") to get("Put down") })
        // A part that this game can't draw is no reason to lose anybody.
        val strange = newest.state.survivor.run { copy(features = features!!.copy(hair = 99)) }
        assertTrue(HomeGame(content, newest.state.copy(people = newest.state.people.withPerson(strange)), newest.tally, emptyList()).view.figure.features.canBeDrawn)
    }

    /** Done when, W-84. */
    @Test
    fun `a home from before falls has nobody wounded, and a new one keeps the wound and the pack`() {
        val old = assertNotNull(openHome(File("src/test/resources/homes/version-7.json").readText(), content))
        assertEquals(listOf(0, 0, 0), old.state.survivor.run { listOf(falls, wounds, healsIn) })
        assertEquals(null to emptyList(), old.state.home.falls to old.state.home.left)
        assertNull(old.view.wounded)
        val now = assertNotNull(openHome(File("src/test/resources/homes/version-8.json").readText(), content))
        assertNotNull(now.view.wounded)
        // There was no town then, and the number of a place stood for something else. So the pack is at home.
        assertEquals(emptyList(), now.state.home.left)
        assertTrue(now.state.home.stash.map { it.item }.containsAll(listOf("baseball_bat", "canned_beans").map { ItemTypeId("item.$it") }), "${now.state.home.stash}")
    }

    /** Done when, W-86. */
    @Test
    fun `a home keeps what is known of the town, also for somebody who stands in front of a building`() {
        val home = assertNotNull(openHome(File("src/test/resources/homes/version-9.json").readText(), content))
        assertEquals("Your pack", home.view.town.place(BuildingId(5)).left)
        assertEquals(listOf(0, 12), listOf(5, 3).map { home.view.town.place(BuildingId(it)).emptyFor })
        val out = assertNotNull(HomeGame.start(content, 2).goOut(TownAction.GoOut(BuildingId(11)))).goIn()
        val outside = HomeGame.back(out.after(out.view.choices().first { it.action is IndoorAction.Leave }.action), content)
        val again = assertNotNull(openHome(outside.saved(), content))
        assertEquals(BuildingId(11), again.view.town.at!!.number)
        assertEquals(outside.view, again.view)
        assertEquals("Home, with 6 hours of light left.", again.after(TownAction.GoHome).news.first())
    }

    /** Done when, W-88: a stranger is somebody. */
    @Test
    fun `whoever moves in has a past, and says something about it`() {
        val pasts = (1L..12L).map { seed ->
            val dead = HomeGame.start(content, seed).let { home -> HomeGame(content, home.state.copy(people = home.state.people.withPerson(home.state.survivor.copy(health = 0))), home.tally, emptyList()) }
            val next = dead.after(HomeAction.MoveIn)
            val line = assertNotNull(next.view.person.line)
            assertContains(next.news.single(), line)
            assertContains(next.news.single(), next.view.person.who.substringAfter("was "))
            assertTrue(next.view.pack.items.isNotEmpty())
            next.view.person.who.substringAfter("was ")
        }
        assertEquals(4, pasts.toSet().size)
    }

    private fun herdNight(name: String) = assertNotNull(openHome(File("src/test/resources/herd-nights/$name.json").readText(), content))

    /** Done when, W-92. */
    @Test
    fun `a home saved in the middle of the night of the herd opens as an evening like any other`() {
        val evening = herdNight("alive")
        assertNull(evening.summary)
        assertEquals(listOf(7, 7, 55), evening.view.run { listOf(day, health.value, noise.value) })
        assertEquals(listOf(3, 2, 0, 3), evening.view.fence.map { it.value })
        val morning = evening.after(HomeAction.Sleep)
        assertEquals(8 to 13, morning.view.day to morning.view.health.value)
        // Somebody who fled from a home with nothing left in it still has a place to sleep.
        val fled = herdNight("fled")
        assertNull(fled.summary)
        assertEquals(6, fled.after(HomeAction.Sleep).view.day)
    }

    /** Done when, W-92. */
    @Test
    fun `nothing at home speaks of a herd`() {
        for (seed in 1L..many(deep = 60, everyday = 5)) live(seed, days = 10) { home ->
            val said = home.view.toString() + home.news + home.summary
            assertTrue(!said.contains("herd", ignoreCase = true), said)
        }
    }

    private fun HomeGame.on(day: Int, noise: Int, boards: Map<FenceSide, Int>, garden: Int = 1) = HomeGame(
        content, state.copy(home = state.home.copy(day = day, noise = noise, garden = garden, boards = boards)), tally, emptyList(),
    )

    /** Done when, W-92. */
    @Test
    fun `the morning says in one line who came, to which side, and what it cost`() {
        val start = HomeGame.start(content, 1)
        fun morning(garden: Int, boards: Map<FenceSide, Int>) = start.on(3, 45, boards, garden).after(HomeAction.Sleep).news.single()
        val sides = start.on(3, 45, emptyMap()).view.visitors
        assertEquals(listOf(FenceSide.FRONT, FenceSide.RIGHT), sides)
        val whole = FenceSide.entries.associateWith { 3 }
        val brought = "Day 4. The noise brought 2 to the right and front sides."
        assertEquals("$brought They broke 2 boards and walked away.", morning(1, whole))
        assertEquals("$brought They broke 1 board, and with none left on the front side, they trampled the garden.", morning(1, whole + (FenceSide.FRONT to 0)))
        assertEquals("$brought With no boards there, they trampled the garden.", morning(1, emptyMap()))
        // What grew in the night is trampled at one side, and at the other they get at the stash.
        assertEquals("$brought With no boards there, they trampled the garden and got at the stash: canned beans.", morning(0, emptyMap()))
    }

    /** Done when, W-80. Since there is no herd, only a home that was saved before can hold somebody who died in it. */
    @Test
    fun `after a death somebody else goes on, and the end says how long the home stood`() {
        val dead = herdNight("dead")
        val first = assertNotNull(dead.summary)
        assertEquals(Triple("You died at home, on day 7.", 5, null), Triple(first.title, first.days, first.home))
        assertContains(first.record, "died in the house to the dead, day 5")
        val next = dead.after(HomeAction.MoveIn)
        assertNull(next.summary)
        val name = next.state.survivor.name
        val was = next.view.person.who.substringAfter("was ")
        assertEquals("Day 8. $name, who was $was, moves in. “${next.view.person.line}” The fence is down, and the propane grill is gone.", next.news.single())
        assertEquals(0, next.tally.damage)

        val last = HomeGame(content, next.state.copy(people = next.state.people.withPerson(next.state.survivor.copy(health = 0)), home = next.state.home.copy(day = 14)), next.tally, emptyList())
        val end = assertNotNull(last.summary)
        assertEquals(HomeEnd(14, 7, name), end.home)
        assertSame(last, last.after(HomeAction.MoveIn))
        assertNotNull(openHome(last.saved(), content)?.summary)
    }

    private fun HomeGame.with(noise: Int = 0, things: List<String> = emptyList(), energy: Int = 3) = HomeGame(
        content, state.copy(people = state.people.withPerson(state.survivor.copy(energy = energy)), home = state.home.copy(noise = noise, things = things.map { ItemTypeId("item.$it") })), tally, emptyList(),
    )

    private fun HomeGame.deeds(spot: Spot) = view.stations.first { it.spot == spot }.offer.let { listOfNotNull(it.left, it.right) }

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
            val morning = evening.after(HomeAction.Sleep)
            assertContains(morning.news.single(), if (come == 0) "Nobody came" else "The noise brought $come to the ")
        }
        assertContains(home.with(noise = 30).after(HomeAction.Work(JobId("job.pump"))).news, "Something has turned this way.")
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
        home = home.after(HomeAction.Work(JobId("job.improve_loud"), ItemTypeId("item.kitchen_knife"))).after(HomeAction.Work(JobId("job.improve_loud"), ItemTypeId("item.kitchen_knife")))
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
        for (item in home.view.pack.others.map { it.item!! }) home = home.after(GearAction.TakeAlong(item))
        assertTrue(home.view.pack.items.size >= 4)
        while (home.view.pack.items.isNotEmpty()) home = home.after(home.view.pack.items.first().offer!!.right!!.choice!!.action)
        home = home.after(HomeAction.Sleep).after(HomeAction.Sleep)
        assertEquals(3 to 6, home.view.day to home.view.energy.value)
        val fed = home.after(home.view.stations.first { it.spot == Spot.STOVE }.offer.left!!.choice!!.action)
        assertEquals(9, fed.view.energy.value)
        assertEquals(1, fed.state.home.stash.first { it.item == beans }.count)
    }

    @Test
    fun `an old button does nothing, and nobody goes out in the dark`() {
        val home = HomeGame.start(content, 1)
        val out = home.view.town.places.first().go.choice!!.action as TownAction.GoOut
        assertSame(home, home.after(GearAction.PutAway(home.view.pack.others.first().item!!)))
        val late = HomeGame(content, home.state.copy(home = home.state.home.copy(hour = 10)), home.tally, emptyList())
        assertNull(late.goOut(out))
        assertTrue(late.view.town.places.all { it.go.choice == null })
        assertContains(late.view.stations.first { it.spot == Spot.GATE }.offer.line, "Too dark")
    }

    @Test
    fun `there is a way through the doors between any two things at home`() {
        for (from in Spot.entries) for (to in Spot.entries) assertEquals(to.stand, pathTo(from.stand, to.stand).last())
    }
}
