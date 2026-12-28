package dev.whatsleft.app.home

import androidx.compose.ui.geometry.Offset
import dev.whatsleft.app.raid.Art
import dev.whatsleft.app.raid.BuildPlan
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
import dev.whatsleft.model.Herd
import dev.whatsleft.model.Hold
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
    val hasBench: Boolean,
    val scrap: Int,
    /** What the bench can do. Empty until there is one. */
    val plans: List<BuildPlan>,
    val fire: HomeLook.Fire,
    /** The boards on each side of the fence. */
    val fence: List<Meter>,
    /** Which side the dead in the yard came in at, and what to do about them. Nothing else can be done until they are gone. */
    val inYard: List<FenceSide>,
    val against: Offer?,
    /** How long until the herd comes, and how many on the day itself. */
    val herdNews: String,
    val isHerdDay: Boolean,
    /** Set in the night it comes, and then nothing else counts. */
    val herd: HerdView?,
    /** One line about each thing, on the very first day only. */
    val hints: Map<Spot, String>,
) {
    val deeds: List<Deed> get() = herd?.deeds ?: against?.deeds ?: (stations.map { it.offer } + (pack.items + pack.others).mapNotNull { it.offer }).flatMap { it.deeds } + plans.flatMap { it.offer.deeds } + places.map { it.go } + lessons.map { it.learn }
}

private val HINTS = mapOf(
    Spot.BED to "Sleep ends the day. The bar at the top says who hears you at night.",
    Spot.BOOKS to "A book you have finished helps for as long as you live.",
    Spot.GARDEN to "Vegetables are food you don’t have to go out for.",
    Spot.STOVE to "A hot meal gives twice as much, but smoke is heard. A grill would be quieter.",
    Spot.BENCH to "Everything here is built from scrap. Look for it in rooms behind the first.",
    Spot.FENCE to "Every one of the dead takes a board. The herd brings many.",
    Spot.GATE to "The road takes light too, there and back. Be home before the light is gone.",
)

/** The night of the herd: what is at each side of the fence, and what can be done there. */
data class HerdView(val turnsLeft: Int, val sides: List<HerdSide>, val flee: Deed) {
    val deeds: List<Deed> get() = sides.flatMap { side -> listOf(side.strike) + side.ways.map { it.second } } + flee
}

data class HerdSide(
    val side: FenceSide, val name: String, val boards: Meter,
    /** The health of each that is there. */
    val here: List<Int>,
    /** How many get there next turn. */
    val next: Int,
    val line: String,
    val strike: Deed,
    /** Everything else, each with a short name for its tile. */
    val ways: List<Pair<Hold, Deed>>,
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
        tonight = if (nights == 0) "${engine.herdSize(state)} come tonight" else visitors.size.let { if (it == 0) "nobody hears you" else "$it ${if (it == 1) "comes" else "come"} tonight" },
        visitors = visitors,
        garden = Meter(home.garden, own.garden.ready),
        hasBench = hasBench,
        scrap = engine.scrapLeft(state),
        plans = if (hasBench) weapons.map(::improve) + own.bench.makes.map { made(it.item) } else emptyList(),
        fire = fire,
        fence = FenceSide.entries.map { Meter(home.boards[it] ?: 0, own.fence.most) },
        inYard = home.inYard.map { it.side },
        against = if (home.inYard.isEmpty()) null else yard(),
        herdNews = nights.let { if (it > 0) "Herd in ${count(it, "night")}" else "Herd tonight: ${engine.herdSize(state)}" },
        isHerdDay = nights == 0,
        herd = home.herd?.let(::herd),
        hints = if (home.day == 1 && home.former.isEmpty()) HINTS else emptyMap(),
    )

    private val nights get() = engine.nightsToHerd(state)

    private fun herd(herd: Herd): HerdView {
        val damage = engine.homeStrike(state)
        val rules = own.herd
        return HerdView(
            rules.turns - herd.turn,
            FenceSide.entries.map { side ->
                val boards = home.boards[side] ?: 0
                val here = herd.here.filter { it.side == side }
                val isLured = (herd.lured[side] ?: 0) > herd.turn
                fun hold(how: Hold, name: String, line: String, refused: String, blocked: String? = null, weapon: ItemTypeId? = null) = deed(GameAction.HoldFence(side, how), name, line, refused, blocked, weapon = weapon)
                val full = if (boards >= own.fence.most) "As strong as it gets" else null
                fun adds(how: Hold) = if (boards == 0) "Shuts the gap" else "+${engine.boardsFrom(state, how).coerceAtMost(own.fence.most - boards)} on this side"
                fun has(item: ItemTypeId) = (survivor.pack + home.stash).any { it.item == item }
                val lure = GameAction.HoldFence(side, Hold.LURE)
                HerdSide(
                    side, "${side.title} side", Meter(boards, own.fence.most), here.map { it.health }, herd.coming.count { it.side == side && it.turn == herd.turn + 1 },
                    if (isLured) "Busy with the lure" else if (boards == 0) "The fence is down. They reach you" else if (here.isEmpty()) "Quiet for now" else "${here.size} here, ${count(here.size, "board")} each turn",
                    hold(
                        Hold.STRIKE, "Strike", here.firstOrNull()?.let { if (damage >= it.health) "Kills one of them" else "Hits for $damage. It has ${it.health}" } ?: "",
                        "No strength left", if (here.isEmpty()) "Nobody here yet" else null, engine.strikesWith(state),
                    ),
                    listOfNotNull(
                        Hold.NAIL to hold(Hold.NAIL, "Nail boards", adds(Hold.NAIL), if (has(rules.nail.item)) "No strength left" else "No scrap left", full),
                        Hold.BREATHE to hold(Hold.BREATHE, "Catch breath", "+${own.intruders.breath} energy", ""),
                        if (has(rules.boards.item)) Hold.BOARDS to hold(Hold.BOARDS, "Use boards", adds(Hold.BOARDS), "No strength left", full) else null,
                        if (has(rules.tank)) Hold.TANK to hold(Hold.TANK, "Blow the tank", "Clears this side", "Nobody here yet") else null,
                        if (isLured || FenceSide.entries.any { GameAction.HoldFence(it, Hold.LURE) in legal }) Hold.LURE to deed(lure, "Rig a lure", "Busy for ${rules.lure.turns} turns", "Already busy") else null,
                    ),
                )
            },
            deed(GameAction.Flee, "Back door", "You live. The home pays"),
        )
    }

    private val own get() = rules.home
    private val visitors = engine.visitors(state)
    private val fire = home.things.mapNotNull { content.items.getValue(it).cooks }.minOrNull().let { if (it == null) HomeLook.Fire.WOOD else if (it > 0) HomeLook.Fire.GRILL else HomeLook.Fire.PLATE }

    private val hasBench = own.bench.item in home.things

    /** The best comes first, and what is in hand before that. */
    private val weapons = (survivor.pack + home.stash).map { it.item }.distinct().filter { ItemTag.MELEE in content.items.getValue(it).tags }
        .sortedWith(compareBy({ it != survivor.inHand }, { -engine.attackWith(state, it).damage.run { min + max } }))

    private fun improve(weapon: ItemTypeId): BuildPlan {
        val name = content.items.getValue(weapon).name
        val done = if (engine.canImprove(state, weapon)) null else "Can’t get any better"
        fun way(way: Way, title: String) = job(GameAction.Improve(weapon, way), title, "Hits 1 harder", done)
        return BuildPlan(Offer(name, "Hits for ${engine.attackWith(state, weapon).damage}", way(Way.QUIET, "File it"), way(Way.LOUD, "Forge it")), checkNotNull(Art.of(weapon)), done)
    }

    private fun made(item: ItemTypeId): BuildPlan {
        fun way(way: Way, title: String) = job(GameAction.Make(item, way), title, "Into the stash")
        val offer = Offer(content.items.getValue(item).name, engine.purposeOf(state, item, content), way(Way.QUIET, "Slowly"), way(Way.LOUD, "Fast"))
        return BuildPlan(offer, checkNotNull(Art.of(item)), if (offer.deeds.all { it.choice == null }) offer.left!!.line else null)
    }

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
    private fun job(action: GameAction, name: String, line: String, blocked: String? = null, tool: ItemTypeId? = null): Deed {
        val short = engine.scrap(state, action) > engine.scrapLeft(state)
        return deed(action, name, line, if (short) "Not enough scrap" else if (light == 0) "Too dark for it" else "Too late today", blocked, engine.hours(state, action), tool)
    }

    private fun offer(spot: Spot): Offer = when (spot) {
        Spot.BED -> Offer(
            "Bed", if (nights == 0) "No sleep tonight. The herd is here" else "Safe. This is where you heal",
            if (nights == 0) deed(GameAction.FaceHerd, "Wait for dark", "It begins") else deed(GameAction.Sleep, "Sleep", "+${engine.sleepHealth(state)} health, until morning"),
             job(GameAction.Nap, "Nap", "+${own.nap.health} health", if (survivor.health == limits.health) "You are well" else null))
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
        Spot.BENCH ->
            if (!hasBench) {
                Offer("Workbench", "Not built. It makes better gear", job(GameAction.BuildBench(Way.QUIET), "Build slowly", "Screws only"), job(GameAction.BuildBench(Way.LOUD), "Build fast", "Nails and noise"))
            } else {
                weapons.firstOrNull()?.let { improve(it).offer } ?: made(own.bench.makes.first().item).offer
            }
        Spot.FENCE -> {
            val full = if (home.boards.values.all { it >= own.fence.most } && home.boards.size == FenceSide.entries.size) "As strong as it gets" else null
            val adds = "+${engine.boardsAdded(state)} on every side"
            val drill = own.fence.drill.item.takeIf { it in home.things }
            Offer(
                "Fence", full ?: "Weakest side: ${FenceSide.entries.minOf { home.boards[it] ?: 0 }} of ${own.fence.most} boards",
                job(GameAction.Fortify(Way.QUIET), if (drill != null) "Use the drill" else "Screw boards", adds, full, drill), job(GameAction.Fortify(Way.LOUD), "Hammer boards", adds, full),
            )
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
            label = null, title = head, detail = purpose, urgent = false, choices = emptyList(), item = stack.item, heavy = item.heavy, count = stack.count, slots = engine.slotsUsed(stack),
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
            item.scrap != null -> deed(GameAction.BreakUp(id), "Break up", "+${item.scrap} scrap")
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
        val scrap = if (action is GameAction.HoldFence && action.how == Hold.NAIL) 1 else engine.scrap(state, action)
        val quiet = hours > 0 && noise == 0 && action !is GameAction.GoOut
        return Deed(
            name, shown, Art.of(action, weapon), 0, noise, price, action.takeIf { allowed }?.let { homeChoice(it, price) }, noiseAfter = (home.noise + noise).coerceAtMost(own.noise.max),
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
    val tonight = if (home.herd == null && home.day == home.herdDay && home.day != before.home.day) "The herd is here tonight." else null
    if (action is GameAction.MoveIn || action is GameAction.Flee || action is GameAction.FaceHerd || action is GameAction.HoldFence) return listOfNotNull(herdNews(before, step, content), tonight)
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
            is GameEvent.ThingAdded -> if ((action as? GameAction.BuildBench)?.way == Way.QUIET) "A bench of your own, and nobody heard it." else "Done. Every blow rang down the street."
            is GameEvent.WeaponImproved -> "The ${content.items.getValue(event.item).name.lowercase()} hits harder now."
            is GameEvent.ItemMade -> "${content.items.getValue(event.item).name}, made by hand. It is in the stash."
            is GameEvent.FenceBuilt -> if ((action as? GameAction.Fortify)?.way == Way.QUIET) "Tight, and nobody heard a thing." else "Quick work. You can hear it three streets away."
            is GameEvent.ScrapChanged -> if (event.by > 0) "${event.by} pieces to build with." else null
            is GameEvent.IntruderStruck -> if (!event.died) "It is still up." else if (home.inYard.isEmpty()) "Down. The yard is yours again." else "Down. ${home.inYard.size} to go."
            is GameEvent.HurtAtHome -> "They hurt you for ${event.damage}."
            is GameEvent.HoursPassed -> if (action is GameAction.Nap) "Two quiet hours with your boots off." else null
            else -> null
        }
    } + listOfNotNull(tonight)
}

/** What a turn of that night came to, or the morning after it, or after a death. */
private fun herdNews(before: GameState, step: Step, content: GameContent): String {
    val home = step.state.home
    val events = step.events
    fun name(item: ItemTypeId) = content.items.getValue(item).name.lowercase()
    val lost = events.firstNotNullOfOrNull { it as? GameEvent.HomeDamaged }
    val damage = if (lost == null) "" else if (lost.lost == null) "The fence is down." else "The fence is down, and the ${name(lost.lost!!)} is gone."
    events.firstNotNullOfOrNull { it as? GameEvent.MovedIn }?.let { return "Day ${home.day}. ${it.name} finds the house empty, and stays. $damage" }
    if (lost != null) return "Day ${home.day}. You are back, and they have moved on. $damage"
    events.firstNotNullOfOrNull { it as? GameEvent.HerdLeft }?.let { return "Day ${home.day}. The herd has moved on. One of them had a ${name(it.left)}. It is in the stash." }
    events.firstNotNullOfOrNull { it as? GameEvent.HerdCame }?.let { return "${it.dead} of them tonight. Hold all four sides until dawn." }
    val down = events.filterIsInstance<GameEvent.SideDown>().map { it.side.title.lowercase() }
    val hurt = events.firstNotNullOfOrNull { it as? GameEvent.HurtAtHome }
    val broken = events.firstNotNullOfOrNull { it as? GameEvent.BoardsBroken }
    return listOfNotNull(
        events.firstNotNullOfOrNull { it as? GameEvent.SideCleared }?.let { "${if (it.dead == 1) "One" else it.dead} of them gone in one blow." },
        if (down.isNotEmpty()) "The ${down.joinToString(" and ")} ${if (down.size == 1) "side is" else "sides are"} down!" else null,
        if (hurt != null) "They reach through and hurt you for ${hurt.damage}." else null,
        if (down.isEmpty() && hurt == null) broken?.let { "They tear ${count(it.boards, "board")} off the fence." } ?: "A moment of quiet." else null,
    ).joinToString(" ")
}

internal val FenceSide.title: String get() = name.lowercase().replaceFirstChar { it.uppercase() }
