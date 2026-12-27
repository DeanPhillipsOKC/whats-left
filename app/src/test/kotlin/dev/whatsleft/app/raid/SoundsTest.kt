package dev.whatsleft.app.raid

import java.io.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** What the app ships in assets/sounds, and how it is picked. */
class SoundsTest {
    private val files = File("src/main/assets/sounds").list()!!.sorted()

    @Test
    fun `every sound is on the license list, with where it is from`() {
        val list = File("src/main/assets/licenses/sounds.txt").readLines()
        val rows = list.dropWhile { it.isNotEmpty() }.drop(2).map { it.split(" | ") }
        assertContentEquals(files, rows.map { it[0] }.sorted())
        for (row in rows) {
            assertEquals(4, row.size, "$row")
            assertTrue(row[1].isNotBlank() && (row[3].startsWith("https://") || row[3] == "no recording"), "$row")
            assertEquals(if ("Oculus" in row[1]) "CC BY 4.0" else "CC0 1.0", row[2])
        }
        assertEquals("\"Oculus Audio Pack 01\" by Oculus VR, LLC, licensed under CC BY 4.0, trimmed and converted.", list.first())
    }

    @Test
    fun `every moment has a sound and every sound has a moment`() {
        assertEquals(Moment.entries.map { it.id }.toSet(), files.map { it.substringBefore('-') }.toSet())
        val shuffle = Shuffle(files, Random(1))
        for (moment in Moment.entries) assertNotNull(shuffle.pick(Cue(0, moment, level = 1)), "$moment")
    }

    @Test
    fun `a sound is never the same twice in a row and only changes a little`() {
        val shuffle = Shuffle(files, Random(1))
        val takes = List(500) { shuffle.pick(Cue(0, Moment.STEP))!! }
        takes.zipWithNext { one, next -> assertNotEquals(one.file, next.file) }
        assertEquals(files.filter { it.startsWith("step-") }.toSet(), takes.map { it.file }.toSet())
        assertTrue(takes.all { it.rate in 0.95f..1.05f && it.volume / Moment.STEP.volume in 0.879f..1.121f })
    }

    @Test
    fun `each mark of the noise has its own drum`() {
        val shuffle = Shuffle(files, Random(1))
        for (level in 1..3) repeat(5) { assertEquals("drum-1-$level.ogg", shuffle.pick(Cue(0, Moment.DANGER, level = level))!!.file) }
    }

    @Test
    fun `behind a wall it is muffled and quieter`() {
        val shuffle = Shuffle(files, Random(1))
        repeat(50) {
            val far = shuffle.pick(Cue(0, Moment.GROAN, far = true))!!
            val near = shuffle.pick(Cue(0, Moment.GROAN))!!
            assertTrue(far.file.endsWith("-far.ogg") && !near.file.endsWith("-far.ogg") && far.volume < near.volume)
        }
    }
}
