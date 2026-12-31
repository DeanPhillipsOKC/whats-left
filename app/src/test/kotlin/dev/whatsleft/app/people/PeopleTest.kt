package dev.whatsleft.app.people

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import dev.whatsleft.app.people.of
import dev.whatsleft.app.raid.figure
import dev.whatsleft.content.Looks
import dev.whatsleft.content.loadContent
import dev.whatsleft.model.Features
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.SurvivorId
import java.lang.management.ManagementFactory
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class PeopleTest {
    private val people = (1L..12L).map { Features.of(it) }

    private fun pixels(wide: Int, high: Int = wide, draw: DrawScope.() -> Unit): IntArray {
        val picture = ImageBitmap(wide, high)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(picture), Size(wide.toFloat(), high.toFloat()), draw)
        return IntArray(wide * high).also { picture.asAndroidBitmap().getPixels(it, 0, wide, 0, 0, wide, high) }
    }

    private fun look(figure: Figure, stance: Stance = Stance(), high: Int = 82) = pixels(150, 170) { Gallery().picture(figure, stance, high).let { drawImage(it.picture, it.corner) } }

    @Test
    fun `every part goes with every head, from every side`() {
        val plain = Features(true, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)
        val parts: List<List<Features>> = listOf(
            SKINS.indices.map { plain.copy(skin = it) }, EYES.indices.map { plain.copy(eyes = it) }, EYE_COLORS.indices.map { plain.copy(eyeColor = it) }, BROWS.indices.map { plain.copy(brows = it) },
            NOSES.indices.map { plain.copy(nose = it) }, MOUTHS.indices.map { plain.copy(mouth = it) }, Hair.entries.indices.map { plain.copy(hair = it) }, HAIR_COLORS.indices.map { plain.copy(hair = 2, hairColor = it) },
            Beard.entries.indices.map { plain.copy(beard = it) }, (0..3).map { plain.copy(age = it) }, Extra.entries.indices.map { plain.copy(extra = it) }, COATS.indices.map { plain.copy(coat = it) },
        )
        for (part in parts) for (head in HEADS.indices) for (woman in listOf(true, false)) {
            // Each one of them looks different from the front.
            assertEquals(part.size, part.map { look(Figure(it.copy(head = head, woman = woman)), high = 130).toList() }.distinct().size)
        }
        for (hair in Hair.entries.indices) for (facing in Facing.entries) for (kind in listOf(null, Kind.SHAMBLER)) {
            assertTrue(look(Figure(plain.copy(hair = hair), kind), Stance(facing)).count { it != 0 } > 1_000)
        }
    }

    @Test
    fun `the same numbers always give the same picture, and different people don't look alike`() {
        fun picture(features: Features) = look(Figure(features), Stance(Facing.HALF_TOWARD)).toList()
        assertEquals(people.map(::picture), people.map(::picture))
        assertEquals(people.size, people.map(::picture).distinct().size)
        assertEquals(1_000, (1L..1_000L).map { Features.of(it) }.distinct().size)
        assertEquals(Features.of("Mara", Looks.WOMAN), Features.of("Mara", Looks.WOMAN))
    }

    /** Done when, W-114: every name in the content has the face that goes with it, and a face that was right before is the same. */
    @Test
    fun `everybody looks like their name says`() {
        val names = loadContent().rules.run { home.names + meetings.names }
        assertTrue(names.size > 50)
        val somebody = Survivor(SurvivorId(1), "", 10, 10, loadContent().rules.survivor.stats, pack = emptyList(), inHand = null, worn = emptySet())
        for ((name, looks) in names) {
            val person = somebody.copy(name = name).figure(Mood.CALM, loadContent()).features
            assertEquals(name, looks == Looks.WOMAN, person.woman)
            if (person.woman) assertEquals(name, 0, person.beard)
            val before = Features.of(name, looks = null)
            if (before.woman == person.woman) assertEquals(name, before, person)
        }
        // Some of them by hand, so that a list that is wrong is noticed.
        fun looks(name: String) = names.single { it.name == name }.looks
        assertEquals(List(5) { Looks.WOMAN }, listOf("Mara", "Nora", "Odette", "Tamsin", "Priya").map(::looks))
        assertEquals(List(5) { Looks.MAN }, listOf("Diego", "Ben", "Arne", "Teo", "Jonas").map(::looks))
    }

    /** Done when, W-116: also for somebody whose name nobody knows, and for the dead. Any haircut is fine. */
    @Test
    fun `no woman has a beard, a mustache or stubble, whoever they are`() {
        val content = loadContent()
        val somebody = Survivor(SurvivorId(1), "", 10, 10, content.rules.survivor.stats, pack = emptyList(), inHand = null, worn = emptySet())
        val strangers = (31..5_000).map { somebody.copy(name = "Stranger $it").figure(Mood.CALM, content).features }
        val chance = (1L..5_000L).map { Features.of(it) } + (1L..5_000L).map { Features.of(it, Looks.WOMAN) }
        val women = (strangers + chance).filter { it.woman }
        assertTrue(women.size > 8_000 && strangers.any { it.woman } && strangers.any { !it.woman })
        assertEquals(emptyList<Features>(), women.filter { it.beard != 0 })
    }

    @Test
    fun `eight directions come from five drawings`() {
        val all = (0..7).map { facing(it * PI.toFloat() / 4) }
        assertEquals(8, all.distinct().size)
        assertEquals(5, all.map { it.first }.distinct().size)
        assertEquals(Facing.SIDE to false, facing(0f))
        assertEquals(Facing.TOWARD to false, facing(PI.toFloat() / 2))
        assertEquals(Facing.SIDE to true, facing(-PI.toFloat()))
        assertEquals(Facing.AWAY to false, facing(PI.toFloat() * 3.5f))
    }

    /** Done when, W-105: without their number, also in the dark. So without color, and as small as they get when the whole building is shown. */
    @Test
    fun `everybody can be told apart without color, as small as they get`() {
        val side = 60
        fun gray(figure: Figure, angle: Float) = pixels(side) {
            drawRect(rgb(0x8A8578))
            person(Gallery(), figure, Offset(30f, 54f), 44f, angle)
        }.map { ((it shr 16 and 255) * 3 + (it shr 8 and 255) * 6 + (it and 255)) / 10 }
        for (angle in listOf(PI / 2, 0.0, -PI / 2)) {
            val all = (listOf(null) + Kind.entries).map { kind -> people.take(4).map { gray(Figure(it, kind, pack = kind == null), angle.toFloat()) } }
            for (one in all.indices) for (other in one + 1 until all.size) for (a in all[one]) for (b in all[other]) {
                val different = a.zip(b).count { (x, y) -> abs(x - y) > 25 }
                assertTrue("$one and $other differ in $different pixels", different > 110)
            }
        }
    }

    @Test
    fun `what somebody holds and wears can be seen from every side`() {
        val plain = Figure(people[0], pack = true)
        for (facing in Facing.entries) {
            val before = look(plain, Stance(facing))
            for (figure in Tool.entries.map { plain.copy(holds = it) } + Wear.entries.map { plain.copy(wears = setOf(it)) }) {
                // A lamp on the head and gloves are small. Behind a pack, a vest only shows at its edges.
                val different = look(figure, Stance(facing)).zip(before.asIterable()).count { (one, other) -> one != other }
                assertTrue("$figure from $facing: $different", different > 20)
            }
        }
    }

    @Test
    fun `only so many pictures are kept`() {
        val gallery = Gallery()
        for (seed in 1L..200L) gallery.picture(Figure(Features.of(seed)), Stance(), 20)
        assertEquals(Gallery.MOST, gallery.size)
    }

    /** What this thread worked. The machine does other things at the same time, and on GitHub that alone made it fail. */
    private fun worked(work: () -> Unit): Duration {
        val clock = ManagementFactory.getThreadMXBean()
        val before = clock.currentThreadCpuTime
        work()
        return (clock.currentThreadCpuTime - before).nanoseconds
    }

    /** Done when, W-105 and W-118: with 16 on the screen, a frame takes less than 8 ms. They walk, so that all of their pictures are needed. */
    @Test
    fun `16 people take less than 8 ms for a frame`() {
        val gallery = Gallery()
        val crowd = List(16) { people[it % people.size] }.mapIndexed { index, features -> Figure(features, Kind.entries.getOrNull(index % 8), index) }
        val picture = ImageBitmap(900, 900)
        val canvas = Canvas(picture)
        val times = (0..400).map { frame ->
            worked {
                CanvasDrawScope().draw(Density(2f), LayoutDirection.Ltr, canvas, Size(900f, 900f)) {
                    crowd.forEachIndexed { index, figure ->
                        person(gallery, figure, Offset(100f + index % 4 * 200 + 60 * sin(frame * 0.02f), 250f + index / 4 * 250), 164f, frame * 0.02f + index, step = listOf(1, 0, -1, 0)[frame / 5 % 4])
                    }
                }
            }
        }
        // Half of them, because the first ones are slow.
        val usual = times.drop(200).sorted().let { it[it.size / 2] }
        println("A frame with twelve: $usual, the slowest with new pictures ${times.drop(20).max()}")
        assertTrue("$usual", usual.inWholeMicroseconds < 8_000)
    }
}
