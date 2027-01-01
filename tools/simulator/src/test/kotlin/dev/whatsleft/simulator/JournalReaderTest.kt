package dev.whatsleft.simulator

import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.journal.Entry
import dev.whatsleft.journal.Move
import dev.whatsleft.journal.Rerun
import dev.whatsleft.journal.beginAt
import dev.whatsleft.journal.markOf
import dev.whatsleft.journal.toLine
import dev.whatsleft.model.GameState
import dev.whatsleft.testing.many
import dev.whatsleft.worldgen.RaidGenerator
import java.util.stream.LongStream
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JournalReaderTest {
    private val content = loadContent()
    private val rerun = Rerun(content)

    /** What a bot does, written down as the app does it. A new stretch begins each time the app would have been opened again. */
    private fun play(seed: Long, style: Style, days: Int = 12, opened: Int = 90): Pair<List<String>, GameState> {
        val lines = mutableListOf<Entry>()
        val bot = Bot(style, content)
        var moment = Rerun.atHome(RaidGenerator(content).startHome(seed))
        var count = 0
        while (moment.state.home.day <= days && count < 2_000) {
            val view = View(moment.state, rerun.engine)
            if (view.legal.isEmpty()) break
            val action = if (HomeAction.MoveIn in view.legal) HomeAction.MoveIn else bot.choose(view)
            if (count % opened == 0) {
                val begin = beginAt(moment, "2026-01-01T10:00:00", "test")
                lines += begin
                moment = rerun.start(begin)
            }
            val state = moment.state
            moment = rerun.after(moment, action).second
            lines += Move("2026-01-01T10:00:00", state.home.day, state.home.hour, state.turn, "", action::class.simpleName!!, rerun.engine.chance(state, action), emptyList(), emptyList(), 1, action, markOf(moment))
            count++
        }
        return lines.map { it.toLine() } to moment.state
    }

    /** Done when, W-97. */
    @Test
    fun `200 journals play the whole game again, exactly`() {
        LongStream.rangeClosed(1, many(deep = 200, everyday = 8)).parallel().forEach { seed ->
            val (lines, end) = play(seed, Style.entries[(seed % Style.entries.size).toInt()], days = 6)
            val again = JournalReader(content).read(lines)
            assertTrue(again.all { it.stopped == null }, "Seed $seed")
            assertEquals(lines.size, again.sumOf { it.played.size + 1 })
            val last = again.last().played.last().after.state
            assertEquals(end.people to end.home, last.people to last.home, "Seed $seed")
        }
    }

    @Test
    fun `a move that would go another way now stops there, and the next stretch goes on`() {
        val (lines, _) = play(3, Style.GREEDY, days = many(deep = 12, everyday = 2).toInt(), opened = many(deep = 90, everyday = 20).toInt())
        val begins = lines.indices.filter { "\"type\":\"begin\"" in lines[it] }
        val changed = lines.toMutableList().also { it[4] = it[4].replace(Regex("\"mark\":\"[^\"]*\""), "\"mark\":\"other\"") }
        val again = JournalReader(content).read(changed)
        assertEquals(3, again.first().played.size)
        assertNotNull(again.first().stopped)
        assertEquals(begins.size, again.size)
        assertNull(again.last().stopped)
        assertContains(JournalReader(content, tries = 1).report(changed), "check out the commit")
        assertEquals("There is no journal in this file.", JournalReader(content).report(listOf("Something else", "{\"half")))
    }

    /** Done when, W-97: how a good bot would have done, how the luck was, and which moves were used. */
    @Test
    fun `each raid gets a report`() {
        val reader = JournalReader(content, tries = many(deep = 40, everyday = 1).toInt())
        // The first who dies of it.
        val lines = (1L..50L).firstNotNullOf { seed -> play(seed, Style.RECKLESS, days = 6).takeIf { (_, end) -> end.isOver }?.first }
        val raids = reader.read(lines).flatMap(reader::raids)
        assertTrue(raids.any { it.end.isOver } && raids.any { it.rolls.isNotEmpty() })
        for (raid in raids) {
            assertEquals(raid.moves.size, raid.used.sumOf { it.second })
            assertTrue(raid.normalMisses <= raid.rolls.size)
            assertEquals(raid.moves, raid.turns.flatMap { it.moves })
            if (raid.end.isOver || raid.end.hasFallen) assertEquals(0, raid.turns.last().after.home)
            if (!raid.end.isInside) assertEquals(100, raid.turns.last().after.home)
        }
        // From the first turn, somebody careful does better than somebody who died.
        assertTrue(raids.first { it.end.isOver }.turns.first().before.home > 0)
        val text = reader.report(lines)
        for (part in listOf("A good bot gets home", "is normal", "Moves: ", "Where | What was done", "died after", "fell after")) assertContains(text, part)
        assertEquals(text, reader.report(lines))
    }
}
