package dev.whatsleft.app.raid

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.ItemType
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.combat.EnemyMove
import dev.whatsleft.model.Area
import dev.whatsleft.model.ArrivalKind
import dev.whatsleft.model.Door
import dev.whatsleft.model.DoorState
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Pace
import dev.whatsleft.model.Passage
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.SearchCare
import dev.whatsleft.model.SearchState
import dev.whatsleft.model.Stats
import dev.whatsleft.model.WallSpot
import dev.whatsleft.model.Window

/**
 * Everything the raid screen shows. The screen draws only this and never the game state,
 * so whatever is left out here stays hidden from the player.
 */
data class RaidView(
    val building: String,
    val turn: Int,
    val health: Meter,
    val stamina: Meter,
    val stats: List<StatView>,
    val packSlots: Meter,
    /** What is in hand or worn comes first. */
    val pack: List<String>,
    val noise: Meter,
    /** The noise levels at which something happens. */
    val noiseMarks: List<Int>,
    /** What noise has drawn here, or null. */
    val warning: String?,
    val plan: PlanView,
    /** Everything that can be acted on, or is worth watching. */
    val subjects: List<Subject>,
    /** Everything carried, with what it is for. */
    val packItems: List<Subject>,
    val status: RaidStatus,
)

/** [raised] while something worn adds to it. */
data class StatView(val name: String, val value: Int, val raised: Boolean)

data class Meter(val value: Int, val max: Int)

/** The floor plan. The size is that of the whole building, which can be seen from the street. */
data class PlanView(
    val width: Int,
    val height: Int,
    val rooms: List<PlanRoom>,
    val ways: List<PlanWay>,
    val enemies: List<PlanEnemy>,
)

data class PlanRoom(val name: String, val area: Area, val search: SearchState, val here: Boolean)

/** [label] matches a [Subject], and is null when the way is not in the survivor's room. */
data class PlanWay(
    val spot: WallSpot,
    val look: WayLook,
    val label: String?,
    /** The survivor is on the side of the wall that [spot] belongs to. */
    val labelInside: Boolean,
)

enum class WayLook(val title: String) {
    OPEN_DOOR("Door"),
    LOCKED_DOOR("Locked door"),
    BRACED_DOOR("Braced door"),
    BROKEN_DOOR("Broken door"),
    WINDOW("Window"),
    BROKEN_WINDOW("Broken window"),
}

/** [heading] is the door or window it goes through next, if it is about to. */
data class PlanEnemy(val label: String, val room: Area, val awake: Boolean, val heading: WallSpot?)

/** One of the dead, a way out of the room, or the room itself, with what can be done about it. */
data class Subject(
    val label: String?,
    val title: String,
    val detail: String,
    val urgent: Boolean,
    val choices: List<Choice>,
    val isWay: Boolean = false,
)

/** [chance] is a percentage, or null when it always works. [damage] is null for anything but an attack. */
data class Choice(
    val action: GameAction,
    val name: String,
    val chance: Int?,
    val damage: Int?,
    val turns: Int,
    val noise: Int,
    val stamina: Int,
)

fun raidView(state: GameState, engine: Engine, content: GameContent): RaidView =
    RaidViewBuilder(state, engine, content).build()

private class RaidViewBuilder(
    private val state: GameState,
    private val engine: Engine,
    private val content: GameContent,
) {
    private val raid = state.raid
    private val rules = content.rules
    private val rooms = raid.building.rooms.associateBy { it.id }
    private val seen = rooms.values.filter { it.seen }.map { it.id }.toSet()
    private val moves = engine.nextMoves(state)
    private val choices = engine.legalActions(state).map(::choice)

    /** The dead in rooms the map shows. The rest stay unknown. */
    private val enemies = raid.enemies.filter { it.room in seen }.sortedBy { it.id.value }
    private val enemyLabels = enemies.withIndex().associate { (index, enemy) -> enemy.id to "${index + 1}" }

    /** Lettered around the room, starting at the top left. */
    private val waysHere = raid.building.passages.filter { it.from == raid.room || it.to == raid.room }
        .sortedWith(compareBy({ it.spot.y }, { it.spot.x }, { it.id.value }))
    private val wayLabels = waysHere.withIndex().associate { (index, way) -> way.id to "${'A' + index}" }

    private val equipped = setOfNotNull(state.survivor.inHand) + state.survivor.worn
    private val pack = state.survivor.pack.sortedBy { it.item !in equipped }

    fun build() = RaidView(
        building = content.buildings.getValue(raid.building.type).name,
        turn = state.turn,
        health = Meter(state.survivor.health, rules.survivor.health),
        stamina = Meter(state.survivor.stamina, rules.survivor.stamina),
        stats = stats(),
        packSlots = Meter(
            state.survivor.pack.sumOf {
                it.count * if (content.items.getValue(it.item).heavy) rules.pack.heavyItemSlots else 1
            },
            rules.pack.slots,
        ),
        pack = pack.map(::carried),
        noise = Meter(raid.noise, rules.noise.max),
        noiseMarks = listOf(rules.noise.wakeSleepers.at, rules.noise.drawGroup.at, rules.noise.swarm.at),
        warning = warning(),
        plan = plan(),
        subjects = if (raid.status == RaidStatus.ACTIVE) subjects() else emptyList(),
        packItems = pack.map { stack ->
            Subject(
                label = null,
                title = carried(stack),
                detail = purposeOf(content.items.getValue(stack.item)),
                urgent = false,
                choices = choices.filter { it.action.item() == stack.item },
            )
        },
        status = raid.status,
    )

    private fun stats(): List<StatView> {
        val own = state.survivor.stats
        val now = engine.stats(state)
        fun stat(name: String, value: (Stats) -> Int) = StatView(name, value(now), raised = value(now) > value(own))
        return listOf(stat("Strength", Stats::strength), stat("Aim", Stats::aim), stat("Stealth", Stats::stealth))
    }

    private fun carried(stack: ItemStack): String = content.nameOf(stack) + when (stack.item) {
        state.survivor.inHand -> " (in hand)"
        in state.survivor.worn -> " (worn)"
        else -> ""
    }

    /** The exit a group heads for is only named once its room has been seen. */
    private fun warning(): String? {
        val coming = raid.arrivals.filter { it.turn > state.turn }.minByOrNull { it.turn }
        if (coming != null) {
            val time = turns(coming.turn - state.turn)
            val from = raid.building.passages.first { it.id == coming.at }.from
            return when {
                coming.kind == ArrivalKind.SWARM -> "A swarm reaches every exit in $time"
                from in seen -> "The dead reach the ${nameOf(from)} in $time"
                else -> "The dead get in somewhere in $time"
            }
        }
        return if (raid.arrivals.any { it.kind == ArrivalKind.SWARM }) "The dead are outside every exit" else null
    }

    private fun plan(): PlanView {
        val areas = rooms.values.map { it.area }
        return PlanView(
            width = areas.maxOf { it.x + it.width },
            height = areas.maxOf { it.y + it.height },
            rooms = rooms.values.filter { it.id in seen }
                .map { PlanRoom(nameOf(it.id), it.area, it.search, here = it.id == raid.room) },
            ways = raid.building.passages.filter { it.from in seen || it.to in seen }
                .map { PlanWay(it.spot, it.look(), wayLabels[it.id], labelInside = it.from == raid.room) },
            enemies = enemies.map { enemy ->
                val heading = (moves.getValue(enemy.id) as? EnemyMove.Walk)?.through
                PlanEnemy(
                    enemyLabels.getValue(enemy.id),
                    rooms.getValue(enemy.room).area,
                    enemy.awake,
                    raid.building.passages.firstOrNull { it.id == heading }?.spot,
                )
            },
        )
    }

    private fun subjects(): List<Subject> {
        val fighting = enemies.any { it.room == raid.room && it.awake && !it.staggered }
        val ways = waysHere.map(::wayOut)
        return buildList {
            enemies.sortedBy { it.room != raid.room }.forEach { add(enemy(it.id)) }
            val searches = choices.filter { it.action is GameAction.Search }
            // During a fight only what can be done is worth the space.
            if (!fighting) add(room(searches))
            addAll(if (fighting) ways.filter { it.choices.isNotEmpty() } else ways)
        }
    }

    private fun enemy(id: EnemyId): Subject {
        val enemy = enemies.first { it.id == id }
        val move = moves.getValue(id)
        val where = if (enemy.room == raid.room) "" else ", ${nameOf(enemy.room)}"
        val next = when (move) {
            EnemyMove.LieStill -> "Asleep"
            EnemyMove.Wait -> "Cannot reach you"
            is EnemyMove.Recover -> "Off balance for ${turns(move.inTurns)}"
            is EnemyMove.Hit -> "Hits you for ${move.damage} in ${turns(move.inTurns)}"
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
            urgent = move is EnemyMove.Hit,
            choices = choices.filter { it.action.target() == id },
        )
    }

    private fun room(searches: List<Choice>) = Subject(
        label = null,
        title = nameOf(raid.room),
        detail = when (rooms.getValue(raid.room).search) {
            SearchState.UNTOUCHED -> "Not searched"
            SearchState.SEARCHED_FAST -> "Searched fast, so some may be left"
            SearchState.SEARCHED_CAREFULLY -> "Nothing more to find"
        },
        urgent = false,
        choices = searches,
    )

    private fun wayOut(way: Passage): Subject {
        val beyond = if (way.from == raid.room) way.to else way.from
        val to = when (beyond) {
            null -> "Street"
            in seen -> nameOf(beyond)
            else -> "Unseen room"
        }
        val kind = if (way.id == raid.building.frontDoor) "Front door" else way.look().title
        return Subject(wayLabels.getValue(way.id), to, kind, urgent = false, choices.filter { it.action.way() == way.id }, isWay = true)
    }

    private fun purposeOf(item: ItemType): String {
        val use = item.use
        val wear = item.wear
        val attack = if (item.attack == null) null else engine.attackWith(state, item.id)
        val hits = attack?.let { "${it.chance}% for ${it.damage}, +${it.noise} noise" }
        return when {
            use != null -> givesBack(use.health, use.stamina)
            wear != null -> raises(wear)
            item.ammo != null -> "Shoots ${content.items.getValue(item.ammo!!).name.lowercase()}: $hits"
            hits != null -> "Strikes: $hits"
            ItemTag.AMMO in item.tags ->
                "For the ${content.items.values.filter { it.ammo == item.id }.joinToString { it.name.lowercase() }}"
            ItemTag.KEY in item.tags ->
                "Opens the ${content.rooms.values.filter { it.key == item.id }.joinToString { it.name.lowercase() }}"
            else -> "Nothing to do with it here yet"
        }
    }

    private fun choice(action: GameAction): Choice {
        val cost = engine.cost(state, action)
        return Choice(
            action, action.title, engine.chance(state, action), engine.damage(state, action),
            cost.turns, cost.noise, engine.staminaCost(action),
        )
    }

    private fun nameOf(room: RoomId) = content.rooms.getValue(rooms.getValue(room).type).name
}

private fun Passage.look(): WayLook = when (this) {
    is Door -> when (state) {
        DoorState.UNLOCKED -> WayLook.OPEN_DOOR
        DoorState.LOCKED -> WayLook.LOCKED_DOOR
        DoorState.BRACED -> WayLook.BRACED_DOOR
        DoorState.BROKEN -> WayLook.BROKEN_DOOR
    }
    is Window -> if (broken) WayLook.BROKEN_WINDOW else WayLook.WINDOW
}

private val GameAction.title: String
    get() = when (this) {
        is GameAction.Move -> if (pace == Pace.SNEAK) "Sneak" else "Walk"
        is GameAction.Search -> if (care == SearchCare.CAREFUL) "Search carefully" else "Search fast"
        is GameAction.UnlockDoor -> "Unlock"
        is GameAction.ForceDoor -> "Force it"
        is GameAction.BreakWindow -> "Break it"
        is GameAction.Leave -> "Leave"
        is GameAction.Strike -> "Strike"
        is GameAction.Shove -> "Shove"
        is GameAction.Shoot -> "Shoot"
        is GameAction.SlipPast -> "Slip past"
        is GameAction.UseItem -> "Use"
        is GameAction.HoldItem -> "Hold"
        is GameAction.WearItem -> "Wear"
    }

private fun GameAction.item(): ItemTypeId? = when (this) {
    is GameAction.UseItem -> item
    is GameAction.HoldItem -> item
    is GameAction.WearItem -> item
    else -> null
}

private fun GameAction.target(): EnemyId? = when (this) {
    is GameAction.Strike -> enemy
    is GameAction.Shove -> enemy
    is GameAction.Shoot -> enemy
    else -> null
}

private fun GameAction.way(): PassageId? = when (this) {
    is GameAction.Move -> through
    is GameAction.UnlockDoor -> door
    is GameAction.ForceDoor -> door
    is GameAction.BreakWindow -> window
    is GameAction.Leave -> through
    is GameAction.SlipPast -> through
    else -> null
}
