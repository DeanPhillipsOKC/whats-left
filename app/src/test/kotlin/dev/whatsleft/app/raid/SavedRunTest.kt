package dev.whatsleft.app.raid

import dev.whatsleft.content.loadContent
import dev.whatsleft.model.RandomStream
import dev.whatsleft.testing.many
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SavedRunTest {
    private val content = loadContent()

    private fun reopen(lines: List<String>) = assertNotNull(resume(lines, content))

    /** A whole run with the lines that were in the file at each moment, written as the app does it. */
    private fun play(seed: Long): List<Pair<RaidGame, List<String>>> {
        val dice = RandomStream(seed)
        val moments = mutableListOf<Pair<RaidGame, List<String>>>()
        var game = RaidGame.start(content, seed)
        var lines = listOf(game.lineAfter(null))
        moments += game to lines
        while (game.summary == null && moments.size < 400) {
            val action = if (game.opening != null || game.isBetween) null else game.tap(dice)
            game = if (game.isBetween) game.onward(content) else if (action == null) game.goIn() else game.after(action)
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
        assertEquals(expected.traces, actual.traces)
    }

    @Test
    fun `every moment of a run opens again as it was, and goes on the same way`() {
        for (seed in 1L..many(deep = 40, everyday = 8)) {
            val moments = play(seed)
            for ((index, moment) in moments.withIndex().filter { it.index % 5 == 0 || it.index == moments.lastIndex }) {
                val (game, lines) = moment
                val again = reopen(lines)
                assertSame(game, again)
                assertNull(again.motion)
                for (choice in game.view.choices().take(2)) if (game.opening == null) assertSame(game.after(choice.action), again.after(choice.action))
                if (index > 0 && game.door != null) assertEquals(1, lines.size)
            }
        }
    }

    @Test
    fun `when an action would go differently now, the building starts over`() {
        val lines = play(1).first { (game, lines) -> lines.size > 4 && game.view.day == 1 }.second
        val door = resume(lines.take(1), content)!!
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
    fun `a building that cannot be read any more is left alone`() {
        val game = RaidGame.start(content, 5)
        val line = game.lineAfter(null)
        for (damaged in listOf("", "{}", "not a run", line.dropLast(9), line.replace("\"type\":\"building.", "\"type\":\"gone."), line.replace("\"turn\"", "\"when\""))) {
            assertNull(resume(listOf(damaged), content))
        }
        assertNull(resume(emptyList(), content))
    }

    @Test
    fun `opening a long stay in one building is quick`() {
        val longest = (1L..many(deep = 60, everyday = 12)).flatMap { play(it) }.maxBy { it.second.size }
        reopen(longest.second)
        val started = System.nanoTime()
        reopen(longest.second)
        val each = (System.nanoTime() - started) / 1e6 / longest.second.size
        assertTrue(each < 20, "$each ms for each of ${longest.second.size}")
    }

    /** Done when, W-86. The building of such a raid isn't in the town. What was carried out of the home is still there, because a home is only written down when it changes. */
    @Test
    fun `a raid from before there was a town doesn't open`() {
        // The last one before it said whether its building was a risky one.
        val raid = RaidGame.start(content, 5).lineAfter(null)
        val before = raid.substringBefore("\"raid\":") + "\"raid\":" + raid.substringAfter("\"raid\":").replaceFirst(Regex("\"danger\":\\d"), "\"risky\":false")
        assertTrue(before != raid && resume(listOf(raid), content) != null)
        assertNull(resume(listOf(before), content))
        for (file in listOf("before-people", "before-walking")) assertNull(resume(File("src/test/resources/raids/$file.txt").readLines(), content), file)
    }
}
