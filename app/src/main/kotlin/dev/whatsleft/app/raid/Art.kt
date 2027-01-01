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
import dev.whatsleft.content.Crane
import dev.whatsleft.content.Dominoes
import dev.whatsleft.content.Glass
import dev.whatsleft.content.Loft
import dev.whatsleft.content.ThickWalls
import dev.whatsleft.content.Vault
import dev.whatsleft.content.FeatureType
import dev.whatsleft.content.Gas
import dev.whatsleft.content.Lever
import dev.whatsleft.content.SleepingWard
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.gear.GearAction
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.town.TownAction
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.JobId
import dev.whatsleft.model.Order
import dev.whatsleft.model.RecipeId
import dev.whatsleft.model.SearchCare
import dev.whatsleft.model.SkillId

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
        "brick" to R.drawable.icon_brick,
        "glass_bottle" to R.drawable.icon_glass_bottle,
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
        is FightAction -> of(action, weapon)
        is IndoorAction -> of(action, weapon)
        is GearAction -> of(action)
        is HomeAction -> of(action, weapon)
        is TownAction -> of(action)
        else -> null
    } ?: R.drawable.icon_loot

    @DrawableRes
    fun of(recipe: RecipeId): Int = recipes[recipe.value] ?: R.drawable.icon_build

    private fun of(action: FightAction, weapon: ItemTypeId?): Int = when (action) {
        is FightAction.Walk -> R.drawable.icon_walk
        is FightAction.Strike, is FightAction.Shoot, is FightAction.Special -> weapon?.let { of(it) } ?: R.drawable.icon_shove
        is FightAction.Shove -> R.drawable.icon_shove
        is FightAction.Call -> R.drawable.icon_bell
        is FightAction.ThrowAt -> of(action.item) ?: R.drawable.icon_throw
        is FightAction.ThrowTo -> of(action.item) ?: R.drawable.icon_throw
        is FightAction.Guard -> R.drawable.icon_guard
    }

    private fun of(action: IndoorAction, weapon: ItemTypeId?): Int? = when (action) {
        is IndoorAction.Search -> if (action.care == SearchCare.CAREFUL) R.drawable.icon_search_slow else R.drawable.icon_search_fast
        is IndoorAction.LieLow -> R.drawable.icon_slip_past
        is IndoorAction.Wait -> R.drawable.icon_sleep
        is IndoorAction.OpenPrize -> R.drawable.icon_loot
        is IndoorAction.UseFeature -> weapon?.let { of(it) } ?: R.drawable.icon_build
        is IndoorAction.Unlock -> R.drawable.icon_key
        is IndoorAction.PickLock -> R.drawable.icon_screwdriver
        is IndoorAction.Force, is IndoorAction.SmashWindow -> R.drawable.icon_force_door
        is IndoorAction.Leave, is IndoorAction.Open -> R.drawable.icon_walk
        is IndoorAction.Shut, is IndoorAction.PullOver -> R.drawable.icon_shove
        is IndoorAction.TakeDownBoards, is IndoorAction.BoardUp -> R.drawable.icon_boards
        is IndoorAction.Use -> of(action.item)
        is IndoorAction.Hold -> of(action.item)
        is IndoorAction.Wear -> of(action.item)
        is IndoorAction.TakeOff -> of(action.item)
        is IndoorAction.PickUp -> of(action.item)
        is IndoorAction.Drop -> R.drawable.icon_drop
        is IndoorAction.BringAlong -> R.drawable.icon_walk
        is IndoorAction.LeaveBehind -> R.drawable.icon_slip_past
        is IndoorAction.TakePack -> R.drawable.icon_pack
        is IndoorAction.HelpUp -> R.drawable.icon_shove
        is IndoorAction.Shout -> when (action.order) {
            Order.PROTECT -> R.drawable.icon_guard
            Order.SEARCH -> R.drawable.icon_search_slow
            Order.STAY -> R.drawable.icon_sleep
            Order.OUT -> R.drawable.icon_walk
        }
        is IndoorAction.Make -> of(action.recipe)
    }

    private fun of(action: GearAction): Int? = when (action) {
        is GearAction.UseItem -> of(action.item)
        is GearAction.HoldItem -> of(action.item)
        is GearAction.WearItem -> of(action.item)
        is GearAction.TakeOffItem -> of(action.item)
        is GearAction.PutAway, is GearAction.TakeAlong -> R.drawable.icon_pack
    }

    private fun of(action: HomeAction, weapon: ItemTypeId?): Int? = when (action) {
        is HomeAction.Sleep -> R.drawable.icon_sleep
        is HomeAction.Work -> weapon?.let { of(it) } ?: jobs[action.job] ?: R.drawable.icon_build
        is HomeAction.MoveIn, is HomeAction.GoOnAs, is HomeAction.WakeUp -> R.drawable.icon_walk
        is HomeAction.Learn, is HomeAction.Settle, is HomeAction.AllowFalls -> R.drawable.icon_journal
    }

    private val jobs = mapOf(
        "nap" to R.drawable.icon_sleep,
        "read_carpentry" to R.drawable.icon_journal,
        "read_first_aid" to R.drawable.icon_journal,
        "harvest" to R.drawable.icon_vegetables,
        "tend" to R.drawable.icon_work_gloves,
        "pump" to R.drawable.icon_pump,
        "cook" to R.drawable.icon_cook,
        "bench_quiet" to R.drawable.icon_screwdriver,
        "bench_loud" to R.drawable.icon_hammer,
        "improve_quiet" to R.drawable.icon_file,
        "armor_quiet" to R.drawable.icon_file,
        "improve_loud" to R.drawable.icon_forge,
        "armor_loud" to R.drawable.icon_forge,
        "fence_quiet" to R.drawable.icon_screwdriver,
        "fence_loud" to R.drawable.icon_hammer,
        "break_up" to R.drawable.icon_scrap,
    ).mapKeys { JobId("job.${it.key}") }

    private fun of(action: TownAction): Int? = when (action) {
        is TownAction.GoOut, is TownAction.GoHome -> R.drawable.icon_walk
    }

    /** What only one kind of building has. Null for what is no thing in a room. */
    @DrawableRes
    fun of(feature: FeatureType): Int? = when (feature) {
        is Bell -> R.drawable.icon_bell
        is Lever -> R.drawable.icon_lever
        is Alarm -> R.drawable.icon_alarm
        is Bench -> R.drawable.icon_bench
        is Gas -> R.drawable.icon_gas
        is Crane -> R.drawable.icon_lever
        is Loft -> R.drawable.icon_sprint
        is SleepingWard, is Cellar, is Glass, is Vault, is ThickWalls, is Dominoes -> null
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
