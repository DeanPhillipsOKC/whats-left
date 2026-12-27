package dev.whatsleft.app.raid

import dev.whatsleft.content.loadContent
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.RandomStream
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SavedRunTest {
    private val content = loadContent()
    private val fresh by lazy { RaidGame.start(content, 99) }

    private fun RaidGame.choices() =
        (view.subjects + view.ways + view.packItems + view.floorItems).flatMap { it.choices } + view.next?.places.orEmpty().map { it.choice }

    private fun reopen(lines: List<String>) = assertNotNull(resume(lines, content) { fresh })

    /** A whole run with the lines that were in the file at each moment, written as the app does it. */
    private fun play(seed: Long): List<Pair<RaidGame, List<String>>> {
        val dice = RandomStream(seed)
        val moments = mutableListOf<Pair<RaidGame, List<String>>>()
        var game = RaidGame.start(content, seed, best = 3)
        var lines = listOf(game.lineAfter(null))
        moments += game to lines
        while (game.summary == null) {
            val action = if (game.opening != null) null else game.choices().let { it[dice.nextInt(it.size)].action }
            game = if (action == null) game.goIn() else game.after(action)
            lines = if (game.door != null) listOf(game.lineAfter(action)) else lines + game.lineAfter(action)
            moments += game to lines
        }
        return moments
    }

    private fun assertSame(expected: RaidGame, actual: RaidGame) {
        assertEquals(expected.mark, actual.mark)
        assertEquals(expected.view, actual.view)
        assertEquals(expected.news to expected.opening, actual.news to actual.opening)
        assertEquals(expected.record, actual.record)
        assertEquals(expected.summary, actual.summary)
        assertEquals(expected.traces.cameBy, actual.traces.cameBy)
        assertEquals(expected.traces.stains.map { it.seed to it.size }, actual.traces.stains.map { it.seed to it.size })
    }

    @Test
    fun `every moment of a run opens again as it was, and goes on the same way`() {
        for (seed in 1L..40L) {
            val moments = play(seed)
            for ((index, moment) in moments.withIndex().filter { it.index % 5 == 0 || it.index == moments.lastIndex }) {
                val (game, lines) = moment
                val again = reopen(lines)
                assertSame(game, again)
                assertNull(again.motion)
                for (choice in game.choices().take(2)) if (game.opening == null) assertSame(game.after(choice.action), again.after(choice.action))
                if (index > 0 && game.door != null) assertEquals(1, lines.size)
            }
        }
    }

    @Test
    fun `when an action would go differently now, the building starts over`() {
        val lines = play(1).first { (game, lines) -> lines.size > 4 && game.view.place == 1 }.second
        val door = resume(lines.take(1), content) { fresh }!!
        for (changed in listOf(lines[3].replace(Regex("\"mark\":\"\\d+"), "\"mark\":\"999"), "{}", lines[3].replace("\"type\":\"", "\"type\":\"un"))) {
            assertTrue(changed != lines[3])
            val again = reopen(lines.take(3) + changed + lines.drop(4))
            assertEquals(door.mark, again.mark)
            assertEquals(door.view, again.view)
            assertContains(again.news.first(), "back at the door")
            assertNotNull(again.door)
        }
    }

    @Test
    fun `a run that cannot be read makes way for a new one, and says so`() {
        val line = RaidGame.start(content, 5).lineAfter(null)
        for (damaged in listOf("", "{}", "not a run", line.dropLast(9), line.replace("\"type\":\"building.", "\"type\":\"gone."), line.replace("\"turn\"", "\"when\""))) {
            val again = reopen(listOf(damaged))
            assertEquals(fresh.view, again.view)
            assertContains(again.news.first(), "could not be opened")
        }
        assertNull(resume(emptyList(), content) { fresh })

        // Also when what is gone lies further ahead.
        val game = RaidGame.start(content, 5)
        val ahead = game.door!!.snapshot.state.run.ahead
        val item = ahead.flatMap { it.building.rooms }.flatMap { it.loot }.first().item.value
        val type = ahead.last().building.type.value
        for (gone in listOf(item, type)) assertContains(reopen(listOf(line.replace("\"$gone\"", "\"gone\""))).news.first(), "could not be opened")
    }

    @Test
    fun `opening a long stay in one building is quick`() {
        val longest = (1L..60L).flatMap { play(it) }.maxBy { it.second.size }
        reopen(longest.second)
        val started = System.nanoTime()
        reopen(longest.second)
        val each = (System.nanoTime() - started) / 1e6 / longest.second.size
        assertTrue(each < 20, "$each ms for each of ${longest.second.size}")
    }
}
