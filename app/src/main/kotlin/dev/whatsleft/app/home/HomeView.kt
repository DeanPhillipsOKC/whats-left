package dev.whatsleft.app.home

import androidx.compose.ui.geometry.Offset
import dev.whatsleft.app.raid.Art
import dev.whatsleft.app.raid.Deed
import dev.whatsleft.app.raid.Icon
import dev.whatsleft.app.raid.Icons
import dev.whatsleft.app.raid.Meter
import dev.whatsleft.app.raid.OUTFITS
import dev.whatsleft.app.raid.Offer
import dev.whatsleft.app.raid.Outfit
import dev.whatsleft.app.raid.PackView
import dev.whatsleft.app.raid.Pick
import dev.whatsleft.app.raid.Subject
import dev.whatsleft.app.raid.doesWhat
import dev.whatsleft.app.raid.givesBack
import dev.whatsleft.app.raid.homeChoice
import dev.whatsleft.app.raid.learned
import dev.whatsleft.app.raid.nameOf
import dev.whatsleft.app.raid.purposeOf
import dev.whatsleft.app.raid.statsOf
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.SleepingWard
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.Step
import dev.whatsleft.model.BuildingTypeId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Raid

/** Everything the screen shows of the home. */
data class HomeView(
    val day: Int,
    /** The hours of light left today, of all it has. */
    val light: Meter,
    val health: Meter,
    val energy: Meter,
    /** What can be tapped, in the order of the row. */
    val stations: List<Station>,
    /** Where to go. Empty after dark. */
    val places: List<Place>,
    /** What the survivor can get better at. */
    val lessons: List<Lesson>,
    /** The pack, and the stash under it. */
    val pack: PackView,
    val outfit: Outfit,
) {
    val deeds: List<Deed> get() = (stations.map { it.offer } + (pack.items + pack.others).mapNotNull { it.offer }).flatMap { it.deeds } + places.map { it.go } + lessons.map { it.learn }
}

/** A thing at home, at a point of the picture, which is 8 wide and 9 high. Whoever uses it stands at [stand]. */
enum class Spot(val title: String, internal val icon: Icon, val at: Offset, val stand: Offset) {
    BED("Bed", Icons.bed, Offset(1.9f, 4.05f), Offset(2.75f, 4.4f)),
    STOVE("Stove", Icons.fire, Offset(5.9f, 1.3f), Offset(5.05f, 1.5f)),
    GATE("Go out", Icons.out, Offset(4f, 8.75f), Offset(4f, 8.2f)),
}

data class Station(val spot: Spot, val offer: Offer)

/** Something to get better at, and what it does. */
data class Lesson(val name: String, val detail: String, val picture: Int, val learn: Deed)

/** One building to go to, with what is known about it from outside. */
data class Place(
    val type: BuildingTypeId, val building: String, val dead: IntRange, val risky: Boolean,
    /** What it is known for. */
    val prize: String,
    val meal: String, val mealPicture: Int,
    val detail: String, val go: Deed,
)

internal fun homeView(state: GameState, engine: Engine, content: GameContent): HomeView = HomeViewMaker(state, engine, content).build()

private class HomeViewMaker(private val state: GameState, private val engine: Engine, private val content: GameContent) {
    private val rules = content.rules
    private val home = state.home
    private val survivor = state.survivor
    private val limits = engine.limits(state)
    private val legal = engine.legalActions(state).toSet()
    private val light = engine.lightLeft(state)

    fun build() = HomeView(
        day = home.day,
        light = Meter(light, rules.day.light),
        health = Meter(survivor.health, limits.health),
        energy = Meter(survivor.energy, limits.energy),
        stations = Spot.entries.map { Station(it, offer(it)) },
        places = home.places.filter { GameAction.GoOut(it.building.id) in legal }.map(::place),
        lessons = legal.filterIsInstance<GameAction.Learn>().map {
            val skill = content.skills.getValue(it.skill)
            Lesson(skill.name + if (skill.id in survivor.skills) ", again" else "", content.doesWhat(skill), Art.of(skill.id), deed(it, "Learn", ""))
        },
        pack = PackView(
            Meter(survivor.health, limits.health), Meter(survivor.energy, limits.energy),
            survivor.pack.sortedBy { it.item != survivor.inHand && it.item !in survivor.worn }.map { thing(it, stashed = false) }, Meter(engine.slotsUsed(state), limits.packSlots),
            home.stash.map { thing(it, stashed = true) }, "At home", engine.statsOf(state), content.learned(survivor),
        ),
        outfit = survivor.worn.firstNotNullOfOrNull { OUTFITS[it.value] } ?: Outfit.COAT,
    )

    private fun offer(spot: Spot): Offer = when (spot) {
        Spot.BED -> Offer("Bed", "Safe. This is where you heal", deed(GameAction.Sleep, "Sleep", "+${engine.sleepHealth(state)} health, until morning"), null)
        Spot.STOVE -> {
            val meal = meals().firstOrNull()
            Offer("Food", if (meals().isEmpty()) "Nothing to eat" else "${count(meals().sumOf { it.count }, "meal")} in the house", eat(meal), null)
        }
        Spot.GATE -> Offer("Front gate", if (light == 0) "Too dark to go out" else "${count(home.places.size, "place")} you could raid", null, null)
    }

    /** What to eat, with the stash first. */
    private fun meals(): List<ItemStack> = (home.stash + survivor.pack).filter { ItemTag.FOOD in content.items.getValue(it.item).tags }

    private fun eat(meal: ItemStack?): Deed {
        val item = meal?.item ?: ANY_MEAL
        val use = checkNotNull(content.items.getValue(item).use)
        return deed(GameAction.UseItem(item), "Eat it cold", givesBack(use.health, use.energy), blocked = if (meal == null) "Nothing to eat" else if (survivor.energy == limits.energy) "Not hungry" else null)
    }

    private fun place(raid: Raid): Place {
        val type = content.buildings.getValue(raid.building.type)
        val more = rules.danger.moreDead(home.danger, raid.risky) + rules.danger.strangers.count(home.danger) + ((type.feature as? SleepingWard)?.sleepers ?: 0)
        val dead = type.threats.min + more..type.threats.max + more
        val meal = raid.building.meal.item
        val name = content.items.getValue(meal).name
        return Place(
            type.id, type.name, dead, raid.risky, type.prize.name, name, checkNotNull(Art.of(meal)),
            "${if (raid.risky) "risky, " else ""}${dead.first} to ${dead.last} dead, ${type.prize.name}, $name" + if (raid.risky) ", more to find" else "",
            deed(GameAction.GoOut(raid.building.id), "Go there", "And the same back", hours = rules.day.road),
        )
    }

    private fun thing(stack: ItemStack, stashed: Boolean): Subject {
        val item = content.items.getValue(stack.item)
        val head = content.nameOf(stack)
        val purpose = engine.purposeOf(state, stack.item, content)
        return Subject(
            label = null, title = head, detail = purpose, urgent = false, choices = emptyList(), item = stack.item, heavy = item.heavy, count = stack.count,
            tag = if (stashed) null else if (stack.item == survivor.inHand) "In hand" else if (stack.item in survivor.worn) "Worn" else null,
            pick = Pick.Thing(stack.item, onFloor = stashed),
            offer = Offer(head, purpose, use(stack.item, stashed), if (stashed) deed(GameAction.TakeAlong(stack.item), "Take along", "Into your pack", "No room for it") else deed(GameAction.PutAway(stack.item), "Put away", "Stays at home")),
        )
    }

    private fun use(id: ItemTypeId, stashed: Boolean): Deed? {
        val item = content.items.getValue(id)
        val use = item.use
        return when {
            use != null -> deed(GameAction.UseItem(id), if (ItemTag.FOOD in item.tags) "Eat" else "Use", givesBack(use.health, use.energy), "Not needed now")
            stashed -> null
            item.attack != null -> deed(GameAction.HoldItem(id), "Hold", "Takes it in hand", "In your hand")
            item.armor != null && id in survivor.worn -> deed(GameAction.TakeOffItem(id), "Take off", "Quieter without it")
            ItemTag.CLOTHING in item.tags -> deed(GameAction.WearItem(id), "Wear", "Helps while worn", "You wear it")
            else -> null
        }
    }

    /** [refused] says why it can't be done, for as long as that is so. [blocked] does the same and is always shown. */
    private fun deed(action: GameAction, name: String, line: String, refused: String = "Not now", blocked: String? = null, hours: Int = 0): Deed {
        val allowed = action in legal && blocked == null
        val price = engine.price(state, action)
        val shown = if (allowed) line else blocked ?: refused
        return Deed(
            name, shown, Art.of(action), 0, 0, price, action.takeIf { allowed }?.let { homeChoice(it, price) },
            words = listOfNotNull(
                name, shown.ifEmpty { null }, if (hours > 0) hours(hours) else null,
                if (price.energy > 0) "${price.energy} energy" else null, if (price.health > 0) "costs ${price.health} health" else null,
            ).joinToString(),
            hours = hours,
        )
    }
}

/** For the button while there is nothing to eat. */
private val ANY_MEAL = ItemTypeId("item.canned_beans")

internal fun count(number: Int, what: String) = "$number $what${if (number == 1) "" else "s"}"

/** What just happened at home, in a line or two. */
internal fun homeNews(step: Step, content: GameContent): List<String> = step.events.mapNotNull { event ->
    when (event) {
        is GameEvent.DayBegan -> "Day ${event.day}. You slept right through."
        is GameEvent.ItemUsed -> content.items.getValue(event.item).let { if (ItemTag.FOOD in it.tags) "Cold, and straight from the pack. It works." else "${it.name}. That helps." }
        else -> null
    }
}
