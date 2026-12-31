package dev.whatsleft.engine.home

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.Price
import dev.whatsleft.engine.Toll
import dev.whatsleft.engine.minusOne
import dev.whatsleft.engine.pay
import dev.whatsleft.engine.priceOf
import dev.whatsleft.engine.restore
import dev.whatsleft.engine.skill
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.Home
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.Neighborhood
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.Survivor

internal fun Draft.passHours(hours: Int) {
    if (hours == 0) return
    changeHome { it.copy(hour = it.hour + hours) }
    record(HomeEvent.HoursPassed(hours))
}

internal fun GameContent.sleepHealth(survivor: Survivor): Int = rules.home.sleep.health + skill(survivor) { sleep } + rules.home.books.filter(survivor::knows).sumOf { it.sleep }

/** One who has nothing left goes hungry, which never takes the last health. */
internal fun GameContent.nightPrice(survivor: Survivor): Price = priceOf(rules.home.sleep.energy, survivor).let { it.copy(health = it.health.coerceAtMost(survivor.health - 1)) }

/**
 * The end of a day, in which everybody at home and everything there has a turn: work, food, the garden, noise, health. Then
 * the next day begins. You have done your own work by then. Nobody is woken or hurt at night, whoever comes to the fence.
 */
internal fun Draft.endDay(content: GameContent, neighborhood: Neighborhood, isVisited: Boolean = true) {
    val atHome = state.people.values.filter { it.id !in raid.team && it.health > 0 }.map { it.id }
    for (id in atHome) if (id != state.you) asSomebody(id) { doTask(content) }
    for (id in atHome) asSomebody(id) { pay(content.nightPrice(state.survivor), Toll.NIGHT) }
    // Before anybody comes, so that what they trample is missing in the morning.
    grow(content.rules.home.garden.perNight, content)
    if (isVisited) nightVisit(content)
    changeHomeNoise(-content.rules.home.noise.fallsPerNight, content)
    for (id in atHome) asSomebody(id) { restore(content.sleepHealth(state.survivor), energy = 0, content) }
    for (id in atHome) changePerson(id) { if (it.healsIn > 1) it.copy(healsIn = it.healsIn - 1) else it.copy(healsIn = 0, wounds = 0) }
    changeHome { it.copy(day = it.day + 1, danger = it.danger + 1, hour = 0, loudRaids = 0) }
    changeHome { it.copy(places = neighborhood.placesFor(it)) }
    record(HomeEvent.DayBegan(state.home.day))
}

/** Somebody's work for the whole day, once, if it can still be done. The light is enough for any job. */
private fun Draft.doTask(content: GameContent) {
    val task = state.survivor.task ?: return
    val work = HomeAction.Work(task.job, task.on)
    if (work !in workActions(state, content, content.rules.day.light)) return
    val effort = content.effortOf(work, state)
    useUp(effort.uses, content)
    doWork(work, content)
    changeHomeNoise(effort.noise, content)
    record(HomeEvent.WorkDone(state.you, task.job))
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

