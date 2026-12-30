package dev.whatsleft.app.raid

import androidx.compose.ui.geometry.Offset
import dev.whatsleft.app.R
import dev.whatsleft.app.people.Figure
import dev.whatsleft.app.people.Mood as Feeling
import dev.whatsleft.content.Alarm
import dev.whatsleft.content.Bell
import dev.whatsleft.content.Bench
import dev.whatsleft.content.Cellar
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Gas
import dev.whatsleft.content.ItemHelp
import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.Lever
import dev.whatsleft.content.SleepingWard
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.Price
import dev.whatsleft.engine.RoughSpot
import dev.whatsleft.engine.fight.DeadMove
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.raid.inSight
import dev.whatsleft.engine.raid.outOfSight
import dev.whatsleft.model.Area
import dev.whatsleft.model.ArrivalKind
import dev.whatsleft.model.Building
import dev.whatsleft.model.Dead
import dev.whatsleft.model.Door
import dev.whatsleft.model.DoorState
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.Facing
import dev.whatsleft.model.Furniture
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Lure
import dev.whatsleft.model.Mood
import dev.whatsleft.model.POINTS_PER_SQUARE
import dev.whatsleft.model.Passage
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.Place
import dev.whatsleft.model.Plight
import dev.whatsleft.model.Raid
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.RoomTypeId
import dev.whatsleft.model.SearchState
import dev.whatsleft.model.Stats
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.SurvivorId
import dev.whatsleft.model.WallSpot
import dev.whatsleft.model.Window
import dev.whatsleft.model.doorstep
import dev.whatsleft.model.withPerson
import kotlin.math.atan2

/**
 * Everything the raid screen shows. The screen draws only this and never the game state,
 * so whatever is left out here stays hidden from the player.
 */
data class RaidView(
    val building: String,
    /** The day of this home, from 1. */
    val day: Int,
    val turn: Int,
    /** The only clock. */
    val hour: HourView,
    /** What noise has drawn and when it gets here, in a word or two. Null for nothing. */
    val drawn: String?,
    val health: Meter,
    /** The health that bites take if the turn ends now. */
    val risk: Int,
    val energy: Meter,
    /** There is something in the pack that gives energy. */
    val hasFood: Boolean,
    val stats: List<StatView>,
    /** What was learned on this run, or null for nothing yet. */
    val learned: String?,
    val packSlots: Meter,
    val noise: Meter,
    /** What everybody did in this turn, which the building hears when the turn is over. */
    val noiseNew: Int,
    val noiseMarks: List<NoiseMark>,
    /** What noise or time has drawn here, in words for a screen reader, or null. The rest of the screen shows it as a picture. */
    val warning: String?,
    val plan: PlanView,
    /** One of the dead comes for you, so everything goes one turn at a time. */
    val fighting: Boolean,
    /** What is left of this turn, of so many actions. */
    val actions: Meter,
    /** What walking adds to the noise in every turn. */
    val stepNoise: Int,
    /** The dead in view, the room with what can be done in it, its ways out, and what else can be used. */
    val subjects: List<Subject>,
    /** What is rigged to make noise. */
    val lures: List<Subject>,
    /** Everything carried, with what it is for. What is in hand or worn comes first. */
    val packItems: List<Subject>,
    /** What lies on the floor of this room, to take. */
    val floorItems: List<Subject>,
    /** What this building is known for, until it is opened. */
    val prize: Subject?,
    /** The rule of this building in one line. */
    val rule: String,
    val status: RaidStatus,
    /** What can be built, or can't for want of something. */
    val plans: List<BuildPlan>,
    /** Ends the turn, or lets time pass when there is no fight. Null once it is over. */
    val end: Deed?,
    /** Always there in a fight, whatever is chosen. Null when there is none. */
    val guard: Deed? = null,
    /** Everybody who can be played. Empty while there is only you. */
    val people: List<PersonView> = emptyList(),
    /** What the one who is played is on their way to do. */
    val goal: Pick? = null,
) {
    val pack get() = PackView(health, energy, packItems, packSlots, floorItems, "On the floor", stats, learned)
}

/** Somebody inside who can be played. [risk] is the health that bites take from them if the turn ends now, and [actions] what they have left of it, or null when there is no fight. */
data class PersonView(val id: SurvivorId, val name: String, val figure: Figure, val health: Meter, val risk: Int, val actions: Meter?, val isPlayed: Boolean)

/** What the pack shows, in a building and at home. */
data class PackView(
    val health: Meter,
    val energy: Meter,
    val items: List<Subject>,
    val slots: Meter,
    /** What else can be reached, and where it is. */
    val others: List<Subject>,
    val where: String,
    val stats: List<StatView>,
    val learned: String?,
)

/** The front door is at the bottom of the map. */
internal val RoughSpot.words: String
    get() {
        val row = listOf("at the back", "in the middle", "near the front")[row]
        return row + listOf(", on the left", "", ", on the right")[column]
    }

internal const val UNSEEN = "Unseen room"

/** With this much energy left or less, it is time to eat. */
internal const val TIRED = 2

/** With this many turns left or fewer, the hour is about to strike, or the dead are close. */
internal const val CLOSE = 3

private const val NOT_IN_A_FIGHT = "Not in a fight"

/** The hour strikes in this many turns [left] of all its [turns]. It takes [energy], and [dead] walk in. So many hours of [light] are left today. */
data class HourView(val left: Int, val turns: Int, val energy: Int, val dead: Int, val light: Int) {
    /** Time to get ready for it. */
    val isClose: Boolean get() = left <= CLOSE
}

/** [raised] while something worn adds to it. */
data class StatView(val name: String, val value: Int, val raised: Boolean)

data class Meter(val value: Int, val max: Int)

/** The noise level at which something happens, and what. */
data class NoiseMark(val at: Int, val what: String)

/** The floor plan. The size is that of the whole building, which can be seen from the street. */
data class PlanView(
    val width: Int,
    val height: Int,
    val rooms: List<PlanRoom>,
    val ways: List<PlanWay>,
    /** The dead in view. */
    val enemies: List<PlanEnemy>,
    val you: PlanPerson,
    val alarms: List<PlanAlarm> = emptyList(),
    /** Where something is rigged to make noise. */
    val lures: List<Place> = emptyList(),
    val dread: Dread = Dread.CALM,
    /** How much of the day is over, from 0 to 1. */
    val dusk: Float = 0f,
    val fate: Fate = Fate.INSIDE,
    /** What the survivor has on. */
    val marks: List<PlanMark> = emptyList(),
    /** What can be pulled over now. */
    val tall: List<PlanTall> = emptyList(),
    /** Everything else that stands somewhere and that something can be done with. */
    val things: List<PlanTall> = emptyList(),
    /** What everybody is on their way to. */
    val goals: List<PlanGoal> = emptyList(),
    /** The survivor is in the cellar, which is drawn in place of the room above it. */
    val below: Boolean = false,
    /** Whoever else can be played, on the floor that is drawn. */
    val others: List<PlanPerson> = emptyList(),
    /** Somebody who hasn't been talked to. */
    val waiting: PlanPerson? = null,
) {
    /** The one who is played comes first. */
    val people get() = listOf(you) + others
}

/** Where somebody alive stands. [angle] is where they face, in radians, with 0 to the right. Whoever is [weak] has little health left, and their lamp shines less far. */
data class PlanPerson(
    val id: SurvivorId, val at: Place, val angle: Float, val figure: Figure, val weak: Boolean = false, val guards: Boolean = false,
    /** Has a hold of one of the dead. */
    val holds: Boolean = false,
)

/** Something in this building that can be used. In a [room] that has been seen, or else about at [near], in squares, with [where] in words. */
data class PlanMark(
    /** Null for what is only good to know. */
    val pick: Pick?, val name: String, val picture: Int, val room: Area?, val near: Offset, val where: String,
)

/** The [way] that somebody still has before them, in squares, and where it leads: to what they want. */
data class PlanGoal(val who: SurvivorId, val way: List<Offset>, val to: Offset)

/** Something that covers this [area], in squares from its [corner]. */
data class PlanTall(val pick: Pick, val corner: Offset, val width: Float, val height: Float)

/** Where the survivor is. Once out they are not drawn, and once dead they lie in the dark. */
enum class Fate { INSIDE, OUT, DEAD }

/** What the noise has set off, which shows at the edge of the map. */
enum class Dread { CALM, GROUP, SWARM }

/** More of the dead come in here in [turns], or are outside already when that is null. */
data class PlanAlarm(val at: WallSpot, val turns: Int?)

data class PlanRoom(val type: RoomTypeId, val name: String, val area: Area, val search: SearchState, val here: Boolean, val id: RoomId, val furniture: List<Furniture> = emptyList())

/** [label] matches a [Subject], and is null when the way is not in the survivor's room. */
data class PlanWay(
    val id: PassageId,
    val spot: WallSpot,
    val look: WayLook,
    val label: String?,
    /** The survivor is on the side of the wall that [spot] belongs to. */
    val labelInside: Boolean,
    /** Goes down through the floor, by the wall that [spot] is at. */
    val hatch: Boolean = false,
)

enum class WayLook(val title: String) {
    OPEN_DOOR("Door"),
    LOCKED_DOOR("Locked door"),
    BRACED_DOOR("Braced door"),
    BROKEN_DOOR("Broken door"),
    BOARDED_DOOR("Boarded door"),
    SHUT_DOOR("Shut door"),
    WINDOW("Window"),
    BROKEN_WINDOW("Broken window"),
}

/** One of the dead in view, and what it does if the turn ends now: it bites somebody, or [walks] along these places. */
data class PlanEnemy(
    val id: EnemyId,
    val kind: EnemyKind,
    val figure: Figure,
    val at: Place,
    val angle: Float,
    val health: Int,
    /** What its kind starts with. */
    val most: Int,
    val mood: Mood = Mood.HUNTING,
    /** It lies on the floor, and has to get up first. */
    val isDown: Boolean = false,
    /** Whom it bites. */
    val bites: SurvivorId? = null,
    val walks: List<Place> = emptyList(),
)

/** One of the dead, a way out of the room, or the room itself, with what can be done about it. */
data class Subject(
    val label: String?,
    val title: String,
    val detail: String,
    /** Why this item cannot be used now, or null. */
    val blocked: String? = null,
    /** What to draw beside it. */
    val item: ItemTypeId? = null,
    /** How many places it takes in the pack. */
    val slots: Int = 1,
    val foe: Foe? = null,
    val pick: Pick = Pick.Here,
    private val asked: Later? = null,
    /** Takes two slots of the pack. */
    val heavy: Boolean = false,
    val count: Int = 1,
    /** In hand or worn. */
    val tag: String? = null,
    /** What else it is good for in a fight. */
    val note: String? = null,
) {
    /** What the buttons do while this is chosen. */
    val offer: Offer? get() = asked?.offer
}

/** What nobody has to work out until it is chosen. Only what comes of it counts. */
class Later(make: () -> Offer?) {
    val offer: Offer? by lazy(make)

    override fun equals(other: Any?) = other is Later && other.offer == offer

    override fun hashCode() = offer.hashCode()

    override fun toString() = offer.toString()
}

/** One of the dead. [next] is what it does next. */
data class Foe(
    val id: EnemyId,
    val next: String,
    val health: Int,
    val most: Int,
    /** What it takes from you if the turn ends now, or null when it doesn't bite you. */
    val bites: Int?,
    /** You can hit it from where you are. */
    val near: Boolean,
    /** In squares. */
    val away: Float,
)

/** [chance] is a percentage, or null when it always works. */
data class Choice(val action: GameAction, val chance: Int? = null)

/**
 * As it is for the one who is you in this [state], see [playing]. [yours] is who you really are. [last] is who was played before, for the time
 * after everybody is gone, and [fell] says that this is how they went.
 */
fun raidView(state: GameState, engine: Engine, content: GameContent, last: PlanPerson? = null, yours: SurvivorId = state.you, fell: Boolean = false): RaidView =
    RaidViewBuilder(state, engine, content, last, yours, fell).build()

/** The same moment with [who] in your place. Nothing in the rules changes with that, but everything on the screen is about them. */
internal fun GameState.playing(who: SurvivorId, engine: Engine): GameState {
    if (who == you) return this
    val room = raid.crowd?.people?.get(who)?.let { engine.ground(this).roomAt(it.at)?.id } ?: raid.room
    return copy(you = who, raid = raid.copy(room = room))
}

private fun waysHere(raid: Raid): List<Passage> =
    raid.building.passages.filter { it.from == raid.room || it.to == raid.room }
        .sortedWith(compareBy({ it.spot.y }, { it.spot.x }, { it.id.value }))

/** The ways out of the survivor's room, lettered around it from the top left. */
internal fun wayLetters(raid: Raid): Map<PassageId, String> =
    waysHere(raid).withIndex().associate { (index, way) -> way.id to "${'A' + index}" }

/** In squares, from the corner of the building. */
internal fun Place.squares() = Offset(x.toFloat(), y.toFloat()) / POINTS_PER_SQUARE.toFloat()

private val Facing.angle get() = atan2(dy.toFloat(), dx.toFloat())

private class RaidViewBuilder(
    private val state: GameState,
    private val engine: Engine,
    private val content: GameContent,
    private val last: PlanPerson?,
    private val yours: SurvivorId,
    private val fell: Boolean,
) {
    private val raid = state.raid
    private val rules = content.rules
    private val rooms = raid.building.rooms.associateBy { it.id }
    /** With more than one inside, everybody goes by name. */
    private val name = state.survivor.name.takeIf { raid.isShared(yours, state.you) }
    private val seen = rooms.values.filter { it.seen }.map { it.id }.toSet()
    private val inSight = raid.inSight()
    private val isOn = raid.status == RaidStatus.ACTIVE
    private val fighting = isOn && engine.isFight(state)
    private val limits = engine.limits(state)
    private val wayLabels = wayLetters(raid)
    private val stand = raid.crowd?.people?.get(state.you)

    private val cellar = rooms.values.firstOrNull { it.under != null }
    private val below = cellar?.id == raid.room
    private val offMap = raid.outOfSight()

    /** The dead that somebody sees. The rest stay unknown. */
    private val enemies: List<Dead> = if (isOn) engine.deadInView(state).sortedBy { it.id.value } else emptyList()
    private val moves = if (enemies.isEmpty()) emptyMap() else engine.deadMoves(state.copy(you = yours))
    private val risks: Map<SurvivorId, Int> = enemies.mapNotNull { moves[it.id] as? DeadMove.Bite }.groupBy { it.who }.mapValues { (_, bites) -> bites.sumOf { it.damage } }
    private val risk = risks[state.you] ?: 0
    private val offers = OfferMaker(state, engine, content, if (isOn) engine.legalActions(state).toSet() else emptySet(), fighting, enemies, yours)

    private val feature = engine.feature(state)
    private val featureRoom = raid.building.feature?.room

    private val coming = raid.arrivals.filter { it.turn > state.turn }

    private val floor = rooms.getValue(raid.room).floor

    private val equipped = setOfNotNull(state.survivor.inHand) + state.survivor.worn
    private val pack = state.survivor.pack.sortedBy { it.item !in equipped }

    private fun bite(dead: Dead): Int? = (moves[dead.id] as? DeadMove.Bite)?.takeIf { it.who == state.you }?.damage

    fun build() = RaidView(
        building = content.buildings.getValue(raid.building.type).name,
        day = state.home.day,
        turn = state.turn,
        hour = HourView(engine.nextHour(state) - state.turn, rules.hour.turns, rules.hour.energy, engine.deadWithTheHour(state), engine.lightLeft(state)),
        drawn = drawn(),
        health = Meter(state.survivor.health, limits.health),
        risk = risk.coerceAtMost(state.survivor.health),
        energy = Meter(state.survivor.energy, limits.energy),
        hasFood = state.survivor.pack.any { (content.items.getValue(it.item).use?.energy ?: 0) > 0 },
        stats = engine.statsOf(state),
        learned = content.learned(state.survivor),
        packSlots = Meter(engine.slotsUsed(state), limits.packSlots),
        noise = Meter(raid.noise, rules.noise.max),
        noiseNew = raid.crowd?.people?.values.orEmpty().sumOf { it.noise } + raid.lures.filter { it.isSudden && it.from == state.turn + 1 }.sumOf { it.noise },
        noiseMarks = listOf(
            NoiseMark(rules.noise.wakeSleepers.at, "wakes sleepers"),
            NoiseMark(rules.noise.drawRunner.at, "draws a runner"),
            NoiseMark(rules.noise.drawGroup.at, "draws a group"),
            NoiseMark(rules.noise.swarm.at, "swarm"),
        ),
        warning = if (isOn) warning() else null,
        plan = plan(),
        fighting = fighting,
        actions = Meter(stand?.actions ?: 0, rules.fight.actions),
        stepNoise = engine.walkNoise(state),
        subjects = if (isOn) subjects() else emptyList(),
        lures = raid.lures.filter { it.until > state.turn }.map(::lure),
        packItems = pack.map { stack ->
            val offer = if (isOn) Later { offers.packed(stack.item, content.nameOf(stack), engine.purposeOf(state, stack.item, content)) } else null
            Subject(
                label = null,
                title = carried(stack),
                detail = engine.purposeOf(state, stack.item, content),
                blocked = if (fighting && offer?.offer?.deeds.orEmpty().none { it.choice != null }) NOT_IN_A_FIGHT else null,
                item = stack.item,
                heavy = content.items.getValue(stack.item).heavy, count = stack.count,
                tag = if (stack.item == state.survivor.inHand) "In hand" else if (stack.item in state.survivor.worn) "Worn" else null,
                pick = Pick.Thing(stack.item, onFloor = false),
                asked = offer,
                note = content.noteOf(stack.item),
            )
        },
        floorItems = if (isOn) floorItems() else emptyList(),
        prize = if (isOn && !raid.building.prize.opened) prize() else null,
        rule = content.buildings.getValue(raid.building.type).feature.line,
        status = raid.status,
        plans = if (isOn) offers.plans(wayLabels) else emptyList(),
        end = if (isOn) offers.end(risks) else null,
        guard = if (isOn) offers.guard() else null,
        people = people(),
        goal = stand?.goal?.let(::pickOf),
    )

    private fun people(): List<PersonView> {
        val inside = raid.crowd?.people.orEmpty().takeIf { isOn && (it.size > 1 || state.you != yours) }.orEmpty()
        return inside.map { (id, stand) ->
            val person = state.people.getValue(id)
            val most = engine.limits(state.copy(you = id)).health
            PersonView(id, person.name, figureOf(person), Meter(person.health, most), (risks[id] ?: 0).coerceAtMost(person.health), Meter(stand.actions, rules.fight.actions).takeIf { fighting }, isPlayed = id == state.you)
        }
    }

    private fun floorItems() = floor.map { stack ->
        val purpose = engine.purposeOf(state, stack.item, content)
        val offer = offers.lying(stack.item, content.nameOf(stack), purpose)
        Subject(
            label = null,
            title = content.nameOf(stack),
            detail = purpose,
            blocked = if (offer.left?.choice != null) null else if (fighting) NOT_IN_A_FIGHT else "No room in the pack",
            item = stack.item,
            heavy = content.items.getValue(stack.item).heavy, count = stack.count,
            pick = Pick.Thing(stack.item, onFloor = true),
            asked = Later { offer },
            note = content.noteOf(stack.item),
        )
    }

    private fun carried(stack: ItemStack): String = content.nameOf(stack) + when (stack.item) {
        state.survivor.inHand -> " (in hand)"
        in state.survivor.worn -> " (worn)"
        else -> ""
    }

    /** The exit a group heads for is only named once its room has been seen. */
    private fun warning(): String? {
        val coming = coming.minByOrNull { it.turn }
        if (coming != null) {
            val time = turns(coming.turn - state.turn)
            val from = raid.building.passages.first { it.id == coming.at }.from
            val alone = when (coming.kind) {
                ArrivalKind.WANDERER -> "One of the dead"
                ArrivalKind.RUNNER -> "A runner"
                else -> null
            }
            return when {
                coming.kind == ArrivalKind.SWARM -> "A swarm reaches every exit in $time"
                alone != null && from in seen -> "$alone reaches the ${nameOf(from)} in $time"
                alone != null -> "$alone gets in somewhere in $time"
                from in seen -> "The dead reach the ${nameOf(from)} in $time"
                else -> "The dead get in somewhere in $time"
            }
        }
        return null
    }

    /** The dead who come with the hour are on the clock already. */
    private fun drawn(): String? = coming.filter { it.kind != ArrivalKind.WANDERER }.minByOrNull { it.turn }?.let {
        val who = when (it.kind) {
            ArrivalKind.RUNNER -> "Runner"
            ArrivalKind.GROUP -> "Group"
            else -> "Swarm"
        }
        "$who in ${it.turn - state.turn}"
    }

    /** Only at doors and windows of rooms that have been seen. */
    private fun alarms(): List<PlanAlarm> = coming.filter { it.turn - state.turn <= CLOSE }.sortedBy { it.turn }.distinctBy { it.at }.mapNotNull { arrival ->
        val exit = raid.building.passages.first { it.id == arrival.at }
        if (exit.from in seen) PlanAlarm(exit.spot, arrival.turn - state.turn) else null
    }

    /** Once the survivor is gone, they are drawn where they were last. */
    private fun you(): PlanPerson = person(state.you)
        ?: last?.let { if (it.id == state.you) it.copy(figure = figureOf(state.survivor), weak = state.survivor.health <= LOW, guards = false, holds = false) else it }
        ?: PlanPerson(state.you, raid.building.passages.first { it.id == raid.building.frontDoor }.spot.doorstep(), angle = 0f, figureOf(state.survivor))

    private fun figureOf(person: Survivor) = person.figure(if (fighting || person.health <= LOW) Feeling.AFRAID else Feeling.WARY, content)

    private fun person(id: SurvivorId): PlanPerson? = raid.crowd?.people?.get(id)?.let { stand ->
        val person = state.people.getValue(id)
        PlanPerson(id, stand.at, stand.facing.angle, figureOf(person), weak = person.health <= LOW, stand.guards, holds = raid.crowd!!.dead.any { it.heldBy == id })
    }

    /** They look at whoever is nearest. */
    private fun waiting(): PlanPerson? {
        val at = engine.waitingInView(state)?.takeIf { isOn && it.below == below } ?: return null
        val person = checkNotNull(raid.meeting).person
        val to = raid.crowd!!.people.values.minBy { (it.at.squares() - at.squares()).getDistance() }.at
        return PlanPerson(person.id, at, atan2((to.y - at.y).toFloat(), (to.x - at.x).toFloat()), figureOf(person))
    }

    private fun plan(): PlanView {
        val areas = rooms.values.map { it.area }
        val (width, height) = areas.maxOf { it.x + it.width } to areas.maxOf { it.y + it.height }
        return PlanView(
            width = width,
            height = height,
            rooms = rooms.values.filter { it.id in inSight }
                .map { PlanRoom(it.type, nameOf(it.id), it.area, it.search, here = it.id == raid.room, it.id, it.furniture) },
            ways = raid.building.passages.filter { it.from in seen || it.to in seen }.filter { !below || it.isHatch() || (it.from != offMap && it.to != offMap) }
                .map { PlanWay(it.id, it.spot, it.look(), wayLabels[it.id], labelInside = it.from == raid.room || it.isHatch(), hatch = it.isHatch()) },
            enemies = enemies.filter { it.at.below == below }.map { dead ->
                val move = moves[dead.id]
                PlanEnemy(
                    dead.id, dead.kind, state.figure(dead.id, dead.kind), dead.at, dead.facing.angle, dead.health, maxOf(dead.health, engine.healthOf(dead.kind)), dead.mood, dead.isDown,
                    bites = (move as? DeadMove.Bite)?.who, walks = (move as? DeadMove.Walk)?.path.orEmpty(),
                )
            },
            you = you(),
            others = if (isOn) raid.crowd?.people.orEmpty().filter { (id, stand) -> id != state.you && stand.at.below == below }.keys.mapNotNull(::person) else emptyList(),
            waiting = waiting(),
            alarms = if (isOn) alarms() else emptyList(),
            lures = raid.lures.filter { it.until > state.turn && it.noise > 0 && it.room != offMap }.map(::placeOf).distinct(),
            fate = if (isOn) Fate.INSIDE else if (fell || last == null && raid.status == RaidStatus.DIED) Fate.DEAD else Fate.OUT,
            marks = marks(width, height),
            tall = tall(),
            things = things(),
            goals = if (isOn) raid.crowd?.people.orEmpty().filterValues { it.goal != null && it.at.below == below }.mapNotNull { (who, stand) -> goal(who, checkNotNull(stand.goal)) } else emptyList(),
            dusk = 1 - engine.lightLeft(state) / rules.day.light.toFloat(),
            below = below,
            dread = when {
                raid.noise >= rules.noise.swarm.at -> Dread.SWARM
                raid.noise >= rules.noise.drawGroup.at -> Dread.GROUP
                else -> Dread.CALM
            },
        )
    }

    private fun placeOf(lure: Lure): Place = lure.at ?: rooms.getValue(lure.room).area.run { Place((2 * x + width) * POINTS_PER_SQUARE / 2, (2 * y + height) * POINTS_PER_SQUARE / 2) }

    /** The nearest of the dead come first, and those that bite before all others. */
    private fun subjects(): List<Subject> = buildList {
        addAll(enemies.map { it.mood to enemy(it) }.sortedWith(compareBy({ (_, enemy) -> enemy.foe!!.bites == null }, { (mood, _) -> mood != Mood.HUNTING }, { (_, enemy) -> enemy.foe!!.away })).map { it.second })
        somebody()?.let(::add)
        add(room())
        feature()?.let(::add)
        if (!raid.building.prize.opened && raid.building.prize.room == raid.room) add(prize())
        addAll(waysHere(raid).map(::wayOut))
        for (pull in offers.pulls()) Pick.Tall(pull.room, pull.index).let { add(Subject(null, nameOf(pull), "Tall enough to pull over", pick = it, asked = Later { offers.thing(it) })) }
    }

    private fun somebody(): Subject? {
        val meeting = raid.meeting?.takeIf { engine.waitingInView(state) != null } ?: return null
        val plight = when (meeting.plight) {
            Plight.LOCKED_IN -> "Locked in here"
            Plight.HURT -> "Hurt"
            Plight.HIDING -> "Hiding in here"
        }
        val detail = "$plight · ${meeting.person.health} health"
        return Subject(null, meeting.person.name, detail, pick = Pick.Somebody, asked = Later { offers.somebody(meeting) })
    }

    private fun thing(pull: IndoorAction.PullOver) = rooms.getValue(pull.room).furniture[pull.index]
    private fun nameOf(pull: IndoorAction.PullOver) = content.furniture.getValue(thing(pull).type).name

    private fun tall() = offers.pulls().map { pull -> planOf(Pick.Tall(pull.room, pull.index), thing(pull)) }

    private fun planOf(pick: Pick, thing: Furniture) = thing.box.let { box -> PlanTall(pick, Place(box.x, box.y).squares(), box.width / POINTS_PER_SQUARE.toFloat(), box.height / POINTS_PER_SQUARE.toFloat()) }

    /** In every room that has been seen, as long as there is still something to find in it. */
    private fun things(): List<PlanTall> = if (!isOn) emptyList() else rooms.values.filter { it.id in inSight && it.seen && it.search != SearchState.SEARCHED_CAREFULLY }.flatMap { room ->
        room.furniture.mapIndexed { index, thing -> if (thing.fallen) null else planOf(Pick.Tall(room.id, index), thing) }.filterNotNull()
    }

    private fun pickOf(goal: GameAction): Pick? = when (goal) {
        is FightAction.Walk -> raid.building.passages.firstOrNull { way -> way.to != null && goal.to in engine.ground(state).doorsteps(way) }?.let { Pick.Way(it.id) } ?: Pick.Spot(goal.to)
        is FightAction -> goal.target?.let(Pick::Dead)
        is IndoorAction.AtDoor -> Pick.Way(goal.door)
        is IndoorAction.Search -> goal.room?.let { room -> goal.first?.let { Pick.Tall(room, it) } }
        is IndoorAction.PullOver -> Pick.Tall(goal.room, goal.index)
        is IndoorAction.BringAlong, is IndoorAction.LeaveBehind -> Pick.Somebody
        is IndoorAction.OpenPrize -> Pick.Prize
        is IndoorAction.UseFeature -> Pick.Feature
        else -> null
    }

    private fun goal(who: SurvivorId, goal: GameAction): PlanGoal? {
        val way = engine.wayTo(state, goal).ifEmpty { listOf(raid.crowd!!.people.getValue(who).at) }.map { it.squares() }
        val to = when (val pick = pickOf(goal)) {
            is Pick.Dead -> raid.crowd!!.dead.firstOrNull { it.id == pick.id }?.at?.squares()
            is Pick.Way -> raid.building.passages.first { it.id == pick.id }.spot.run { Offset(x + 0.5f, y + 0.5f) }
            is Pick.Tall -> rooms.getValue(pick.room).furniture.getOrNull(pick.index)?.box?.let { Offset(it.x + it.width / 2f, it.y + it.height / 2f) / POINTS_PER_SQUARE.toFloat() }
            else -> way.last()
        } ?: return null
        return PlanGoal(who, way, to)
    }

    /** It was made by the survivor, so they always know where it is. */
    private fun lure(lure: Lure) = Subject(
        label = null,
        // Everybody knows where a bell calls them, also before the room has been seen.
        title = if (lure.noise == 0) "The dead gather, ${content.rooms.getValue((content.buildings.getValue(raid.building.type).feature as Bell).to).name}" else if (lure.room == raid.room) "Lure in here" else "Lure, ${nameOf(lure.room)}",
        detail = if (lure.from > state.turn) {
            "Goes off in ${turns(lure.from - state.turn)}"
        } else {
            "${if (lure.noise == 0) "For" else "Loud for"} ${turns(lure.until - state.turn)} more"
        },
    )

    private fun enemy(dead: Dead): Subject {
        val move = moves[dead.id]
        val bites = bite(dead)
        val other = (move as? DeadMove.Bite)?.who?.let { state.people.getValue(it).name }
        val next = when {
            dead.heldBy == state.you -> if (name == null) "You have a hold of it" else "$name has a hold of it"
            dead.heldBy != null -> "${state.people.getValue(dead.heldBy!!).name} has a hold of it"
            other != null && bites == null -> if (move.damage == 0) "$other’s guard stops it" else "Bites $other for ${move.damage}"
            bites == 0 -> "${name?.let { "$it’s" } ?: "Your"} guard stops it"
            bites != null -> if (dead.isSurprised) "Caught off guard, then bites for $bites" else "Bites ${name ?: "you"} for $bites"
            dead.isSurprised -> "Caught off guard"
            move is DeadMove.StrikeDoor -> "At the door"
            dead.isDown -> "On the floor"
            dead.mood == Mood.ASLEEP -> "Asleep"
            dead.mood == Mood.IDLE -> "Hasn’t noticed ${if (name == null) "you" else "anybody"}"
            dead.after != null && dead.after != state.you && dead.after in raid.crowd!!.people -> "After ${state.people.getValue(dead.after!!).name}"
            else -> "After ${name ?: "you"}"
        }
        return Subject(
            label = "${enemies.indexOf(dead) + 1}",
            title = dead.kind.title,
            detail = "$next · ${dead.health} health",
            foe = Foe(
                dead.id, next, dead.health, most = maxOf(dead.health, engine.healthOf(dead.kind)), bites,
                near = offers.touches(dead.id), away = stand?.let { (it.at.squares() - dead.at.squares()).getDistance() } ?: 0f,
            ),
            pick = Pick.Dead(dead.id),
            asked = Later { offers.dead(dead, dead.kind.title, next) },
        )
    }

    private fun room(): Subject {
        val here = rooms.getValue(raid.room)
        val left = here.searching?.finds?.size
        val detail = if (left != null) "Half searched" else when (here.search) {
            SearchState.UNTOUCHED -> "Not searched"
            SearchState.SEARCHED_FAST -> "Some may be left"
            SearchState.SEARCHED_CAREFULLY -> "Nothing more to find"
        } + if (floor.isEmpty()) "" else " · ${floor.sumOf { it.count }} on the floor"
        return Subject(null, nameOf(raid.room), detail, pick = Pick.Here, asked = Later { offers.here(nameOf(raid.room), detail, left) })
    }

    /** Only where something can be done with it. */
    private fun feature(): Subject? {
        val type = feature ?: return null
        val here = featureRoom == raid.room
        val offer = when (type) {
            is Bell, is Lever, is Bench -> here
            is Alarm -> raid.building.prize.opened && here
            // It can be tapped on the map from anywhere, and says what it takes.
            is Gas -> featureRoom in inSight && !here
            is SleepingWard, is Cellar -> false
        }
        if (!offer) return null
        return Subject(null, type.name, if (here) "in here" else "in the ${nameOf(checkNotNull(featureRoom)).lowercase()}", pick = Pick.Feature, asked = Later { offers.feature(type) })
    }

    /** Null until its room has been seen, and for what is no thing in a room. */
    private fun featureMark(): PlanMark? {
        val room = rooms[featureRoom] ?: return null
        val picture = feature?.let { Art.of(it) } ?: return null
        if (room.id !in inSight || !isOn || feature is Alarm && !raid.building.prize.opened) return null
        return PlanMark(Pick.Feature, feature.name, picture, room.area, Offset.Zero, "in the ${nameOf(room.id).lowercase()}")
    }

    private val prizeType = content.buildings.getValue(raid.building.type).prize

    private fun prize() = Subject(null, prizeType.name, prizeWhere(), pick = Pick.Prize, asked = Later { offers.prize(prizeType.name, prizeWhere().replaceFirstChar { it.uppercase() }) })

    private fun prizeWhere(): String {
        val room = raid.building.prize.room
        return if (room in seen) "in the ${nameOf(room).lowercase()}" else engine.roughSpot(raid.building).words
    }

    private fun marks(width: Int, height: Int): List<PlanMark> {
        val prize = raid.building.prize
        if (prize.opened) return listOfNotNull(featureMark(), mealMark())
        val rough = engine.roughSpot(raid.building)
        val near = Offset((rough.column + 0.5f) * width / 3, (rough.row + 0.5f) * height / 3)
        return listOf(PlanMark(Pick.Prize, prizeType.name, R.drawable.icon_loot, rooms.getValue(prize.room).area.takeIf { prize.room in inSight }, near, prizeWhere())) + listOfNotNull(featureMark(), mealMark())
    }

    /** Everybody knows where it is, until it has been found. */
    private fun mealMark(): PlanMark? {
        val meal = raid.building.meal
        val room = rooms.getValue(meal.room)
        if (room.loot.none { it.item == meal.item }) return null
        val name = content.items.getValue(meal.item).name
        return PlanMark(null, name, Art.of(meal.item) ?: R.drawable.icon_loot, room.area.takeIf { room.id in inSight }, room.area.run { Offset(x + width / 2f, y + height / 2f) }, "in the ${nameOf(room.id).lowercase()}")
    }

    private fun Passage.isHatch() = cellar != null && to == cellar.id

    private fun wayOut(way: Passage): Subject {
        val beyond = if (way.from == raid.room) way.to else way.from
        val to = when (beyond) {
            null -> "Street"
            cellar?.id -> nameOf(beyond)
            in seen -> nameOf(beyond)
            else -> UNSEEN
        }
        val kind = if (way.id == raid.building.frontDoor) "Front door" else if (way.isHatch()) "Hatch" else way.look().title
        return Subject(wayLabels.getValue(way.id), to, kind, pick = Pick.Way(way.id), asked = Later { offers.way(way, "$kind ${wayLabels.getValue(way.id)}", to) })
    }

    private fun nameOf(room: RoomId) = content.rooms.getValue(rooms.getValue(room).type).name
}

/** Something for the home is known by its own name, and anything else by what it is kept in. */
internal fun GameContent.prizeName(building: Building): String = forHome(building)?.let { items.getValue(it).name } ?: buildings.getValue(building.type).prize.name

/** What the prize of this [building] has for the home. */
internal fun GameContent.forHome(building: Building): ItemTypeId? = building.prize.holds.firstOrNull { ItemTag.HOME in items.getValue(it.item).tags }?.item

/** The move that a weapon has of its own, and what comes of throwing something that has another use. */
internal fun GameContent.noteOf(id: ItemTypeId): String? = items.getValue(id).run {
    move?.let(moves::getValue)?.let { "${it.name}: ${it.line}" } ?: throws?.takeIf { use != null }?.let { "Thrown, it makes one of them fall." }
}

/** What an item is good for, in a few words. */
internal fun Engine.purposeOf(state: GameState, id: ItemTypeId, content: GameContent): String {
    val item = content.items.getValue(id)
    val use = item.use
    val wear = item.wear
    val attack = if (item.attack == null) null else attackWith(state, item.id)
    val hits = attack?.let { "${it.chance}% for ${it.hits}, +${it.noise} noise${if (it.energy > 0) ", −${it.energy} energy" else ""}" }
    return when {
        use != null -> givesBack(use.health, use.energy)
        wear != null -> raises(wear)
        item.help == ItemHelp.LIGHT -> "Shows who is in the next room"
        item.help == ItemHelp.PICK_LOCK -> "Opens a lock without its key, in ${turns(content.rules.actions.pickLock.turns)}"
        item.armor != null -> item.armor!!.let { "Bites do ${it.blocks} less, moving is +${it.moreNoise} noise" }
        item.ammo != null -> "Shoots ${content.items.getValue(item.ammo!!).name.lowercase()}: $hits"
        hits != null -> "Strikes: $hits"
        item.throws != null -> item.throws!!.let { if (it.draws) "Breaks where it lands, for ${it.noise} noise" else "To throw. Whoever it hits falls" }
        id == content.rules.home.scrap.item -> "To build with at home. ${item.perSlot} fit in one place"
        content.jobs.values.any { it.easier?.with == id } -> "For home. Puts up boards in no time"
        item.cooks != null -> if (item.cooks == 0) "For home. Cooks without a sound" else "For home. Cooks with little smoke"
        ItemTag.AMMO in item.tags ->
            "For the ${content.items.values.filter { it.ammo == item.id }.joinToString { it.name.lowercase() }}"
        ItemTag.KEY in item.tags ->
            "Opens the ${content.rooms.values.filter { it.key == item.id }.joinToString { it.name.lowercase() }}"
        else -> content.recipesWith(item).ifEmpty { item.scrap?.let { "At home it breaks up into $it scrap" } ?: "" }
    }
}

/** Every stat with what is worn, and what is stopped of a hit. */
internal fun Engine.statsOf(state: GameState): List<StatView> {
    val own = stats(state.copy(people = state.people.withPerson(state.survivor.copy(worn = emptySet()))))
    val now = stats(state)
    fun stat(name: String, value: (Stats) -> Int) = StatView(name, value(now), raised = value(now) > value(own))
    return listOf(stat("Strength", Stats::strength), stat("Aim", Stats::aim), stat("Stealth", Stats::stealth)) + StatView("Armor", armor(state), raised = false)
}

internal fun Passage.look(): WayLook = when (this) {
    is Door -> if (shut) WayLook.SHUT_DOOR else if (boards > 0) WayLook.BOARDED_DOOR else when (state) {
        DoorState.UNLOCKED -> WayLook.OPEN_DOOR
        DoorState.LOCKED -> WayLook.LOCKED_DOOR
        DoorState.BRACED -> WayLook.BRACED_DOOR
        DoorState.BROKEN -> WayLook.BROKEN_DOOR
    }
    is Window -> if (broken) WayLook.BROKEN_WINDOW else WayLook.WINDOW
}
