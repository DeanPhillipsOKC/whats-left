package dev.whatsleft.engine

import dev.whatsleft.content.Book
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.Job
import dev.whatsleft.model.Defense
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Home
import dev.whatsleft.model.Intruder
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Neighborhood
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.Way

/** What takes hours at home, while there is enough light for it. */
internal fun choreActions(state: GameState, content: GameContent): List<GameAction> {
    val rules = content.rules.home
    val survivor = state.survivor
    val most = content.limitsOf(survivor)
    val isReady = state.home.garden >= rules.garden.ready
    return buildList {
        if (survivor.health < most.health) add(GameAction.Nap)
        rules.books.filterNot(survivor::knows).forEach { add(GameAction.Read(it.id)) }
        if (isReady) add(GameAction.Harvest) else Way.entries.forEach { add(GameAction.Tend(it)) }
        if (survivor.energy < most.energy || survivor.health < most.health) {
            (survivor.pack + state.home.stash).map { it.item }.distinct().filter { ItemTag.FOOD in content.items.getValue(it).tags }.forEach { add(GameAction.Cook(it)) }
        }
        if (rules.bench.item !in state.home.things) {
            Way.entries.forEach { add(GameAction.BuildBench(it)) }
        } else {
            val weapons = (survivor.pack + state.home.stash).map { it.item }.distinct().filter { content.canImprove(survivor, it) }
            for (way in Way.entries) {
                weapons.forEach { add(GameAction.Improve(it, way)) }
                rules.bench.makes.forEach { add(GameAction.Make(it.item, way)) }
            }
        }
        if (FenceSide.entries.any { (state.home.boards[it] ?: 0) < rules.fence.most }) Way.entries.forEach { add(GameAction.Fortify(it)) }
        (survivor.pack + state.home.stash).map { it.item }.distinct().filter { content.items.getValue(it).scrap != null }.forEach { add(GameAction.BreakUp(it)) }
    }.filter { content.jobOf(state, it).scrap <= content.scrapAt(state) }.filter { content.jobOf(state, it).hours <= state.lightLeft(content.rules.day, content.rules.hour) }
}

/** The hours and the noise of anything that is done at home. */
internal fun GameContent.jobOf(state: GameState, action: GameAction): Job {
    val home = rules.home
    return when (action) {
        is GameAction.Nap -> home.nap.job
        is GameAction.Read -> book(action).job
        is GameAction.Tend -> tending(action).job
        is GameAction.Harvest -> home.garden.harvest
        is GameAction.Cook -> home.stove.job.copy(noise = state.home.things.mapNotNull { items.getValue(it).cooks }.minOrNull() ?: home.stove.job.noise)
        is GameAction.BuildBench -> home.bench.build.by(action.way)
        is GameAction.Improve -> home.bench.improve.by(action.way)
        is GameAction.Make -> home.bench.makes.first { it.item == action.item }.work.by(action.way)
        is GameAction.Fortify -> if (action.way == Way.QUIET && home.fence.drill.item in state.home.things) home.fence.drill.job else home.fence.work.by(action.way)
        else -> Job(hours = 0)
    }
}

internal fun GameContent.book(action: GameAction.Read): Book = rules.home.books.first { it.id == action.book }

private fun GameContent.tending(action: GameAction.Tend) = if (action.way == Way.QUIET) rules.home.garden.tend else rules.home.garden.pump

internal fun Survivor.knows(book: Book): Boolean = (read[book.id] ?: 0) >= book.sittings

internal fun Draft.doChore(action: GameAction, content: GameContent) {
    val rules = content.rules.home
    when (action) {
        is GameAction.Nap -> restore(rules.nap.health, energy = 0, content)
        is GameAction.Read -> {
            val book = content.book(action)
            changeSurvivor { it.copy(read = it.read + (book.id to (it.read[book.id] ?: 0) + 1)) }
            record(GameEvent.BookRead(book.id, state.survivor.knows(book)))
        }
        is GameAction.Tend -> grow(content.tending(action).growth, content)
        is GameAction.Harvest -> {
            val harvest = rules.garden.gives.let { ItemStack(it.item, it.count) }
            changeHome { it.copy(garden = 0, stash = it.stash.plusStack(harvest)) }
            record(GameEvent.GardenHarvested(harvest))
        }
        is GameAction.Cook -> {
            takeOne(action.item)
            record(GameEvent.MealCooked(action.item))
            restore(rules.stove.health, checkNotNull(content.items.getValue(action.item).use).energy + rules.stove.energy, content)
        }
        is GameAction.BuildBench -> addThing(rules.bench.item)
        is GameAction.Improve -> improve(action.item)
        is GameAction.Make -> {
            changeHome { it.copy(stash = it.stash.plusStack(ItemStack(action.item, 1))) }
            record(GameEvent.ItemMade(action.item))
        }
        is GameAction.Fortify -> {
            val boards = content.boardsAdded(state.survivor)
            changeHome { home -> home.copy(boards = FenceSide.entries.associateWith { ((home.boards[it] ?: 0) + boards).coerceAtMost(rules.fence.most) }) }
            record(GameEvent.FenceBuilt(boards))
        }
        is GameAction.BreakUp -> {
            takeOne(action.item)
            changeScrap(checkNotNull(content.items.getValue(action.item).scrap), content)
        }
        else -> Unit
    }
}

/** From the pack, or else from the stash. */
internal fun Draft.takeOne(item: ItemTypeId) =
    if (state.survivor.pack.any { it.item == item }) {
        changeSurvivor {
            val pack = it.pack.minusOne(item)
            it.copy(pack = pack, inHand = it.inHand.takeIf { held -> pack.any { stack -> stack.item == held } }, worn = it.worn.filter { gear -> pack.any { stack -> stack.item == gear } }.toSet())
        }
    } else {
        changeHome { it.copy(stash = it.stash.minusOne(item)) }
    }

/** All the scrap in the house. */
internal fun GameContent.scrapAt(state: GameState): Int = (state.survivor.pack + state.home.stash).filter { it.item == rules.home.scrap.item }.sumOf { it.count }

/** It is kept in the stash, and what is in the pack goes first. */
internal fun Draft.changeScrap(by: Int, content: GameContent) {
    if (by == 0) return
    val scrap = content.rules.home.scrap.item
    if (by > 0) changeHome { it.copy(stash = it.stash.plusStack(ItemStack(scrap, by))) } else repeat(-by) { takeOne(scrap) }
    record(GameEvent.ScrapChanged(by))
}

/** Every time makes it hit as much harder as a bench in a building does. */
internal fun GameContent.canImprove(survivor: Survivor, weapon: ItemTypeId): Boolean =
    ItemTag.MELEE in items.getValue(weapon).tags && (survivor.honed[weapon] ?: 0) < rules.home.bench.mostTimes

internal fun Draft.improve(weapon: ItemTypeId) {
    changeSurvivor { it.copy(honed = it.honed + (weapon to (it.honed[weapon] ?: 0) + 1)) }
    record(GameEvent.WeaponImproved(weapon))
}

/** What one piece of work puts on every side of the fence. */
internal fun GameContent.boardsAdded(survivor: Survivor): Int = rules.home.fence.adds + rules.home.books.filter(survivor::knows).sumOf { it.boards }

private fun Draft.addThing(item: ItemTypeId) {
    changeHome { it.copy(things = it.things + item) }
    record(GameEvent.ThingAdded(item))
}

internal fun Draft.grow(by: Int, content: GameContent) {
    val to = (state.home.garden + by).coerceAtMost(content.rules.home.garden.ready)
    if (to == state.home.garden) return
    changeHome { it.copy(garden = to) }
    record(GameEvent.GardenGrew(to))
}

internal fun Draft.changeHomeNoise(by: Int, content: GameContent) {
    val from = state.home.noise
    val to = (from + by).coerceIn(0, content.rules.home.noise.max)
    if (to == from) return
    changeHome { it.copy(noise = to) }
    record(GameEvent.HomeNoiseChanged(from, to))
}

/**
 * The side of the fence each of those who come tonight will be at. They stand there from the moment they are drawn, so
 * more noise adds to them and moves nobody.
 */
internal fun visitors(home: Home, content: GameContent): List<FenceSide> {
    val dead = content.rules.home.noise.visits.lastOrNull { home.noise >= it.from }?.dead ?: 0
    val random = RandomStream(home.seed xor RandomStream(VISITS + home.day).nextLong())
    return List(dead) { FenceSide.entries[random.nextInt(FenceSide.entries.size)] }
}

/** Keeps the nights apart from everything else that a seed decides. */
private const val VISITS = 3_000_000L

/** Each of them takes one board and leaves. Only where there is none do they get in. */
internal fun Draft.nightVisit(content: GameContent) {
    val visitors = visitors(state.home, content)
    if (visitors.isEmpty()) return
    var boards = 0
    for (side in visitors) {
        val left = state.home.boards[side] ?: 0
        if (left > 0) {
            boards++
            changeHome { it.copy(boards = it.boards + (side to left - 1)) }
        } else {
            changeHome { it.copy(inYard = it.inYard + Intruder(side, content.rules.home.intruders.health)) }
        }
    }
    record(GameEvent.NightVisit(boards, visitors.size - boards))
}

/** There is always something to do against them. */
internal fun yardActions(state: GameState, content: GameContent): List<GameAction> =
    Defense.entries.map(GameAction::Defend).filter { it.how != Defense.STRIKE || canPay(content.energyFor(it, state.survivor), state.survivor) }

/** A strike at home always hits, as hard as the weapon does at least. */
internal fun GameContent.homeStrike(survivor: Survivor): Int = strikeOf(survivor).damage.min

/** The first of them, and then the others get their turn. They never take the last health: the survivor can always run into the house. */
internal fun Draft.defendYard(action: GameAction.Defend, content: GameContent) {
    val rules = content.rules.home.intruders
    when (action.how) {
        Defense.STRIKE -> {
            val target = state.home.inYard.first()
            val damage = content.homeStrike(state.survivor)
            val left = target.health - damage
            changeHome { it.copy(inYard = listOfNotNull(target.copy(health = left).takeIf { left > 0 }) + it.inYard.drop(1)) }
            record(GameEvent.IntruderStruck(damage, died = left <= 0))
        }
        Defense.BREATHE -> restore(health = 0, rules.breath, content)
    }
    val damage = (state.home.inYard.size * rules.hurts).coerceAtMost(state.survivor.health - 1)
    if (damage > 0) {
        changeSurvivor { it.copy(health = it.health - damage) }
        record(GameEvent.HurtAtHome(damage))
    }
}

/** What was carried here for the home gets its place, the scrap goes to the stash, and no other building has the same any more. */
internal fun Draft.unpackForHome(content: GameContent, neighborhood: Neighborhood) {
    val before = state.home.things
    for (stack in state.survivor.pack.filter { ItemTag.HOME in content.items.getValue(it.item).tags }) {
        changeSurvivor { it.copy(pack = it.pack - stack) }
        if (stack.item in state.home.things) continue
        addThing(stack.item)
    }
    state.survivor.pack.firstOrNull { it.item == content.rules.home.scrap.item }?.let { scrap ->
        changeSurvivor { it.copy(pack = it.pack - scrap) }
        changeHome { it.copy(stash = it.stash.plusStack(scrap)) }
    }
    if (state.home.things != before) changeHome { it.copy(places = neighborhood.placesFor(it)) }
}
