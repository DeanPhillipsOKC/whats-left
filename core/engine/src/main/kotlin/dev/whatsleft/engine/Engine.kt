package dev.whatsleft.engine

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.Alarm
import dev.whatsleft.content.AttackRules
import dev.whatsleft.content.FeatureType
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Gas
import dev.whatsleft.content.Move
import dev.whatsleft.content.Outcome
import dev.whatsleft.content.Reach
import dev.whatsleft.content.Span
import dev.whatsleft.engine.fight.Blow
import dev.whatsleft.engine.fight.DeadMove
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.Scene
import dev.whatsleft.engine.fight.blow
import dev.whatsleft.engine.fight.bitesOf
import dev.whatsleft.engine.fight.deadMoves
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.fight.movesOf
import dev.whatsleft.engine.fight.others
import dev.whatsleft.engine.gear.armorOf
import dev.whatsleft.engine.gear.attackWith
import dev.whatsleft.engine.gear.slotsUsed
import dev.whatsleft.engine.gear.statsOf
import dev.whatsleft.engine.gear.weaponFor
import dev.whatsleft.engine.goal.GoalAction
import dev.whatsleft.engine.goal.Toward
import dev.whatsleft.engine.goal.forgetGoals
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.home.boardsAdded
import dev.whatsleft.engine.home.canImprove
import dev.whatsleft.engine.home.changeHomeNoise
import dev.whatsleft.engine.home.useUp
import dev.whatsleft.engine.home.passHours
import dev.whatsleft.engine.home.scrapAt
import dev.whatsleft.engine.home.sleepHealth
import dev.whatsleft.engine.home.visitors
import dev.whatsleft.engine.gear.moving
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.indoors.NoiseAhead
import dev.whatsleft.engine.indoors.hides
import dev.whatsleft.engine.indoors.inView
import dev.whatsleft.engine.indoors.isFight
import dev.whatsleft.engine.indoors.isQuick
import dev.whatsleft.engine.indoors.noiseAhead
import dev.whatsleft.engine.indoors.standAt
import dev.whatsleft.engine.indoors.standToPull
import dev.whatsleft.engine.indoors.standToTalk
import dev.whatsleft.engine.indoors.withPlaces
import dev.whatsleft.engine.movement.lightUp
import dev.whatsleft.engine.raid.deadWithTheHour
import dev.whatsleft.engine.raid.featureOf
import dev.whatsleft.engine.raid.nextHour
import dev.whatsleft.engine.town.comeHome
import dev.whatsleft.engine.town.lightLeft
import dev.whatsleft.engine.walking.Ground
import dev.whatsleft.engine.walking.Ways
import dev.whatsleft.engine.walking.waysFrom
import dev.whatsleft.model.Area
import dev.whatsleft.model.Building
import dev.whatsleft.model.Dead
import dev.whatsleft.model.Door
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Neighborhood
import dev.whatsleft.model.Pace
import dev.whatsleft.model.POINTS_PER_SQUARE
import dev.whatsleft.model.POINTS_PER_STEP
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.Place
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.model.Stats
import dev.whatsleft.model.SurvivorId

/** What one action led to. [events] are in the order they happened. */
data class Step(val state: GameState, val events: List<GameEvent>)

/** One ninth of a building seen from above: [column] from left to right and [row] from the back to the front, both from 0 to 2. */
data class RoughSpot(val column: Int, val row: Int)

/** The rules of the game, using the numbers in [content]. It holds no state of its own. The [neighborhood] has a few places for each day. */
class Engine internal constructor(private val content: GameContent, private val neighborhood: Neighborhood, private val parts: List<Part<*>>) {
    constructor(content: GameContent, neighborhood: Neighborhood) : this(content, neighborhood, PARTS)

    /** The part that [action] belongs to. It is only ever asked about its own. */
    @Suppress("UNCHECKED_CAST")
    private fun partOf(action: GameAction): Part<GameAction> = parts.first { it.has(action) } as Part<GameAction>

    private fun momentOf(state: GameState): Moment = when {
        state.isOver -> Moment.OVER
        state.isAtHome -> Moment.HOME
        isFight(state) -> Moment.FIGHT
        else -> Moment.RAID
    }

    /** Everything that can be done now. After a death only a stranger can move in, or nothing when there is nothing left to live in. */
    fun legalActions(state: GameState): List<GameAction> = momentOf(state).let { moment -> parts.flatMap { it.offers(moment, state, content) } }

    /** Whether [action] can be done now. It also knows the walks, which [legalActions] leaves out because there are so many. */
    fun isLegal(state: GameState, action: GameAction): Boolean = parts.any { it.has(action) } && partOf(action).allows(action, momentOf(state), state, content)

    /** A raid that has begun without anybody having a place in it yet. Going out does this too, so it is only for one that begins in any other way. */
    fun withPlaces(state: GameState, random: RandomStreams): GameState = content.withPlaces(state, random.combat)

    /** Every place that [who] gets to, in this turn when it is a fight, and the actions it takes. */
    fun reach(state: GameState, who: SurvivorId, pace: Pace): Map<Place, Int> = Scene(state, content, content.groundOf(state.raid), who, isFight(state)).run { ways(pace).places.mapNotNull { place -> actionsTo(place, pace)?.let { place to it } }.toMap() }

    /** The way that [walk] goes, without where it begins. Null when it isn't possible. */
    fun pathOf(state: GameState, walk: FightAction.Walk): List<Place>? = if (!isLegal(state, walk)) null else Scene(state, content, content.groundOf(state.raid), walk.who, isFight(state)).ways(walk.pace).pathTo(walk.to)

    /** The building as it is now, for everything about walking and looking. */
    fun ground(state: GameState): Ground = content.groundOf(state.raid)

    /**
     * How it will be when whoever does [action] is where it can be done, with a whole turn before them. What it costs there, and how likely it is to
     * work, is the same as for anything close by. Null when it is no use going there.
     */
    fun there(state: GameState, action: GameAction): GameState? = Toward(state, content, action).there

    /** The turns until it is done, this one included, if nothing moves. */
    fun turnsFor(state: GameState, action: GoalAction.GoFor): Int? = Toward(state, content, action.what).turns(action.pace)

    /** They stand where it can be done already, and only need a whole turn for it. */
    fun isThere(state: GameState, action: GoalAction.GoFor): Boolean = Toward(state, content, action.what).place == state.raid.crowd?.people?.get(action.who)?.at

    /** The way that they would walk to it, with where they stand first. Empty when somebody is in the way. */
    fun wayTo(state: GameState, action: GameAction): List<Place> = Toward(state, content, action).run { place?.let { ways.pathTo(it) }?.let { listOf(ways.from) + it } }.orEmpty()

    /** Whether they would be on guard at the end of this turn. */
    fun guards(state: GameState, action: GoalAction.GoFor): Boolean = Toward(state, content, action.what).leg(action.pace, action.guarded)?.guards == true

    /** Everywhere that [who] can walk to, however long it takes. */
    fun ways(state: GameState, who: SurvivorId): Ways = checkNotNull(state.raid.crowd).let { crowd -> content.groundOf(state.raid).waysFrom(crowd.people.getValue(who).at, crowd.others(who)) }

    /**
     * Who bites whom when this turn is over right after [action], and what it takes from them. Empty while somebody still has something to do, because
     * they are asked again before that. What is uncertain can end in two ways, and this has the bites of both.
     */
    fun bitesAfter(state: GameState, action: GameAction): Map<EnemyId, DeadMove.Bite> = (if (chance(state, action) == null) listOf(true) else listOf(true, false)).map { works ->
        val draft = Draft(state, Trial(works))
        try {
            with(partOf(action)) { draft.perform(action, Turn(content, neighborhood, RandomStreams.fromSeed(0), before = state)) }
            emptyMap()
        } catch (_: TurnEnds) {
            bitesOf(draft.state, content, content.groundOf(draft.raid))
        }
    }.reduce { one, other -> one + other }

    /** What a strike or a shove does if it works. Null when it isn't possible. */
    fun blow(state: GameState, action: FightAction): Blow? = blow(action, state, content)

    /** Whether [who] can get to it by hand in this turn, and has an action left then. */
    fun reaches(state: GameState, who: SurvivorId, target: EnemyId): Boolean = Scene(state, content, content.groundOf(state.raid), who, fights = true).standTo(target) != null

    /** Where somebody does this [action], which can be a step or more from where they are. Null when it isn't possible. */
    fun placeFor(state: GameState, action: GameAction): Place? {
        if (action is FightAction.EndTurn || !isLegal(state, action)) return null
        val ground = content.groundOf(state.raid)
        val fights = isFight(state)
        fun scene(who: SurvivorId) = Scene(state, content, ground, who, fights)
        return when (action) {
            is FightAction.Walk -> action.to
            is FightAction.Strike -> Scene(state, content, ground, action.who, fights = true).standTo(action.target)
            is FightAction.Shove -> Scene(state, content, ground, action.who, fights = true).standTo(action.target)
            is FightAction.Shoot -> scene(action.who).stand.at
            is FightAction.Special -> if (content.moves.getValue(action.move).reach == Reach.HAND) Scene(state, content, ground, action.who, fights = true).standTo(action.target) else scene(action.who).stand.at
            is FightAction.ThrowAt -> scene(action.who).stand.at
            is FightAction.ThrowTo -> scene(action.who).stand.at
            is FightAction.Guard -> scene(action.who).stand.at
            is FightAction.Call -> scene(action.who).stand.at
            is FightAction.Hold -> scene(action.who).standTo(action.target)
            is IndoorAction.BringAlong, is IndoorAction.LeaveBehind -> scene(action.who).standToTalk(checkNotNull(state.raid.crowd), ground)
            is IndoorAction.AtDoor -> scene(action.who).standAt(state.raid.passage(action.door), action.isQuick(), fights, ground)
            is IndoorAction.PullOver -> scene(action.who).standToPull(state.raid.room(action.room), action.index, checkNotNull(state.raid.crowd), content, ground)
            is IndoorAction.Deed -> scene(action.who).stand.at
            else -> null
        }
    }

    /** What this survivor can do that not everybody can. */
    fun moves(state: GameState, who: SurvivorId): List<Move> = content.movesOf(state.people.getValue(who))

    /** Everywhere that [who] can throw this [item] to, when it is something that breaks. One place for each step is close enough. */
    fun throwsTo(state: GameState, who: SurvivorId, item: ItemTypeId): Set<Place> {
        val crowd = state.raid.crowd ?: return emptySet()
        val scene = Scene(state, content, content.groundOf(state.raid), who, isFight(state, content))
        val below = crowd.people.getValue(who).at.below
        return state.raid.building.rooms.filter { it.seen && (it.under != null) == below }.flatMap { it.area.places(below) }.filterTo(mutableSetOf()) { scene.canThrow(item, it) }
    }

    private fun Area.places(below: Boolean) = (y * POINTS_PER_SQUARE until (y + height) * POINTS_PER_SQUARE step POINTS_PER_STEP).flatMap { down ->
        (x * POINTS_PER_SQUARE until (x + width) * POINTS_PER_SQUARE step POINTS_PER_STEP).map { Place(it + POINTS_PER_STEP / 2, down + POINTS_PER_STEP / 2, below) }
    }

    /** What each of the dead does if the turn ends now, which is exactly what happens. A screen has to leave out those that nobody sees. */
    fun deadMoves(state: GameState): Map<EnemyId, DeadMove> = deadMoves(state, content, content.groundOf(state.raid))

    /** The chance of a legal [action] working, as a percentage. Null means it always works. */
    fun chance(state: GameState, action: GameAction): Int? {
        require(isLegal(state, action)) { "$action is not possible now" }
        return partOf(action).chance(action, state, content)
    }

    /** The health that sleep gives back now, once it is paid for. */
    fun sleepHealth(state: GameState): Int = content.sleepHealth(state.survivor)
        .coerceAtMost(limits(state).health - state.survivor.health + price(state, HomeAction.Sleep).health)

    /** The hours a legal [action] at home takes. */
    fun hours(state: GameState, action: GameAction): Int = partOf(action).effort(action, state, content).hours

    /** The scrap that [action] takes, whether or not there is enough. */
    fun scrap(state: GameState, action: GameAction): Int = partOf(action).effort(action, state, content).uses.filter { it.item == content.rules.home.scrap.item }.sumOf { it.count }

    /** All the scrap in the house. */
    fun scrapLeft(state: GameState): Int = content.scrapAt(state)

    /** The boards that this [work] puts on every side of the fence. */
    fun boardsAdded(state: GameState, work: Outcome.Strengthen): Int = content.boardsAdded(work, state.survivor)

    /** A bench can still make this weapon better. */
    fun canImprove(state: GameState, weapon: ItemTypeId): Boolean = content.canImprove(state.survivor, weapon)

    /** The slots that so many of one item take up. */
    fun slotsUsed(stack: ItemStack): Int = content.slotsUsed(stack)

    /** The sides of the fence where the dead will be tonight, if the survivor goes to bed now. */
    fun visitors(state: GameState): List<FenceSide> = visitors(state.home, content)

    /** The survivor is dead, and nobody can move in after them. */
    fun isLost(state: GameState): Boolean = state.isOver && legalActions(state).isEmpty()

    /** The turn on which the hour strikes next. */
    fun nextHour(state: GameState): Int = state.nextHour(content.rules.hour)

    /** How many of the dead walk in at the next hour, unless they find nobody. */
    fun deadWithTheHour(state: GameState): Int = state.deadWithTheHour(content.rules)

    /** The hours of light that are left today. */
    fun lightLeft(state: GameState): Int = state.lightLeft(content.rules.day, content.rules.hour)

    /** Whoever lies low now is not found before the hour strikes. */
    fun hides(state: GameState): Boolean = hides(state, content)

    /** The most health and energy the survivor can have, and their pack slots. */
    fun limits(state: GameState): Limits = content.limitsOf(state.survivor)

    /** What the armor worn takes off each hit. */
    fun armor(state: GameState): Int = content.armorOf(state.survivor)?.blocks ?: 0

    /** What a strike is made with now, or null for bare hands. */
    fun strikesWith(state: GameState): ItemTypeId? = content.weaponFor(state.survivor)

    /** The survivor's stats with everything worn and learned. */
    fun stats(state: GameState): Stats = content.statsOf(state.survivor)

    /** The pack slots everything carried takes up. */
    fun slotsUsed(state: GameState): Int = content.slotsUsed(state.survivor.pack)

    /** What attacking with [weapon] would be like for this survivor, whether or not it is in hand. */
    fun attackWith(state: GameState, weapon: ItemTypeId): AttackRules = content.attackWith(weapon, state.survivor)

    /** The turns a legal [action] takes and the noise it makes, whether or not it works. At home there are [hours] in place of turns. */
    fun cost(state: GameState, action: GameAction): ActionCost = partOf(action).let {
        if (state.isAtHome) ActionCost(turns = 0, noise = it.effort(action, state, content).noise) else it.cost(action, state, content)
    }

    /** What one turn of walking adds to the noise. */
    fun walkNoise(state: GameState): Int = content.moving(ActionCost(turns = 0, content.rules.fight.walkNoise), state.survivor).noise

    /** What [action] in a building does to the noise, which also falls while the turns pass. */
    fun noiseAhead(state: GameState, action: GameAction): NoiseAhead = content.noiseAhead(state, cost(state, action), hush = if (action is IndoorAction.LieLow) content.rules.noise.fallsLyingLow else 0)

    /** The energy an action takes, whether or not it works, and the health that pays for what energy is missing. */
    fun price(state: GameState, action: GameAction): Price = partOf(action).price(action, state, content)

    /** One of the dead that is in view comes for somebody, and can get there. Then everything goes one turn at a time. */
    fun isFight(state: GameState): Boolean = state.raid.status == RaidStatus.ACTIVE && isFight(state, content)

    /** The dead that somebody sees now. A screen shows no others. */
    fun deadInView(state: GameState): List<Dead> = checkNotNull(state.raid.crowd).inView(content.groundOf(state.raid))

    /** Where whoever can be talked to waits, when somebody sees them. */
    fun waitingInView(state: GameState): Place? = state.raid.crowd?.run { waiting?.takeIf { at -> people.values.any { ground(state).canSee(it.at, at) } } }

    /** What each of this [kind] starts with. */
    fun healthOf(kind: EnemyKind): Int = content.rules.fight.kinds.getValue(kind).health

    /** Where in the building the prize is, as far as it can be known from outside. */
    fun roughSpot(building: Building): RoughSpot {
        val area = building.rooms.first { it.id == building.prize.room }.area
        fun third(middle: Float, whole: Int) = (middle * 3 / whole).toInt().coerceIn(0, 2)
        val areas = building.rooms.map { it.area }
        return RoughSpot(third(area.x + area.width / 2f, areas.maxOf { it.x + it.width }), third(area.y + area.height / 2f, areas.maxOf { it.y + it.height }))
    }

    /** What only this kind of building has, or null once it is used up. */
    fun feature(state: GameState): FeatureType? = content.featureOf(state.raid)

    /**
     * The only way the game changes. [random] moves as it is drawn from.
     * An action outside [legalActions] throws, and leaves [random] where it was.
     */
    fun reduce(state: GameState, action: GameAction, random: RandomStreams): Step {
        require(isLegal(state, action)) { "$action is not possible now" }
        val part = partOf(action)
        val turn = Turn(content, neighborhood, random, before = state)
        val draft = Draft(state)
        if (state.isOver) {
            // Nobody is left to pay for anything, and no time passes for the dead.
            with(part) { draft.perform(action, turn) }
            return Step(draft.state, draft.events)
        }
        part.toll(action)?.let { draft.pay(part.price(action, state, content), it) }
        val effort = part.effort(action, state, content).takeIf { state.isAtHome }
        if (effort != null) draft.useUp(effort.uses, content)
        with(part) { draft.perform(action, turn) }
        if (effort != null) {
            draft.passHours(effort.hours)
            draft.changeHomeNoise(effort.noise, content)
        }
        if (draft.raid.status == RaidStatus.ACTIVE) draft.forgetGoals(content)
        draft.lightUp(content)
        if (!state.isAtHome && draft.state.isAtHome) draft.comeHome(content, neighborhood)
        return Step(draft.state, draft.events)
    }
}
