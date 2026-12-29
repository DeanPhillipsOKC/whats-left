package dev.whatsleft.app.raid

import androidx.compose.ui.geometry.Offset
import dev.whatsleft.app.R
import dev.whatsleft.content.Alarm
import dev.whatsleft.content.Bell
import dev.whatsleft.content.Bench
import dev.whatsleft.content.Cellar
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Gas
import dev.whatsleft.content.ItemHelp
import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.Lever
import dev.whatsleft.content.Product
import dev.whatsleft.content.SleepingWard
import dev.whatsleft.content.Span
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.Price
import dev.whatsleft.engine.RoughSpot
import dev.whatsleft.engine.combat.CombatAction
import dev.whatsleft.engine.combat.EnemyMove
import dev.whatsleft.engine.gear.GearAction
import dev.whatsleft.engine.raid.RaidAction
import dev.whatsleft.engine.raid.inSight
import dev.whatsleft.engine.raid.outOfSight
import dev.whatsleft.model.Area
import dev.whatsleft.model.ArrivalKind
import dev.whatsleft.model.Building
import dev.whatsleft.model.Door
import dev.whatsleft.model.DoorState
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.Furniture
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Lure
import dev.whatsleft.model.Pace
import dev.whatsleft.model.Passage
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.Raid
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.RoomTypeId
import dev.whatsleft.model.SearchCare
import dev.whatsleft.model.SearchState
import dev.whatsleft.model.Stats
import dev.whatsleft.model.WallSpot
import dev.whatsleft.model.Window
import dev.whatsleft.model.withPerson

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
    val energy: Meter,
    /** There is something in the pack that gives energy. */
    val hasFood: Boolean,
    val stats: List<StatView>,
    /** What was learned on this run, or null for nothing yet. */
    val learned: String?,
    val packSlots: Meter,
    val noise: Meter,
    val noiseMarks: List<NoiseMark>,
    /** What noise or time has drawn here, in words for a screen reader, or null. The rest of the screen shows it as a picture. */
    val warning: String?,
    val plan: PlanView,
    /** One of the dead is in the way. */
    val fighting: Boolean,
    /** The dead who are worth watching, and the room with what can be done in it. */
    val subjects: List<Subject>,
    /** What is rigged to make noise. */
    val lures: List<Subject>,
    /** The doors and windows of this room. During a fight, only the open ones. */
    val ways: List<Subject>,
    /** Everything carried, with what it is for. What is in hand or worn comes first. */
    val packItems: List<Subject>,
    /** What lies on the floor of this room, to take. */
    val floorItems: List<Subject>,
    /** What this building is known for, until it is opened. */
    val prize: Subject?,
    /** The rule of this building in one line. */
    val rule: String,
    val status: RaidStatus,
    /** This room has not been searched yet, and nothing keeps the survivor from it. */
    val unsearched: Boolean,
    /** What can be built, or can't for want of something. */
    val plans: List<BuildPlan>,
) {
    /** Everything in and around this room that can be chosen, in the order of the row. In a fight the dead come first. */
    val chips: List<Subject> get() {
        val (near, far) = subjects.filter { it.foe != null }.partition { it.foe!!.near }
        val room = subjects.filter { it.pick == Pick.Here }
        val prize = subjects.filter { it.pick == Pick.Prize }
        val feature = subjects.filter { it.pick == Pick.Feature }
        return if (fighting) near + ways + far else feature + prize + room + near + ways + far
    }

    val pack get() = PackView(health, energy, packItems, packSlots, floorItems, "On the floor", stats, learned)
}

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

/** Whoever does not hit next is less urgent than anybody who does. */
private const val LATER = 100

internal const val UNSEEN = "Unseen room"

internal val OUTFITS = mapOf("item.leather_jacket" to Outfit.JACKET, "item.police_vest" to Outfit.VEST, "item.board_armor" to Outfit.BOARDS)

/** With this much energy left or less, it is time to eat. */
internal const val TIRED = 2

/** With this many turns left or fewer, the hour is about to strike, or the dead are close. */
internal const val CLOSE = 3

private const val NOT_IN_A_FIGHT = "Not in a fight: one of the dead is in your way"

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
    val enemies: List<PlanEnemy>,
    val alarms: List<PlanAlarm> = emptyList(),
    /** The rooms where something is rigged to make noise. */
    val lures: List<Area> = emptyList(),
    /** The survivor has little health left, and their lamp shines less far. */
    val weak: Boolean = false,
    val dread: Dread = Dread.CALM,
    /** How much of the day is over, from 0 to 1. */
    val dusk: Float = 0f,
    val fate: Fate = Fate.INSIDE,
    /** What the survivor has on. */
    val outfit: Outfit = Outfit.COAT,
    val marks: List<PlanMark> = emptyList(),
    /** The survivor is in the cellar, which is drawn in place of the room above it. */
    val below: Boolean = false,
)

/** Something in this building that can be used. In a [room] that has been seen, or else about at [near], in squares, with [where] in words. */
data class PlanMark(
    /** Null for what is only good to know. */
    val pick: Pick?, val name: String, val picture: Int, val room: Area?, val near: Offset, val where: String,
)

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

/** [heading] is the door or window it goes through next, if it is about to. */
data class PlanEnemy(val id: EnemyId, val label: String, val room: Area, val awake: Boolean, val heading: WallSpot?, val kind: EnemyKind)

/** One of the dead, a way out of the room, or the room itself, with what can be done about it. */
data class Subject(
    val label: String?,
    val title: String,
    val detail: String,
    val urgent: Boolean,
    val choices: List<Choice>,
    /** Why this item cannot be used now, or null. */
    val blocked: String? = null,
    /** What to draw beside it. */
    val item: ItemTypeId? = null,
    /** How many places it takes in the pack. */
    val slots: Int = 1,
    val foe: Foe? = null,
    val pick: Pick = Pick.Here,
    /** What the big buttons do while this is chosen. */
    val offer: Offer? = null,
    /** Takes two slots of the pack. */
    val heavy: Boolean = false,
    val count: Int = 1,
    /** In hand or worn. */
    val tag: String? = null,
    /** A way to a room that is still worth going to. */
    val leadsOn: Boolean = false,
)

/** One of the dead. [next] is what it does next, and the least [wait] is the most urgent. */
data class Foe(
    val id: EnemyId,
    val next: String,
    /** The same in a word or two. */
    val soon: String,
    val health: Int,
    val most: Int,
    val wait: Int,
    /** In the survivor's room. */
    val near: Boolean,
    val awake: Boolean,
)

/** [chance] is a percentage, or null when it always works. [damage] is null for anything but an attack. */
data class Choice(
    val action: GameAction,
    val name: String,
    val chance: Int?,
    val damage: Span?,
    val turns: Int,
    val noise: Int,
    val price: Price,
    /** What else it does that the player should know before choosing it. */
    val effect: String?,
)

fun raidView(state: GameState, engine: Engine, content: GameContent): RaidView =
    RaidViewBuilder(state, engine, content).build()

private fun waysHere(raid: Raid): List<Passage> =
    raid.building.passages.filter { it.from == raid.room || it.to == raid.room }
        .sortedWith(compareBy({ it.spot.y }, { it.spot.x }, { it.id.value }))

/** The ways out of the survivor's room, lettered around it from the top left. */
internal fun wayLetters(raid: Raid): Map<PassageId, String> =
    waysHere(raid).withIndex().associate { (index, way) -> way.id to "${'A' + index}" }

private class RaidViewBuilder(
    private val state: GameState,
    private val engine: Engine,
    private val content: GameContent,
) {
    private val raid = state.raid
    private val rules = content.rules
    private val rooms = raid.building.rooms.associateBy { it.id }
    private val seen = rooms.values.filter { it.seen }.map { it.id }.toSet()
    private val inSight = raid.inSight()
    private val moves = engine.nextMoves(state)
    private val fighting = engine.isFight(state)
    private val limits = engine.limits(state)
    private val wayLabels = wayLetters(raid)
    private val choices = if (state.isOver) emptyList() else engine.legalActions(state).map(::choice)
    private val offers = OfferMaker(state, engine, content, choices)

    private val feature = engine.feature(state)
    private val featureRoom = raid.building.feature?.room

    private val cellar = rooms.values.firstOrNull { it.under != null }
    private val below = cellar?.id == raid.room
    private val offMap = raid.outOfSight()

    /** The dead in rooms the map shows. The rest stay unknown. */
    private val enemies = raid.enemies.filter { it.room in inSight && !it.isHidden }.sortedBy { it.id.value }
    private val enemyLabels = enemies.withIndex().associate { (index, enemy) -> enemy.id to "${index + 1}" }

    private val waysHere = waysHere(raid)

    private val coming = raid.arrivals.filter { it.turn > state.turn }

    private val floor = rooms.getValue(raid.room).floor

    private val equipped = setOfNotNull(state.survivor.inHand) + state.survivor.worn
    private val pack = state.survivor.pack.sortedBy { it.item !in equipped }

    fun build() = RaidView(
        building = content.buildings.getValue(raid.building.type).name,
        day = state.home.day,
        turn = state.turn,
        hour = HourView(engine.nextHour(state) - state.turn, rules.hour.turns, rules.hour.energy, engine.deadWithTheHour(state), engine.lightLeft(state)),
        drawn = drawn(),
        health = Meter(state.survivor.health, limits.health),
        energy = Meter(state.survivor.energy, limits.energy),
        hasFood = state.survivor.pack.any { (content.items.getValue(it.item).use?.energy ?: 0) > 0 },
        stats = engine.statsOf(state),
        learned = content.learned(state.survivor),
        packSlots = Meter(engine.slotsUsed(state), limits.packSlots),
        noise = Meter(raid.noise, rules.noise.max),
        noiseMarks = listOf(
            NoiseMark(rules.noise.wakeSleepers.at, "wakes sleepers"),
            NoiseMark(rules.noise.drawRunner.at, "draws a runner"),
            NoiseMark(rules.noise.drawGroup.at, "draws a group"),
            NoiseMark(rules.noise.swarm.at, "swarm"),
        ),
        warning = if (raid.status == RaidStatus.ACTIVE) warning() else null,
        plan = plan(),
        fighting = fighting,
        subjects = if (raid.status == RaidStatus.ACTIVE) subjects() else emptyList(),
        lures = raid.lures.filter { it.until > state.turn }.map(::lure),
        ways = if (raid.status == RaidStatus.ACTIVE) ways() else emptyList(),
        packItems = pack.map { stack ->
            Subject(
                label = null,
                title = carried(stack),
                detail = engine.purposeOf(state, stack.item, content),
                urgent = false,
                choices = choices.filter { it.action.packItem() == stack.item },
                blocked = if (fighting && stack.item.needsTime()) NOT_IN_A_FIGHT else null,
                item = stack.item,
                heavy = content.items.getValue(stack.item).heavy, count = stack.count,
                tag = if (stack.item == state.survivor.inHand) "In hand" else if (stack.item in state.survivor.worn) "Worn" else null,
                pick = Pick.Thing(stack.item, onFloor = false),
                offer = if (raid.status == RaidStatus.ACTIVE) offers.packed(stack.item, content.nameOf(stack), engine.purposeOf(state, stack.item, content)) else null,
            )
        },
        floorItems = if (raid.status == RaidStatus.ACTIVE) floorItems() else emptyList(),
        prize = if (raid.status == RaidStatus.ACTIVE && !raid.building.prize.opened) prize() else null,
        rule = content.buildings.getValue(raid.building.type).feature.line,
        status = raid.status,
        unsearched = !fighting && rooms.getValue(raid.room).search == SearchState.UNTOUCHED,
        plans = if (raid.status == RaidStatus.ACTIVE) offers.plans(wayLabels) else emptyList(),
    )

    private fun floorItems() = floor.map { stack ->
        val take = choices.filter { it.action == GearAction.TakeItem(stack.item) }
        Subject(
            label = null,
            title = content.nameOf(stack),
            detail = engine.purposeOf(state, stack.item, content),
            urgent = false,
            choices = take,
            blocked = when {
                take.isNotEmpty() -> null
                fighting -> NOT_IN_A_FIGHT
                else -> "No room in the pack"
            },
            item = stack.item,
            heavy = content.items.getValue(stack.item).heavy, count = stack.count,
            pick = Pick.Thing(stack.item, onFloor = true),
            offer = offers.lying(stack.item, content.nameOf(stack), engine.purposeOf(state, stack.item, content)),
        )
    }

    /** Using it or putting it on has to wait until nothing is in the way. */
    private fun ItemTypeId.needsTime(): Boolean {
        val item = content.items.getValue(this)
        return item.use != null || item.armor != null || (item.wear != null && this !in state.survivor.worn)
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
        return if (raid.arrivals.any { it.kind == ArrivalKind.SWARM }) "The dead are outside every exit" else null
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

    /** Only at doors and windows of rooms that have been seen. A swarm stays outside after it has come. */
    private fun alarms(): List<PlanAlarm> {
        val close = coming.filter { it.turn - state.turn <= CLOSE }.sortedBy { it.turn } +
            raid.arrivals.filter { it.kind == ArrivalKind.SWARM && it.turn <= state.turn }
        return close.distinctBy { it.at }.mapNotNull { arrival ->
            val exit = raid.building.passages.first { it.id == arrival.at }
            if (exit.from in seen) PlanAlarm(exit.spot, (arrival.turn - state.turn).takeIf { it > 0 }) else null
        }
    }

    private fun plan(): PlanView {
        val areas = rooms.values.map { it.area }
        return PlanView(
            width = areas.maxOf { it.x + it.width },
            height = areas.maxOf { it.y + it.height },
            rooms = rooms.values.filter { it.id in inSight }
                .map { PlanRoom(it.type, nameOf(it.id), it.area, it.search, here = it.id == raid.room, it.id, it.furniture) },
            ways = raid.building.passages.filter { it.from in seen || it.to in seen }.filter { !below || it.isHatch() || (it.from != offMap && it.to != offMap) }
                .map { PlanWay(it.id, it.spot, it.look(), wayLabels[it.id], labelInside = it.from == raid.room || it.isHatch(), hatch = it.isHatch()) },
            enemies = enemies.map { enemy ->
                val heading = when (val move = moves.getValue(enemy.id)) {
                    is EnemyMove.Walk -> move.through
                    is EnemyMove.StrikeBoards -> move.door
                    else -> null
                }
                PlanEnemy(
                    enemy.id,
                    enemyLabels.getValue(enemy.id),
                    rooms.getValue(enemy.room).area,
                    enemy.awake,
                    raid.building.passages.firstOrNull { it.id == heading }?.spot,
                    enemy.kind,
                )
            },
            alarms = if (raid.status == RaidStatus.ACTIVE) alarms() else emptyList(),
            lures = raid.lures.filter { it.until > state.turn && it.noise > 0 && it.room != offMap }.map { rooms.getValue(it.room).area }.distinct(),
            fate = when (raid.status) {
                RaidStatus.ACTIVE -> Fate.INSIDE
                RaidStatus.LEFT -> Fate.OUT
                RaidStatus.DIED -> Fate.DEAD
            },
            outfit = state.survivor.worn.firstNotNullOfOrNull { OUTFITS[it.value] } ?: Outfit.COAT,
            marks = marks(areas.maxOf { it.x + it.width }, areas.maxOf { it.y + it.height }),
            weak = state.survivor.health <= LOW,
            dusk = 1 - engine.lightLeft(state) / rules.day.light.toFloat(),
            below = below,
            dread = when {
                raid.noise >= rules.noise.swarm.at -> Dread.SWARM
                raid.noise >= rules.noise.drawGroup.at -> Dread.GROUP
                else -> Dread.CALM
            },
        )
    }

    private fun subjects(): List<Subject> {
        return buildList {
            enemies.sortedBy { it.room != raid.room }.forEach { add(enemy(it.id)) }
            val inHere = choices.filter { it.action is RaidAction.Search || it.action is RaidAction.LieLow || (it.action is GearAction.Craft && it.action.door == null) }
            // During a fight only what can be done is worth the space.
            if (!fighting) add(room(inHere))
            if (!fighting && !raid.building.prize.opened && raid.building.prize.room == raid.room) add(prize())
            if (!fighting) feature()?.let(::add)
        }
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
        urgent = false,
        choices = emptyList(),
    )

    private fun ways(): List<Subject> = waysHere.map(::wayOut).filter { !fighting || it.choices.isNotEmpty() }

    private fun enemy(id: EnemyId): Subject {
        val enemy = enemies.first { it.id == id }
        val move = moves.getValue(id)
        val where = if (enemy.room == raid.room) "" else ", ${nameOf(enemy.room)}"
        val next = when (move) {
            EnemyMove.LieStill -> "Asleep"
            EnemyMove.Wait -> "Cannot reach you"
            is EnemyMove.Listen -> "Distracted for ${turns(move.turnsLeft)}"
            is EnemyMove.StrikeBoards -> "Pounds in ${turns(move.inTurns)}"
            is EnemyMove.Recover -> "Off ${if (enemy.offGuard) "guard" else "balance"} for ${turns(move.inTurns)}"
            is EnemyMove.Hit -> when (val free = move.inTurns - 1) {
                0 -> "About to strike"
                else -> "$free free ${if (free == 1) "turn" else "turns"}, then it strikes"
            }
            is EnemyMove.Walk -> when (move.to) {
                raid.room -> "Comes in here in ${turns(move.inTurns)}"
                in seen -> "Goes to the ${nameOf(move.to)} in ${turns(move.inTurns)}"
                else -> "Leaves that room in ${turns(move.inTurns)}"
            }
        }
        return Subject(
            label = enemyLabels.getValue(id),
            title = "${enemy.kind.title}$where",
            detail = "$next · ${enemy.health} health",
            urgent = move is EnemyMove.Hit && move.inTurns == 1,
            choices = choices.filter { it.action.target() == id },
            foe = Foe(
                id, next,
                soon = when (move) {
                    EnemyMove.LieStill -> "Asleep"
                    EnemyMove.Wait -> "Shut out"
                    is EnemyMove.Listen -> "Lured"
                    is EnemyMove.StrikeBoards -> "Bangs"
                    is EnemyMove.Recover -> "Reels"
                    is EnemyMove.Hit -> if (move.inTurns == 1) "Now" else turns(move.inTurns)
                    is EnemyMove.Walk -> if (move.to == raid.room) "Comes" else "Away"
                },
                enemy.health, most = maxOf(enemy.health, engine.healthOf(enemy.kind)),
                wait = when (move) {
                    is EnemyMove.Hit -> move.inTurns
                    is EnemyMove.Recover -> LATER + move.inTurns
                    EnemyMove.LieStill -> 2 * LATER
                    else -> LATER
                },
                near = enemy.room == raid.room,
                awake = enemy.awake,
            ),
            pick = Pick.Dead(id),
            offer = offers.dead(
                enemy, enemy.kind.title,
                when {
                    move is EnemyMove.Hit && move.inTurns > 1 -> next.substringBefore(',')
                    move is EnemyMove.Walk && move.to == raid.room -> "${nameOf(enemy.room)} · comes in ${turns(move.inTurns)}"
                    move is EnemyMove.Walk -> "${nameOf(enemy.room)} · walks off in ${turns(move.inTurns)}"
                    enemy.room == raid.room -> next
                    else -> "${nameOf(enemy.room)} · ${next.lowercase()}"
                },
            ),
        )
    }

    private fun room(inHere: List<Choice>): Subject {
        val detail = when (rooms.getValue(raid.room).search) {
            SearchState.UNTOUCHED -> "Not searched"
            SearchState.SEARCHED_FAST -> "Some may be left"
            SearchState.SEARCHED_CAREFULLY -> "Nothing more to find"
        } + if (floor.isEmpty()) "" else " · ${floor.sumOf { it.count }} on the floor"
        return Subject(null, nameOf(raid.room), detail, urgent = false, choices = inHere, pick = Pick.Here, offer = offers.here(nameOf(raid.room), detail))
    }

    /** Only where something can be done with it. */
    private fun feature(): Subject? {
        val type = feature ?: return null
        val here = featureRoom == raid.room
        val offer = when (type) {
            is Bell, is Lever, is Bench -> here
            is Alarm -> engine.alarmRings(state) && here
            is Gas -> engine.canShootIn(state)
            is SleepingWard, is Cellar -> false
        }
        if (!offer) return null
        return Subject(null, type.name, if (here) "in here" else "in the ${nameOf(checkNotNull(featureRoom)).lowercase()}", urgent = type is Alarm, choices.filter { it.action == RaidAction.UseFeature }, pick = Pick.Feature, offer = offers.feature(type))
    }

    /** Null until its room has been seen, and for what is no thing in a room. */
    private fun featureMark(): PlanMark? {
        val room = rooms[featureRoom] ?: return null
        val picture = feature?.let { Art.of(it) } ?: return null
        if (room.id !in inSight || raid.status != RaidStatus.ACTIVE || feature is Alarm && !raid.building.prize.opened) return null
        return PlanMark(Pick.Feature, feature.name, picture, room.area, Offset.Zero, "in the ${nameOf(room.id).lowercase()}")
    }

    private val prizeType = content.buildings.getValue(raid.building.type).prize

    private fun prize() = Subject(
        null, prizeType.name, prizeWhere(), urgent = false, choices.filter { it.action == RaidAction.OpenPrize },
        pick = Pick.Prize, offer = offers.prize(prizeType.name, prizeWhere().replaceFirstChar { it.uppercase() }),
    )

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
        return Subject(
            wayLabels.getValue(way.id), to, kind, urgent = false, choices.filter { it.action.way() == way.id },
            pick = Pick.Way(way.id), offer = offers.way(way, to), leadsOn = beyond != null && rooms.getValue(beyond).search == SearchState.UNTOUCHED,
        )
    }

    private fun choice(action: GameAction): Choice {
        val cost = engine.cost(state, action)
        return Choice(
            action, titleOf(action), engine.chance(state, action), engine.damage(state, action),
            cost.turns, cost.noise, engine.price(state, action), effectOf(action),
        )
    }

    private fun titleOf(action: GameAction): String =
        if (action is GearAction.Craft) content.recipes.getValue(action.recipe).name else action.title

    private fun effectOf(action: GameAction): String? = when (action) {
        is CombatAction.Shove -> if (action.through == null) "stops its next hit" else "out by door ${wayLabels.getValue(action.through!!)}"
        is CombatAction.Strike -> raid.enemies.first { it.id == action.enemy }.let {
            when {
                !it.awake -> "+${rules.combat.ambush.moreDamage} asleep"
                it.offGuard -> "+${rules.combat.ambush.moreDamage} off guard"
                else -> null
            }
        }
        is CombatAction.SprintPast -> "always works"
        // Not for an unseen room, because it gives away that somebody is there.
        is RaidAction.Move -> {
            val way = raid.building.passages.first { it.id == action.through }
            val to = if (way.from == raid.room) way.to else way.from
            if (to in inSight) engine.ambushChance(state, action)?.let { "$it% to surprise" } else null
        }
        is RaidAction.Search -> when (val woken = engine.wokenBySearch(state)) {
            0 -> null
            1 -> "wakes the sleeper"
            else -> "wakes $woken sleepers"
        }
        is RaidAction.TakeDownBoards -> {
            val boards = (raid.building.passages.first { it.id == action.door } as Door).boards
            "holds ${if (boards == 1) "1 more hit" else "$boards more hits"}"
        }
        is GearAction.Craft -> {
            val recipe = content.recipes.getValue(action.recipe)
            val uses = "uses ${content.partsOf(recipe)}"
            when (val made = recipe.makes) {
                is Product.Barricade, is Product.Item -> uses
                is Product.Lure -> "$uses · goes off ${turns(made.goesOffAfterTurns)} later"
            }
        }
        else -> null
    }

    private fun nameOf(room: RoomId) = content.rooms.getValue(rooms.getValue(room).type).name
}

/** Something for the home is known by its own name, and anything else by what it is kept in. */
internal fun GameContent.prizeName(building: Building): String = forHome(building)?.let { items.getValue(it).name } ?: buildings.getValue(building.type).prize.name

/** What the prize of this [building] has for the home. */
internal fun GameContent.forHome(building: Building): ItemTypeId? = building.prize.holds.firstOrNull { ItemTag.HOME in items.getValue(it.item).tags }?.item

/** What an item is good for, in a few words. */
internal fun Engine.purposeOf(state: GameState, id: ItemTypeId, content: GameContent): String {
    val item = content.items.getValue(id)
    val use = item.use
    val wear = item.wear
    val attack = if (item.attack == null) null else attackWith(state, item.id)
    val hits = attack?.let { "${it.chance}% for ${it.damage}, +${it.noise} noise${if (it.energy > 0) ", −${it.energy} energy" else ""}" }
    return when {
        use != null -> givesBack(use.health, use.energy)
        wear != null -> raises(wear)
        item.help == ItemHelp.LIGHT -> "Shows who is in the next room"
        item.help == ItemHelp.PICK_LOCK -> "Opens a lock without its key, in ${turns(content.rules.actions.pickLock.turns)}"
        item.armor != null -> item.armor!!.let { "Hits do ${it.blocks} less, moving is +${it.moreNoise} noise" }
        item.ammo != null -> "Shoots ${content.items.getValue(item.ammo!!).name.lowercase()}: $hits"
        hits != null -> "Strikes: $hits"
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

private fun Passage.look(): WayLook = when (this) {
    is Door -> if (shut) WayLook.SHUT_DOOR else if (boards > 0) WayLook.BOARDED_DOOR else when (state) {
        DoorState.UNLOCKED -> WayLook.OPEN_DOOR
        DoorState.LOCKED -> WayLook.LOCKED_DOOR
        DoorState.BRACED -> WayLook.BRACED_DOOR
        DoorState.BROKEN -> WayLook.BROKEN_DOOR
    }
    is Window -> if (broken) WayLook.BROKEN_WINDOW else WayLook.WINDOW
}

/** What its button says in a building. The home has its own buttons. */
private val GameAction.title: String
    get() = when (this) {
        is RaidAction -> title
        is CombatAction -> title
        is GearAction -> title
        else -> ""
    }

private val RaidAction.title: String
    get() = when (this) {
        is RaidAction.Move -> if (pace == Pace.SNEAK) "Sneak" else "Walk"
        is RaidAction.Search -> if (care == SearchCare.CAREFUL) "Search carefully" else "Search fast"
        is RaidAction.LieLow -> "Lie low"
        is RaidAction.OpenPrize -> "Open it"
        is RaidAction.UseFeature -> "Use it"
        is RaidAction.UnlockDoor -> "Unlock"
        is RaidAction.ForceDoor -> "Force it"
        is RaidAction.BreakWindow -> "Break it"
        is RaidAction.Leave -> "Leave"
        is RaidAction.TakeDownBoards -> "Take down"
    }

private val CombatAction.title: String
    get() = when (this) {
        is CombatAction.Strike -> if (sure) "Sure strike" else "Strike"
        is CombatAction.Shove -> "Shove"
        is CombatAction.Shoot -> "Shoot"
        is CombatAction.SlipPast -> "Slip past"
        is CombatAction.SprintPast -> "Sprint past"
    }

private val GearAction.title: String
    get() = when (this) {
        is GearAction.UseItem -> "Use"
        is GearAction.HoldItem -> "Hold"
        is GearAction.WearItem -> "Wear"
        is GearAction.TakeOffItem -> "Take off"
        is GearAction.DropItem -> "Drop"
        is GearAction.TakeItem -> "Take"
        is GearAction.Craft -> "Make"
        is GearAction.PutAway, is GearAction.TakeAlong -> ""
    }

/** The item in the pack that this is about. */
private fun GameAction.packItem(): ItemTypeId? = when (this) {
    is GearAction.UseItem -> item
    is GearAction.HoldItem -> item
    is GearAction.WearItem -> item
    is GearAction.TakeOffItem -> item
    is GearAction.DropItem -> item
    else -> null
}

private fun GameAction.target(): EnemyId? = when (this) {
    is CombatAction.Strike -> enemy
    is CombatAction.Shove -> enemy
    is CombatAction.Shoot -> enemy
    else -> null
}

private fun GameAction.way(): PassageId? = when (this) {
    is RaidAction.Move -> through
    is RaidAction.UnlockDoor -> door
    is RaidAction.ForceDoor -> door
    is RaidAction.BreakWindow -> window
    is RaidAction.Leave -> through
    is CombatAction.SlipPast -> through
    is CombatAction.SprintPast -> through
    is GearAction.Craft -> door
    is RaidAction.TakeDownBoards -> door
    else -> null
}
