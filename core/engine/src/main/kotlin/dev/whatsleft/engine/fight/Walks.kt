package dev.whatsleft.engine.fight

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.indoors.lookAround
import dev.whatsleft.model.Place
import dev.whatsleft.model.SurvivorId

/** Along this [path], which can be heard by nobody. */
internal fun Draft.walk(who: SurvivorId, path: List<Place>, content: GameContent) {
    val before = listOf(crowd.people.getValue(who).at) + path
    changeStand(who) { it.copy(at = path.last(), facing = before[before.size - 2].facingTo(path.last(), it.facing)) }
    record(FightEvent.PersonWalked(who, path))
    lookAround(content)
}
