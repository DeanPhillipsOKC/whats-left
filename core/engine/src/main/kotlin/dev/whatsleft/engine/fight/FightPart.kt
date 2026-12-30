package dev.whatsleft.engine.fight

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.Blocks
import dev.whatsleft.content.FightRules
import dev.whatsleft.content.GameContent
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
import dev.whatsleft.engine.gear.loadedAmmo
import dev.whatsleft.engine.gear.attackWith
import dev.whatsleft.engine.gear.fillEmptyHands
import dev.whatsleft.engine.gear.takeOneFromPack
import dev.whatsleft.engine.gear.takeOut
import dev.whatsleft.engine.goal.aimFor
import dev.whatsleft.engine.goal.dropGoal
import dev.whatsleft.engine.indoors.burn
import dev.whatsleft.engine.indoors.endIfDone
import dev.whatsleft.engine.indoors.gasAround
import dev.whatsleft.engine.indoors.loseSight
import dev.whatsleft.engine.skill
import dev.whatsleft.engine.gear.moving
import dev.whatsleft.engine.gear.quietened
import dev.whatsleft.engine.gear.strikeOf
import dev.whatsleft.engine.indoors.Look
import dev.whatsleft.engine.indoors.isFight
import dev.whatsleft.engine.indoors.makeNoise
import dev.whatsleft.engine.indoors.tellNoise
import dev.whatsleft.engine.indoors.passTurn
import dev.whatsleft.engine.jsonFor
import dev.whatsleft.engine.movement.isOpen
import dev.whatsleft.engine.pay
import dev.whatsleft.engine.plusStack
import dev.whatsleft.engine.priceOf
import dev.whatsleft.engine.walking.Ground
import dev.whatsleft.engine.walking.Ways
import dev.whatsleft.engine.walking.squaredTo
import dev.whatsleft.engine.walking.steps
import dev.whatsleft.engine.walking.waysFrom
import dev.whatsleft.model.Crowd
import dev.whatsleft.model.Dead
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Lure
import dev.whatsleft.model.Mood
import dev.whatsleft.model.POINTS_PER_STEP
import dev.whatsleft.model.Pace
import dev.whatsleft.model.Place
import dev.whatsleft.model.Passage
import dev.whatsleft.model.Raid
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.Sound
import dev.whatsleft.model.SurvivorId

/** Two actions for everybody, then the dead. */
internal object FightPart : Part<FightAction>(FightAction::class) {
    override val written = jsonFor<FightAction, FightEvent>()

    /** Without the walks and whatever is thrown to a place, because there are hundreds of places. [allows] knows them. */
    override fun offers(moment: Moment, state: GameState, content: GameContent): List<FightAction> {
        val crowd = state.raid.crowd ?: return emptyList()
        if (moment != Moment.RAID && moment != Moment.FIGHT) return emptyList()
        val ground = content.groundOf(state.raid)
        return crowd.people.keys.filter { crowd.people.getValue(it).actions > 0 }.flatMap { who ->
            val scene = Scene(state, content, ground, who, moment == Moment.FIGHT)
            buildList {
                for (dead in crowd.dead.filter { !it.isHidden }) {
                    if (scene.blow(FightAction.Strike(who, dead.id)) != null) add(FightAction.Strike(who, dead.id))
                    if (scene.blow(FightAction.Shove(who, dead.id)) != null) add(FightAction.Shove(who, dead.id))
                    if (scene.blow(FightAction.Shoot(who, dead.id)) != null) add(FightAction.Shoot(who, dead.id))
                    for (move in content.movesOf(scene.person)) FightAction.Special(who, move.id, dead.id).let { if (scene.blow(it) != null) add(it) }
                    for (stack in scene.person.pack) FightAction.ThrowAt(who, stack.item, dead.id).let { if (scene.blow(it) != null) add(it) }
                }
                if (scene.fights) {
                    for (dead in crowd.dead) if (scene.canHold(dead)) add(FightAction.Hold(who, dead.id))
                    if (scene.called().isNotEmpty()) add(FightAction.Call(who))
                }
                if (scene.fights && !scene.stand.guards && canPay(content.rules.fight.guardEnergy, scene.person)) add(FightAction.Guard(who))
            }
        } + listOfNotNull(FightAction.EndTurn.takeIf { moment == Moment.FIGHT })
    }

    override fun allows(action: FightAction, moment: Moment, state: GameState, content: GameContent): Boolean {
        val crowd = state.raid.crowd
        return when {
            crowd == null || moment != Moment.RAID && moment != Moment.FIGHT -> false
            action is FightAction.Walk -> action.who in crowd.people && Scene(state, content, content.groundOf(state.raid), action.who, moment == Moment.FIGHT).actionsTo(action.to, action.pace) != null
            action is FightAction.ThrowTo -> action.who in crowd.people && Scene(state, content, content.groundOf(state.raid), action.who, moment == Moment.FIGHT).canThrow(action.item, action.to)
            // Out of a fight it is only never offered, because there is "Wait".
            action is FightAction.EndTurn -> true
            else -> super.allows(action, moment, state, content)
        }
    }

    /** What each of them does is over in a moment. A long walk out of a fight ends so many turns on its way, and is heard on each. */
    override fun cost(action: FightAction, state: GameState, content: GameContent): ActionCost {
        val rules = content.rules
        if (action is FightAction.Walk) {
            val scene = Scene(state, content, content.groundOf(state.raid), action.who, isFight(state, content))
            val turns = (rules.fight.actions - scene.stand.actions + checkNotNull(scene.actionsTo(action.to, action.pace))) / rules.fight.actions
            val noise = if (action.pace == Pace.SNEAK) 0 else content.moving(ActionCost(turns = 0, rules.fight.walkNoise), scene.person).noise
            return ActionCost(turns, turns.coerceAtLeast(1) * noise)
        }
        return ActionCost(
            turns = 0,
            when (action) {
                is FightAction.Strike -> content.strikeOf(state.people.getValue(action.who)).noise
                is FightAction.Shove -> content.quietened(rules.actions.shove, state.people.getValue(action.who)).noise
                is FightAction.Shoot -> state.people.getValue(action.who).let { content.attackWith(it.inHand, it).noise }
                is FightAction.Special -> content.asDoneBy(state.people.getValue(action.who), content.moves.getValue(action.move)).noise
                is FightAction.ThrowAt -> checkNotNull(content.items.getValue(action.item).throws).noise
                is FightAction.ThrowTo -> checkNotNull(content.items.getValue(action.item).throws).noise
                is FightAction.Call -> rules.fight.callNoise
                is FightAction.Walk, is FightAction.Hold, is FightAction.Guard, is FightAction.EndTurn -> 0
            },
        )
    }

    override fun price(action: FightAction, state: GameState, content: GameContent): Price = when (action) {
        is FightAction.Strike -> state.people.getValue(action.who).let { priceOf(content.strikeOf(it).energy, it) }
        is FightAction.Guard -> priceOf(content.rules.fight.guardEnergy, state.people.getValue(action.who))
        is FightAction.Special -> priceOf(content.moves.getValue(action.move).energy, state.people.getValue(action.who))
        is FightAction.Walk, is FightAction.Shove, is FightAction.Shoot, is FightAction.ThrowAt, is FightAction.ThrowTo, is FightAction.Hold, is FightAction.Call, is FightAction.EndTurn -> Price(energy = 0, health = 0)
    }

    /** Whoever does it pays for it, and that isn't always you. */
    override fun toll(action: FightAction): Toll? = null

    override fun chance(action: FightAction, state: GameState, content: GameContent): Int? = blow(action, state, content)?.chance?.takeIf { it < SURE }

    override fun Draft.perform(action: FightAction, turn: Turn) {
        val content = turn.content
        val ground = content.groundOf(raid)
        val price = price(action, state, content)
        val before = Look(state, ground)
        loseSight(before)
        action.doer?.let {
            letGo(it)
            dropGoal(it)
        }
        when (action) {
            is FightAction.Walk -> if (isFight(state, content)) {
                val scene = Scene(state, content, ground, action.who, fights = true)
                walk(action.who, scene.ways(action.pace).pathTo(action.to), action.pace, checkNotNull(scene.actionsTo(action.to, action.pace)), content)
            } else {
                aimFor(action)
                if (goAllTheWay(action.who, action.pace, content, turn.random.combat) { action.to }) dropGoal(action.who)
                return
            }
            is FightAction.Strike -> hit(action, action.who, action.target, price, content, ground, turn.random.combat)
            is FightAction.Shove -> hit(action, action.who, action.target, price, content, ground, turn.random.combat)
            is FightAction.Shoot -> hit(action, action.who, action.target, price, content, ground, turn.random.combat)
            is FightAction.Special -> hit(action, action.who, action.target, price, content, ground, turn.random.combat)
            is FightAction.ThrowAt -> hit(action, action.who, action.target, price, content, ground, turn.random.combat)
            is FightAction.ThrowTo -> throwTo(action, content, ground)
            is FightAction.Guard -> {
                asSomebody(action.who) { pay(price, Toll.DEED) }
                changeStand(action.who) { it.copy(actions = it.actions - 1, guards = true) }
                record(FightEvent.PersonGuards(action.who))
            }
            is FightAction.Hold -> {
                val scene = Scene(state, content, ground, action.who, fights = true)
                val to = checkNotNull(scene.standTo(action.target))
                if (to != scene.stand.at) walk(action.who, scene.ways(Pace.WALK).pathTo(to), Pace.WALK, actions = 1, content)
                val at = crowd.dead.first { it.id == action.target }.at
                changeStand(action.who) { it.copy(actions = it.actions - 1, guards = false, facing = it.at.facingTo(at, it.facing)) }
                changeDead(action.target) { it.copy(heldBy = action.who) }
                record(FightEvent.DeadHeld(action.target, action.who))
            }
            is FightAction.Call -> {
                val called = Scene(state, content, ground, action.who, fights = true).called()
                val at = crowd.people.getValue(action.who).at
                changeStand(action.who) { it.copy(actions = it.actions - 1, guards = false) }
                makeNoise(action.who, content.rules.fight.callNoise, Sound.CALL)
                for (id in called) changeDead(id) { it.copy(after = action.who, isCalled = true, facing = it.at.facingTo(at, it.facing)) }
                record(FightEvent.PersonCalled(action.who, called))
            }
            is FightAction.EndTurn -> {
                passTurn(content, turn.random.combat)?.let(::record)
                return
            }
        }
        endIfDone(content, turn.random.combat, before)
    }

    private fun Draft.hit(action: FightAction, who: SurvivorId, target: EnemyId, price: Price, content: GameContent, ground: Ground, random: RandomStream) {
        val scene = Scene(state, content, ground, who, fights = true)
        val person = scene.person
        val move = (action as? FightAction.Special)?.let { content.moves.getValue(it.move) }
        val gun = person.inHand?.takeIf { content.items.getValue(it).ammo != null }
        // Something flies there, and they stay where they are.
        val isFar = action is FightAction.Shoot || action is FightAction.ThrowAt || move?.reach == Reach.SIGHT
        val rounds = if (action is FightAction.Shoot) 1 else if (move != null && gun != null) move.rounds else 0
        val from = if (isFar) scene.stand.at else checkNotNull(scene.standTo(target))
        val blow = checkNotNull(scene.blow(action))
        val noise = cost(action, state, content).noise
        if (from != scene.stand.at) walk(who, scene.ways(Pace.WALK).pathTo(from), Pace.WALK, actions = 1, content)
        val dead = crowd.dead.first { it.id == target }
        asSomebody(who) { pay(price, Toll.DEED) }
        changeStand(who) { it.copy(actions = it.actions - (move?.actions ?: 1), facing = it.at.facingTo(dead.at, it.facing), guards = false) }
        val fumes = if (rounds > 0) content.gasAround(listOf(from, dead.at), raid, ground) else null
        makeNoise(who, fumes?.noise ?: noise, if (rounds > 0) Sound.SHOT else if (action is FightAction.ThrowAt || move?.flies == true) Sound.THROW else if (action is FightAction.Shove) Sound.SHOVE else Sound.BLOW)
        asSomebody(who) { repeat(rounds) { takeOneFromPack(checkNotNull(content.loadedAmmo(state.survivor))) } }
        // Hit or miss, one spark is enough.
        if (fumes != null) return burn(content, ground)
        val flies = (action as? FightAction.ThrowAt)?.item ?: person.inHand.takeIf { move?.flies == true }
        if (flies != null) throwAway(who, flies, dead, content, ground)
        // Hit or not, it is awake now and turns around. It has noticed them once it has had its turn.
        wake(dead, from)
        if (blow.chance < SURE) {
            val works = trial?.works ?: (random.nextInt(100) < blow.chance)
            record(SharedEvent.OddsRolled(action, blow.chance, works))
            if (!works) return
        }
        when (blow) {
            is Blow.Hit -> wound(dead, blow.damage, blow.healthLeft, blow.bursts, content, ground)
            is Blow.Push -> {
                push(dead, blow.to)
                blow.falls.forEach { fall(it) }
            }
            is Blow.Many -> for (done in blow.done) {
                val one = crowd.dead.firstOrNull { it.id == done.target } ?: continue
                wake(one, from)
                if (done.damage > 0) wound(one, done.damage, done.healthLeft, done.bursts, content, ground)
                done.to?.let { push(one, it) }
                if (done.falls) fall(one.id)
            }
        }
    }

    private fun Draft.wake(dead: Dead, from: Place) =
        changeDead(dead.id) { it.copy(mood = if (it.mood == Mood.ASLEEP) Mood.IDLE else it.mood, facing = if (it.mood == Mood.HUNTING) it.facing else it.at.facingTo(from, it.facing)) }

    private fun Draft.push(dead: Dead, to: Place) {
        if (to == dead.at) return
        changeDead(dead.id) { it.copy(at = to, heldBy = null) }
        record(FightEvent.DeadPushed(dead.id, to))
    }

    /** What is left of it when it dies can hurt whoever stands next to it. */
    private fun Draft.wound(dead: Dead, damage: Int, healthLeft: Int, bursts: Int, content: GameContent, ground: Ground) {
        record(FightEvent.DeadHurt(dead.id, damage, dies = healthLeft == 0))
        if (healthLeft > 0) return changeDead(dead.id) { it.copy(health = healthLeft) }
        changeCrowd { crowd -> crowd.copy(dead = crowd.dead.filter { it.id != dead.id }) }
        if (bursts == 0) return
        record(FightEvent.DeadBurst(dead.id))
        for (near in crowd.people.filterValues { ground.canTouch(it.at, dead.at) }.keys) hurt(near, bursts, content) { lost, blocked -> FightEvent.PersonHurt(near, dead.id, lost, blocked) }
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

    /** It breaks, and draws them there in their next turn. The noise is that of the glass, so nobody hears where it came from. */
    private fun Draft.throwTo(action: FightAction.ThrowTo, content: GameContent, ground: Ground) {
        val throws = checkNotNull(content.items.getValue(action.item).throws)
        asSomebody(action.who) { takeOut(action.item) }
        changeStand(action.who) { it.copy(actions = it.actions - 1, facing = it.at.facingTo(action.to, it.facing), guards = false) }
        val from = state.turn + 1
        changeRaid { it.copy(lures = it.lures + Lure(checkNotNull(ground.roomAt(action.to)).id, throws.noise, from, from + throws.drawsTurns, action.to, isSudden = true)) }
        tellNoise(action.who, throws.noise, Sound.THROW)
        record(FightEvent.Thrown(action.who, action.item, action.to))
    }
}

/** Whoever does it. Everybody ends a turn together. */
val FightAction.doer: SurvivorId? get() = when (this) {
    is FightAction.Walk -> who
    is FightAction.Strike -> who
    is FightAction.Shove -> who
    is FightAction.Shoot -> who
    is FightAction.Special -> who
    is FightAction.ThrowAt -> who
    is FightAction.ThrowTo -> who
    is FightAction.Hold -> who
    is FightAction.Call -> who
    is FightAction.Guard -> who
    is FightAction.EndTurn -> null
}

/** What a blow of any kind does if it works. Null for anything else, and when it isn't possible. */
internal fun blow(action: FightAction, state: GameState, content: GameContent): Blow? {
    val who = when (action) {
        is FightAction.Strike -> action.who
        is FightAction.Shove -> action.who
        is FightAction.Shoot -> action.who
        is FightAction.Special -> action.who
        is FightAction.ThrowAt -> action.who
        is FightAction.Walk, is FightAction.ThrowTo, is FightAction.Hold, is FightAction.Call, is FightAction.Guard, is FightAction.EndTurn -> return null
    }
    return Scene(state, content, content.groundOf(state.raid), who, fights = true).blow(action)
}

/** The building as it is now, for everybody who walks and looks. */
internal fun GameContent.groundOf(raid: Raid): Ground = Ground.of(raid.building) { groundOf(raid) { it.isOpen() } }

internal fun GameContent.groundOf(raid: Raid, open: (Passage) -> Boolean) = Ground(raid.building, { furniture.getValue(it).blocks == Blocks.VIEW }, open)

/** Not farther than anybody can throw. */
internal fun FightRules.isInThrow(from: Place, to: Place): Boolean = from.squaredTo(to) <= (throwSteps * POINTS_PER_STEP).let { it * it }

/** What [who] can do from where they are. Unless somebody [fights], they can walk as far as they like. */
internal class Scene(state: GameState, private val content: GameContent, private val ground: Ground, private val who: SurvivorId, val fights: Boolean) {
    private val rules = content.rules.fight
    private val crowd: Crowd = checkNotNull(state.raid.crowd)
    val person = state.people.getValue(who)
    val stand = crowd.people.getValue(who)

    /** Whoever has one of the dead on them needs a whole turn to get away, unless they are slippery. */
    val isCaught = fights && content.skill(person) { slipPast } == 0 && crowd.bitersOf(who, ground).isNotEmpty()

    private val walks by lazy { waysAt(rules.walkSteps) }
    private val sneaks by lazy { waysAt(rules.sneakSteps) }

    private fun waysAt(steps: Int): Ways {
        val walks = if (isCaught) stand.actions / rules.actions else stand.actions
        return if (fights) ground.waysFrom(stand.at, crowd.others(who), steps(steps * walks)) else ground.waysFrom(stand.at, crowd.others(who))
    }

    /** Everywhere they get to, in this turn when there is a fight. */
    fun ways(pace: Pace): Ways = if (pace == Pace.SNEAK) sneaks else walks

    /** The actions that it takes to go there, or null when they don't get there. */
    fun actionsTo(place: Place, pace: Pace): Int? {
        val length = ways(pace).lengthTo(place)?.takeIf { it > 0 } ?: return null
        val each = steps(if (pace == Pace.SNEAK) rules.sneakSteps else rules.walkSteps)
        return if (isCaught) rules.actions else (length + each - 1) / each
    }

    /** Where to stand to touch it, which is right here when it is in reach. Null when they don't get there and have an action left. */
    fun standTo(target: EnemyId): Place? {
        val dead = crowd.dead.firstOrNull { it.id == target && !it.isHidden } ?: return null
        return if (ground.canSee(stand.at, dead.at)) standWhere(hurries = true) { ground.canTouch(it, dead.at) } else null
    }

    /** The nearest place that [isGood], which is right here if it can be. Whoever [hurries] gets there in this turn, and has an action left. */
    fun standWhere(hurries: Boolean = fights, isGood: (Place) -> Boolean): Place? = when {
        hurries && stand.actions < 1 -> null
        isGood(stand.at) -> stand.at
        !hurries -> walks.nearest(isGood)
        stand.actions < 2 || isCaught -> null
        else -> walks.nearest(isGood)?.takeIf { walks.lengthTo(it)!! <= steps(rules.walkSteps * (stand.actions - 1)) }
    }

    /** Only worth it while somebody else can use it. Nobody holds a heavy one. */
    fun canHold(dead: Dead): Boolean = fights && crowd.people.size > 1 && !dead.isDown && dead.mood != Mood.ASLEEP && dead.heldBy == null && !rules.of(dead).isHeavy && standTo(dead.id) != null

    /** Those in view who are after somebody else, and can get here. */
    fun called(): List<EnemyId> = if (stand.actions < 1 || crowd.people.size < 2) emptyList() else crowd.dead.filter { dead ->
        dead.canBite() && dead.heldBy == null && dead.after != who && crowd.people.values.any { ground.canSee(it.at, dead.at) } && ground.connects(dead.at, stand.at)
    }.map { it.id }

    fun blow(action: FightAction): Blow? = when (action) {
        is FightAction.Strike -> blowAt(action.target) { from, dead -> content.hit(person, from, dead).takeIf { it.damage > 0 && canPay(content.strikeOf(person).energy, person) } }
        is FightAction.Shove -> blowAt(action.target) { from, dead -> rules.push(who, from, dead, crowd, ground) }
        is FightAction.Shoot -> if (stand.actions < 1 || content.loadedAmmo(person) == null) null else crowd.dead.firstOrNull { it.id == action.target && !it.isHidden && canHit(it) }?.let { content.shot(person, stand.at, it) }?.takeIf { it.damage > 0 }
        is FightAction.Special -> content.movesOf(person).firstOrNull { it.id == action.move && stand.actions >= it.actions && canPay(it.energy, person) }?.let { move -> special(move, action.target) }
        is FightAction.ThrowAt -> content.items.getValue(action.item).throws?.takeIf { !it.draws && stand.actions >= 1 && person.pack.any { stack -> stack.item == action.item } }
            ?.let { throws -> crowd.dead.firstOrNull { it.id == action.target && !it.isHidden && isInThrow(it.at) && canHit(it) }?.let { content.thrown(throws, person, stand.at, it) } }
        else -> null
    }

    private fun special(move: Move, target: EnemyId): Blow.Many? {
        if (move.reach == Reach.HAND) return blowAt(target) { from, dead -> content.special(move, person, from, dead, crowd, ground) }
        if (content.items.getValue(checkNotNull(person.inHand)).ammo != null && content.loadedAmmo(person, move.rounds) == null) return null
        return crowd.dead.firstOrNull { it.id == target && !it.isHidden && canHit(it) && (!move.flies || isInThrow(it.at)) }?.let { content.special(move, person, stand.at, it, crowd, ground) }
    }

    /** Whether they can throw this [item] to a place where it breaks. */
    fun canThrow(item: ItemTypeId, to: Place): Boolean =
        stand.actions >= 1 && person.pack.any { it.item == item } && content.items.getValue(item).throws?.draws == true && ground.fits(to) && isInThrow(to) && ground.canSee(stand.at, to)

    private fun isInThrow(place: Place) = rules.isInThrow(stand.at, place)

    private fun canHit(dead: Dead) = ground.canSee(stand.at, dead.at) && ground.isLineFree(stand.at, dead.at, crowd.others(who) - dead.at)

    private fun <B : Blow> blowAt(target: EnemyId, what: (Place, Dead) -> B?): B? = standTo(target)?.let { from -> what(from, crowd.dead.first { it.id == target }) }
}
