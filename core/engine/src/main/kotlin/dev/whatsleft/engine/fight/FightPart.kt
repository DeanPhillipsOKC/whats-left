package dev.whatsleft.engine.fight

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.Blocks
import dev.whatsleft.content.GameContent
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
import dev.whatsleft.engine.gear.takeOneFromPack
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
import dev.whatsleft.engine.indoors.passTurn
import dev.whatsleft.engine.jsonFor
import dev.whatsleft.engine.movement.isOpen
import dev.whatsleft.engine.pay
import dev.whatsleft.engine.priceOf
import dev.whatsleft.engine.walking.Ground
import dev.whatsleft.engine.walking.Ways
import dev.whatsleft.engine.walking.steps
import dev.whatsleft.engine.walking.waysFrom
import dev.whatsleft.model.Crowd
import dev.whatsleft.model.Dead
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Mood
import dev.whatsleft.model.Pace
import dev.whatsleft.model.Place
import dev.whatsleft.model.Passage
import dev.whatsleft.model.Raid
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.SurvivorId

/** Two actions for everybody, then the dead. */
internal object FightPart : Part<FightAction>(FightAction::class) {
    override val written = jsonFor<FightAction, FightEvent>()

    /** Without the walks, because there are hundreds of places to go to. [allows] knows them. */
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
                is FightAction.Walk, is FightAction.Guard, is FightAction.EndTurn -> 0
            },
        )
    }

    override fun price(action: FightAction, state: GameState, content: GameContent): Price = when (action) {
        is FightAction.Strike -> state.people.getValue(action.who).let { priceOf(content.strikeOf(it).energy, it) }
        is FightAction.Guard -> priceOf(content.rules.fight.guardEnergy, state.people.getValue(action.who))
        is FightAction.Walk, is FightAction.Shove, is FightAction.Shoot, is FightAction.EndTurn -> Price(energy = 0, health = 0)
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
        when (action) {
            is FightAction.Walk -> if (isFight(state, content)) {
                val scene = Scene(state, content, ground, action.who, fights = true)
                walk(action.who, scene.ways(action.pace).pathTo(action.to), action.pace, checkNotNull(scene.actionsTo(action.to, action.pace)), content)
            } else {
                goAllTheWay(action.who, action.to, action.pace, content, turn.random.combat)
                return
            }
            is FightAction.Strike -> hit(action, action.who, action.target, price, content, ground, turn.random.combat)
            is FightAction.Shove -> hit(action, action.who, action.target, price, content, ground, turn.random.combat)
            is FightAction.Shoot -> hit(action, action.who, action.target, price, content, ground, turn.random.combat)
            is FightAction.Guard -> {
                asSomebody(action.who) { pay(price, Toll.DEED) }
                changeStand(action.who) { it.copy(actions = it.actions - 1, guards = true) }
                record(FightEvent.PersonGuards(action.who))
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
        val from = if (action is FightAction.Shoot) scene.stand.at else checkNotNull(scene.standTo(target))
        val blow = checkNotNull(scene.blow(action))
        if (from != scene.stand.at) walk(who, scene.ways(Pace.WALK).pathTo(from), Pace.WALK, actions = 1, content)
        val dead = crowd.dead.first { it.id == target }
        asSomebody(who) { pay(price, Toll.DEED) }
        changeStand(who) { it.copy(actions = it.actions - 1, facing = it.at.facingTo(dead.at, it.facing), guards = false) }
        val fumes = if (action is FightAction.Shoot) content.gasAround(listOf(from, dead.at), raid, ground) else null
        makeNoise(
            who,
            when {
                fumes != null -> fumes.noise
                action is FightAction.Shoot -> content.attackWith(scene.person.inHand, scene.person).noise
                blow is Blow.Hit -> content.strikeOf(scene.person).noise
                else -> content.quietened(content.rules.actions.shove, scene.person).noise
            },
        )
        if (action is FightAction.Shoot) asSomebody(who) { takeOneFromPack(checkNotNull(content.loadedAmmo(state.survivor))) }
        // Hit or miss, one spark is enough.
        if (fumes != null) return burn(content, ground)
        // Hit or not, it is awake now and turns around. It has noticed them once it has had its turn.
        changeDead(target) { it.copy(mood = if (it.mood == Mood.ASLEEP) Mood.IDLE else it.mood, facing = if (it.mood == Mood.HUNTING) it.facing else it.at.facingTo(from, it.facing)) }
        if (blow.chance < SURE) {
            val works = random.nextInt(100) < blow.chance
            record(SharedEvent.OddsRolled(action, blow.chance, works))
            if (!works) return
        }
        when (blow) {
            is Blow.Hit -> {
                record(FightEvent.DeadHurt(target, blow.damage, dies = blow.healthLeft == 0))
                if (blow.healthLeft > 0) return changeDead(target) { it.copy(health = blow.healthLeft) }
                changeCrowd { crowd -> crowd.copy(dead = crowd.dead.filter { it.id != target }) }
                if (blow.bursts == 0) return
                record(FightEvent.DeadBurst(target))
                for (near in crowd.people.filterValues { ground.canTouch(it.at, dead.at) }.keys) hurt(near, blow.bursts, content) { damage, blocked -> FightEvent.PersonHurt(near, target, damage, blocked) }
            }
            is Blow.Push -> {
                if (blow.to != dead.at) {
                    changeDead(target) { it.copy(at = blow.to) }
                    record(FightEvent.DeadPushed(target, blow.to))
                }
                blow.falls.forEach { fall(it) }
            }
        }
    }
}

/** What a strike, a shot or a shove does if it works. Null for anything else, and when it isn't possible. */
internal fun blow(action: FightAction, state: GameState, content: GameContent): Blow? = when (action) {
    is FightAction.Strike -> Scene(state, content, content.groundOf(state.raid), action.who, fights = true).blow(action)
    is FightAction.Shoot -> Scene(state, content, content.groundOf(state.raid), action.who, fights = true).blow(action)
    is FightAction.Shove -> Scene(state, content, content.groundOf(state.raid), action.who, fights = true).blow(action)
    else -> null
}

/** The building as it is now, for everybody who walks and looks. */
internal fun GameContent.groundOf(raid: Raid, open: (Passage) -> Boolean = { it.isOpen() }) = Ground(raid.building, { furniture.getValue(it).blocks == Blocks.VIEW }, open)

/** What [who] can do from where they are. Unless somebody [fights], they can walk as far as they like. */
internal class Scene(state: GameState, private val content: GameContent, private val ground: Ground, private val who: SurvivorId, val fights: Boolean) {
    private val rules = content.rules.fight
    private val crowd: Crowd = checkNotNull(state.raid.crowd)
    val person = state.people.getValue(who)
    val stand = crowd.people.getValue(who)

    /** Whoever has one of the dead on them needs a whole turn to get away, unless they are slippery. */
    private val isCaught = fights && content.skill(person) { slipPast } == 0 && crowd.bitersOf(who, ground).isNotEmpty()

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

    fun blow(action: FightAction): Blow? = when (action) {
        is FightAction.Strike -> blowAt(action.target) { from, dead -> content.hit(person, from, dead).takeIf { it.damage > 0 && canPay(content.strikeOf(person).energy, person) } }
        is FightAction.Shove -> blowAt(action.target) { from, dead -> rules.push(who, from, dead, crowd, ground) }
        is FightAction.Shoot -> if (stand.actions < 1 || content.loadedAmmo(person) == null) null else crowd.dead.firstOrNull { it.id == action.target && !it.isHidden && canHit(it) }?.let { content.shot(person, stand.at, it) }?.takeIf { it.damage > 0 }
        else -> null
    }

    private fun canHit(dead: Dead) = ground.canSee(stand.at, dead.at) && ground.isLineFree(stand.at, dead.at, crowd.others(who) - dead.at)

    private fun <B : Blow> blowAt(target: EnemyId, what: (Place, Dead) -> B?): B? = standTo(target)?.let { from -> what(from, crowd.dead.first { it.id == target }) }
}
