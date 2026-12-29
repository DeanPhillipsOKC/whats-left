package dev.whatsleft.engine.home

import dev.whatsleft.content.Book
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.Job
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.limitsOf
import dev.whatsleft.engine.minusOne
import dev.whatsleft.engine.plusStack
import dev.whatsleft.engine.restore
import dev.whatsleft.engine.town.lightLeft
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Home
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Neighborhood
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.Way

/** What takes hours at home, while there is enough light for it. */
internal fun choreActions(state: GameState, content: GameContent): List<HomeAction> {
    val rules = content.rules.home
    val survivor = state.survivor
    val most = content.limitsOf(survivor)
    val isReady = state.home.garden >= rules.garden.ready
    return buildList {
        if (survivor.health < most.health) add(HomeAction.Nap)
        rules.books.filterNot(survivor::knows).forEach { add(HomeAction.Read(it.id)) }
        if (isReady) add(HomeAction.Harvest) else Way.entries.forEach { add(HomeAction.Tend(it)) }
        if (survivor.energy < most.energy || survivor.health < most.health) {
            (survivor.pack + state.home.stash).map { it.item }.distinct().filter { ItemTag.FOOD in content.items.getValue(it).tags }.forEach { add(HomeAction.Cook(it)) }
        }
        if (rules.bench.item !in state.home.things) {
            Way.entries.forEach { add(HomeAction.BuildBench(it)) }
        } else {
            val weapons = (survivor.pack + state.home.stash).map { it.item }.distinct().filter { content.canImprove(survivor, it) }
            for (way in Way.entries) {
                weapons.forEach { add(HomeAction.Improve(it, way)) }
                rules.bench.makes.forEach { add(HomeAction.Make(it.item, way)) }
            }
        }
        if (FenceSide.entries.any { (state.home.boards[it] ?: 0) < rules.fence.most }) Way.entries.forEach { add(HomeAction.Fortify(it)) }
        (survivor.pack + state.home.stash).map { it.item }.distinct().filter { content.items.getValue(it).scrap != null }.forEach { add(HomeAction.BreakUp(it)) }
    }.filter { content.jobOf(state, it).scrap <= content.scrapAt(state) }.filter { content.jobOf(state, it).hours <= state.lightLeft(content.rules.day, content.rules.hour) }
}

/** The hours and the noise of anything that is done at home. */
internal fun GameContent.jobOf(state: GameState, action: HomeAction): Job {
    val home = rules.home
    return when (action) {
        is HomeAction.Nap -> home.nap.job
        is HomeAction.Read -> book(action).job
        is HomeAction.Tend -> tending(action).job
        is HomeAction.Harvest -> home.garden.harvest
        is HomeAction.Cook -> home.stove.job.copy(noise = state.home.things.mapNotNull { items.getValue(it).cooks }.minOrNull() ?: home.stove.job.noise)
        is HomeAction.BuildBench -> home.bench.build.by(action.way)
        is HomeAction.Improve -> home.bench.improve.by(action.way)
        is HomeAction.Make -> home.bench.makes.first { it.item == action.item }.work.by(action.way)
        is HomeAction.Fortify -> if (action.way == Way.QUIET && home.fence.drill.item in state.home.things) home.fence.drill.job else home.fence.work.by(action.way)
        else -> Job(hours = 0)
    }
}

internal fun GameContent.book(action: HomeAction.Read): Book = rules.home.books.first { it.id == action.book }

private fun GameContent.tending(action: HomeAction.Tend) = if (action.way == Way.QUIET) rules.home.garden.tend else rules.home.garden.pump

internal fun Survivor.knows(book: Book): Boolean = (read[book.id] ?: 0) >= book.sittings

internal fun Draft.doChore(action: HomeAction, content: GameContent) {
    val rules = content.rules.home
    when (action) {
        is HomeAction.Nap -> restore(rules.nap.health, energy = 0, content)
        is HomeAction.Read -> {
            val book = content.book(action)
            changeSurvivor { it.copy(read = it.read + (book.id to (it.read[book.id] ?: 0) + 1)) }
            record(HomeEvent.BookRead(book.id, state.survivor.knows(book)))
        }
        is HomeAction.Tend -> grow(content.tending(action).growth, content)
        is HomeAction.Harvest -> {
            val harvest = rules.garden.gives.let { ItemStack(it.item, it.count) }
            changeHome { it.copy(garden = 0, stash = it.stash.plusStack(harvest)) }
            record(HomeEvent.GardenHarvested(harvest))
        }
        is HomeAction.Cook -> {
            takeOne(action.item)
            record(HomeEvent.MealCooked(action.item))
            restore(rules.stove.health, checkNotNull(content.items.getValue(action.item).use).energy + rules.stove.energy, content)
        }
        is HomeAction.BuildBench -> addThing(rules.bench.item)
        is HomeAction.Improve -> improve(action.item)
        is HomeAction.Make -> {
            changeHome { it.copy(stash = it.stash.plusStack(ItemStack(action.item, 1))) }
            record(HomeEvent.ItemMade(action.item))
        }
        is HomeAction.Fortify -> {
            val boards = content.boardsAdded(state.survivor)
            changeHome { home -> home.copy(boards = FenceSide.entries.associateWith { ((home.boards[it] ?: 0) + boards).coerceAtMost(rules.fence.most) }) }
            record(HomeEvent.FenceBuilt(boards))
        }
        is HomeAction.BreakUp -> {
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
    record(HomeEvent.ScrapChanged(by))
}

/** Every time makes it hit as much harder as a bench in a building does. */
internal fun GameContent.canImprove(survivor: Survivor, weapon: ItemTypeId): Boolean =
    ItemTag.MELEE in items.getValue(weapon).tags && (survivor.honed[weapon] ?: 0) < rules.home.bench.mostTimes

internal fun Draft.improve(weapon: ItemTypeId) {
    changeSurvivor { it.copy(honed = it.honed + (weapon to (it.honed[weapon] ?: 0) + 1)) }
    record(HomeEvent.WeaponImproved(weapon))
}

/** What one piece of work puts on every side of the fence. */
internal fun GameContent.boardsAdded(survivor: Survivor): Int = rules.home.fence.adds + rules.home.books.filter(survivor::knows).sumOf { it.boards }

private fun Draft.addThing(item: ItemTypeId) {
    changeHome { it.copy(things = it.things + item) }
    record(HomeEvent.ThingAdded(item))
}

internal fun Draft.grow(by: Int, content: GameContent) {
    val to = (state.home.garden + by).coerceAtMost(content.rules.home.garden.ready)
    if (to == state.home.garden) return
    changeHome { it.copy(garden = to) }
    record(HomeEvent.GardenGrew(to))
}

internal fun Draft.changeHomeNoise(by: Int, content: GameContent) {
    val from = state.home.noise
    val to = (from + by).coerceIn(0, content.rules.home.noise.max)
    if (to == from) return
    changeHome { it.copy(noise = to) }
    record(HomeEvent.HomeNoiseChanged(from, to))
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

/** Each of them breaks one board and walks away. A side with none left costs something small, once a night, and never hurts anybody. */
internal fun Draft.nightVisit(content: GameContent) {
    val dead = visitors(state.home, content).groupingBy { it }.eachCount()
    if (dead.isEmpty()) return
    val sides = FenceSide.entries.mapNotNull { side -> dead[side]?.let { SideVisit(side, it, minOf(it, state.home.boards[side] ?: 0)) } }
    changeHome { home -> home.copy(boards = home.boards + sides.map { it.side to (home.boards[it.side] ?: 0) - it.boards }) }
    val stash = state.home.stash
    val growth = state.home.garden
    repeat(sides.count { it.open }) { pillage(content) }
    val took = stash.mapNotNull { before -> (before.count - state.home.stash.filter { it.item == before.item }.sumOf { it.count }).takeIf { it > 0 }?.let { ItemStack(before.item, it) } }
    record(HomeEvent.NightVisit(sides, growth - state.home.garden, took))
}

/** From the garden while anything grows there, or else from the biggest pile in the stash, where it is missed the least. */
private fun Draft.pillage(content: GameContent) {
    val costs = content.rules.home.openSide
    if (state.home.garden > 0) return changeHome { it.copy(garden = (it.garden - costs.growth).coerceAtLeast(0)) }
    repeat(costs.items) {
        val pile = state.home.stash.maxByOrNull { it.count } ?: return
        changeHome { it.copy(stash = it.stash.minusOne(pile.item)) }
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
