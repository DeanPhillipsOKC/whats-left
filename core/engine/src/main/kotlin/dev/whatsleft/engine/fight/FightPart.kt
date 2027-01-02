package dev.whatsleft.engine.fight

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.Blocks
import dev.whatsleft.content.FightRules
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Glass
import dev.whatsleft.content.Move
import dev.whatsleft.content.Reach
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.Moment
import dev.whatsleft.engine.Part
import dev.whatsleft.engine.Price
import dev.whatsleft.engine.SharedEvent
import dev.whatsleft.engine.Toll
import dev.whatsleft.engine.Turn
import dev.whatsleft.engine.canPay
import dev.whatsleft.engine.gear.attackWith
import dev.whatsleft.engine.gear.fillEmptyHands
import dev.whatsleft.engine.gear.loadedAmmo
import dev.whatsleft.engine.gear.quietened
import dev.whatsleft.engine.gear.strikeOf
import dev.whatsleft.engine.gear.takeOneFromPack
import dev.whatsleft.engine.gear.takeOut
import dev.whatsleft.engine.guardEnergy
import dev.whatsleft.engine.indoors.Heed
import dev.whatsleft.engine.indoors.burn
import dev.whatsleft.engine.indoors.gasAround
import dev.whatsleft.engine.indoors.inView
import dev.whatsleft.engine.indoors.isFight
import dev.whatsleft.engine.indoors.makeNoise
import dev.whatsleft.engine.indoors.tellNoise
import dev.whatsleft.engine.jsonFor
import dev.whatsleft.engine.movement.isOpen
import dev.whatsleft.engine.order.Toward
import dev.whatsleft.engine.order.follow
import dev.whatsleft.engine.pay
import dev.whatsleft.engine.plusStack
import dev.whatsleft.engine.priceOf
import dev.whatsleft.engine.skill
import dev.whatsleft.engine.walking.Ground
import dev.whatsleft.engine.walking.squaredTo
import dev.whatsleft.engine.walking.stepsOf
import dev.whatsleft.model.Crowd
import dev.whatsleft.model.Dead
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Lure
import dev.whatsleft.model.Mood
import dev.whatsleft.model.POINTS_PER_STEP
import dev.whatsleft.model.Passage
import dev.whatsleft.model.Place
import dev.whatsleft.model.Raid
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.Sound
import dev.whatsleft.model.SurvivorId

/** One choice a turn for you, and then everybody else has theirs. */
internal object FightPart : Part<FightAction>(FightAction::class) {
    override val written = jsonFor<FightAction, FightEvent>()

    /** Without the walks and whatever is thrown to a place, because there are hundreds of places. [allows] knows them. */
    override fun offers(moment: Moment, state: GameState, content: GameContent): List<FightAction> {
        val crowd = state.raid.crowd ?: return emptyList()
        if (moment != Moment.RAID && moment != Moment.FIGHT || state.you !in crowd.people) return emptyList()
        val you = state.survivor
        val all = buildList {
            for (dead in crowd.inView(content.groundOf(state.raid))) {
                add(FightAction.Strike(you.id, dead.id))
                add(FightAction.Shove(you.id, dead.id))
                if (content.loadedAmmo(you) != null) add(FightAction.Shoot(you.id, dead.id))
                for (move in content.movesOf(you)) add(FightAction.Special(you.id, move.id, dead.id))
                for (stack in you.pack) if (content.items.getValue(stack.item).throws?.draws == false) add(FightAction.ThrowAt(you.id, stack.item, dead.id))
            }
            add(FightAction.Call(you.id))
            add(FightAction.Guard(you.id))
        }
        return all.filter { allows(it, moment, state, content) }
    }

    /** From wherever they get to. */
    override fun allows(action: FightAction, moment: Moment, state: GameState, content: GameContent): Boolean =
        (moment == Moment.RAID || moment == Moment.FIGHT) && action.who == state.you && state.raid.crowd?.people?.containsKey(action.who) == true && Toward(state, content, action).isPossible

    /** Whether it can be done from where they stand. */
    fun canDo(action: FightAction, state: GameState, content: GameContent): Boolean {
        val scene = Scene(state, content, content.groundOf(state.raid), action.who)
        return when (action) {
            is FightAction.Walk -> true
            is FightAction.Blow -> scene.blow(action) != null
            is FightAction.ThrowTo -> scene.canThrow(action.item, action.to)
            is FightAction.Call -> scene.called().isNotEmpty()
            is FightAction.Guard -> isFight(state, content) && canPay(content.guardEnergy(scene.person), scene.person)
        }
    }

    override fun cost(action: FightAction, state: GameState, content: GameContent): ActionCost = Toward(state, content, action).cost(content)

    /** From where they stand. */
    fun costOf(action: FightAction, state: GameState, content: GameContent): ActionCost {
        val rules = content.rules
        val person = state.people.getValue(action.who)
        val noise = when (action) {
            is FightAction.Strike -> content.strikeOf(person).noise
            is FightAction.Shove -> content.quietened(rules.actions.shove, person).noise
            is FightAction.Shoot -> content.attackWith(person.inHand, person).noise
            is FightAction.Special -> content.asDoneBy(person, content.moves.getValue(action.move)).noise
            is FightAction.ThrowAt -> checkNotNull(content.items.getValue(action.item).throws).noise
            is FightAction.ThrowTo -> checkNotNull(content.items.getValue(action.item).throws).noise
            is FightAction.Call -> rules.fight.callNoise
            is FightAction.Walk, is FightAction.Guard -> 0
        }
        // Nobody hears somebody die who never knew what hit them. A shot is a shot.
        val isQuiet = action is FightAction.Blow && noise > 0 && isByHand(action, content) && Scene(state, content, content.groundOf(state.raid), action.who).blow(action)?.chance == SURE &&
            openingOf(checkNotNull(state.raid.crowd).dead.first { it.id == action.target }) != null
        return ActionCost(turns = 1, if (isQuiet) minOf(noise, rules.fight.quietNoise) else noise)
    }

    private fun isByHand(action: FightAction.Blow, content: GameContent) =
        action is FightAction.Strike || action is FightAction.Shove || action is FightAction.Special && content.moves.getValue(action.move).reach == Reach.HAND

    override fun price(action: FightAction, state: GameState, content: GameContent): Price = when (action) {
        is FightAction.Strike -> state.people.getValue(action.who).let { priceOf(content.strikeOf(it).energy, it) }
        is FightAction.Guard -> state.people.getValue(action.who).let { priceOf(content.guardEnergy(it), it) }
        is FightAction.Special -> state.people.getValue(action.who).let { priceOf(content.moves.getValue(action.move).energyFor(it), it) }
        is FightAction.Walk, is FightAction.Shove, is FightAction.Shoot, is FightAction.ThrowAt, is FightAction.ThrowTo, is FightAction.Call -> Price(energy = 0, health = 0)
    }

    /** Whoever does it pays for it once they are there, and that isn't always you. */
    override fun toll(action: FightAction): Toll? = null

    override fun chance(action: FightAction, state: GameState, content: GameContent): Int? = blow(action, state, content)?.chance?.takeIf { it < SURE }

    override fun Draft.perform(action: FightAction, turn: Turn) {
        val content = turn.content
        follow(action, action.who, if (action is FightAction.Blow) Heed.AIMED else Heed.WALKING, content, turn.random) { _, _ ->
            act(action, content, turn.random.combat)
            true
        }
    }
}

/** What somebody does with their turn from where they stand, whoever they are. */
internal fun Draft.act(action: FightAction, content: GameContent, random: RandomStream) {
    val ground = content.groundOf(raid)
    when (action) {
        is FightAction.Walk -> Unit
        is FightAction.Blow -> hit(action, content, ground, random)
        is FightAction.ThrowTo -> throwTo(action, content)
        is FightAction.Guard -> {
            asSomebody(action.who) { pay(FightPart.price(action, state, content), Toll.DEED) }
            changeStand(action.who) { it.copy(guards = true) }
            record(FightEvent.PersonGuards(action.who))
        }
        is FightAction.Call -> {
            val called = Scene(state, content, ground, action.who).called()
            val at = crowd.people.getValue(action.who).at
            makeNoise(action.who, content.rules.fight.callNoise, Sound.CALL)
            for (id in called) changeDead(id) { it.copy(after = action.who, isCalled = true, facing = it.at.facingTo(at, it.facing)) }
            record(FightEvent.PersonCalled(action.who, called))
        }
    }
}

private fun Draft.hit(action: FightAction.Blow, content: GameContent, ground: Ground, random: RandomStream) {
    val who = action.who
    val person = state.people.getValue(who)
    val move = (action as? FightAction.Special)?.let { content.moves.getValue(it.move) }
    val gun = person.inHand?.takeIf { content.items.getValue(it).ammo != null }
    val rounds = if (action is FightAction.Shoot) 1 else if (move != null && gun != null) move.rounds else 0
    val from = crowd.people.getValue(who).at
    val blow = checkNotNull(Scene(state, content, ground, who).blow(action))
    val noise = FightPart.costOf(action, state, content).noise
    val dead = crowd.dead.first { it.id == action.target }
    val price = FightPart.price(action, state, content)
    asSomebody(who) { pay(price, Toll.DEED) }
    if (move != null) changePerson(who) { it.copy(untried = it.untried - move.id) }
    changeStand(who) { it.copy(facing = it.at.facingTo(dead.at, it.facing)) }
    val fumes = if (rounds > 0) content.gasAround(listOf(from, dead.at), raid, ground) else null
    makeNoise(who, fumes?.noise ?: noise, if (rounds > 0) Sound.SHOT else if (action is FightAction.ThrowAt || move?.flies == true) Sound.THROW else if (action is FightAction.Shove) Sound.SHOVE else Sound.BLOW)
    asSomebody(who) { repeat(rounds) { takeOneFromPack(checkNotNull(content.loadedAmmo(state.survivor))) } }
    // Hit or miss, one spark is enough.
    if (fumes != null) return burn(content, ground)
    val flies = (action as? FightAction.ThrowAt)?.item ?: person.inHand.takeIf { move?.flies == true }
    if (flies != null) throwAway(who, flies, dead, content, ground)
    // Hit or not, it is awake now and turns around. It has noticed them once it has had its turn.
    wake(dead, from)
    record(FightEvent.PersonStruck(action))
    if (blow.chance < SURE) {
        val works = trial?.works ?: (random.nextInt(100) < blow.chance)
        record(SharedEvent.OddsRolled(action, blow.chance, works))
        if (!works) return
    }
    val turns = content.rules.fight.downTurns
    when (blow) {
        is Blow.Hit -> wound(dead, blow.damage, blow.healthLeft, blow.bursts, content, ground)
        is Blow.Push -> {
            push(dead, blow.to)
            for (id in blow.falls) {
                wake(crowd.dead.first { it.id == id }, from)
                fall(id, turns)
            }
        }
        is Blow.Many -> for (done in blow.done) {
            val one = crowd.dead.firstOrNull { it.id == done.target } ?: continue
            wake(one, from)
            done.to?.let { push(one, it) }
            if (done.falls) fall(one.id, turns)
            if (done.damage > 0) wound(crowd.dead.first { it.id == one.id }, done.damage, done.healthLeft, done.bursts, content, ground)
        }
    }
    val isByWeapon = if (gun == null) action is FightAction.Strike else action is FightAction.Shoot
    if (who == state.you && isByWeapon && blow is Blow.Hit && blow.healthLeft == 0) practice(content)
}

/** You learn the technique of a weapon by using it. Whoever knows it already has nothing left to learn. */
private fun Draft.practice(content: GameContent) {
    val person = state.survivor
    val weapon = person.inHand ?: return
    val technique = content.techniqueOf(person)?.id?.takeIf { it !in person.techniques } ?: return
    val times = (person.practice[weapon] ?: 0) + 1
    if (times < content.rules.fight.learnsAfter) return changeSurvivor { it.copy(practice = it.practice + (weapon to times)) }
    changeSurvivor { it.copy(practice = it.practice - weapon, techniques = it.techniques + technique, untried = it.untried + technique) }
    record(FightEvent.TechniqueLearned(person.id, technique, weapon))
}

private fun Draft.wake(dead: Dead, from: Place) =
    changeDead(dead.id) { it.copy(mood = if (it.mood == Mood.ASLEEP) Mood.IDLE else it.mood, drawn = 0, roams = false, goes = it.goes.takeIf { _ -> dead.mood == Mood.HUNTING }, facing = if (it.mood == Mood.HUNTING) it.facing else it.at.facingTo(from, it.facing)) }

private fun Draft.push(dead: Dead, to: Place) {
    if (to == dead.at) return
    changeDead(dead.id) { it.copy(at = to) }
    record(FightEvent.DeadPushed(dead.id, to))
}

/** What is left of it when it dies can hurt whoever stands next to it. */
private fun Draft.wound(dead: Dead, damage: Int, healthLeft: Int, bursts: Int, content: GameContent, ground: Ground) {
    record(FightEvent.DeadHurt(dead.id, damage, dies = healthLeft == 0))
    if (healthLeft > 0) return changeDead(dead.id) { it.copy(health = healthLeft) }
    thudAt(dead.at)
    changeCrowd { crowd -> crowd.copy(dead = crowd.dead.filter { it.id != dead.id }) }
    if (bursts == 0) return
    record(FightEvent.DeadBurst(dead.id))
    // When it takes you, nobody else is left in here.
    for (near in crowd.people.filterValues { ground.canTouch(it.at, dead.at) }.keys) if (near in crowd.people) hurt(near, bursts, content) { lost, blocked -> FightEvent.PersonHurt(near, dead.id, lost, blocked) }
}

/** Out of the pack and onto the floor under the one it was meant for. Whoever has nothing in hand then takes the next best thing. */
private fun Draft.throwAway(who: SurvivorId, item: ItemTypeId, dead: Dead, content: GameContent, ground: Ground) {
    asSomebody(who) {
        takeOut(item)
        fillEmptyHands(content)
    }
    ground.roomAt(dead.at)?.let { room -> changeRoom(room.id) { it.copy(floor = it.floor.plusStack(ItemStack(item, 1))) } }
    record(FightEvent.Thrown(who, item, dead.at, dead.id))
}

/** It breaks, and draws them there. The noise is that of the glass, so nobody hears where it came from. */
private fun Draft.throwTo(action: FightAction.ThrowTo, content: GameContent) {
    val throws = checkNotNull(content.items.getValue(action.item).throws)
    val ground = content.groundOf(raid)
    asSomebody(action.who) { takeOut(action.item) }
    changeStand(action.who) { it.copy(facing = it.at.facingTo(action.to, it.facing)) }
    val from = state.turn + 1
    changeRaid { it.copy(lures = it.lures + Lure(checkNotNull(ground.roomAt(action.to)).id, throws.noise, from, from + 1, action.to, isSudden = true)) }
    // Whoever has hold of somebody doesn't let go for that.
    val holding = crowd.holding(ground).keys
    val far = (throws.drawsSteps * POINTS_PER_STEP).let { it * it }
    for (dead in crowd.dead) if (dead.mood != Mood.ASLEEP && !dead.isDown && dead.id !in holding && dead.at.below == action.to.below && dead.at.squaredTo(action.to) <= far) {
        changeDead(dead.id) { it.copy(mood = Mood.IDLE, after = null, lost = 0, goes = action.to, roams = false, drawn = throws.drawsTurns, facing = it.at.facingTo(action.to, it.facing)) }
    }
    tellNoise(action.who, throws.noise, Sound.THROW)
    record(FightEvent.Thrown(action.who, action.item, action.to))
}

/** What a blow of any kind does if it works, from where they will stand. Null for anything else, and when it isn't possible. */
internal fun blow(action: FightAction, state: GameState, content: GameContent): Blow? {
    if (action !is FightAction.Blow) return null
    val then = Toward(state, content, action).takeIf { it.isPossible }?.there ?: return null
    return Scene(then, content, content.groundOf(state.raid), action.who).blow(action)
}

/** The building as it is now, for everybody who walks and looks. */
internal fun GameContent.groundOf(raid: Raid): Ground = Ground.of(raid.building) { groundOf(raid) { it.isOpen() } }

internal fun GameContent.groundOf(raid: Raid, open: (Passage) -> Boolean): Ground {
    val glass = (buildings.getValue(raid.building.type).feature as? Glass)?.rooms.orEmpty()
    // Where somebody waits the blinds are down until you are in there.
    return Ground(raid.building, { furniture.getValue(it).blocks == Blocks.VIEW }, { it.type in glass && it.seen }, open)
}

/** Not farther than anybody can throw. */
internal fun FightRules.isInThrow(from: Place, to: Place): Boolean = from.squaredTo(to) <= (throwSteps * POINTS_PER_STEP).let { it * it }

/** Whether somebody at [from] could shoot or throw something at it. */
internal fun canHit(from: Place, dead: Dead, who: SurvivorId, crowd: Crowd, ground: Ground): Boolean =
    ground.canSee(from, dead.at) && ground.isLineFree(from, dead.at, crowd.others(who) - dead.at)

/** How far [who] can walk in this turn. Whoever has too many of the dead on them stays where they are, unless they are slippery. */
internal fun GameContent.reachOf(who: SurvivorId, crowd: Crowd, ground: Ground, state: GameState): Int {
    val on = if (skill(state.people.getValue(who)) { slipPast } > 0) 0 else crowd.bitersOf(who, ground).size
    return stepsOf(if (on == 0) rules.fight.walk else rules.fight.held.getOrElse(on - 1) { 0 })
}

/** What [who] can do from right where they are. */
internal class Scene(state: GameState, private val content: GameContent, private val ground: Ground, private val who: SurvivorId) {
    private val rules = content.rules.fight
    private val crowd: Crowd = checkNotNull(state.raid.crowd)
    val person = state.people.getValue(who)
    val stand = crowd.people.getValue(who)

    /** Those in view who are after somebody else, and can get here. */
    fun called(): List<EnemyId> = if (crowd.people.size < 2) emptyList() else crowd.dead.filter { dead ->
        dead.canBite() && dead.after != who && crowd.people.values.any { ground.canSee(it.at, dead.at) } && ground.connects(dead.at, stand.at)
    }.map { it.id }

    fun blow(action: FightAction.Blow): Blow? {
        val dead = crowd.dead.firstOrNull { it.id == action.target && !it.isHidden } ?: return null
        return when (action) {
            is FightAction.Strike -> if (touches(dead)) content.hit(person, dead).takeIf { it.damage > 0 && canPay(content.strikeOf(person).energy, person) } else null
            is FightAction.Shove -> if (touches(dead)) rules.push(who, stand.at, dead, crowd, ground) else null
            is FightAction.Shoot -> if (content.loadedAmmo(person) != null && canHit(stand.at, dead, who, crowd, ground)) content.shot(person, dead).takeIf { it.damage > 0 } else null
            is FightAction.Special -> content.movesOf(person).firstOrNull { it.id == action.move && canPay(it.energyFor(person), person) }?.takeIf { isInReach(it, dead) }?.let { content.special(it, person, stand.at, dead, crowd, ground) }
            is FightAction.ThrowAt -> content.items.getValue(action.item).throws
                ?.takeIf { throws -> !throws.draws && person.pack.any { it.item == action.item } && isInThrow(dead.at) && canHit(stand.at, dead, who, crowd, ground) }?.let { content.thrown(it, person, dead) }
        }
    }

    private fun touches(dead: Dead) = ground.canTouch(stand.at, dead.at)

    private fun isInReach(move: Move, dead: Dead): Boolean = if (move.reach == Reach.HAND) touches(dead) else
        (content.items.getValue(checkNotNull(person.inHand)).ammo == null || content.loadedAmmo(person, move.rounds) != null) && canHit(stand.at, dead, who, crowd, ground) && (!move.flies || isInThrow(dead.at))

    /** Whether they can throw this [item] to a place where it breaks. */
    fun canThrow(item: ItemTypeId, to: Place): Boolean =
        person.pack.any { it.item == item } && content.items.getValue(item).throws?.draws == true && ground.fits(to) && isInThrow(to) && ground.canSee(stand.at, to)

    private fun isInThrow(place: Place) = rules.isInThrow(stand.at, place)
}
