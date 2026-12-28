package dev.whatsleft.engine

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Mending
import dev.whatsleft.content.RecipePart
import dev.whatsleft.model.Comer
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Herd
import dev.whatsleft.model.Hold
import dev.whatsleft.model.Home
import dev.whatsleft.model.Intruder
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Life
import dev.whatsleft.model.Neighborhood
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.SurvivorId
import dev.whatsleft.model.shuffled

/** How many would come if it was tonight. */
internal fun GameContent.herdSize(home: Home): Int = rules.home.herd.run { dead + home.noise / perNoise + home.herds * perHerd }

internal fun Home.isHerdDay() = day >= herdDay

/** Who comes where follows from the seed and the day, and every side gets its share. */
internal fun Draft.faceHerd(content: GameContent) {
    val size = content.herdSize(state.home)
    val turns = content.rules.home.herd.turns
    val random = RandomStream(state.home.seed xor RandomStream(HERDS + state.home.day).nextLong())
    val sides = List(size / FenceSide.entries.size + 1) { random.shuffled(FenceSide.entries) }.flatten().take(size)
    // The last ones get there one turn before dawn.
    val comers = sides.mapIndexed { index, side -> Comer(side, index * (turns - 1) / size) }
    changeHome { it.copy(herd = Herd(turn = 0, size, here = emptyList(), comers)) }
    record(GameEvent.HerdCame(size))
    arrive(content)
}

/** Keeps those nights apart from everything else that a seed decides. */
private const val HERDS = 5_000_000L

private fun Draft.changeHerd(change: (Herd) -> Herd) = changeHome { it.copy(herd = change(checkNotNull(it.herd))) }

private fun Draft.arrive(content: GameContent) = changeHerd { herd ->
    val (now, later) = herd.coming.partition { it.turn <= herd.turn }
    herd.copy(here = herd.here + now.map { Intruder(it.side, content.rules.home.intruders.health) }, coming = later)
}

/** Leaving by the back door always works, and so does catching one's breath. */
internal fun herdActions(state: GameState, content: GameContent): List<GameAction> {
    val herd = checkNotNull(state.home.herd)
    val rules = content.rules.home.herd
    return FenceSide.entries.flatMap { side ->
        val hasDead = herd.here.any { it.side == side }
        val hasRoom = (state.home.boards[side] ?: 0) < content.rules.home.fence.most
        Hold.entries.filter { how ->
            when (how) {
                Hold.STRIKE -> hasDead
                Hold.NAIL -> hasRoom && state.owns(rules.nail.item)
                Hold.BREATHE -> true
                Hold.BOARDS -> hasRoom && state.owns(rules.boards.item)
                Hold.TANK -> hasDead && state.owns(rules.tank)
                Hold.LURE -> (herd.lured[side] ?: 0) <= herd.turn && content.partsOfLure().all { state.owns(it.item, it.count) }
            }
        }.map { GameAction.HoldFence(side, it) }
    }.filter { canPay(content.energyFor(it, state.survivor), state.survivor) } + GameAction.Flee
}

internal fun GameContent.partsOfLure(): List<RecipePart> = recipes.getValue(rules.home.herd.lure.recipe).uses

private fun GameState.owns(item: ItemTypeId, count: Int = 1) = (survivor.pack + home.stash).filter { it.item == item }.sumOf { it.count } >= count

/** What one of these puts up, for somebody who may know carpentry. */
internal fun GameContent.boardsFrom(mending: Mending, survivor: Survivor): Int = mending.boards * boardsAdded(survivor) / rules.home.fence.adds

/** One turn of the night: what the survivor does, then the dead who are there, and then the next ones. */
internal fun Draft.holdFence(action: GameAction.HoldFence, content: GameContent, neighborhood: Neighborhood) {
    val rules = content.rules.home.herd
    val side = action.side
    when (action.how) {
        Hold.STRIKE -> {
            val target = checkNotNull(state.home.herd).here.first { it.side == side }
            val damage = content.homeStrike(state.survivor)
            val left = target.health - damage
            changeHerd { herd ->
                val at = herd.here.indexOf(target)
                herd.copy(here = herd.here.take(at) + listOfNotNull(target.copy(health = left).takeIf { left > 0 }) + herd.here.drop(at + 1))
            }
            record(GameEvent.IntruderStruck(damage, died = left <= 0))
        }
        Hold.NAIL -> mend(side, rules.nail, content)
        Hold.BOARDS -> mend(side, rules.boards, content)
        Hold.BREATHE -> restore(health = 0, content.rules.home.intruders.breath, content)
        Hold.TANK -> {
            takeOne(rules.tank)
            val dead = checkNotNull(state.home.herd).here.count { it.side == side }
            changeHerd { herd -> herd.copy(here = herd.here.filter { it.side != side }) }
            record(GameEvent.SideCleared(side, dead))
        }
        Hold.LURE -> {
            content.partsOfLure().forEach { part -> repeat(part.count) { takeOne(part.item) } }
            changeHerd { it.copy(lured = it.lured + (side to it.turn + rules.lure.turns)) }
            record(GameEvent.SideLured(side))
        }
    }
    theyAct(content)
    if (state.survivor.health <= 0) return
    changeHerd { it.copy(turn = it.turn + 1) }
    if (checkNotNull(state.home.herd).turn >= rules.turns) dawn(content, neighborhood) else arrive(content)
}

private fun Draft.mend(side: FenceSide, mending: Mending, content: GameContent) {
    takeOne(mending.item)
    val before = state.home.boards[side] ?: 0
    val after = (before + content.boardsFrom(mending, state.survivor)).coerceAtMost(content.rules.home.fence.most)
    changeHome { it.copy(boards = it.boards + (side to after)) }
    record(GameEvent.SideNailed(side, after - before))
}

/** Each breaks a board of their side, or reaches through where there is none. */
private fun Draft.theyAct(content: GameContent) {
    val herd = checkNotNull(state.home.herd)
    var broken = 0
    var damage = 0
    for (dead in herd.here) {
        if ((herd.lured[dead.side] ?: 0) > herd.turn) continue
        val left = state.home.boards[dead.side] ?: 0
        if (left == 0) {
            damage += content.rules.home.intruders.hurts
            continue
        }
        broken++
        changeHome { it.copy(boards = it.boards + (dead.side to left - 1)) }
        if (left == 1) record(GameEvent.SideDown(dead.side))
    }
    if (broken > 0) record(GameEvent.BoardsBroken(broken))
    if (damage == 0) return
    changeSurvivor { it.copy(health = (it.health - damage).coerceAtLeast(0)) }
    record(GameEvent.HurtAtHome(damage))
}

private fun Draft.dawn(content: GameContent, neighborhood: Neighborhood) {
    val leaves = content.rules.home.herd.leaves
    // What this home doesn't have yet comes first.
    val left = leaves.firstOrNull { !state.owns(it) } ?: leaves.last()
    changeHome { it.copy(stash = it.stash.plusStack(ItemStack(left, 1))) }
    record(GameEvent.HerdLeft(left))
    herdPasses(content)
    newDay(content, neighborhood)
}

private fun Draft.herdPasses(content: GameContent) = changeHome { it.copy(herd = null, herds = it.herds + 1, herdDay = it.day + content.rules.home.herd.every) }

/** The survivor lives, and the home pays. */
internal fun Draft.flee(content: GameContent, neighborhood: Neighborhood) {
    herdPasses(content)
    damageHome()
    if (!state.home.isLost) newDay(content, neighborhood)
}

/** With no board and no thing left, there is nothing to live in. */
internal fun Home.isBare() = things.isEmpty() && boards.values.all { it == 0 }

private fun Draft.damageHome() {
    if (state.home.isBare()) {
        changeHome { it.copy(isLost = true) }
        record(GameEvent.HomeLost)
        return
    }
    val lost = state.home.things.lastOrNull()
    changeHome { home -> home.copy(things = home.things.dropLast(1), boards = FenceSide.entries.associateWith { 0 }) }
    record(GameEvent.HomeDamaged(lost))
}

/** The next morning, with somebody new in the house. What the dead one had on them stays where they died. */
internal fun Draft.moveIn(content: GameContent, neighborhood: Neighborhood) {
    val rules = content.rules
    val dead = state.survivor
    val diedAtHome = raid.status == RaidStatus.LEFT
    val former = state.home.former + Life(dead.name, state.home.day - state.home.movedIn + 1)
    if (diedAtHome) changeHome { home -> home.copy(stash = dead.pack.fold(home.stash) { stash, stack -> stash.plusStack(stack) }) }
    if (state.home.herd != null) herdPasses(content)
    damageHome()
    val names = RandomStream(state.home.seed).shuffled(rules.home.names.drop(1))
    val name = names.getOrNull(former.size - 1) ?: "Stranger ${former.size + 1}"
    changeSurvivor {
        Survivor(
            SurvivorId(dead.id.value + 1), name, rules.survivor.health, rules.survivor.energy, rules.survivor.stats, pack = emptyList(), inHand = null, worn = emptySet(),
            // The work that went into a weapon is still in it.
            honed = dead.honed.filterKeys { weapon -> state.home.stash.any { it.item == weapon } },
        )
    }
    changeHome { it.copy(former = former, inYard = emptyList(), danger = it.danger / 2) }
    newDay(content, neighborhood)
    changeHome { it.copy(movedIn = it.day, herdDay = maxOf(it.herdDay, it.day + rules.home.herd.awayAfterDeath)) }
    setTurn(0)
    changeRaid { (state.home.places.firstOrNull() ?: it).copy(status = RaidStatus.LEFT) }
    record(GameEvent.MovedIn(name))
}
