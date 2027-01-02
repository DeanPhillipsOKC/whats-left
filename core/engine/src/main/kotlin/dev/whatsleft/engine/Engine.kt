package dev.whatsleft.engine

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.AttackRules
import dev.whatsleft.content.FeatureType
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemUse
import dev.whatsleft.content.Manner
import dev.whatsleft.content.Move
import dev.whatsleft.content.Outcome
import dev.whatsleft.engine.fight.Blow
import dev.whatsleft.engine.fight.DeadMove
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.Scene
import dev.whatsleft.engine.fight.armorLeft
import dev.whatsleft.engine.fight.blow
import dev.whatsleft.engine.fight.deadMoves
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.fight.moves
import dev.whatsleft.engine.fight.others
import dev.whatsleft.engine.fight.reachOf
import dev.whatsleft.engine.fight.waysOf
import dev.whatsleft.engine.gear.attackWith
import dev.whatsleft.engine.gear.leftFor
import dev.whatsleft.engine.gear.leftWithout
import dev.whatsleft.engine.gear.slotsUsed
import dev.whatsleft.engine.gear.statsOf
import dev.whatsleft.engine.gear.stowed
import dev.whatsleft.engine.gear.weaponFor
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.home.boardsAdded
import dev.whatsleft.engine.home.canImprove
import dev.whatsleft.engine.home.changeHomeNoise
import dev.whatsleft.engine.home.fallsLeft
import dev.whatsleft.engine.home.passHours
import dev.whatsleft.engine.home.scrapAt
import dev.whatsleft.engine.home.sleepHealth
import dev.whatsleft.engine.home.useUp
import dev.whatsleft.engine.home.visitors
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.indoors.NoiseAhead
import dev.whatsleft.engine.indoors.crashOf
import dev.whatsleft.engine.indoors.inView
import dev.whatsleft.engine.indoors.isFight
import dev.whatsleft.engine.indoors.mannerOf
import dev.whatsleft.engine.indoors.noiseAhead
import dev.whatsleft.engine.indoors.staysBehind
import dev.whatsleft.engine.indoors.withPlaces
import dev.whatsleft.engine.movement.lightUp
import dev.whatsleft.engine.order.Toward
import dev.whatsleft.engine.raid.featureOf
import dev.whatsleft.engine.raid.nextHour
import dev.whatsleft.engine.town.comeOut
import dev.whatsleft.engine.town.lightLeft
import dev.whatsleft.engine.walking.Ground
import dev.whatsleft.engine.walking.Ways
import dev.whatsleft.model.Area
import dev.whatsleft.model.Building
import dev.whatsleft.model.BuildingId
import dev.whatsleft.model.Dead
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Neighborhood
import dev.whatsleft.model.POINTS_PER_SQUARE
import dev.whatsleft.model.POINTS_PER_STEP
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.Place
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.model.Stats
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.SurvivorId

/** What one action led to. [events] are in the order they happened. */
data class Step(val state: GameState, val events: List<GameEvent>)

/** One ninth of a building seen from above: [column] from left to right and [row] from the back to the front, both from 0 to 2. */
data class RoughSpot(val column: Int, val row: Int)

/** The rules of the game, using the numbers in [content]. It holds no state of its own. The [neighborhood] has what is inside each place. */
class Engine internal constructor(private val content: GameContent, private val neighborhood: Neighborhood, private val parts: List<Part<*>>) {
    constructor(content: GameContent, neighborhood: Neighborhood) : this(content, neighborhood, PARTS)

    /** The part that [action] belongs to. It is only ever asked about its own. */
    @Suppress("UNCHECKED_CAST")
    private fun partOf(action: GameAction): Part<GameAction> = parts.first { it.has(action) } as Part<GameAction>

    private fun momentOf(state: GameState): Moment = when {
        state.isOver -> Moment.OVER
        state.hasFallen -> Moment.FALLEN
        state.isAtHome -> Moment.HOME
        state.isOutside -> Moment.OUTSIDE
        isFight(state) -> Moment.FIGHT
        else -> Moment.RAID
    }

    /** Everything that can be done now. After a death only a stranger can move in, or nothing when there is nothing left to live in. */
    fun legalActions(state: GameState): List<GameAction> = momentOf(state).let { moment -> parts.flatMap { it.offers(moment, state, content) } }

    /** Whether [action] can be done now. It also knows the walks, which [legalActions] leaves out because there are so many. */
    fun isLegal(state: GameState, action: GameAction): Boolean = parts.any { it.has(action) } && partOf(action).allows(action, momentOf(state), state, content)

    /** A raid that has begun without anybody having a place in it yet. Going out does this too, so it is only for one that begins in any other way. */
    fun withPlaces(state: GameState, random: RandomStreams): GameState = content.withPlaces(state, random.combat)

    /** How far [who] can walk in this turn, as [Ways] count it. */
    fun reach(state: GameState, who: SurvivorId): Int = content.reachOf(who, checkNotNull(state.raid.crowd), content.groundOf(state.raid), state)

    /** The building as it is now, for everything about walking and looking. */
    fun ground(state: GameState): Ground = content.groundOf(state.raid)

    /** Whoever is with you and would not get out when you leave through this [door] now. When you are both down it is over, and nobody is with you any more. */
    fun leftBehind(state: GameState, door: PassageId): List<SurvivorId> = checkNotNull(state.raid.crowd).let { crowd -> (crowd.people.keys - state.you).filter { content.staysBehind(it, state.you, door, state.raid) } + crowd.fallen.keys.filter { it in state.people } }

    /** How somebody of this [name] is, while they are with you. */
    fun mannerOf(name: String): Manner = content.mannerOf(name)

    /** Where somebody does this [action], which can be far from where they are. Null when they don't get there. */
    fun placeFor(state: GameState, action: GameAction): Place? = Toward(state, content, action).place

    /** Everywhere that [who] can walk to, however long it takes. */
    fun ways(state: GameState, who: SurvivorId): Ways = checkNotNull(state.raid.crowd).let { crowd -> content.groundOf(state.raid).waysOf(who, crowd) }

    /**
     * Who bites whom in the next turn after [action] is chosen, and what it takes from them. Whoever is with you may still help, and that isn't in here.
     * What is uncertain can end in two ways, and this has the bites of both, for the most that each can take.
     */
    fun bitesAfter(state: GameState, action: GameAction): Map<EnemyId, DeadMove.Bite> = (if (chance(state, action) == null) listOf(true) else listOf(true, false)).map { works ->
        val draft = Draft(state, Trial(works))
        try {
            with(partOf(action)) { draft.perform(action, Turn(content, neighborhood, RandomStreams.fromSeed(0), before = state)) }
            emptyMap()
        } catch (_: TurnEnds) {
            draft.events.moves().mapNotNull { (id, move) -> (move as? DeadMove.Bite)?.let { id to it } }.toMap()
        }
    }.reduce { one, other -> (one.keys + other.keys).associateWith { id -> listOfNotNull(one[id], other[id]).maxBy { it.damage } } }

    /** What a blow does if it works, to those that somebody sees. Null when it isn't possible. */
    fun blow(state: GameState, action: FightAction): Blow? = blow(action, state, content)?.let { blow ->
        if (blow is Blow.Hit) return blow
        val seen = deadInView(state).map { it.id }.toSet()
        if (blow is Blow.Push) blow.copy(falls = blow.falls.filter { it in seen }) else (blow as Blow.Many).copy(done = blow.done.filter { it.target in seen })
    }

    /** The technique of this [weapon], and how many more of the dead have to go down by it before this [person] knows it. Null for what isn't a weapon. */
    fun technique(person: Survivor, weapon: ItemTypeId): Pair<Move, Int>? = content.items.getValue(weapon).move?.let(content.moves::getValue)?.let { move ->
        move to if (move.id in person.techniques) 0 else content.rules.fight.learnsAfter - (person.practice[weapon] ?: 0)
    }

    /** Everywhere that [who] can throw this [item] to, when it is something that breaks. One place for each step is close enough. */
    fun throwsTo(state: GameState, who: SurvivorId, item: ItemTypeId): Set<Place> {
        val crowd = state.raid.crowd ?: return emptySet()
        val scene = Scene(state, content, content.groundOf(state.raid), who)
        val below = crowd.people.getValue(who).at.below
        return state.raid.building.rooms.filter { it.seen && (it.under != null) == below }.flatMap { it.area.places(below) }.filterTo(mutableSetOf()) { scene.canThrow(item, it) }
    }

    private fun Area.places(below: Boolean) = (y * POINTS_PER_SQUARE until (y + height) * POINTS_PER_SQUARE step POINTS_PER_STEP).flatMap { down ->
        (x * POINTS_PER_SQUARE until (x + width) * POINTS_PER_SQUARE step POINTS_PER_STEP).map { Place(it + POINTS_PER_STEP / 2, down + POINTS_PER_STEP / 2, below) }
    }

    /** What each of the dead does if nobody does anything in this turn, which is exactly what happens. A screen has to leave out those that nobody sees. */
    fun deadMoves(state: GameState): Map<EnemyId, DeadMove> = deadMoves(state, content, content.groundOf(state.raid))

    /** The chance of a legal [action] working, as a percentage. Null means it always works. */
    fun chance(state: GameState, action: GameAction): Int? {
        require(isLegal(state, action)) { "$action is not possible now" }
        return partOf(action).chance(action, state, content)
    }

    /** The health that sleep gives back now, once it is paid for. */
    fun sleepHealth(state: GameState): Int = content.sleepHealth(state.survivor)
        .coerceAtMost(limits(state).health - state.survivor.health + price(state, HomeAction.Sleep).health)

    /** What this [item] gives back to you. */
    fun use(state: GameState, item: ItemTypeId): ItemUse = content.useBy(state.survivor, item)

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

    /** How many more times you can fall before you are dead. At 0 the next one is the end. */
    fun fallsLeft(state: GameState): Int = content.fallsLeft(state)

    /** The turn on which the hour strikes next. */
    fun nextHour(state: GameState): Int = state.nextHour(content.rules.hour)

    /** How dangerous this [place] is, from 1 to 3. */
    fun dangerOf(place: BuildingId): Int = content.town.dangerOf(content.town.place(place))

    /** So many hours are left of the day after a trip to this [place] and straight home again. Below 0 it ends in the dark. */
    fun hoursLeftAfter(state: GameState, place: BuildingId): Int =
        content.rules.day.light - state.home.hour - content.town.hours(state.at, place) - content.town.hours(place, null) - LEAST_HOURS_INSIDE

    /** The hours of light that are left today. */
    fun lightLeft(state: GameState): Int = state.lightLeft(content.rules.day, content.rules.hour)

    /** The most health and energy the survivor can have, and their pack slots. */
    fun limits(state: GameState): Limits = content.limitsOf(state.survivor)

    /** How much the armor worn can still stop. */
    fun armor(state: GameState): Int = armorLeft(state.survivor, state.raid.crowd?.takeIf { state.isInside }, content)

    /** What a strike is made with now, or null for bare hands. */
    fun strikesWith(state: GameState): ItemTypeId? = content.weaponFor(state.survivor)

    /** The survivor's stats with everything worn and learned. */
    fun stats(state: GameState): Stats = content.statsOf(state.survivor)

    /** The pack slots everything in the pack takes up. What is in hand or worn takes none. */
    fun slotsUsed(state: GameState): Int = content.slotsUsed(state.survivor)

    /** Everything in the pack but what is in use. */
    fun stowed(person: Survivor): List<ItemStack> = person.stowed()

    /** What stays on the floor here, or at home, when you take this [item] in hand, put it on, or take it off, because the pack is full. Null when nothing does. */
    fun leaves(state: GameState, item: ItemTypeId): ItemTypeId? =
        if (item in state.survivor.worn) content.leftWithout(state.survivor, item) else content.leftFor(state.survivor, item)

    /** What attacking with [weapon] would be like for this survivor, whether or not it is in hand. */
    fun attackWith(state: GameState, weapon: ItemTypeId): AttackRules = content.attackWith(weapon, state.survivor)

    /** The turns a legal [action] takes and the noise it makes, whether or not it works. At home there are [hours] in place of turns. */
    fun cost(state: GameState, action: GameAction): ActionCost = partOf(action).let {
        if (!state.isInside) ActionCost(turns = 0, noise = it.effort(action, state, content).noise) else it.cost(action, state, content)
    }.let { if (action is IndoorAction.UseFeature) it.copy(noise = it.noise + content.crashOf(state.raid)) else it }

    /** What [action] in a building does to the noise, which also falls while the turns pass. */
    fun noiseAhead(state: GameState, action: GameAction): NoiseAhead = content.noiseAhead(
        state, cost(state, action), isLow = action is IndoorAction.LieLow,
        quiet = if (action is FightAction || action is IndoorAction.Deed) Toward(state, content, action).turnsBefore(content) else 0,
        stopsAlarm = action is IndoorAction.UseFeature,
    )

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
        if (state.isOver || state.hasFallen) {
            // Nobody is left to pay for anything, and no time passes for the dead.
            with(part) { draft.perform(action, turn) }
            return Step(draft.state, draft.events)
        }
        part.toll(action)?.let { draft.pay(part.price(action, state, content), it) }
        val effort = part.effort(action, state, content).takeIf { !state.isInside }
        if (effort != null) draft.useUp(effort.uses, content)
        with(part) { draft.perform(action, turn) }
        if (effort != null) {
            draft.passHours(effort.hours)
            draft.changeHomeNoise(effort.noise, content)
        }
        draft.lightUp(content)
        if (state.isInside && draft.state.isAtHome) draft.comeOut(content)
        return Step(draft.state, draft.events)
    }
}

/** An hour that has begun counts, so nobody is in and out again in less. */
private const val LEAST_HOURS_INSIDE = 1
