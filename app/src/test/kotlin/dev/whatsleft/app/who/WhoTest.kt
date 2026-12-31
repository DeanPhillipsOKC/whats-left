package dev.whatsleft.app.who

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import dev.whatsleft.app.people.of
import dev.whatsleft.app.raid.Drawn
import dev.whatsleft.app.raid.LocalReader
import dev.whatsleft.content.Looks
import dev.whatsleft.model.BackgroundId
import dev.whatsleft.model.Features
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** W-88: who begins a new home. */
class WhoTest : Drawn() {
    private var begun: Newcomer? = null

    private fun choosing(from: Long = 5) {
        var next = from
        show { WhoScreen(content, { next++ }, onBack = {}, onBegin = { begun = it }) }
    }

    @Test
    fun face() {
        var next = 5L
        picture("who-face") { WhoScreen(content, { next++ }, {}, {}) }
    }

    @Test
    fun past() {
        var next = 11L
        picture("who-past", before = { press("That’s me"); chip("Homemaker").performClick() }) { WhoScreen(content, { next++ }, {}, {}) }
    }

    /** Done when, W-88. */
    @Test
    fun `woman or man, face, name and past can all be chosen`() {
        choosing()
        chip("Man").performClick()
        press("Another face")
        chip("Coat").performClick()
        tap("Coat, the next one")
        compose.onNode(hasSetTextAction()).performTextReplacement("Dean the very last")
        chip("Woman").performClick()
        press("That’s me")
        chip("Nurse").performClick()
        press("Begin")
        val who = begun!!
        assertEquals("Dean the ver" to BackgroundId("background.nurse"), who.name to who.background)
        assertTrue(who.features.woman && who.features.canBeDrawn)
    }

    @Test
    fun `nobody begins without a name, and a name goes with the face until somebody types one`() {
        choosing()
        compose.onNode(hasSetTextAction()).performTextReplacement(" ")
        press("That’s me")
        assertTrue(isSeen("Who are you?"))
        tap("Another name")
        press("That’s me")
        press("Begin")
        val who = begun!!
        assertTrue(content.rules.home.names.any { it.name == who.name && it.looks == who.features.looks })
    }

    @Test
    fun `every part goes around, and changes nothing else`() {
        val face = Features.of(9)
        for (part in Part.entries) {
            val all = generateSequence(face) { part.turned(it, 1) }.take(part.count + 1).toList()
            assertEquals(part.title, face, all.last())
            assertEquals(part.title, part.count, all.distinct().size)
            assertTrue(part.title, all.all { it.canBeDrawn })
            assertEquals(part.title, face, part.turned(part.turned(face, -1), 1))
            for (other in Part.entries - part) assertEquals(1, all.map { other.of(it) }.distinct().size)
        }
        for (seed in 1L..200L) {
            val other = Features.of(seed).let { it.withSex(!it.woman, seed + 1) }
            assertNotEquals(Features.of(seed).woman, other.woman)
            assertTrue(other.canBeDrawn && (!other.woman || other.beard == 0))
        }
    }

    @Test
    fun `there is a name for everybody, and never the same one twice`() {
        for (looks in Looks.entries) (1L..50L).fold(null as String?) { last, seed -> content.nameFor(looks, seed * 7919, last).also { assertNotEquals(last, it) } }
        assertTrue(content.rules.home.names.all { it.name.length <= LONGEST_NAME })
    }

    @Test
    fun `no words are cut off, also in large letters`() {
        for (scale in listOf(1f, 1.3f)) {
            val cut = mutableSetOf<String>()
            var next = 3L
            show {
                CompositionLocalProvider(LocalReader provides { text, isCut -> if (isCut) cut += text }, LocalDensity provides Density(LocalDensity.current.density, scale)) { key(scale) { WhoScreen(content, { next++ }, {}, {}) } }
            }
            press("That’s me")
            compose.waitForIdle()
            assertEquals("At $scale", emptySet<String>(), cut)
        }
    }
}
