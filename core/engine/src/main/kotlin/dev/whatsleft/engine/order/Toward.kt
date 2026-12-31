package dev.whatsleft.engine.order

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Reach
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.FightPart
import dev.whatsleft.engine.fight.canHit
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.fight.isInThrow
import dev.whatsleft.engine.fight.reachOf
import dev.whatsleft.engine.fight.waysOf
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.indoors.IndoorPart
import dev.whatsleft.engine.indoors.canUseFeature
import dev.whatsleft.engine.indoors.isBeside
import dev.whatsleft.engine.indoors.placesToPull
import dev.whatsleft.engine.room
import dev.whatsleft.engine.walking.Ways
import dev.whatsleft.engine.walking.stepsOf
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Mood
import dev.whatsleft.model.Place
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.SurvivorId

/** Whoever does something in a building, or null when everybody does it together. */
val GameAction.doneBy: SurvivorId? get() = when (this) {
    is FightAction -> who
    is IndoorAction.Deed -> who
    else -> null
}

/** The way of [who] to where [what] can be done. Whoever is [on their way][isOnWay] remembers where one of the dead stands or lies that hasn't noticed anybody. */
internal class Toward private constructor(private val state: GameState, private val content: GameContent, private val what: GameAction, private val who: SurvivorId, private val isOnWay: Boolean) {
    private val rules = content.rules.fight
    private val raid = state.raid
    private val crowd = checkNotNull(raid.crowd)
    private val ground = content.groundOf(raid)
    private val stand = crowd.people.getValue(who)

    /** Everywhere they can walk to, around everybody else. */
    val ways: Ways = ground.waysOf(who, crowd)

    /** Where to stand for it, and null for what can't be done from anywhere. */
    private val isGood: ((Place) -> Boolean)? = goodPlaces()

    /** The nearest place for it that they can walk to, which is right here if it can be. */
    val place: Place? by lazy { isGood?.let { good -> if (good(stand.at)) stand.at else ways.nearest(good) } }

    /** How it will be when they are there. */
    val there: GameState? by lazy { place?.let { state.at(it) } }

    val length: Int? get() = place?.let(ways::lengthTo)

    /** Whether they get there, and can do it then. */
    val isPossible: Boolean by lazy {
        val length = length
        length != null && (length == 0 || content.reachOf(who, crowd, ground, state) > 0) && (if (what is FightAction) FightPart.canDo(what, checkNotNull(there), content) else IndoorPart.canDo(what as IndoorAction.Deed, checkNotNull(there), content)) &&
            (what !is FightAction.Walk || length > 0)
    }

    /** All the turns until it is done, this one included, as long as nothing moves. What takes a moment is done in the turn in which they get there. */
    fun cost(content: GameContent): ActionCost {
        val then = there ?: return ActionCost(turns = 0, noise = 0)
        if (!isPossible) return ActionCost(turns = 0, noise = 0)
        val done = if (what is FightAction) FightPart.costOf(what, then, content) else IndoorPart.costOf(what as IndoorAction.Deed, then, content)
        return done.copy(turns = done.turns + turnsBefore(content))
    }

    /** So many turns only bring them nearer. In the next one they get there. */
    fun turnsBefore(content: GameContent): Int {
        val left = (length ?: return 0) - content.reachOf(who, crowd, ground, state)
        val each = stepsOf(rules.walk)
        return if (left <= 0) 0 else (left + each - 1) / each
    }

    private fun GameState.at(place: Place) = if (place == stand.at) this else copy(raid = raid.copy(crowd = crowd.copy(people = crowd.people + (who to stand.copy(at = place)))))

    private fun goodPlaces(): ((Place) -> Boolean)? {
        fun target(id: EnemyId) = crowd.dead.firstOrNull { it.id == id && !it.isHidden }?.takeIf { dead -> isOnWay && dead.mood != Mood.HUNTING || crowd.people.values.any { ground.canSee(it.at, dead.at) } }
        fun touches(id: EnemyId): ((Place) -> Boolean)? = target(id)?.let { dead -> { place -> ground.canTouch(place, dead.at) } }
        fun aims(id: EnemyId, isNear: Boolean): ((Place) -> Boolean)? = target(id)?.let { dead -> { place -> (!isNear || rules.isInThrow(place, dead.at)) && canHit(place, dead, who, crowd, ground) } }
        fun inRoom(id: RoomId): ((Place) -> Boolean)? = raid.room(id).takeIf { it.seen }?.let { { place -> ground.roomAt(place)?.id == id } }
        fun isSeen(room: RoomId?) = raid.building.rooms.any { it.seen && it.id == room }
        return when (what) {
            is FightAction.Walk -> { place -> place == what.to }
            is FightAction.Strike -> touches(what.target)
            is FightAction.Shove -> touches(what.target)
            is FightAction.Special -> content.moves[what.move]?.let { move -> if (move.reach == Reach.HAND) touches(what.target) else aims(what.target, move.flies) }
            is FightAction.Shoot -> aims(what.target, isNear = false)
            is FightAction.ThrowAt -> aims(what.target, isNear = true)
            is FightAction.ThrowTo -> if (!ground.fits(what.to)) null else { place -> rules.isInThrow(place, what.to) && ground.canSee(place, what.to) }
            is IndoorAction.AtDoor -> raid.building.passages.firstOrNull { it.id == what.door }?.takeIf { isSeen(it.from) || isSeen(it.to) }?.let { way -> { place -> ground.reachesDoor(place, way) } }
            is IndoorAction.Search -> what.room?.let { room ->
                val thing = what.first?.let { raid.room(room).furniture.getOrNull(it) }
                inRoom(room)?.let { isIn -> if (thing == null || ways.nearest { isIn(it) && thing.box.isBeside(it) } == null) isIn else { place -> isIn(place) && thing.box.isBeside(place) } }
            } ?: { place -> place == stand.at }
            is IndoorAction.OpenPrize -> inRoom(raid.building.prize.room)
            is IndoorAction.UseFeature -> raid.building.feature?.room?.let(raid::room)?.takeIf { it.seen }?.let { { place -> content.canUseFeature(state.at(place), who, ground) } }
            is IndoorAction.BringAlong, is IndoorAction.LeaveBehind -> crowd.waiting?.takeIf { at -> crowd.people.values.any { ground.canSee(it.at, at) } }?.let { at -> { place -> ground.canTouch(place, at) } }
            is IndoorAction.TakePack -> raid.packs.getOrNull(what.index)?.takeIf { raid.room(it.room).seen }?.let { pack -> { place -> ground.canTouch(place, pack.at) } }
            is IndoorAction.HelpUp -> crowd.fallen[what.whom]?.let { fallen -> { place -> ground.canTouch(place, fallen.at) } }
            is IndoorAction.PullOver -> raid.building.rooms.firstOrNull { it.id == what.room && it.seen }?.let { placesToPull(who, it, what.index, crowd, content, ground) }
            // With what they have on them, wherever they are.
            else -> { place -> place == stand.at }
        }
    }

    /** What was worked out about one moment. */
    private class Known(val state: GameState, val content: GameContent) {
        val all = HashMap<Triple<GameAction, SurvivorId, Boolean>, Toward>()
    }

    companion object {
        /** A button asks for the same way about ten times, so that of the last moment is kept. Each thread has its own. */
        private val known = ThreadLocal<Known?>()

        operator fun invoke(state: GameState, content: GameContent, what: GameAction, who: SurvivorId = checkNotNull(what.doneBy), isOnWay: Boolean = false): Toward {
            val now = known.get()?.takeIf { it.state === state && it.content === content } ?: Known(state, content).also(known::set)
            return now.all.getOrPut(Triple(what, who, isOnWay)) { Toward(state, content, what, who, isOnWay) }
        }
    }
}
