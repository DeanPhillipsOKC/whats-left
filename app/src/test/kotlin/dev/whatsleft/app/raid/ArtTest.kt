package dev.whatsleft.app.raid

import android.content.res.Resources
import android.graphics.BitmapFactory
import dev.whatsleft.app.R
import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.MoveId
import dev.whatsleft.model.Pace
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.Place
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.SearchCare
import dev.whatsleft.model.SurvivorId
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

    private val you = SurvivorId(0)
    private val here = Place(4, 4)

    private val actions: List<GameAction> = Pace.entries.map { FightAction.Walk(you, here, it) } + SearchCare.entries.map { IndoorAction.Search(you, it) } +
        listOf(
            FightAction.Shove(you, foe), FightAction.Guard(you), FightAction.EndTurn, FightAction.ThrowAt(you, ItemTypeId("item.brick"), foe), FightAction.ThrowTo(you, ItemTypeId("item.glass_bottle"), here), IndoorAction.Unlock(you, door), IndoorAction.PickLock(you, door), IndoorAction.Force(you, door), IndoorAction.SmashWindow(you, door),
            IndoorAction.Shut(you, door), IndoorAction.Open(you, door), IndoorAction.BoardUp(you, door), IndoorAction.TakeDownBoards(you, door), IndoorAction.Leave(you, door), IndoorAction.PullOver(you, RoomId(0), 0),
            IndoorAction.LieLow, IndoorAction.Wait, IndoorAction.Drop(you, knife), IndoorAction.Hold(you, knife), IndoorAction.PickUp(you, knife),
        ) + content.recipes.keys.map { IndoorAction.Make(you, it) }

    @Test
    fun `every item and every action has its own picture`() {
        for (item in content.items.values) assertNotNull(item.name, Art.of(item.id))
        for (action in actions) assertTrue("$action", Art.of(action) != R.drawable.icon_loot)
    }

    @Test
    fun `a strike shows what it is made with`() {
        assertEquals(R.drawable.icon_shove, Art.of(FightAction.Strike(you, foe)))
        assertEquals(R.drawable.icon_strike, Art.of(FightAction.Strike(you, foe), knife))
        assertEquals(R.drawable.icon_crowbar, Art.of(FightAction.Special(you, MoveId("move.hook_leg"), foe), ItemTypeId("item.crowbar")))
        assertEquals(R.drawable.icon_shotgun, Art.of(FightAction.Shoot(you, foe), ItemTypeId("item.shotgun")))
        assertEquals(Art.of(ItemTypeId("item.bandage")), Art.of(IndoorAction.Use(you, ItemTypeId("item.bandage"))))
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
