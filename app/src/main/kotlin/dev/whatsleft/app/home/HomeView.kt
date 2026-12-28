package dev.whatsleft.app.home

import androidx.compose.ui.geometry.Offset
import dev.whatsleft.app.raid.Art
import dev.whatsleft.app.raid.Deed
import dev.whatsleft.app.raid.Icon
import dev.whatsleft.app.raid.Icons
import dev.whatsleft.app.raid.Meter
import dev.whatsleft.app.raid.NoiseMark
import dev.whatsleft.app.raid.OUTFITS
import dev.whatsleft.app.raid.Offer
import dev.whatsleft.app.raid.Outfit
import dev.whatsleft.app.raid.PackView
import dev.whatsleft.app.raid.Pick
import dev.whatsleft.app.raid.Subject
import dev.whatsleft.app.raid.doesWhat
import dev.whatsleft.app.raid.forHome
import dev.whatsleft.app.raid.givesBack
import dev.whatsleft.app.raid.homeChoice
import dev.whatsleft.app.raid.learned
import dev.whatsleft.app.raid.nameOf
import dev.whatsleft.app.raid.prizeName
import dev.whatsleft.app.raid.purposeOf
import dev.whatsleft.app.raid.statsOf
import dev.whatsleft.content.Book
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.SleepingWard
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.Step
import dev.whatsleft.model.BuildingTypeId
import dev.whatsleft.model.Defense
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Raid
import dev.whatsleft.model.Way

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
    val noise: Meter,
    /** Where more of the dead come at night. */
    val noiseMarks: List<NoiseMark>,
    /** Who comes tonight, in a few words. */
    val tonight: String,
    /** At which sides of the fence they are. */
    val visitors: List<FenceSide>,
    /** How far the garden is, of all it needs. */
    val garden: Meter,
    val fire: HomeLook.Fire,
    /** The boards on each side of the fence. */
    val fence: List<Meter>,
    /** Which side the dead in the yard came in at, and what to do about them. Nothing else can be done until they are gone. */
    val inYard: List<FenceSide>,
    val against: Offer?,
) {
    val deeds: List<Deed> get() = against?.deeds ?: (stations.map { it.offer } + (pack.items + pack.others).mapNotNull { it.offer }).flatMap { it.deeds } + places.map { it.go } + lessons.map { it.learn }
}

/** A thing at home, at a point of the picture, which is 8 wide and 9 high. Whoever uses it stands at [stand]. */
enum class Spot(val title: String, internal val icon: Icon, val at: Offset, val stand: Offset) {
    BED("Bed", Icons.bed, Offset(1.9f, 4.05f), Offset(2.75f, 4.4f)),
    BOOKS("Books", Icons.book, Offset(1.75f, 6.2f), Offset(2.3f, 5.9f)),
    GARDEN("Garden", Icons.plant, Offset(1.9f, 1.35f), Offset(3.1f, 1.7f)),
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
    /** Set when that is something for the home. */
    val forHome: Int?,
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
        noise = Meter(home.noise, own.noise.max),
        noiseMarks = own.noise.visits.map { NoiseMark(it.from, "${it.dead} come at night") },
        tonight = visitors.size.let { if (it == 0) "nobody hears you" else "$it ${if (it == 1) "comes" else "come"} tonight" },
        visitors = visitors,
        garden = Meter(home.garden, own.garden.ready),
        fire = fire,
        fence = FenceSide.entries.map { Meter(home.boards[it] ?: 0, own.fence.most) },
        inYard = home.inYard.map { it.side },
        against = if (home.inYard.isEmpty()) null else yard(),
    )

    private val own get() = rules.home
    private val visitors = engine.visitors(state)
    private val fire = home.things.mapNotNull { content.items.getValue(it).cooks }.minOrNull().let { if (it == null) HomeLook.Fire.WOOD else if (it > 0) HomeLook.Fire.GRILL else HomeLook.Fire.PLATE }

    private fun yard(): Offer {
        val first = home.inYard.first()
        val damage = engine.homeStrike(state)
        val hurts = home.inYard.size * own.intruders.hurts
        return Offer(
            if (home.inYard.size == 1) "One of them got in" else "${home.inYard.size} of them got in", "Each one hurts you for ${own.intruders.hurts}",
            deed(GameAction.Defend(Defense.STRIKE), "Strike", if (damage >= first.health) "Puts one down" else "Hits for $damage. It has ${first.health}", refused = "No strength left", weapon = engine.strikesWith(state)),
            deed(GameAction.Defend(Defense.BREATHE), "Catch breath", "+${own.intruders.breath} energy, and they hurt for $hurts"),
        )
    }

    private fun read(book: Book): Deed {
        val half = (survivor.read[book.id] ?: 0) in 1..<book.sittings
        val teaches = if (book.sleep > 0) "Sleep heals ${book.sleep} more" else "Boards hold better"
        return job(GameAction.Read(book.id), book.name, if (half) "$teaches. Half read" else teaches, if ((survivor.read[book.id] ?: 0) >= book.sittings) "Learned" else null)
    }

    /** Work that needs light. */
    private fun job(action: GameAction, name: String, line: String, blocked: String? = null): Deed = deed(action, name, line, if (light == 0) "Too dark for it" else "Too late today", blocked, engine.hours(state, action))

    private fun offer(spot: Spot): Offer = when (spot) {
        Spot.BED -> Offer("Bed", "Safe. This is where you heal", deed(GameAction.Sleep, "Sleep", "+${engine.sleepHealth(state)} health, until morning"), job(GameAction.Nap, "Nap", "+${own.nap.health} health", if (survivor.health == limits.health) "You are well" else null))
        Spot.BOOKS -> own.books.map(::read).let { Offer("Books", "Reading makes no sound", it.first(), it.last()) }
        Spot.GARDEN -> {
            val left = own.garden.ready - home.garden
            if (left <= 0) {
                Offer("Garden", "Ready", job(GameAction.Harvest, "Harvest", "${count(own.garden.gives.count, "meal")} for the stash"), null)
            } else {
                Offer(
                    "Garden", "Ready in $left. Grows ${own.garden.perNight} each night",
                    job(GameAction.Tend(Way.QUIET), "Tend by hand", "+${own.garden.tend.growth} growth"), job(GameAction.Tend(Way.LOUD), "Run the pump", "+${own.garden.pump.growth} growth"),
                )
            }
        }
        Spot.STOVE -> {
            val meal = meals().firstOrNull()
            val (name, smoke) = when (fire) {
                HomeLook.Fire.WOOD -> "Wood fire" to "Its smoke is seen from far"
                HomeLook.Fire.GRILL -> "Propane grill" to "Burns clean, little smoke"
                HomeLook.Fire.PLATE -> "Hot plate" to "No smoke, no sound"
            }
            Offer(name, if (meals().isEmpty()) "Nothing to eat" else "$smoke. ${count(meals().sumOf { it.count }, "meal")}", eat(meal), cook(meal))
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

    private fun cook(meal: ItemStack?): Deed {
        val item = meal?.item ?: ANY_MEAL
        val blocked = if (meal == null) "Nothing to eat" else if (survivor.energy == limits.energy && survivor.health == limits.health) "Not hungry" else null
        return job(GameAction.Cook(item), "Cook it", givesBack(own.stove.health, checkNotNull(content.items.getValue(item).use).energy + own.stove.energy), blocked)
    }

    private fun place(raid: Raid): Place {
        val type = content.buildings.getValue(raid.building.type)
        val more = rules.danger.moreDead(home.danger, raid.risky) + rules.danger.strangers.count(home.danger) + ((type.feature as? SleepingWard)?.sleepers ?: 0)
        val dead = type.threats.min + more..type.threats.max + more
        val meal = raid.building.meal.item
        val name = content.items.getValue(meal).name
        val prize = content.prizeName(raid.building)
        return Place(
            type.id, type.name, dead, raid.risky, prize, content.forHome(raid.building)?.let(Art::of), name, checkNotNull(Art.of(meal)),
            "${if (raid.risky) "risky, " else ""}${dead.first} to ${dead.last} dead, $prize, $name" + if (raid.risky) ", more to find" else "",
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
    private fun deed(action: GameAction, name: String, line: String, refused: String = "Not now", blocked: String? = null, hours: Int = 0, weapon: ItemTypeId? = null): Deed {
        val allowed = action in legal && blocked == null
        val price = engine.price(state, action)
        val shown = if (allowed) line else blocked ?: refused
        val noise = if (action is GameAction.GoOut) 0 else engine.cost(state, action).noise
        val quiet = hours > 0 && noise == 0 && action !is GameAction.GoOut
        return Deed(
            name, shown, Art.of(action, weapon), 0, noise, price, action.takeIf { allowed }?.let { homeChoice(it, price) }, noiseAfter = (home.noise + noise).coerceAtMost(own.noise.max),
            words = listOfNotNull(
                name, shown.ifEmpty { null }, if (hours > 0) hours(hours) else null, if (noise > 0) "$noise noise" else if (quiet) "quiet" else null,
                if (price.energy > 0) "${price.energy} energy" else null, if (price.health > 0) "costs ${price.health} health" else null,
            ).joinToString(),
            hours = hours, quiet = quiet,
        )
    }
}

/** For the button while there is nothing to eat. */
private val ANY_MEAL = ItemTypeId("item.canned_beans")

internal fun count(number: Int, what: String) = "$number $what${if (number == 1) "" else "s"}"

/** What just happened at home, in a line or two. */
internal fun homeNews(before: GameState, action: GameAction, step: Step, content: GameContent): List<String> {
    val marks = content.rules.home.noise.visits.map { it.from }
    val home = step.state.home
    return step.events.mapNotNull { event ->
        when (event) {
            is GameEvent.DayBegan -> if (step.events.any { it is GameEvent.NightVisit }) null else "Day ${event.day}. Nobody came. You slept right through."
            is GameEvent.NightVisit -> "Day ${home.day}. " + listOfNotNull(
                "${event.boards + event.gotIn} came because of the noise.",
                if (event.boards > 0) "The fence held, but lost ${count(event.boards, "board")}." else null,
                if (event.gotIn > 0) "${if (event.gotIn == 1) "One" else event.gotIn} got into the yard." else null,
            ).joinToString(" ")
            is GameEvent.ItemUsed -> content.items.getValue(event.item).let { if (ItemTag.FOOD in it.tags) "Cold, and straight from the pack. It works." else "${it.name}. That helps." }
            is GameEvent.MealCooked -> when (step.state.home.noise - before.home.noise) {
                0 -> "Hot food, and the street stays asleep."
                in 1..<15 -> "Hot food. A thin line of smoke, gone in a minute."
                else -> "Hot food. The smoke stands over the roof like a flag."
            }
            is GameEvent.BookRead -> content.rules.home.books.first { it.id == event.book }.let {
                if (!event.finished) "One more sitting, and you know this one." else if (it.sleep > 0) "Learned: a night in bed heals ${it.sleep} more." else "Learned: every board you put up now holds better."
            }
            is GameEvent.GardenGrew -> when ((action as? GameAction.Tend)?.way) {
                Way.QUIET -> "Weeds out, water in. Nobody noticed."
                Way.LOUD -> "The pump rattles down the whole street."
                null -> null
            }
            is GameEvent.GardenHarvested -> "${count(event.stack.count, "meal")} out of your own ground."
            is GameEvent.HomeNoiseChanged -> if (marks.any { it in event.from + 1..event.to }) "Something has turned this way." else null
            is GameEvent.IntruderStruck -> if (!event.died) "It is still up." else if (home.inYard.isEmpty()) "Down. The yard is yours again." else "Down. ${home.inYard.size} to go."
            is GameEvent.HurtAtHome -> "They hurt you for ${event.damage}."
            is GameEvent.HoursPassed -> if (action is GameAction.Nap) "Two quiet hours with your boots off." else null
            else -> null
        }
    }
}
