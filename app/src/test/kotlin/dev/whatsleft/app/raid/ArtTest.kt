package dev.whatsleft.app.raid

import android.content.res.Resources
import android.graphics.BitmapFactory
import dev.whatsleft.app.R
import dev.whatsleft.content.loadContent
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Pace
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.SearchCare
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The dots per dp of a Pixel 10 Pro XL at its sharpest. */
private const val SHARPEST = 3.5f

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "xxhdpi")
class ArtTest {
    private val content = loadContent()
    private val resources: Resources = RuntimeEnvironment.getApplication().resources

    private val door = PassageId(1)
    private val foe = EnemyId(1)
    private val knife = ItemTypeId("item.kitchen_knife")

    private val actions = Pace.entries.map { GameAction.Move(door, it) } + SearchCare.entries.map { GameAction.Search(it) } +
        listOf(
            GameAction.UnlockDoor(door), GameAction.ForceDoor(door), GameAction.BreakWindow(door), GameAction.Leave(door),
            GameAction.LieLow, GameAction.Shove(foe), GameAction.SlipPast(door), GameAction.SprintPast(door), GameAction.DropItem(knife), GameAction.TakeDownBoards(door),
        ) + content.recipes.keys.map { GameAction.Craft(it, null) }

    @Test
    fun `every item and every action has its own picture`() {
        for (item in content.items.values) assertNotNull(item.name, Art.of(item.id))
        for (action in actions) assertTrue("$action", Art.of(action) != R.drawable.icon_loot)
    }

    @Test
    fun `a strike shows what it is made with`() {
        assertEquals(R.drawable.icon_shove, Art.of(GameAction.Strike(foe)))
        assertEquals(R.drawable.icon_strike, Art.of(GameAction.Strike(foe), knife))
        assertEquals(R.drawable.icon_shotgun, Art.of(GameAction.Shoot(foe), ItemTypeId("item.shotgun")))
        assertEquals(Art.of(ItemTypeId("item.bandage")), Art.of(GameAction.UseItem(ItemTypeId("item.bandage"))))
    }

    @Test
    fun `no picture is blurry on a big button`() {
        for (picture in content.items.keys.mapNotNull { Art.of(it) } + actions.map { Art.of(it) }) {
            // As it is in the app, and not scaled to the screen first.
            val image = BitmapFactory.decodeResource(resources, picture)
            assertTrue(resources.getResourceName(picture), image.width >= 50 * SHARPEST && image.height >= 50 * SHARPEST)
        }
    }
}
