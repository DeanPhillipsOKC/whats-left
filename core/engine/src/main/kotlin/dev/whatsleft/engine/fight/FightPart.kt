package dev.whatsleft.engine.fight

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
import dev.whatsleft.engine.gear.strikeOf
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
import dev.whatsleft.model.Raid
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
            val scene = Scene(state, content, ground, who)
            buildList {
                for (dead in crowd.dead) {
                    if (scene.blow(FightAction.Strike(who, dead.id)) != null) add(FightAction.Strike(who, dead.id))
                    if (scene.blow(FightAction.Shove(who, dead.id)) != null) add(FightAction.Shove(who, dead.id))
                }
                if (!scene.stand.guards && canPay(content.rules.fight.guardEnergy, scene.person)) add(FightAction.Guard(who))
            }
        } + FightAction.EndTurn
    }

    override fun allows(action: FightAction, moment: Moment, state: GameState, content: GameContent): Boolean {
        if (action !is FightAction.Walk) return super.allows(action, moment, state, content)
        val crowd = state.raid.crowd
        if (crowd == null || action.who !in crowd.people || moment != Moment.RAID && moment != Moment.FIGHT) return false
        return Scene(state, content, content.groundOf(state.raid), action.who).actionsTo(action.to, action.pace) != null
    }

    override fun price(action: FightAction, state: GameState, content: GameContent): Price = when (action) {
        is FightAction.Strike -> state.people.getValue(action.who).let { priceOf(content.strikeOf(it).energy, it) }
        is FightAction.Guard -> priceOf(content.rules.fight.guardEnergy, state.people.getValue(action.who))
        is FightAction.Walk, is FightAction.Shove, is FightAction.EndTurn -> Price(energy = 0, health = 0)
    }

    /** Whoever does it pays for it, and that isn't always you. */
    override fun toll(action: FightAction): Toll? = null

    override fun chance(action: FightAction, state: GameState, content: GameContent): Int? = blow(action, state, content)?.chance?.takeIf { it < SURE }

    override fun Draft.perform(action: FightAction, turn: Turn) {
        val content = turn.content
        val ground = content.groundOf(raid)
        val price = price(action, state, content)
        when (action) {
            is FightAction.Walk -> {
                val scene = Scene(state, content, ground, action.who)
                val actions = checkNotNull(scene.actionsTo(action.to, action.pace))
                walk(action.who, scene.ways(action.pace).pathTo(action.to), action.pace, actions)
            }
            is FightAction.Strike -> hit(action, action.who, action.target, price, content, ground, turn.random.combat)
            is FightAction.Shove -> hit(action, action.who, action.target, price, content, ground, turn.random.combat)
            is FightAction.Guard -> {
                asSomebody(action.who) { pay(price, Toll.DEED) }
                changeStand(action.who) { it.copy(actions = it.actions - 1, guards = true) }
                record(FightEvent.PersonGuards(action.who))
            }
            is FightAction.EndTurn -> deadTurn(content, ground)
        }
    }

    private fun Draft.walk(who: SurvivorId, path: List<Place>, pace: Pace, actions: Int) {
        val before = listOf(crowd.people.getValue(who).at) + path
        changeStand(who) {
            it.copy(at = path.last(), facing = before[before.size - 2].facingTo(path.last(), it.facing), actions = it.actions - actions, guards = false, isQuiet = it.isQuiet && pace == Pace.SNEAK)
        }
        record(FightEvent.PersonWalked(who, path, pace))
    }

    private fun Draft.hit(action: FightAction, who: SurvivorId, target: EnemyId, price: Price, content: GameContent, ground: Ground, random: RandomStream) {
        val scene = Scene(state, content, ground, who)
        val from = checkNotNull(scene.standTo(target))
        val blow = checkNotNull(scene.blow(action))
        if (from != scene.stand.at) walk(who, scene.ways(Pace.WALK).pathTo(from), Pace.WALK, actions = 1)
        val dead = crowd.dead.first { it.id == target }
        asSomebody(who) { pay(price, Toll.DEED) }
        changeStand(who) { it.copy(actions = it.actions - 1, facing = it.at.facingTo(dead.at, it.facing), guards = false, isQuiet = false) }
        if (blow.chance < SURE) {
            val works = random.nextInt(100) < blow.chance
            record(SharedEvent.OddsRolled(action, blow.chance, works))
            // It wakes up from it all the same.
            if (!works) return changeDead(target) { it.copy(mood = if (it.mood == Mood.ASLEEP) Mood.IDLE else it.mood) }
        }
        when (blow) {
            is Blow.Hit -> {
                record(FightEvent.DeadHurt(target, blow.damage, dies = blow.healthLeft == 0))
                if (blow.healthLeft == 0) changeCrowd { crowd -> crowd.copy(dead = crowd.dead.filter { it.id != target }) }
                else changeDead(target) { it.copy(health = blow.healthLeft, mood = if (it.mood == Mood.ASLEEP) Mood.IDLE else it.mood) }
            }
            is Blow.Push -> {
                if (blow.to != dead.at) {
                    changeDead(target) { it.copy(at = blow.to) }
                    record(FightEvent.DeadPushed(target, blow.to))
                }
                changeDead(target) { it.copy(mood = if (it.mood == Mood.ASLEEP) Mood.IDLE else it.mood) }
                blow.falls.forEach { fall(it) }
            }
        }
    }
}

/** What a strike or a shove does if it works. Null for anything else, and when it isn't possible. */
internal fun blow(action: FightAction, state: GameState, content: GameContent): Blow? = when (action) {
    is FightAction.Strike -> Scene(state, content, content.groundOf(state.raid), action.who).blow(action)
    is FightAction.Shove -> Scene(state, content, content.groundOf(state.raid), action.who).blow(action)
    else -> null
}

/** The building as it is now, for everybody who walks and looks. */
internal fun GameContent.groundOf(raid: Raid) = Ground(raid.building, { furniture.getValue(it).blocks == Blocks.VIEW }, { it.isOpen() })

/** What [who] can do from where they are. */
internal class Scene(state: GameState, private val content: GameContent, private val ground: Ground, private val who: SurvivorId) {
    private val rules = content.rules.fight
    private val crowd: Crowd = checkNotNull(state.raid.crowd)
    val person = state.people.getValue(who)
    val stand = crowd.people.getValue(who)

    /** Whoever has one of the dead on them needs a whole turn to get away. */
    val isCaught = crowd.bitersOf(who, ground).isNotEmpty()

    private val walks by lazy { ground.waysFrom(stand.at, crowd.others(who), steps(rules.walkSteps * mostWalks())) }
    private val sneaks by lazy { ground.waysFrom(stand.at, crowd.others(who), steps(rules.sneakSteps * mostWalks())) }

    /** Everywhere they get to in this turn. */
    fun ways(pace: Pace): Ways = if (pace == Pace.SNEAK) sneaks else walks

    private fun mostWalks() = if (isCaught) stand.actions / rules.actions else stand.actions

    /** The actions that it takes to go there, or null when they don't get there. */
    fun actionsTo(place: Place, pace: Pace): Int? {
        val length = ways(pace).lengthTo(place)?.takeIf { it > 0 } ?: return null
        val each = steps(if (pace == Pace.SNEAK) rules.sneakSteps else rules.walkSteps)
        return if (isCaught) rules.actions else (length + each - 1) / each
    }

    /** Where to stand to touch it, which is right here when it is in reach. Null when they don't get there and have an action left. */
    fun standTo(target: EnemyId): Place? {
        val dead = crowd.dead.firstOrNull { it.id == target } ?: return null
        if (stand.actions < 1) return null
        if (ground.canTouch(stand.at, dead.at)) return stand.at
        if (stand.actions < 2 || isCaught) return null
        return walks.nearest { ground.canTouch(it, dead.at) }?.takeIf { walks.lengthTo(it)!! <= steps(rules.walkSteps * (stand.actions - 1)) }
    }

    fun blow(action: FightAction): Blow? = when (action) {
        is FightAction.Strike -> blowAt(action.target) { from, dead -> content.hit(person, from, dead).takeIf { it.damage > 0 && canPay(content.strikeOf(person).energy, person) } }
        is FightAction.Shove -> blowAt(action.target) { from, dead -> rules.push(who, from, dead, crowd, ground) }
        else -> null
    }

    private fun <B : Blow> blowAt(target: EnemyId, what: (Place, Dead) -> B?): B? = standTo(target)?.let { from -> what(from, crowd.dead.first { it.id == target }) }
}
