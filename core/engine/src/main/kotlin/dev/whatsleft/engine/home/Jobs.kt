package dev.whatsleft.engine.home

import dev.whatsleft.content.Book
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemCount
import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.Outcome
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.Effort
import dev.whatsleft.engine.gear.GearEvent
import dev.whatsleft.engine.limitsOf
import dev.whatsleft.engine.minusOne
import dev.whatsleft.engine.plusStack
import dev.whatsleft.engine.restore
import dev.whatsleft.engine.scrapFor
import dev.whatsleft.engine.useBy
import dev.whatsleft.model.BookId
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Neighborhood
import dev.whatsleft.model.Survivor

/** Everything there is to do at home now in so many [hours], with what there is to do it with. */
internal fun workActions(state: GameState, content: GameContent, hours: Int): List<HomeAction.Work> =
    content.jobs.values.filter { job -> (job.at == null || job.at in state.home.things) && (job.skill == null || job.skill in state.survivor.skills) }
        .flatMap { job -> content.usesFor(job.result, state).map { HomeAction.Work(job.id, it) } }
        .filter { work ->
            val effort = content.effortOf(work, state)
            effort.hours <= hours && effort.uses.all { part -> state.inReach(part.item) >= part.count }
        }

/** What a job with this [result] can be done on now. That is one null when there is nothing to choose, and nothing at all when it would be of no use. */
private fun GameContent.usesFor(result: Outcome, state: GameState): List<ItemTypeId?> {
    val survivor = state.survivor
    val most = limitsOf(survivor)
    fun once(isUseful: Boolean) = if (isUseful) listOf(null) else emptyList()
    fun each(isUseful: (ItemTypeId) -> Boolean) = (survivor.pack + state.home.stash).map { it.item }.distinct().filter(isUseful)
    return when (result) {
        is Outcome.Rest -> once(survivor.health < most.health)
        is Outcome.Study -> once(!survivor.knows(book(result.book)))
        is Outcome.Grow -> once(state.home.garden < rules.home.garden.ready)
        is Outcome.Harvest -> once(state.home.garden >= rules.home.garden.ready)
        is Outcome.Meal -> if (survivor.energy < most.energy || survivor.health < most.health) each { ItemTag.FOOD in items.getValue(it).tags } else emptyList()
        is Outcome.Build -> once(result.thing !in state.home.things)
        is Outcome.Improve -> each { canImprove(survivor, it) }
        is Outcome.Make -> once(true)
        is Outcome.Strengthen -> once(FenceSide.entries.any { (state.home.boards[it] ?: 0) < rules.home.fence.most })
        is Outcome.BreakUp -> each { items.getValue(it).scrap != null }
    }
}

/** What this work takes with the things that are at home now. */
internal fun GameContent.effortOf(work: HomeAction.Work, state: GameState): Effort {
    val job = jobs.getValue(work.job)
    val easier = job.easier?.takeIf { it.with in state.home.things }
    val stove = if (job.result is Outcome.Meal) state.home.things.mapNotNull { items.getValue(it).cooks }.minOrNull() else null
    return Effort(easier?.hours ?: job.hours, stove ?: easier?.noise ?: job.noise, job.uses.map { if (it.item == rules.home.scrap.item) it.copy(count = scrapFor(it.count, state.survivor)) else it }.filter { it.count > 0 })
}

/** So many are in the pack and the stash. */
private fun GameState.inReach(item: ItemTypeId): Int = (survivor.pack + home.stash).filter { it.item == item }.sumOf { it.count }

internal fun Draft.doWork(work: HomeAction.Work, content: GameContent) {
    when (val result = content.jobs.getValue(work.job).result) {
        is Outcome.Rest -> restore(result.health, energy = 0, content)
        is Outcome.Study -> {
            val book = content.book(result.book)
            changeSurvivor { it.copy(read = it.read + (book.id to (it.read[book.id] ?: 0) + 1)) }
            record(HomeEvent.BookRead(book.id, state.survivor.knows(book)))
        }
        is Outcome.Grow -> grow(result.steps, content)
        is Outcome.Harvest -> {
            val harvest = ItemStack(result.item, result.count)
            changeHome { it.copy(garden = 0, stash = it.stash.plusStack(harvest)) }
            record(HomeEvent.GardenHarvested(harvest))
        }
        is Outcome.Meal -> {
            val food = checkNotNull(work.on)
            takeOne(food)
            record(HomeEvent.MealCooked(food))
            restore(result.health, content.useBy(state.survivor, food).energy + result.energy, content)
        }
        is Outcome.Build -> addThing(result.thing)
        is Outcome.Improve -> improve(checkNotNull(work.on))
        is Outcome.Make -> {
            changeHome { it.copy(stash = it.stash.plusStack(ItemStack(result.item, result.count))) }
            record(HomeEvent.ItemMade(result.item))
        }
        is Outcome.Strengthen -> {
            val boards = content.boardsAdded(result, state.survivor)
            changeHome { home -> home.copy(boards = FenceSide.entries.associateWith { ((home.boards[it] ?: 0) + boards).coerceAtMost(content.rules.home.fence.most) }) }
            record(HomeEvent.FenceBuilt(boards))
        }
        is Outcome.BreakUp -> {
            val broken = checkNotNull(work.on)
            takeOne(broken)
            changeScrap(checkNotNull(content.items.getValue(broken).scrap), content)
        }
    }
}

/** What work takes is gone before it begins. */
internal fun Draft.useUp(parts: List<ItemCount>, content: GameContent) {
    for (part in parts) {
        if (part.item == content.rules.home.scrap.item) {
            changeScrap(-part.count, content)
        } else {
            repeat(part.count) {
                takeOne(part.item)
                record(GearEvent.ItemUsed(part.item))
            }
        }
    }
}

internal fun GameContent.book(id: BookId): Book = rules.home.books.first { it.id == id }

internal fun Survivor.knows(book: Book): Boolean = (read[book.id] ?: 0) >= book.sittings

/** What this [work] puts on every side of the fence when [survivor] does it. */
internal fun GameContent.boardsAdded(work: Outcome.Strengthen, survivor: Survivor): Int = work.boards + rules.home.books.filter(survivor::knows).sumOf { it.boards }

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

/** What was carried here for the home gets its place, the scrap goes to the stash, and no other building has the same any more. */
internal fun Draft.unpackForHome(content: GameContent, neighborhood: Neighborhood, more: List<ItemStack> = emptyList()) {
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
    for (stack in more) {
        if (ItemTag.HOME !in content.items.getValue(stack.item).tags) changeHome { it.copy(stash = it.stash.plusStack(stack)) }
        else if (stack.item !in state.home.things) addThing(stack.item)
    }
    if (state.home.things != before) changeHome { it.copy(places = neighborhood.placesFor(it)) }
}
