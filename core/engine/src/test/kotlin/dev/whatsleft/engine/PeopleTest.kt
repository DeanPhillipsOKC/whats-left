package dev.whatsleft.engine

import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.home.HomeEvent
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.town.TownAction
import dev.whatsleft.model.*
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PeopleTest : RaidTest() {
    private val mara = SurvivorId(1)
    private val jonas = SurvivorId(2)

    private fun two(health: Int = 10, energy: Int = 10): GameState = home(stash = listOf(ItemStack(beans, 5)), pack = bat).let {
        it.copy(people = it.people.withPerson(Survivor(jonas, "Jonas", health, energy, rules.survivor.stats, listOf(ItemStack(jug, 1)), inHand = null, worn = emptySet(), movedIn = 3)))
    }

    private val goOut = TownAction.GoOut(BuildingId(2))

    /** Done when, W-93. */
    @Test
    fun `one goes out, and the other is at home and has nothing to do with it`() {
        for (seed in 1L..100L) {
            val dice = Random(seed)
            val random = RandomStreams.fromSeed(seed)
            var state = two(health = 4, energy = 5)
            val other = state.people.getValue(jonas)
            state = engine.reduce(state, goOut, random).state
            assertEquals(listOf(mara), state.raid.team)
            repeat(60) {
                if (!state.isOver && state.isInside) state = engine.reduce(state, engine.legalActions(state).random(dice), random).state
                assertEquals(other, state.people.getValue(jonas))
                assertEquals(setOf(mara, jonas), state.people.keys)
                assertEquals(if (state.raid.status == RaidStatus.LEFT) emptyList() else listOf(mara), state.raid.team)
                // Jonas stays at home and alive, whatever happens to Mara.
                assertTrue(state.copy(you = jonas, at = null).let { it.isAtHome && !it.isOver })
            }
        }
    }

    @Test
    fun `whoever is at home while somebody is out can work there, and leaves the raid alone`() {
        val out = two(energy = 5).after(goOut).state
        val home = out.copy(you = jonas)
        val legal = engine.legalActions(home)
        assertTrue(work("tend") in legal && legal.none { it is IndoorAction || it is FightAction || it is TownAction.GoOut }, "$legal")
        val after = home.after(work("cook", beans)).state
        assertEquals(out.raid, after.raid)
        assertEquals(out.people.getValue(mara), after.people.getValue(mara))
        assertEquals(jonas to 10, after.survivor.run { id to energy })
    }

    @Test
    fun `what one of them does at home changes nobody else`() {
        for (you in listOf(mara, jonas)) {
            val state = two(health = 5, energy = 5).copy(you = you)
            for (action in engine.legalActions(state) - HomeAction.Sleep) {
                val after = state.after(action).state
                assertEquals(state.people - you, after.people - you, "$action")
                assertEquals(you, after.you)
            }
        }
    }

    @Test
    fun `after a death somebody from home goes on, and a stranger gets an id of their own`() {
        val dead = two().let { it.copy(people = it.people.withPerson(it.survivor.copy(health = 0)), home = it.home.copy(things = listOf(rules.home.bench.item))) }
        // A stranger only comes when nobody is left (W-84).
        assertEquals(listOf<GameAction>(HomeAction.GoOnAs(jonas)), engine.legalActions(dead))
        val next = dead.after(HomeAction.GoOnAs(jonas)).state
        assertEquals(setOf(jonas) to jonas, next.people.keys to next.you)
        assertEquals("Jonas" to 3, next.survivor.run { name to movedIn })
        assertEquals(listOf(Life("Mara", 1)), next.home.former)
        val alone = dead.copy(people = dead.people - jonas).after(HomeAction.MoveIn).state
        assertEquals(alone.you to 2, alone.people.keys.single() to alone.survivor.movedIn)
        assertTrue(alone.you != dead.you)
    }

    private fun GameState.doing(who: SurvivorId, task: Task?) = copy(people = people.withPerson(people.getValue(who).copy(task = task)))

    private fun GameState.at(change: (Home) -> Home) = copy(home = change(home))

    private fun Step.done() = all<HomeEvent.WorkDone>().map { it.who to it.job.value }

    /** Done when, W-95. */
    @Test
    fun `two people with different jobs both get them done in one day`() {
        val lin = SurvivorId(3)
        val state = two(health = 4, energy = 6).let { it.copy(people = it.people.withPerson(it.people.getValue(jonas).copy(id = lin, name = "Lin"))) }
            .doing(jonas, Task(JobId("job.tend"))).doing(lin, Task(JobId("job.read_first_aid"))).at { it.copy(garden = 0) }
        val step = state.after(HomeAction.Sleep)
        assertEquals(listOf(jonas to "job.tend", lin to "job.read_first_aid"), step.done())
        // One step from the work, and one from the night.
        assertEquals(1 + rules.home.garden.perNight, step.state.home.garden)
        assertEquals(mapOf(BookId("book.first_aid") to 1), step.state.people.getValue(lin).read)
        // Everybody eats and heals, and nobody forgets what they do.
        for (id in listOf(jonas, lin)) {
            val person = step.state.people.getValue(id)
            assertEquals(listOf(6 - rules.home.sleep.energy, 4 + rules.home.sleep.health), listOf(person.energy, person.health))
            assertEquals(state.people.getValue(id).task, person.task)
        }
        assertEquals(mara, step.state.you)
        assertEquals(2, step.state.after(HomeAction.Sleep).done().size)
    }

    @Test
    fun `everything has its turn at the end of a day, in the same order`() {
        val state = two(health = 4).doing(jonas, Task(JobId("job.pump"))).at { it.copy(garden = 0, noise = 80, boards = FenceSide.entries.associateWith { 3 }) }.let { it.copy(people = it.people.withPerson(it.survivor.copy(health = 4))) }
        val turns = state.after(HomeAction.Sleep).events.map {
            when (it) {
                is HomeEvent.WorkDone -> "work"
                is SharedEvent.EnergySpent -> "food"
                is HomeEvent.GardenGrew -> "garden"
                is HomeEvent.NightVisit -> "visit"
                is HomeEvent.HomeNoiseChanged -> if (it.to > it.from) "loud work" else "noise"
                is SharedEvent.SurvivorRestored -> "health"
                is HomeEvent.DayBegan -> "day"
                else -> "$it"
            }
        }
        assertEquals(listOf("garden", "loud work", "work", "food", "food", "garden", "visit", "noise", "health", "health", "day"), turns)
    }

    @Test
    fun `work that can't be done is left, and costs nothing`() {
        // Nothing to build with, a garden that is ready, and somebody who is out.
        val poor = two().doing(jonas, Task(JobId("job.fence_quiet")))
        assertEquals(emptyList(), poor.after(HomeAction.Sleep).done())
        val ready = two().doing(jonas, Task(JobId("job.tend"))).at { it.copy(garden = rules.home.garden.ready) }
        assertEquals(emptyList(), ready.after(HomeAction.Sleep).done())
        val scraps = poor.at { it.copy(stash = it.stash + ItemStack(rules.home.scrap.item, 1), boards = FenceSide.entries.associateWith { 1 }) }.after(HomeAction.Sleep)
        assertEquals(listOf(jonas to "job.fence_quiet"), scraps.done())
        assertTrue(scraps.state.home.boards.values.all { it == 2 } && scraps.state.home.stash.none { it.item == rules.home.scrap.item })
        // The day also ends for them when somebody dies and another one goes on.
        val third = SurvivorId(3)
        val dead = two().let { it.copy(people = it.people.withPerson(it.people.getValue(jonas).copy(id = third))) }.doing(third, Task(JobId("job.tend"))).at { it.copy(garden = 0, things = listOf(rules.home.bench.item)) }.let { it.copy(people = it.people.withPerson(it.survivor.copy(health = 0))) }
        val next = dead.after(HomeAction.GoOnAs(jonas))
        assertEquals(listOf(third to "job.tend"), next.done())
        assertEquals(setOf(jonas, third), next.state.people.keys)
    }

    @Test
    fun `a job can need a skill`() {
        val skill = SkillId("skill.tough")
        val jobs = checkNotNull(javaClass.getResourceAsStream("/content/jobs.json")).use { it.readBytes().decodeToString() }
        val picky = loadContent { file -> if (file == "jobs.json") jobs.replace("\"id\": \"job.tend\",", "\"id\": \"job.tend\", \"skill\": \"${skill.value}\",") else checkNotNull(javaClass.getResourceAsStream("/content/$file")).use { it.readBytes().decodeToString() } }
        val engine = Engine(picky, neighborhood)
        val state = two()
        assertTrue(work("tend") !in engine.legalActions(state))
        assertTrue(work("tend") in engine.legalActions(state.copy(people = state.people.withPerson(state.survivor.copy(skills = listOf(skill))))))
    }
}
