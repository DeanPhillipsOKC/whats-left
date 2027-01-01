package dev.whatsleft.app.journal

import dev.whatsleft.app.home.HomeGame
import dev.whatsleft.app.home.openHome
import dev.whatsleft.app.home.saved
import dev.whatsleft.app.raid.RaidGame
import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.town.TownAction
import dev.whatsleft.journal.Begin
import dev.whatsleft.journal.Move
import dev.whatsleft.journal.Rerun
import dev.whatsleft.journal.entryOf
import dev.whatsleft.journal.markOf
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.JobId
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.Snapshot
import dev.whatsleft.storage.JournalFiles
import dev.whatsleft.testing.many
import java.io.File
import java.time.LocalDateTime
import java.util.concurrent.Executor
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class JournalTest {
    private val content = loadContent()
    private val rerun = Rerun(content)
    private val folder: File = createTempDirectory().toFile()
    private var now = LocalDateTime.of(2026, 1, 1, 20, 15)
    private val time = TestTimeSource()

    private fun journal(behind: Executor = Executor { it.run() }) = Journal(JournalFiles(File(folder, "days")), "0.1-test", behind, { now }, time)

    @AfterTest
    fun clean() {
        folder.deleteRecursively()
    }

    /** Plays as the app does, with anything that is allowed, and gives how it ended. */
    private fun play(journal: Journal, seed: Long, moves: Int, each: (Scene, Snapshot) -> Unit = { _, _ -> }): Snapshot {
        val dice = RandomStream(seed)
        var home = HomeGame.start(content, seed)
        var raid: RaidGame? = null
        repeat(moves) {
            now = now.plusSeconds(20)
            time += 5.seconds
            val inside = raid
            val moment = inside?.snapshot ?: Rerun.atHome(home.state)
            // Outside, there is only the way home.
            if (inside?.isOut != true) each(inside?.scene() ?: home.scene(), moment)
            if (inside != null && inside.isOut) {
                home = HomeGame.back(inside, content)
                journal.look()
                raid = null
            } else if (inside != null && (inside.summary != null || inside.fall != null)) {
                val action = inside.morning ?: return moment
                val next = HomeGame.nextMorning(inside, action, content)
                journal.add(inside::scene, action, { Rerun.atHome(next.state) }, next.news)
                home = next
                raid = null
            } else {
                val legal = (inside?.goIn()?.scene() ?: home.scene()).options.keys.toList().ifEmpty { return moment }
                // Not everything is a button.
                val walk = inside?.goIn()?.near?.toList()?.takeIf { it.isNotEmpty() && dice.nextInt(5) == 0 }?.let { inside.walk(it[dice.nextInt(it.size)]) }
                // More of a life than chance would give.
                val outings = legal.filter { it is TownAction.GoOut }
                val action = if (outings.isNotEmpty() && dice.nextInt(3) == 0) outings.first() else legal[dice.nextInt(legal.size)]
                if (inside != null) {
                    val next = inside.goIn().after(walk ?: action)
                    journal.add(inside::scene, walk ?: action, next::snapshot, next.news + next.notes)
                    raid = next
                } else if (action is TownAction.GoOut) {
                    val next = assertNotNull(home.goOut(action))
                    home.let { before -> journal.add(before::scene, action, next::snapshot, listOfNotNull(next.opening)) }
                    raid = next
                } else {
                    val next = home.after(action)
                    home.let { before -> journal.add(before::scene, action, { Rerun.atHome(next.state) }, next.news) }
                    home = next
                }
            }
        }
        return raid?.snapshot ?: Rerun.atHome(home.state)
    }

    private fun lines() = File(folder, "days").listFiles()!!.sortedBy { it.name }.flatMap { it.readLines() }

    /** Done when, W-97: the app and the tools play it the same way. */
    @Test
    fun `what is played in the app plays again exactly, also after midnight`() {
        var nights = 0
        for (seed in 1L..many(deep = 25, everyday = 5)) {
            folder.resolve("days").deleteRecursively()
            now = LocalDateTime.of(2026, 1, 1, 23, 50)
            val end = play(journal(), seed, 300)
            val entries = lines().map { assertNotNull(entryOf(it), it) }
            val again = rerun.play(entries)
            assertEquals(entries.count { it is Begin }, again.size)
            assertTrue(again.all { it.stopped == null }, "Seed $seed")
            assertEquals(entries.size, again.sumOf { it.played.size + 1 })
            assertEquals(markOf(end), markOf(again.last().played.last().after), "Seed $seed")
            // Only the first moment of each day needs to be written down whole.
            assertEquals(File(folder, "days").listFiles()!!.size, again.size)
            if (again.size == 2) nights++
        }
        assertTrue(nights > many(deep = 5, everyday = 1), "$nights")
    }

    @Test
    fun `everything that was possible is in it, with its odds`() {
        val unnamed = mutableSetOf<String>()
        for (seed in 1L..many(deep = 25, everyday = 4)) play(journal(), seed, 200) { scene, moment ->
            val legal = rerun.engine.legalActions(moment.state)
            // The stove takes the first meal there is, because each is as good.
            unnamed += (legal - scene.options.keys).filter { (it as? HomeAction.Work)?.job != JobId("job.cook") }.map { "$it" }
            // Walks, the way to something, and a search that begins somewhere are not listed. The rules know them all the same.
            assertEquals(emptySet(), scene.options.keys.filter { !rerun.engine.isLegal(moment.state, it) }.toSet(), scene.saw)
            for (action in legal) assertEquals(rerun.engine.chance(moment.state, action), scene.options[action]?.odds)
            assertTrue(scene.saw.endsWith("."), scene.saw)
        }
        assertEquals(emptySet(), unnamed)
        val moves = lines().mapNotNull(::entryOf).filterIsInstance<Move>()
        assertEquals(emptyList(), moves.filter { it.saw.isEmpty() || it.name.isBlank() || it.name == it.action::class.simpleName && it.name !in listOf("Walk", "Wait", "Guard") }.map { it.name })
        assertEquals(setOf(5), moves.map { it.seconds }.toSet())
        assertTrue(moves.any { it.odds != null } && moves.any { it.others.any { other -> other.endsWith("%") } })
    }

    /** Done when, W-104. */
    @Test
    fun `it says what stopped a move, what was left of it, and when health paid`() {
        for (seed in 1L..many(deep = 50, everyday = 5)) play(journal(), seed, 200)
        val moves = lines().mapNotNull(::entryOf).filterIsInstance<Move>()
        assertTrue(moves.any { it.action is FightAction.Walk && it.name == "Walk" })
        assertTrue(moves.any { move -> move.came.any { "turns left: " in it } })
        assertTrue(moves.any { move -> move.came.any { "Out of energy, so it takes" in it } })
    }

    @Test
    fun `opening the app again, or a home that isn't the last one, begins a new stretch`() {
        var home = HomeGame.start(content, 4)
        fun sleep(journal: Journal) {
            val before = home
            home = before.after(HomeAction.Sleep)
            val next = home
            journal.add(before::scene, HomeAction.Sleep, { Rerun.atHome(next.state) }, next.news)
        }
        val first = journal()
        repeat(2) { sleep(first) }
        home = assertNotNull(openHome(home.saved(), content))
        val second = journal()
        repeat(2) { sleep(second) }
        home = HomeGame.start(content, 5)
        sleep(second)
        assertEquals(listOf("begin", "move", "move", "begin", "move", "move", "begin", "move"), lines().map { it.substringAfter("\"type\":\"").substringBefore('"') })
        assertEquals(listOf(4L, 4L, 5L), rerun.play(lines().mapNotNull(::entryOf)).onEach { assertEquals(null, it.stopped) }.map { it.begin.seed })
    }

    /** Done when, W-97: playing never gets slower because of it. */
    @Test
    fun `the game never waits for it`() {
        val waiting = ArrayDeque<Runnable>()
        val journal = journal { waiting += it }
        val home = HomeGame.start(content, 1)
        val next = home.after(HomeAction.Sleep)
        journal.add({ error("Not while playing") }, HomeAction.Sleep, { error("Not while playing") }, next.news)
        waiting.clear()
        journal.add(home::scene, HomeAction.Sleep, { Rerun.atHome(next.state) }, next.news)
        assertEquals(null, File(folder, "days").listFiles())
        waiting.single().run()
        assertEquals(2, lines().size)
        // Even behind the game it has to keep up with somebody who taps fast, and stay small enough to send.
        val started = System.nanoTime()
        play(journal(), 3, 300)
        val moves = lines().size
        assertTrue((System.nanoTime() - started) / 1e6 / moves < 60, "Too slow")
        assertTrue(lines().sumOf { it.length } / moves < 2_500, "${lines().sumOf { it.length } / moves} letters for each move")
    }

    @Test
    fun `the screen gets plain sentences, the newest first, also of what this version no longer knows`() {
        val journal = journal()
        play(journal, 2, 60)
        val newest = journal.newest(10)
        val all = lines().filter { "\"type\":\"move\"" in it }.map { entryOf(it) as Move }
        assertEquals(all.takeLast(10).reversed().map { it.name }, newest.map { it.name })
        assertEquals("Shambler 1: Strike, 65%. It staggers. It will be back.", Told("2026-01-01T20:15:00", 1, "Shambler 1: Strike", 65, listOf("It staggers.", "It will be back")).text)
        File(folder, "days").listFiles()!!.max().appendText(lines().last().replace(Regex("\"action\":\\{\"type\":\"[a-z_]+\""), "\"action\":{\"type\":\"gone\"").replace(Regex("\"name\":\"[^\"]*\""), "\"name\":\"An old move\"") + "\n{\"type\":\"move\",\"at")
        assertEquals("An old move", journal.newest(1).single().name)
        val file = File(folder, "shared.txt")
        journal.share(file, listOf("2025-12-31 20:15 · died")) {}
        val shared = file.readLines()
        assertContains(shared.first(), "build 0.1-test")
        assertContains(shared, "Life: 2025-12-31 20:15 · died")
        assertEquals(all.size, shared.count { "\"type\":\"move\"" in it && entryOf(it) != null })
    }
}
