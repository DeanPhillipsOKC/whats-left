package dev.whatsleft.app.home

import androidx.compose.ui.geometry.Offset
import dev.whatsleft.app.people.Figure
import dev.whatsleft.app.people.Mood
import dev.whatsleft.app.raid.Art
import dev.whatsleft.app.raid.BuildPlan
import dev.whatsleft.app.raid.Choice
import dev.whatsleft.app.raid.Deed
import dev.whatsleft.app.raid.Icon
import dev.whatsleft.app.raid.Icons
import dev.whatsleft.app.raid.Later
import dev.whatsleft.app.raid.Meter
import dev.whatsleft.app.raid.NoiseMark
import dev.whatsleft.app.raid.Offer
import dev.whatsleft.app.raid.PackView
import dev.whatsleft.app.raid.title
import dev.whatsleft.app.raid.Pick
import dev.whatsleft.app.raid.Subject
import dev.whatsleft.app.raid.Tally
import dev.whatsleft.app.raid.doesWhat
import dev.whatsleft.app.raid.figure
import dev.whatsleft.app.raid.forHome
import dev.whatsleft.app.raid.givesBack
import dev.whatsleft.app.raid.learned
import dev.whatsleft.app.raid.nameOf
import dev.whatsleft.app.raid.noteOf
import dev.whatsleft.app.raid.prizeName
import dev.whatsleft.app.raid.purposeOf
import dev.whatsleft.app.raid.statsOf
import dev.whatsleft.app.who.Past
import dev.whatsleft.app.who.PersonPage
import dev.whatsleft.app.who.pastOf
import dev.whatsleft.app.who.personPage
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.Job
import dev.whatsleft.content.Outcome
import dev.whatsleft.content.SleepingWard
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.Step
import dev.whatsleft.engine.gear.GearAction
import dev.whatsleft.engine.gear.GearEvent
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.home.HomeEvent
import dev.whatsleft.engine.home.SideVisit
import dev.whatsleft.engine.lineOf
import dev.whatsleft.engine.town.TownAction
import dev.whatsleft.model.BuildingTypeId
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.GameAction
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
    val figure: Figure,
    val noise: Meter,
    /** Where more of the dead come at night. */
    val noiseMarks: List<NoiseMark>,
    /** Who comes tonight, in a few words. */
    val tonight: String,
    /** At which sides of the fence they are. */
    val visitors: List<FenceSide>,
    /** How far the garden is, of all it needs. */
    val garden: Meter,
    val hasBench: Boolean,
    val scrap: Int,
    /** What the bench can do. Empty until there is one. */
    val plans: List<BuildPlan>,
    val fire: HomeLook.Fire,
    /** The boards on each side of the fence. */
    val fence: List<Meter>,
    /** One line about each thing, on the very first day only. */
    val hints: Map<Spot, String>,
    /** All about you. */
    val person: PersonPage,
    /** What you can have been before all this, until you have said it. */
    val pasts: List<PastOffer>,
    /** Next to the health, and before going out: they are wounded, or the next fall is the end. Null while neither is so. */
    val wounded: String? = null,
    /** Before going out. */
    val warning: String? = null,
) {
    val deeds: List<Deed> get() = (stations.map { it.offer } + (pack.items + pack.others).mapNotNull { it.offer }).flatMap { it.deeds } + plans.flatMap { it.offer.deeds } + places.map { it.go } + lessons.map { it.learn } + pasts.map { it.settle }
}

private val HINTS = mapOf(
    Spot.BED to "Sleep ends the day. The bar at the top says who hears you at night.",
    Spot.BOOKS to "A book you have finished helps for as long as you live.",
    Spot.GARDEN to "Vegetables are food you don’t have to go out for.",
    Spot.STOVE to "A hot meal gives twice as much, but smoke is heard. A grill would be quieter.",
    Spot.BENCH to "Everything here is built from scrap. Look for it in rooms behind the first.",
    Spot.FENCE to "Every one of the dead takes a board. Where none are left, they get at the garden or the stash.",
    Spot.GATE to "The road takes light too, there and back. Be home before the light is gone.",
)

/** A thing at home, at a point of the picture, which is 8 wide and 9 high. Whoever uses it stands at [stand]. */
enum class Spot(val title: String, internal val icon: Icon, val at: Offset, val stand: Offset) {
    BED("Bed", Icons.bed, Offset(1.9f, 4.05f), Offset(2.75f, 4.4f)),
    BOOKS("Books", Icons.book, Offset(1.75f, 6.2f), Offset(2.3f, 5.9f)),
    GARDEN("Garden", Icons.plant, Offset(1.9f, 1.35f), Offset(3.1f, 1.7f)),
    STOVE("Stove", Icons.fire, Offset(5.9f, 1.3f), Offset(5.05f, 1.5f)),
    BENCH("Bench", Icons.mallet, Offset(5.85f, 4.08f), Offset(5.3f, 4.85f)),
    FENCE("Fence", Icons.fence, Offset(7.75f, 7.6f), Offset(7.2f, 7.6f)),
    GATE("Go out", Icons.out, Offset(4f, 8.75f), Offset(4f, 8.2f)),
}

data class Station(val spot: Spot, val offer: Offer)

/** Something to get better at, and what it does. */
data class Lesson(val name: String, val detail: String, val picture: Int, val learn: Deed)

/** What you can have been, and the button that says so. */
data class PastOffer(val past: Past, val settle: Deed)

/** One building to go to, with what is known about it from outside. */
data class Place(
    val type: BuildingTypeId, val building: String, val dead: IntRange, val risky: Boolean,
    /** What it is known for. */
    val prize: String,
    /** Set when that is something for the home. */
    val forHome: Int?,
    val meal: String, val mealPicture: Int,
    val detail: String, val go: Deed,
    /** Whose pack lies in there, and in which room. */
    val left: String? = null,
)

internal fun homeView(state: GameState, tally: Tally, engine: Engine, content: GameContent): HomeView = HomeViewMaker(state, tally, engine, content).build()

private class HomeViewMaker(private val state: GameState, private val tally: Tally, private val engine: Engine, private val content: GameContent) {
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
        places = home.places.filter { TownAction.GoOut(it.building.id) in legal }.map(::place),
        lessons = legal.filterIsInstance<HomeAction.Learn>().map {
            val skill = content.skills.getValue(it.skill)
            Lesson(skill.name + if (skill.id in survivor.skills) ", again" else "", content.doesWhat(skill), Art.of(skill.id), deed(it, "Learn", ""))
        },
        pack = PackView(
            Meter(survivor.health, limits.health), Meter(survivor.energy, limits.energy),
            survivor.pack.sortedBy { it.item != survivor.inHand && it.item !in survivor.worn }.map { thing(it, stashed = false) }, Meter(engine.slotsUsed(state), limits.packSlots),
            home.stash.map { thing(it, stashed = true) }, "At home", engine.statsOf(state), content.learned(survivor),
        ),
        figure = figure,
        person = personPage(state, tally, figure, content),
        pasts = legal.filterIsInstance<HomeAction.Settle>().map { PastOffer(content.pastOf(content.backgrounds.getValue(it.background)), deed(it, "That was me", "")) },
        noise = Meter(home.noise, own.noise.max),
        noiseMarks = own.noise.visits.map { NoiseMark(it.from, "${it.dead} come at night") },
        tonight = visitors.size.let { if (it == 0) "nobody hears you" else "$it ${if (it == 1) "comes" else "come"} tonight" },
        visitors = visitors,
        garden = Meter(home.garden, own.garden.ready),
        hasBench = hasBench,
        scrap = engine.scrapLeft(state),
        plans = if (hasBench) weapons.map(::improve) + made else emptyList(),
        fire = fire,
        fence = FenceSide.entries.map { Meter(home.boards[it] ?: 0, own.fence.most) },
        wounded = if (survivor.healsIn > 0) "Wounded, ${count(survivor.healsIn, "night")}" + (if (lastFall) ": a fall kills" else "") else if (lastFall) "A fall kills" else null,
        warning = if (!lastFall) null else if (survivor.healsIn > 0) "You are wounded. If you fall today, you die." else "If you fall, you die.",
        hints = if (home.day == 1 && home.former.isEmpty()) HINTS else emptyMap(),
    )

    private val figure = survivor.figure(Mood.CALM, content)
    private val lastFall = engine.fallsLeft(state) == 0
    private val own get() = rules.home
    private val visitors = engine.visitors(state)
    private val fire = home.things.mapNotNull { content.items.getValue(it).cooks }.minOrNull().let { if (it == null) HomeLook.Fire.WOOD else if (it > 0) HomeLook.Fire.GRILL else HomeLook.Fire.PLATE }

    private val hasBench = own.bench.item in home.things

    /** The best comes first, and what is in hand before that. */
    private val weapons = (survivor.pack + home.stash).map { it.item }.distinct().filter { ItemTag.MELEE in content.items.getValue(it).tags }
        .sortedWith(compareBy({ it != survivor.inHand }, { -engine.attackWith(state, it).hits }))

    private fun improve(weapon: ItemTypeId): BuildPlan {
        val name = content.items.getValue(weapon).name
        val done = if (engine.canImprove(state, weapon)) null else "Can’t get any better"
        val ways = jobs<Outcome.Improve>().map { work(it, "Hits 1 harder", done, weapon) }
        return BuildPlan(Offer(name, "Hits for ${engine.attackWith(state, weapon).hits}", ways.first(), ways.getOrNull(1)), checkNotNull(Art.of(weapon)), done)
    }

    /** What can be made at the bench, each with every way to make it. */
    private val made = jobs<Outcome.Make>().groupBy { (it.result as Outcome.Make).item }.map { (item, ways) ->
        val deeds = ways.map { work(it, "Into the stash") }
        val offer = Offer(content.items.getValue(item).name, engine.purposeOf(state, item, content), deeds.first(), deeds.getOrNull(1))
        BuildPlan(offer, checkNotNull(Art.of(item)), if (offer.deeds.all { it.choice == null }) offer.left!!.line else null)
    }

    private fun read(job: Job): Deed {
        val book = own.books.first { it.id == (job.result as Outcome.Study).book }
        val sittings = survivor.read[book.id] ?: 0
        val teaches = if (book.sleep > 0) "Sleep heals ${book.sleep} more" else "Boards hold better"
        return work(job, if (sittings in 1..<book.sittings) "$teaches. Half read" else teaches, if (sittings >= book.sittings) "Learned" else null)
    }

    /** What there is to do at home with this kind of result. */
    private inline fun <reified R : Outcome> jobs(): List<Job> = content.jobs.values.filter { it.result is R }

    /** Work that needs light. */
    private fun work(job: Job, line: String, blocked: String? = null, on: ItemTypeId? = null): Deed {
        val action = HomeAction.Work(job.id, on)
        val easier = job.easier?.takeIf { it.with in home.things }
        val short = engine.scrap(state, action) > engine.scrapLeft(state)
        return deed(action, easier?.name ?: job.name, line, if (short) "Not enough scrap" else if (light == 0) "Too dark for it" else "Too late today", blocked, engine.hours(state, action), easier?.with)
    }

    private fun offer(spot: Spot): Offer = when (spot) {
        Spot.BED -> Offer(
            "Bed", "Safe. This is where you heal", deed(HomeAction.Sleep, "Sleep", "+${engine.sleepHealth(state)} health, until morning"),
            jobs<Outcome.Rest>().first().let { work(it, "+${(it.result as Outcome.Rest).health} health", if (survivor.health == limits.health) "You are well" else null) },
        )
        Spot.BOOKS -> jobs<Outcome.Study>().map(::read).let { Offer("Books", "Reading makes no sound", it.first(), it.last()) }
        Spot.GARDEN -> {
            val left = own.garden.ready - home.garden
            if (left <= 0) {
                Offer("Garden", "Ready", jobs<Outcome.Harvest>().first().let { work(it, "${count((it.result as Outcome.Harvest).count, "meal")} for the stash") }, null)
            } else {
                val ways = jobs<Outcome.Grow>().map { work(it, "+${(it.result as Outcome.Grow).steps} growth") }
                Offer("Garden", "Ready in $left. Grows ${own.garden.perNight} each night", ways.first(), ways.getOrNull(1))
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
        Spot.BENCH ->
            if (!hasBench) {
                val ways = jobs<Outcome.Build>().filter { (it.result as Outcome.Build).thing == own.bench.item }.map { work(it, if (it.noise == 0) "Screws only" else "Nails and noise") }
                Offer("Workbench", "Not built. It makes better gear", ways.first(), ways.getOrNull(1))
            } else {
                weapons.firstOrNull()?.let { improve(it).offer } ?: made.first().offer
            }
        Spot.FENCE -> {
            val full = if (home.boards.values.all { it >= own.fence.most } && home.boards.size == FenceSide.entries.size) "As strong as it gets" else null
            val ways = jobs<Outcome.Strengthen>().map { work(it, "+${engine.boardsAdded(state, it.result as Outcome.Strengthen)} on every side", full) }
            Offer("Fence", full ?: "Weakest side: ${FenceSide.entries.minOf { home.boards[it] ?: 0 }} of ${own.fence.most} boards", ways.first(), ways.getOrNull(1))
        }
        Spot.GATE -> Offer("Front gate", if (light == 0) "Too dark to go out" else "${count(home.places.size, "place")} you could raid", null, null)
    }

    /** What to eat, with the stash first. */
    private fun meals(): List<ItemStack> = (home.stash + survivor.pack).filter { ItemTag.FOOD in content.items.getValue(it.item).tags }

    private fun eat(meal: ItemStack?): Deed {
        val item = meal?.item ?: ANY_MEAL
        val use = engine.use(state, item)
        return deed(GearAction.UseItem(item), "Eat it cold", givesBack(use.health, use.energy), blocked = if (meal == null) "Nothing to eat" else if (survivor.energy == limits.energy) "Not hungry" else null)
    }

    private fun cook(meal: ItemStack?): Deed {
        val item = meal?.item ?: ANY_MEAL
        val blocked = if (meal == null) "Nothing to eat" else if (survivor.energy == limits.energy && survivor.health == limits.health) "Not hungry" else null
        val job = jobs<Outcome.Meal>().first()
        return (job.result as Outcome.Meal).let { work(job, givesBack(it.health, engine.use(state, item).energy + it.energy), blocked, item) }
    }

    private fun place(raid: Raid): Place {
        val type = content.buildings.getValue(raid.building.type)
        val more = rules.danger.moreDead(home.danger, raid.risky) + rules.danger.strangers.count(home.danger) + ((type.feature as? SleepingWard)?.sleepers ?: 0)
        val dead = type.threats.min + more..type.threats.max + more
        val meal = raid.building.meal.item
        val name = content.items.getValue(meal).name
        val prize = content.prizeName(raid.building)
        val left = home.left.firstOrNull { it.place == raid.building.id }?.packs?.firstOrNull()?.let { pack ->
            val room = content.rooms.getValue(raid.building.rooms.first { it.id == pack.room }.type).name.lowercase()
            pack.title(survivor) + ", in the " + room
        }
        return Place(
            type.id, type.name, dead, raid.risky, prize, content.forHome(raid.building)?.let(Art::of), name, checkNotNull(Art.of(meal)),
            "${left?.let { "$it, " } ?: ""}${if (raid.risky) "risky, " else ""}${dead.first} to ${dead.last} dead, $prize, $name" + if (raid.risky) ", more to find" else "",
            deed(TownAction.GoOut(raid.building.id), "Go there", "And the same back", hours = rules.day.road), left,
        )
    }

    private fun thing(stack: ItemStack, stashed: Boolean): Subject {
        val item = content.items.getValue(stack.item)
        val head = content.nameOf(stack)
        val purpose = engine.purposeOf(state, stack.item, content)
        return Subject(
            label = null, title = head, detail = purpose, item = stack.item, heavy = item.heavy, count = stack.count, slots = engine.slotsUsed(stack),
            tag = if (stashed) null else if (stack.item == survivor.inHand) "In hand" else if (stack.item in survivor.worn) "Worn" else null,
            pick = Pick.Thing(stack.item, onFloor = stashed),
            asked = Later { Offer(head, purpose, use(stack.item, stashed), if (stashed) deed(GearAction.TakeAlong(stack.item), "Take along", "Into your pack", "No room for it") else deed(GearAction.PutAway(stack.item), "Put away", "Stays at home")) },
            note = engine.noteOf(survivor, stack.item, content),
        )
    }

    private fun use(id: ItemTypeId, stashed: Boolean): Deed? {
        val item = content.items.getValue(id)
        val use = if (item.use == null) null else engine.use(state, id)
        return when {
            use != null -> deed(GearAction.UseItem(id), if (ItemTag.FOOD in item.tags) "Eat" else "Use", givesBack(use.health, use.energy), "Not needed now")
            item.scrap != null -> work(jobs<Outcome.BreakUp>().first(), "+${item.scrap} scrap", on = id)
            stashed -> null
            item.attack != null -> deed(GearAction.HoldItem(id), "Hold", "Takes it in hand", "In your hand")
            item.armor != null && id in survivor.worn -> deed(GearAction.TakeOffItem(id), "Take off", "Quieter without it")
            ItemTag.CLOTHING in item.tags -> deed(GearAction.WearItem(id), "Wear", "Helps while worn", "You wear it")
            else -> null
        }
    }

    /** [refused] says why it can't be done, for as long as that is so. [blocked] does the same and is always shown. */
    private fun deed(action: GameAction, name: String, line: String, refused: String = "Not now", blocked: String? = null, hours: Int = 0, weapon: ItemTypeId? = null): Deed {
        val allowed = action in legal && blocked == null
        val price = engine.price(state, action)
        val shown = if (allowed) line else blocked ?: refused
        val noise = if (action is TownAction.GoOut) 0 else engine.cost(state, action).noise
        val scrap = engine.scrap(state, action)
        val quiet = hours > 0 && noise == 0 && action !is TownAction.GoOut
        return Deed(
            name, shown, Art.of(action, weapon), 0, noise, price, action.takeIf { allowed }?.let { Choice(it) }, noiseAfter = (home.noise + noise).coerceAtMost(own.noise.max),
            words = listOfNotNull(
                name, shown.ifEmpty { null }, if (hours > 0) hours(hours) else null, if (scrap > 0) "takes $scrap scrap" else null, if (noise > 0) "$noise noise" else if (quiet) "quiet" else null,
                if (price.energy > 0) "${price.energy} energy" else null, if (price.health > 0) "costs ${price.health} health" else null,
            ).joinToString(),
            hours = hours, quiet = quiet, scrap = scrap,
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
    val job = (action as? HomeAction.Work)?.let { content.jobs.getValue(it.job) }
    val quiet = job?.noise == 0
    if (action is HomeAction.MoveIn) return listOf(strangerNews(step, content))
    return step.events.mapNotNull { event ->
        when (event) {
            is HomeEvent.WokeUp -> "Day ${home.day}. " + (event.by?.let { "$it carried you home, and your pack is here. " } ?: if (before.survivor.pack.isEmpty()) "You made it home. " else "You made it home, and your pack didn’t. ") + "You are wounded."
            is HomeEvent.GoesOn -> "Day ${home.day}. ${before.survivor.name} is dead. ${step.state.survivor.name} goes on."
            is HomeEvent.Settled -> "You were a ${content.backgrounds.getValue(event.background).name.lowercase()}. Some of it is still in your hands."
            is HomeEvent.DayBegan -> if (action is HomeAction.WakeUp || action is HomeAction.GoOnAs || step.events.any { it is HomeEvent.NightVisit }) null else "Day ${event.day}. Nobody came. You slept right through."
            is HomeEvent.NightVisit -> "Day ${home.day}. " + visitNews(event, content)
            is GearEvent.ItemUsed -> content.items.getValue(event.item).let { if (ItemTag.FOOD in it.tags) "Cold, and straight from the pack. It works." else "${it.name}. That helps." }
            is HomeEvent.MealCooked -> when (step.state.home.noise - before.home.noise) {
                0 -> "Hot food, and the street stays asleep."
                in 1..<15 -> "Hot food. A thin line of smoke, gone in a minute."
                else -> "Hot food. The smoke stands over the roof like a flag."
            }
            is HomeEvent.BookRead -> content.rules.home.books.first { it.id == event.book }.let {
                if (!event.finished) "One more sitting, and you know this one." else if (it.sleep > 0) "Learned: a night in bed heals ${it.sleep} more." else "Learned: every board you put up now holds better."
            }
            is HomeEvent.GardenGrew -> if (job == null) null else if (quiet) "Weeds out, water in. Nobody noticed." else "The pump rattles down the whole street."
            is HomeEvent.GardenHarvested -> "${count(event.stack.count, "meal")} out of your own ground."
            is HomeEvent.HomeNoiseChanged -> if (marks.any { it in event.from + 1..event.to }) "Something has turned this way." else null
            is HomeEvent.ThingAdded -> if (quiet) "A bench of your own, and nobody heard it." else "Done. Every blow rang down the street."
            is HomeEvent.WeaponImproved -> "The ${content.items.getValue(event.item).name.lowercase()} hits harder now."
            is HomeEvent.ItemMade -> "${content.items.getValue(event.item).name}, made by hand. It is in the stash."
            is HomeEvent.FenceBuilt -> if (quiet) "Tight, and nobody heard a thing." else "Quick work. You can hear it three streets away."
            is HomeEvent.ScrapChanged -> if (event.by > 0) "${event.by} pieces to build with." else null
            is HomeEvent.HoursPassed -> if (job?.result is Outcome.Rest) "Two quiet hours with your boots off." else null
            else -> null
        }
    }
}

/** Who came at night, to which side, and what it cost. */
private fun visitNews(visit: HomeEvent.NightVisit, content: GameContent): String {
    fun names(sides: List<SideVisit>) = sides.map { it.side.name.lowercase() }.let { all -> (all.dropLast(1).joinToString().ifEmpty { null }?.let { "$it and " } ?: "") + all.last() + if (all.size == 1) " side" else " sides" }
    val dead = visit.sides.sumOf { it.dead }
    val boards = visit.sides.sumOf { it.boards }
    val open = visit.sides.filter { it.open }
    val lost = listOfNotNull(
        if (visit.growth > 0) "trampled the garden" else null,
        if (visit.took.isNotEmpty()) "got at the stash: ${visit.took.joinToString { content.nameOf(it).lowercase() }}" else null,
    ).joinToString(" and ")
    val broke = "They broke ${count(boards, "board")}"
    return "The noise brought $dead to the ${names(visit.sides)}. " + when {
        lost.isEmpty() -> if (boards > 0) "$broke and walked away." else "They walked away."
        boards > 0 -> "$broke, and with none left on the ${names(open)}, they $lost."
        else -> "With no boards there, they $lost."
    }
}

/** The morning after a death. */
private fun strangerNews(step: Step, content: GameContent): String {
    val lost = step.events.firstNotNullOf { it as? HomeEvent.HomeDamaged }.lost
    val damage = if (lost == null) "The fence is down." else "The fence is down, and the ${content.items.getValue(lost).name.lowercase()} is gone."
    val stranger = step.state.survivor
    val was = stranger.background?.let { ", who was a ${content.backgrounds.getValue(it).name.lowercase()}," } ?: ""
    return "Day ${step.state.home.day}. ${stranger.name}$was moves in. " + (content.lineOf(stranger, step.state)?.let { "“$it” " } ?: "") + damage
}
