package dev.whatsleft.app.raid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Where letters and names go on the screen, from however far away the building is seen. */
class PlacesTest {
    private val seen = Rect(0f, 0f, 400f, 600f)
    private val name = Size(80f, 20f)

    @Test
    fun `letters that would touch move apart, and the others stay`() {
        val letters = listOf(Offset(100f, 100f), Offset(110f, 105f), Offset(112f, 120f), Offset(112f, 120f), Offset(300f, 300f))
        val apart = letters.apart(22f)
        for (one in apart.indices) for (other in one + 1..<apart.size) assertTrue((apart[one] - apart[other]).getDistance() > 21.5f, "$one and $other: $apart")
        assertEquals(letters.last(), apart.last())
        assertTrue(letters.zip(apart).all { (before, after) -> (before - after).getDistance() < 30f })
    }

    @Test
    fun `the name of a room is low in it, whole, and not behind anybody`() {
        val room = Rect(100f, 100f, 300f, 300f)
        assertEquals(Offset(160f, 280f), placeName(room, name, seen, emptyList()))
        val body = Rect(180f, 250f, 220f, 310f)
        val aside = assertNotNull(placeName(room, name, seen, listOf(body)))
        assertTrue(!body.overlaps(Rect(aside, name)) && room.contains(aside))
        // Half of the room is beside the screen.
        val edge = assertNotNull(placeName(Rect(300f, 100f, 500f, 300f), name, seen, emptyList()))
        assertTrue(edge.x + name.width <= seen.right)
        assertNull(placeName(Rect(350f, 100f, 550f, 300f), name, seen, emptyList()))
        assertNull(placeName(room, name, seen, listOf(room)))
    }
}
