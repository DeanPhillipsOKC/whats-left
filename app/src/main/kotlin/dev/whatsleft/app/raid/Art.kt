package dev.whatsleft.app.raid

import android.content.res.Resources
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import dev.whatsleft.app.R
import dev.whatsleft.content.Alarm
import dev.whatsleft.content.Bell
import dev.whatsleft.content.Bench
import dev.whatsleft.content.Cellar
import dev.whatsleft.content.FeatureType
import dev.whatsleft.content.Gas
import dev.whatsleft.content.Lever
import dev.whatsleft.content.SleepingWard
import dev.whatsleft.model.Defense
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.Hold
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Pace
import dev.whatsleft.model.SearchCare
import dev.whatsleft.model.SkillId
import dev.whatsleft.model.Way

/** The icons that Dean painted, and those of [FeatureType], which were drawn to match them. Each is 256 pixels wide, whatever the phone. */
internal object Art {
    private val items = mapOf(
        "canned_beans" to R.drawable.icon_canned_beans,
        "canned_peaches" to R.drawable.icon_canned_peaches,
        "crackers" to R.drawable.icon_crackers,
        "jerky" to R.drawable.icon_jerky,
        "water_bottle" to R.drawable.icon_water_bottle,
        "water_jug" to R.drawable.icon_water_jug,
        "sports_drink" to R.drawable.icon_sports_drink,
        "antibiotics" to R.drawable.icon_antibiotics,
        "antiseptic" to R.drawable.icon_antiseptic,
        "bandage" to R.drawable.icon_bandage,
        "painkillers" to R.drawable.icon_painkillers,
        "first_aid_kit" to R.drawable.icon_first_aid_kit,
        "kitchen_knife" to R.drawable.icon_strike,
        "baseball_bat" to R.drawable.icon_baseball_bat,
        "hammer" to R.drawable.icon_hammer,
        "crowbar" to R.drawable.icon_crowbar,
        "fire_axe" to R.drawable.icon_fire_axe,
        "pistol" to R.drawable.icon_pistol,
        "shotgun" to R.drawable.icon_shotgun,
        "pistol_rounds" to R.drawable.icon_pistol_rounds,
        "shotgun_shells" to R.drawable.icon_shotgun_shells,
        "flashlight" to R.drawable.icon_flashlight,
        "screwdriver" to R.drawable.icon_screwdriver,
        "rope" to R.drawable.icon_rope,
        "boards" to R.drawable.icon_boards,
        "nails" to R.drawable.icon_nails,
        "duct_tape" to R.drawable.icon_duct_tape,
        "office_key" to R.drawable.icon_key,
        "storeroom_key" to R.drawable.icon_key,
        "stairwell_key" to R.drawable.icon_key,
        "evidence_key" to R.drawable.icon_key,
        "work_gloves" to R.drawable.icon_work_gloves,
        "headlamp" to R.drawable.icon_headlamp,
        "running_shoes" to R.drawable.icon_sprint,
        "leather_jacket" to R.drawable.icon_leather_jacket,
        "board_armor" to R.drawable.icon_board_armor,
        "police_vest" to R.drawable.icon_police_vest,
        "vegetables" to R.drawable.icon_vegetables,
        "propane_grill" to R.drawable.icon_propane_grill,
        "hot_plate" to R.drawable.icon_hot_plate,
        "hand_drill" to R.drawable.icon_hand_drill,
        "workbench" to R.drawable.icon_bench,
        "scrap" to R.drawable.icon_scrap,
        "propane_tank" to R.drawable.icon_propane_tank,
        "machete" to R.drawable.icon_machete,
        "combat_vest" to R.drawable.icon_combat_vest,
        "trauma_kit" to R.drawable.icon_trauma_kit,
    ).mapKeys { ItemTypeId("item.${it.key}") }

    /** Null for an item that has no picture yet, which a test does not allow. */
    @DrawableRes
    fun of(item: ItemTypeId): Int? = items[item]

    /** [weapon] is what a strike or shot is made with. Null means bare hands. */
    @DrawableRes
    fun of(action: GameAction, weapon: ItemTypeId? = null): Int = when (action) {
        is GameAction.Move -> if (action.pace == Pace.SNEAK) R.drawable.icon_sneak else R.drawable.icon_walk
        is GameAction.Search -> if (action.care == SearchCare.CAREFUL) R.drawable.icon_search_slow else R.drawable.icon_search_fast
        is GameAction.LieLow -> R.drawable.icon_slip_past
        is GameAction.OpenPrize -> R.drawable.icon_loot
        is GameAction.UseFeature -> weapon?.let { of(it) } ?: R.drawable.icon_build
        is GameAction.UnlockDoor -> R.drawable.icon_key
        is GameAction.ForceDoor, is GameAction.BreakWindow -> R.drawable.icon_force_door
        is GameAction.Leave, is GameAction.GoOut -> R.drawable.icon_walk
        is GameAction.Sleep, is GameAction.Nap -> R.drawable.icon_sleep
        is GameAction.Read -> R.drawable.icon_journal
        is GameAction.Tend -> if (action.way == Way.QUIET) R.drawable.icon_work_gloves else R.drawable.icon_pump
        is GameAction.Harvest -> R.drawable.icon_vegetables
        is GameAction.Cook -> R.drawable.icon_cook
        is GameAction.BreakUp -> R.drawable.icon_scrap
        is GameAction.BuildBench -> if (action.way == Way.QUIET) R.drawable.icon_screwdriver else R.drawable.icon_hammer
        is GameAction.Improve, is GameAction.Make -> if ((action as? GameAction.Improve)?.way == Way.QUIET || (action as? GameAction.Make)?.way == Way.QUIET) R.drawable.icon_file else R.drawable.icon_forge
        is GameAction.Fortify -> if (action.way == Way.LOUD) R.drawable.icon_hammer else weapon?.let { of(it) } ?: R.drawable.icon_screwdriver
        is GameAction.HoldFence -> when (action.how) {
            Hold.STRIKE -> weapon?.let { of(it) } ?: R.drawable.icon_shove
            Hold.NAIL -> R.drawable.icon_hammer
            Hold.BREATHE -> R.drawable.icon_sleep
            Hold.BOARDS -> R.drawable.icon_boards
            Hold.TANK -> R.drawable.icon_propane_tank
            Hold.LURE -> R.drawable.icon_duct_tape
        }
        is GameAction.FaceHerd -> R.drawable.icon_sleep
        is GameAction.Flee -> R.drawable.icon_sprint
        is GameAction.MoveIn -> R.drawable.icon_walk
        is GameAction.Defend -> if (action.how == Defense.STRIKE) weapon?.let { of(it) } ?: R.drawable.icon_shove else R.drawable.icon_sleep
        is GameAction.Strike, is GameAction.Shoot -> weapon?.let { of(it) } ?: R.drawable.icon_shove
        is GameAction.Shove -> R.drawable.icon_shove
        is GameAction.SlipPast -> R.drawable.icon_slip_past
        is GameAction.SprintPast -> R.drawable.icon_sprint
        is GameAction.UseItem -> of(action.item)
        is GameAction.HoldItem -> of(action.item)
        is GameAction.WearItem -> of(action.item)
        is GameAction.TakeOffItem -> of(action.item)
        is GameAction.TakeItem -> of(action.item)
        is GameAction.PutAway, is GameAction.TakeAlong -> R.drawable.icon_pack
        is GameAction.DropItem -> R.drawable.icon_drop
        is GameAction.Craft -> recipes[action.recipe.value] ?: R.drawable.icon_build
        is GameAction.TakeDownBoards -> R.drawable.icon_boards
        is GameAction.Learn -> R.drawable.icon_journal
    } ?: R.drawable.icon_loot

    /** What only one kind of building has. Null for what is no thing in a room. */
    @DrawableRes
    fun of(feature: FeatureType): Int? = when (feature) {
        is Bell -> R.drawable.icon_bell
        is Lever -> R.drawable.icon_lever
        is Alarm -> R.drawable.icon_alarm
        is Bench -> R.drawable.icon_bench
        is Gas -> R.drawable.icon_gas
        is SleepingWard, is Cellar -> null
    }

    private val skills = mapOf(
        "strong_arms" to R.drawable.icon_baseball_bat,
        "steady_hands" to R.drawable.icon_pistol,
        "light_feet" to R.drawable.icon_sneak,
        "tough" to R.drawable.icon_first_aid_kit,
        "good_lungs" to R.drawable.icon_sprint,
        "deep_pockets" to R.drawable.icon_pack,
        "light_eater" to R.drawable.icon_canned_beans,
        "slippery" to R.drawable.icon_slip_past,
        "keen_eye" to R.drawable.icon_search_slow,
    ).mapKeys { SkillId("skill.${it.key}") }

    @DrawableRes
    fun of(skill: SkillId): Int = skills[skill] ?: R.drawable.icon_journal

    private val recipes = mapOf(
        "recipe.board_up" to R.drawable.icon_boards,
        "recipe.noise_lure" to R.drawable.icon_duct_tape,
        "recipe.board_armor" to R.drawable.icon_board_armor,
    )
}

/** Pictures to draw on a canvas. Each is read from the app once, when it is first needed. */
internal class Album(private val resources: Resources) {
    private val read = mutableMapOf<Int, ImageBitmap>()

    operator fun get(@DrawableRes picture: Int): ImageBitmap = read.getOrPut(picture) { ImageBitmap.imageResource(resources, picture) }
}

/** Only decoration: the words beside it say the same. */
@Composable
internal fun Painted(@DrawableRes picture: Int, modifier: Modifier = Modifier) = Image(painterResource(picture), contentDescription = null, modifier)
