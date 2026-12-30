package dev.whatsleft.engine.indoors

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.canPay
import dev.whatsleft.engine.fight.Blow
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.Scene
import dev.whatsleft.engine.fight.act
import dev.whatsleft.engine.fight.bitersOf
import dev.whatsleft.engine.fight.crowd
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.fight.holding
import dev.whatsleft.engine.fight.others
import dev.whatsleft.engine.fight.reachOf
import dev.whatsleft.engine.fight.walk
import dev.whatsleft.engine.order.Toward
import dev.whatsleft.engine.walking.squaredTo
import dev.whatsleft.engine.walking.waysFrom
import dev.whatsleft.model.Dead
import dev.whatsleft.model.Mood
import dev.whatsleft.model.POINTS_PER_STEP
import dev.whatsleft.model.Place
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.SurvivorId

/** Everybody who is with you does one thing too, right after you. It is always the same few rules, so that you can tell what comes next. */
internal fun Draft.companyActs(content: GameContent, random: RandomStream) {
    for (who in crowd.people.keys - state.you) if (who in crowd.people) protect(who, content, random)
}

/** Stays close to you. Hits what has hold of you first, then what has hold of them, then what comes close. */
private fun Draft.protect(who: SurvivorId, content: GameContent, random: RandomStream) {
    val ground = content.groundOf(raid)
    val at = crowd.people.getValue(who).at
    val you = crowd.people.getValue(state.you).at
    val onYou = crowd.bitersOf(state.you, ground).map { it.id }.toSet()
    val onThem = crowd.bitersOf(who, ground)
    if (onThem.size > MOST_ON_THEM && canPay(content.rules.fight.guardEnergy, state.people.getValue(who))) return act(FightAction.Guard(who), content, random)
    val scene = Scene(state, content, ground, who)
    fun Dead.isWorthIt() = !isHidden && (isDown || mood == Mood.HUNTING)
    // What is already in reach.
    val close = crowd.dead.filter { it.isWorthIt() && ground.canTouch(at, it.at) }
        .sortedWith(compareBy({ it.id !in onYou }, { scene.blow(FightAction.Strike(who, it.id))?.chance != SURE }, { it.health }, { it.id.value }))
    for (dead in close) {
        if (dead.id in onYou && onYou.size > 1 && scene.blow(FightAction.Shove(who, dead.id)) != null) return act(FightAction.Shove(who, dead.id), content, random)
        if (scene.blow(FightAction.Strike(who, dead.id)) != null) return act(FightAction.Strike(who, dead.id), content, random)
    }
    // What is about to be.
    val comes = crowd.inView(ground).filter { it.mood == Mood.HUNTING && it.at.squaredTo(you) <= steps(4) && it.at.squaredTo(at) <= steps(5) }
        .minWithOrNull(compareBy({ it.id !in onYou }, { it.at.squaredTo(you) }, { it.id.value }))
    val strike = comes?.let { FightAction.Strike(who, it.id) }
    if (strike != null) {
        val way = Toward(state, content, strike, who)
        if (way.isPossible && checkNotNull(way.length) <= content.reachOf(who, crowd, ground, state)) {
            walk(who, way.ways.pathTo(checkNotNull(way.place)), content)
            return act(strike, content, random)
        }
    }
    comeBack(who, you, content)
}

/** Within two steps of you, and in the same room. */
private fun Draft.comeBack(who: SurvivorId, you: Place, content: GameContent) {
    val ground = content.groundOf(raid)
    val at = crowd.people.getValue(who).at
    if (at.squaredTo(you) <= CLOSE && ground.canSee(at, you)) return
    val ways = ground.waysFrom(at, crowd.others(who))
    val to = ways.nearest { it.squaredTo(you) <= CLOSE && ground.canSee(it, you) } ?: return
    val next = ways.along(to, content.reachOf(who, crowd, ground, state))
    if (next != at) walk(who, ways.pathTo(next), content)
}

private const val SURE = 100

private const val MOST_ON_THEM = 2

/** Not quite two steps, squared, in points. */
private const val CLOSE = 49

/** So many steps, squared, in points. */
private fun steps(count: Int) = (count * POINTS_PER_STEP).let { it * it }
