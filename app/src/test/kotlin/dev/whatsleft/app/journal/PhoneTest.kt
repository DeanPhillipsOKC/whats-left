package dev.whatsleft.app.journal

import android.app.Application
import android.os.Looper
import androidx.core.content.FileProvider
import dev.whatsleft.app.raid.RaidViewModel
import dev.whatsleft.app.raid.choices
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.town.TownAction
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The app itself with real files, on a phone that isn't there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PhoneTest {
    private val app: Application = RuntimeEnvironment.getApplication()

    /** Waits for what goes on behind the game. */
    private fun <T : Any> waitFor(ask: ((T) -> Unit) -> Unit): T {
        var answer: T? = null
        ask { answer = it }
        val until = System.nanoTime() + 10_000_000_000
        while (answer == null && System.nanoTime() < until) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        return assertNotNull(answer)
    }

    @Test
    fun `an old home opens, a day and a raid are written down, and the journal can be handed over`() {
        val old = File("src/test/resources/homes/version-3.json").readText()
        File(app.filesDir, "home.txt").writeText(old)
        val lives = "2025-12-30 20:15 · an older life"
        File(app.filesDir, "raids.txt").writeText("$lives\n")

        val first = RaidViewModel(app)
        assertEquals(5, first.home.view.day)
        first.choose(HomeAction.Sleep)
        while (first.home.view.lessons.isNotEmpty()) first.choose(first.home.view.lessons.first().learn.choice!!.action)
        first.goOut(first.home.view.town.places.first().go.choice!!.action as TownAction.GoOut)
        first.goIn()
        first.choose(assertNotNull(first.raid).view.choices().first().action)
        val room = first.raid!!.view

        // The app is closed in the building, and opened again.
        val again = RaidViewModel(app)
        assertEquals(room, again.raid!!.view)
        val moves = waitFor<List<Told>> { again.readJournal(it) }
        assertTrue(moves.size >= 3 && moves.last().name == "Bed: Sleep", "$moves")
        val file = waitFor<File> { again.shareJournal(it) }
        assertContains(file.readText(), "Life: $lives")
        assertEquals("content", FileProvider.getUriForFile(app, "${app.packageName}.shared", file).scheme)
        assertEquals("$lives\n", File(app.filesDir, "raids.txt").readText())
    }

    @Test
    fun `a raid and a home that can't be read are kept aside, and so is a raid from before there was a town`() {
        File(app.filesDir, "home.txt").writeText(File("src/test/resources/homes/version-4.json").readText())
        val run = File(app.filesDir, "run.txt")
        run.writeText(File("src/test/resources/raids/before-people.txt").readText())
        val back = RaidViewModel(app)
        assertNull(back.raid)
        assertEquals("Mara", back.home.state.survivor.name)
        assertContains(back.home.news.single(), "back home, as you were before you went out")
        assertEquals(File("src/test/resources/raids/before-people.txt").readText(), File(app.filesDir, "run.txt.unread-1").readText())

        run.writeText("{\"what\":1}\n")
        val home = RaidViewModel(app)
        assertNull(home.raid)
        assertContains(home.home.news.single(), "kept on the phone")
        assertEquals("{\"what\":1}\n", File(app.filesDir, "run.txt.unread-2").readText())

        File(app.filesDir, "home.txt").writeText("half a ho")
        assertContains(RaidViewModel(app).home.news.single(), "could not be opened")
        assertEquals("half a ho", File(app.filesDir, "home.txt.unread-1").readText())
    }
}
