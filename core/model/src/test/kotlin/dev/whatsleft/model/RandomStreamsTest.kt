package dev.whatsleft.model

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class RandomStreamsTest {
    private val all = mapOf<String, (RandomStreams) -> RandomStream>(
        "city" to { it.city },
        "loot" to { it.loot },
        "combat" to { it.combat },
        "stories" to { it.stories },
    )

    private fun RandomStream.take(count: Int) = List(count) { nextLong() }

    @Test
    fun `drawing from one stream never changes another`() {
        for ((drawn, pickDrawn) in all) {
            for ((other, pickOther) in all - drawn) {
                val untouched = pickOther(RandomStreams.fromSeed(7)).take(50)
                val streams = RandomStreams.fromSeed(7)
                val interleaved = List(50) {
                    pickDrawn(streams).nextInt(6)
                    pickOther(streams).nextLong()
                }
                assertEquals(untouched, interleaved, "Drawing from $drawn changed $other")
            }
        }
    }

    @Test
    fun `the four streams differ from each other`() {
        val firsts = all.values.map { pick -> pick(RandomStreams.fromSeed(7)).take(20) }
        assertEquals(4, firsts.distinct().size)
    }

    @Test
    fun `the seed decides every stream`() {
        for (pick in all.values) {
            assertEquals(pick(RandomStreams.fromSeed(7)).take(20), pick(RandomStreams.fromSeed(7)).take(20))
            assertNotEquals(pick(RandomStreams.fromSeed(7)).take(20), pick(RandomStreams.fromSeed(8)).take(20))
        }
    }

    @Test
    fun `streams carry on from saved positions`() {
        val original = RandomStreams.fromSeed(7)
        all.values.forEachIndexed { index, pick -> pick(original).take(index + 1) }
        val restored = RandomStreams(original.positions())
        for (pick in all.values) assertEquals(pick(original).take(20), pick(restored).take(20))
    }

    /** Published SplitMix64 output. If this fails, every saved game would replay differently. */
    @Test
    fun `numbers match the reference generator`() {
        assertEquals(
            listOf(6457827717110365317, 3203168211198807973, -8629252141511181193),
            RandomStream(1234567).take(3),
        )
    }

    @Test
    fun `bounded picks are even and in range`() {
        val stream = RandomStream(7)
        val counts = IntArray(6)
        repeat(60_000) { counts[stream.nextInt(6)]++ }
        assertTrue(counts.all { abs(it - 10_000) < 500 }, counts.toList().toString())
        assertFailsWith<IllegalArgumentException> { stream.nextInt(0) }
    }
}
