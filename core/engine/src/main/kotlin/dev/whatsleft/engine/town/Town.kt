package dev.whatsleft.engine.town

import dev.whatsleft.content.DayRules
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.HourRules
import dev.whatsleft.content.openPlaces
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.home.bringHome
import dev.whatsleft.engine.home.changeHomeNoise
import dev.whatsleft.engine.home.markPlace
import dev.whatsleft.engine.home.passHours
import dev.whatsleft.engine.home.unpackForHome
import dev.whatsleft.engine.indoors.sayGoodbye
import dev.whatsleft.engine.indoors.withPlaces
import dev.whatsleft.engine.raid.hoursInside
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Neighborhood
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStream

/** The hours of light that are left today, also while the survivor is in a building. */
internal fun GameState.lightLeft(day: DayRules, hour: HourRules): Int =
    (day.light - home.hour - if (raid.status == RaidStatus.ACTIVE) hoursInside(hour) else 0).coerceAtLeast(0)

/**
 * Every place that isn't empty, from home or from in front of another building. Nobody sets out in the dark, or while somebody else is out.
 * The way home is always there.
 */
internal fun outActions(state: GameState, content: GameContent): List<TownAction> {
    val isDark = state.lightLeft(content.rules.day, content.rules.hour) == 0
    val places = if (state.raid.team.isNotEmpty() || isDark) emptyList() else content.openPlaces(state.home).map { TownAction.GoOut(it.number) }
    return if (state.isOutside) places + TownAction.GoHome else places
}

/** The survivor is carried over, and the clock and the noise of the building start fresh. */
internal fun Draft.goOut(action: TownAction.GoOut, content: GameContent, neighborhood: Neighborhood, random: RandomStream) {
    val place = neighborhood.open(state.home, action.to)
    val hours = content.town.hours(state.at, action.to)
    // One that was left behind is no longer the one that turns up later.
    changeSurvivor { it.copy(honed = it.honed.filterKeys { weapon -> it.pack.any { stack -> stack.item == weapon } || state.home.stash.any { stack -> stack.item == weapon } }) }
    standAt(null)
    changeRaid { place.copy(startedAt = state.turn, team = listOf(state.you)) }
    changeHome { it.copy(searched = it.searched + (action.to to it.day)) }
    changeRaid { content.withPlaces(state, random).raid }
    passHours(hours)
    record(TownEvent.BuildingEntered(action.to))
}

/** Everything about the building ends at its door. Whoever came along brings what they have for you past your home. An hour that has begun counts as a whole one. */
internal fun Draft.comeOut(content: GameContent) {
    val turns = content.rules.hour.turns
    passHours((state.turn - raid.startedAt + turns - 1) / turns)
    markPlace()
    val noise = content.rules.home.noise
    // However many places somebody goes to, their noise alone never brings anybody to a quiet home.
    if (raid.loudest >= noise.loudFrom) {
        if (state.home.loudRaids == 0) changeHomeNoise(noise.afterLoudRaid, content)
        changeHome { it.copy(loudRaids = it.loudRaids + 1) }
    }
    for (stack in sayGoodbye(content)) bringHome(stack, content)
    standAt(raid.building.id)
}

internal fun Draft.goHome(content: GameContent) {
    passHours(content.town.hours(state.at, null))
    standAt(null)
    if (state.home.hour > content.rules.day.light) changeHomeNoise(content.rules.home.noise.afterDark, content)
    unpackForHome(content)
    record(TownEvent.CameHome(state.home.hour))
}
