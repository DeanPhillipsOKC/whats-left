package dev.whatsleft.engine.home

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.Price
import dev.whatsleft.engine.priceOf
import dev.whatsleft.engine.restore
import dev.whatsleft.engine.skill
import dev.whatsleft.model.Neighborhood
import dev.whatsleft.model.Survivor

internal fun Draft.passHours(hours: Int) {
    if (hours == 0) return
    changeHome { it.copy(hour = it.hour + hours) }
    record(HomeEvent.HoursPassed(hours))
}

internal fun GameContent.sleepHealth(survivor: Survivor): Int = rules.home.sleep.health + skill(survivor) { sleep } + rules.home.books.filter(survivor::knows).sumOf { it.sleep }

/** One who has nothing left goes hungry, which never takes the last health. */
internal fun GameContent.nightPrice(survivor: Survivor): Price = priceOf(rules.home.sleep.energy, survivor).let { it.copy(health = it.health.coerceAtMost(survivor.health - 1)) }

/** Nobody is woken or hurt at night, whoever comes to the fence. */
internal fun Draft.sleep(content: GameContent, neighborhood: Neighborhood) {
    restore(content.sleepHealth(state.survivor), energy = 0, content)
    growOverNight(content)
    nightVisit(content)
    newDay(content, neighborhood)
}

/** Before anybody comes, so that what they trample is missing in the morning. */
internal fun Draft.growOverNight(content: GameContent) = grow(content.rules.home.garden.perNight, content)

/** What every night does to a home, whoever was in it. */
internal fun Draft.newDay(content: GameContent, neighborhood: Neighborhood) {
    changeHomeNoise(-content.rules.home.noise.fallsPerNight, content)
    changeHome { it.copy(day = it.day + 1, danger = it.danger + 1, hour = 0, loudRaids = 0) }
    changeHome { it.copy(places = neighborhood.placesFor(it)) }
    record(HomeEvent.DayBegan(state.home.day))
}
