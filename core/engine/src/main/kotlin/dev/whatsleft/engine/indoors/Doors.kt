package dev.whatsleft.engine.indoors

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemHelp
import dev.whatsleft.content.Product
import dev.whatsleft.content.Recipe
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.canPay
import dev.whatsleft.engine.fight.Scene
import dev.whatsleft.engine.fight.changeCrowd
import dev.whatsleft.engine.fight.crowd
import dev.whatsleft.engine.gear.canMake
import dev.whatsleft.engine.gear.quietened
import dev.whatsleft.engine.gear.takeOneFromPack
import dev.whatsleft.engine.movement.breakOpen
import dev.whatsleft.engine.movement.canBeBoarded
import dev.whatsleft.engine.movement.carriesHelp
import dev.whatsleft.engine.movement.changeDoor
import dev.whatsleft.engine.movement.isOpen
import dev.whatsleft.engine.movement.shut
import dev.whatsleft.engine.passage
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.walking.Ground
import dev.whatsleft.model.Crowd
import dev.whatsleft.model.Door
import dev.whatsleft.model.DoorState
import dev.whatsleft.model.Passage
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.Place
import dev.whatsleft.model.Raid
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.SurvivorId
import dev.whatsleft.model.Window

/** Everything that [person] could do to this door or window if they stood at it. */
internal fun GameContent.doorDeeds(way: Passage, person: Survivor, crowd: Crowd, ground: Ground): List<IndoorAction.AtDoor> = buildList {
    val (who, id) = person.id to way.id
    if (way.to == null && way.isOpen()) add(IndoorAction.Leave(who, id))
    when (way) {
        is Window -> if (!way.broken) add(IndoorAction.SmashWindow(who, id))
        is Door -> {
            val isFree = (crowd.people.filterKeys { it != who }.values.map { it.at } + crowd.dead.map { it.at }).none { ground.isInDoorway(it, way) }
            if (way.to != null && way.state == DoorState.UNLOCKED && way.isOpen() && isFree) add(IndoorAction.Shut(who, id))
            if (way.shut) add(IndoorAction.Open(who, id))
            val hasKey = person.pack.any { it.item == way.key }
            if (way.state == DoorState.LOCKED && hasKey) add(IndoorAction.Unlock(who, id))
            if (way.state == DoorState.LOCKED && !hasKey && carriesHelp(person, ItemHelp.PICK_LOCK)) add(IndoorAction.PickLock(who, id))
            if ((way.state == DoorState.LOCKED || way.state == DoorState.BRACED) && canPay(rules.energyCosts.forceDoor, person)) add(IndoorAction.Force(who, id))
            val boards = recipes.values.firstOrNull { it.makes is Product.Barricade }
            if (boards != null && isFree && (if (way.halfBoarded) person.hasTool(boards) else way.canBeBoarded() && person.canMake(boards))) add(IndoorAction.BoardUp(who, id))
            if (way.boards > 0 && !way.shut) add(IndoorAction.TakeDownBoards(who, id))
        }
    }
}

private fun Survivor.hasTool(recipe: Recipe) = recipe.tools.isEmpty() || pack.any { it.item in recipe.tools }

/** These take one action. Everything else at a door takes whole turns. */
internal fun IndoorAction.AtDoor.isQuick(): Boolean = this is IndoorAction.Shut || this is IndoorAction.Open || this is IndoorAction.Unlock || this is IndoorAction.Leave

/** Where to stand for it. Null when nobody gets there in time. */
internal fun Scene.standAt(way: Passage, isQuick: Boolean, isFight: Boolean, ground: Ground): Place? =
    if (isQuick || !isFight) standWhere { ground.reachesDoor(it, way) } else stand.at.takeIf { ground.reachesDoor(it, way) }

/** The turns that are left of it, and their noise. */
internal fun GameContent.doorCost(action: IndoorAction.AtDoor, raid: Raid, person: Survivor): ActionCost {
    val costs = rules.actions
    val door = raid.passage(action.door) as? Door
    val whole = when (action) {
        is IndoorAction.Shut, is IndoorAction.Open -> costs.openDoor.copy(turns = 0)
        is IndoorAction.Unlock -> costs.unlockDoor.copy(turns = 0)
        is IndoorAction.Leave -> costs.leave.copy(turns = 0)
        is IndoorAction.PickLock -> costs.pickLock
        is IndoorAction.Force -> costs.forceDoor
        is IndoorAction.SmashWindow -> costs.breakWindow
        is IndoorAction.BoardUp -> barricade().let { ActionCost(it.turns, it.noise) }
        is IndoorAction.TakeDownBoards -> costs.takeDownBoards
    }
    val done = when (action) {
        is IndoorAction.PickLock -> checkNotNull(door).picked
        is IndoorAction.BoardUp, is IndoorAction.TakeDownBoards -> if (checkNotNull(door).halfBoarded) 1 else 0
        else -> 0
    }
    return quietened(whole, person).let { if (done == 0) it else it.less(done) }
}

private fun GameContent.barricade(): Recipe = recipes.values.first { it.makes is Product.Barricade }

/** One turn of it, or all of it when it is quick. */
internal fun Draft.workAtDoor(action: IndoorAction.AtDoor, isLast: Boolean, content: GameContent) {
    val id = action.door
    when (action) {
        is IndoorAction.Shut -> shut(id, content.rules.combat.shove.doorHoldsBlows)
        is IndoorAction.Open -> {
            changePassage(id) { (it as Door).copy(boards = 0, shut = false) }
            record(RaidEvent.BoardsTakenDown(id))
        }
        is IndoorAction.Unlock -> changeDoor(id, DoorState.UNLOCKED)
        is IndoorAction.PickLock -> if (isLast) changeDoor(id, DoorState.UNLOCKED) else changePassage(id) { (it as Door).copy(picked = it.picked + 1) }
        is IndoorAction.Force, is IndoorAction.SmashWindow -> breakOpen(id)
        is IndoorAction.BoardUp -> boardHalf(action.who, id, content)
        is IndoorAction.TakeDownBoards -> {
            val door = raid.passage(id) as Door
            if (door.halfBoarded) {
                changePassage(id) { door.copy(boards = 0, halfBoarded = false) }
                record(RaidEvent.BoardsTakenDown(id))
            } else {
                changePassage(id) { door.copy(boards = (door.boards + 1) / 2, halfBoarded = true) }
            }
        }
        is IndoorAction.Leave -> goOut(action.who, id)
    }
}

/** The first half takes everything that is needed for both. */
private fun Draft.boardHalf(who: SurvivorId, id: PassageId, content: GameContent) {
    val recipe = content.barricade()
    val holds = (recipe.makes as Product.Barricade).holdsBlows
    val door = raid.passage(id) as Door
    if (!door.halfBoarded) asSomebody(who) { for (part in recipe.uses) repeat(part.count) { takeOneFromPack(part.item) } }
    changePassage(id) { door.copy(boards = door.boards + if (door.halfBoarded) holds / 2 else holds - holds / 2, halfBoarded = !door.halfBoarded) }
    record(IndoorEvent.BoardsPutUp(id, half = !door.halfBoarded))
}

/** The raid is over when nobody is left inside. */
private fun Draft.goOut(who: SurvivorId, through: PassageId) {
    // What they did in this turn was heard all the same.
    val noise = raid.noise + crowd.people.getValue(who).noise
    changeRaid { it.copy(noise = noise, loudest = maxOf(it.loudest, noise)) }
    changeCrowd { it.copy(people = it.people - who) }
    record(IndoorEvent.PersonLeft(who, through))
    if (raid.building.prize.opened) changePerson(who) { it.copy(prizes = it.prizes + 1) }
    if (crowd.people.isNotEmpty()) return
    endRaid()
    record(RaidEvent.SurvivorLeft(through))
}
