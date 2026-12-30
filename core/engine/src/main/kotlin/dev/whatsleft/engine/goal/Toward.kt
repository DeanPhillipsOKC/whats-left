package dev.whatsleft.engine.goal

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Reach
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.Moment
import dev.whatsleft.engine.canPay
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.Scene
import dev.whatsleft.engine.fight.bitesOf
import dev.whatsleft.engine.fight.changeCrowd
import dev.whatsleft.engine.fight.doer
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.fight.isInThrow
import dev.whatsleft.engine.fight.others
import dev.whatsleft.engine.fight.walk
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.indoors.canUseFeature
import dev.whatsleft.engine.indoors.inView
import dev.whatsleft.engine.indoors.isBeside
import dev.whatsleft.engine.indoors.isFight
import dev.whatsleft.engine.indoors.placesToPull
import dev.whatsleft.engine.passage
import dev.whatsleft.engine.room
import dev.whatsleft.engine.walking.Ways
import dev.whatsleft.engine.walking.steps
import dev.whatsleft.engine.walking.waysFrom
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Pace
import dev.whatsleft.model.Place
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.SurvivorId

/** Whoever does something in a building, or null when everybody does it together. */
val GameAction.doneBy: SurvivorId? get() = when (this) {
    is FightAction -> doer
    is IndoorAction.Deed -> who
    is GoalAction -> who
    else -> null
}

/** As far as they get in this turn: up to [to], which takes so many [actions]. Then they guard, or have nothing left if [ends]. */
internal class Leg(val to: Place, val actions: Int, val guards: Boolean = false, val ends: Boolean = false)

/** The way of one person to where [what] can be done. */
internal class Toward private constructor(private val state: GameState, private val content: GameContent, private val what: GameAction, @Suppress("unused") made: Unit) {
    private val who = checkNotNull(what.doneBy)
    private val rules = content.rules.fight
    private val raid = state.raid
    private val crowd = checkNotNull(raid.crowd)
    private val ground = content.groundOf(raid)
    private val stand = crowd.people.getValue(who)
    val fights = isFight(state, content)

    private val part = GoalPart.partFor(what)
    private val moment = if (fights) Moment.FIGHT else Moment.RAID

    /** Without anything in the way but the living and the dead. */
    val ways: Ways = ground.waysFrom(stand.at, crowd.others(who))

    /** Whether it can be done right here and now. */
    val isNow: Boolean by lazy { part.allows(what, moment, state, content) }

    /** Where to stand for it, and null for what can't be done from anywhere. */
    private val isGood: ((Place) -> Boolean)? = goodPlaces()

    /** The nearest place for it that they can walk to. */
    val place: Place? by lazy { isGood?.let(ways::nearest) }

    /** Somebody stands in the way of every place for it, but could move. */
    private val behind: Ways? by lazy { if (place != null || isGood == null) null else ground.waysFrom(stand.at).takeIf { it.nearest(isGood) != null } }

    /** How it will be when they are there, with a whole turn before them. */
    val there: GameState? by lazy { (place ?: behind?.nearest(checkNotNull(isGood)))?.let { at -> state.at(at, rules.actions).takeIf { what is FightAction.Walk || part.allows(what, moment, it, content) } } }

    /** What it costs once they are there. A walk is over then. */
    val cost: ActionCost by lazy { if (what is FightAction.Walk) ActionCost(turns = 0, noise = 0) else part.cost(what, checkNotNull(there), content) }

    val length: Int? get() = place?.let(ways::lengthTo)

    private fun GameState.at(place: Place, actions: Int) = copy(raid = raid.copy(crowd = crowd.copy(people = crowd.people + (who to stand.copy(at = place, actions = actions)))))

    private fun goodPlaces(): ((Place) -> Boolean)? {
        val seen by lazy { crowd.inView(ground).associateBy { it.id } }
        fun seesDoor(id: Int) = raid.building.passages.firstOrNull { it.id.value == id }?.let { way -> raid.building.rooms.any { it.seen && (it.id == way.from || it.id == way.to) } } == true
        fun touches(target: EnemyId): ((Place) -> Boolean)? = seen[target]?.let { dead -> { place -> ground.canTouch(place, dead.at) } }
        fun aims(target: EnemyId, isNear: Boolean): ((Place) -> Boolean)? = seen[target]?.let { dead -> { place -> (!isNear || rules.isInThrow(place, dead.at)) && ground.canSee(place, dead.at) && ground.isLineFree(place, dead.at, crowd.others(who) - dead.at) } }
        fun inRoom(id: RoomId): ((Place) -> Boolean)? = raid.room(id).takeIf { it.seen }?.let { { place -> ground.roomAt(place)?.id == id } }
        return when (what) {
            is FightAction.Walk -> { place -> place == what.to }
            is FightAction.Strike -> touches(what.target)
            is FightAction.Shove -> touches(what.target)
            is FightAction.Hold -> touches(what.target)
            is FightAction.Special -> content.moves[what.move]?.let { move -> if (move.reach == Reach.HAND) touches(what.target) else aims(what.target, move.flies) }
            is FightAction.Shoot -> aims(what.target, isNear = false)
            is FightAction.ThrowAt -> aims(what.target, isNear = true)
            is FightAction.ThrowTo -> if (!ground.fits(what.to)) null else { place -> rules.isInThrow(place, what.to) && ground.canSee(place, what.to) }
            is IndoorAction.AtDoor -> if (!seesDoor(what.door.value)) null else raid.passage(what.door).let { way -> { place -> ground.reachesDoor(place, way) } }
            is IndoorAction.Search -> what.room?.let { room ->
                val thing = what.first?.let { raid.room(room).furniture.getOrNull(it) }
                inRoom(room)?.let { isIn -> if (thing == null || ways.nearest { isIn(it) && thing.box.isBeside(it) } == null) isIn else { place -> isIn(place) && thing.box.isBeside(place) } }
            }
            is IndoorAction.OpenPrize -> inRoom(raid.building.prize.room)
            is IndoorAction.UseFeature -> raid.building.feature?.room?.let(raid::room)?.takeIf { it.seen }?.let { { place -> content.canUseFeature(state.at(place, rules.actions), who, ground) } }
            is IndoorAction.BringAlong, is IndoorAction.LeaveBehind -> crowd.waiting?.takeIf { at -> crowd.people.values.any { ground.canSee(it.at, at) } }?.let { at -> { place -> ground.canTouch(place, at) } }
            is IndoorAction.PullOver -> raid.room(what.room).takeIf { it.seen }?.let { placesToPull(who, it, what.index, crowd, content, ground) }
            else -> null
        }
    }

    /** What they do about it in this turn of a fight. Null when they get no closer. */
    fun leg(pace: Pace, guarded: Boolean): Leg? {
        if (stand.actions == 0 || there == null) return null
        // They are there, and only need a whole turn for it.
        if (place == stand.at) return if (guarded) null else Leg(stand.at, actions = 0, ends = true)
        val whole = upTo(stand.actions, pace)
        if (!guarded) return whole
        if (whole == null || !isBitten(whole, pace)) return whole
        val part = upTo(stand.actions - 1, pace) ?: return null
        if (!isBitten(part, pace)) return Leg(part.to, part.actions, ends = true)
        return if (canPay(rules.guardEnergy, state.people.getValue(who))) Leg(part.to, part.actions, guards = true) else null
    }

    /** As far along the way as so many [actions] take them. */
    private fun upTo(actions: Int, pace: Pace): Leg? {
        if (actions < 1) return null
        val scene = Scene(state.at(stand.at, actions), content, ground, who, fights = true)
        val path = place?.let(ways::pathTo) ?: behind?.let { it.pathTo(checkNotNull(it.nearest(checkNotNull(isGood)))) } ?: return null
        val to = path.lastOrNull { scene.actionsTo(it, pace) != null } ?: return null
        return Leg(to, checkNotNull(scene.actionsTo(to, pace)))
    }

    private fun isBitten(leg: Leg, pace: Pace): Boolean {
        val then = Draft(state).apply { goAlong(who, leg, pace, content) }.state
        return bitesOf(then, content, ground).values.any { it.who == who }
    }

    /** The turns until it is done, this one included, as long as nothing moves. */
    fun turns(pace: Pace): Int? {
        val length = if (there == null) return null else length ?: behind?.let { it.lengthTo(checkNotNull(it.nearest(checkNotNull(isGood)))) } ?: return null
        val each = steps(if (pace == Pace.SNEAK) rules.sneakSteps else rules.walkSteps)
        var walks = (length + each - 1) / each
        val cost = cost.turns
        val needs = if (what is FightAction.Walk) 0 else if (cost > 0) rules.actions else (what as? FightAction.Special)?.let { content.moves.getValue(it.move).actions } ?: 1
        // Whoever has one of them on them gets away with a whole turn, and no farther than with one action.
        val isCaught = fights && Scene(state, content, ground, who, fights = true).isCaught
        var left = if (isCaught) minOf(stand.actions - 1, 1) else stand.actions
        var turns = 1
        while (walks > left || walks == left && needs > 0) {
            walks -= left
            turns++
            left = rules.actions
        }
        if (needs > left - walks) turns++
        return turns + (cost - 1).coerceAtLeast(0)
    }

    /** What was worked out about one moment. */
    private class Known(val state: GameState, val content: GameContent) {
        val all = HashMap<GameAction, Toward>()
    }

    companion object {
        /** A button asks for the same way about ten times, so that of the last moment is kept. Each thread has its own. */
        private val known = ThreadLocal<Known?>()

        operator fun invoke(state: GameState, content: GameContent, what: GameAction): Toward {
            val now = known.get()?.takeIf { it.state === state && it.content === content } ?: Known(state, content).also(known::set)
            return now.all.getOrPut(what) { Toward(state, content, what, Unit) }
        }
    }
}

/** One leg of the way. What it takes is gone from this turn. */
internal fun Draft.goAlong(who: SurvivorId, leg: Leg, pace: Pace, content: GameContent) {
    val stand = checkNotNull(raid.crowd).people.getValue(who)
    if (leg.to == stand.at) return
    val scene = Scene(state, content, content.groundOf(raid), who, fights = true)
    walk(who, scene.ways(pace).pathTo(leg.to), pace, leg.actions, content)
}

/** Whoever did something else, or is done with it. */
internal fun Draft.dropGoal(who: SurvivorId) {
    if (raid.crowd?.people?.get(who)?.goal == null) return
    changeCrowd { it.copy(people = it.people + (who to it.people.getValue(who).copy(goal = null))) }
    record(GoalEvent.Dropped(who))
}

/** From now on this is what they are after, until it is done. */
internal fun Draft.aimFor(what: GameAction) {
    val who = checkNotNull(what.doneBy)
    changeCrowd { it.copy(people = it.people + (who to it.people.getValue(who).copy(goal = what))) }
}

/** What is gone, or can't be done any more, is nobody's goal. */
internal fun Draft.forgetGoals(content: GameContent) {
    for ((who, stand) in raid.crowd?.people.orEmpty()) {
        val goal = stand.goal ?: continue
        if (goal is FightAction.Walk && goal.to == stand.at || Toward(state, content, goal).run { there == null && !isNow }) dropGoal(who)
    }
}
