package dev.whatsleft.app.raid

import dev.whatsleft.app.R
import dev.whatsleft.content.Alarm
import dev.whatsleft.content.Bell
import dev.whatsleft.content.Bench
import dev.whatsleft.content.Cellar
import dev.whatsleft.content.Crane
import dev.whatsleft.content.Dominoes
import dev.whatsleft.content.Glass
import dev.whatsleft.content.Loft
import dev.whatsleft.content.ThickWalls
import dev.whatsleft.content.Vault
import dev.whatsleft.content.FeatureType
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Gas
import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.Lever
import dev.whatsleft.content.Move
import dev.whatsleft.content.Product
import dev.whatsleft.content.Reach
import dev.whatsleft.content.SleepingWard
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.Price
import dev.whatsleft.engine.fight.Blow
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.raid.inSight
import dev.whatsleft.model.Dead
import dev.whatsleft.model.Door
import dev.whatsleft.model.DoorState
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Meeting
import dev.whatsleft.model.Order
import dev.whatsleft.model.Passage
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.Place
import dev.whatsleft.model.Room
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.RoomTypeId
import dev.whatsleft.model.SearchCare
import dev.whatsleft.model.SearchState
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.SurvivorId
import dev.whatsleft.model.Window

/** What the player has chosen. The buttons act on it. Choosing never takes a turn. */
sealed interface Pick {
    data object Here : Pick

    /** What this building is known for. */
    data object Prize : Pick

    /** What only this kind of building has. */
    data object Feature : Pick
    data class Way(val id: PassageId) : Pick
    data class Dead(val id: EnemyId) : Pick

    /** Whoever waits here and hasn't been talked to. */
    data object Somebody : Pick

    /** What somebody lost in here, by its place in the list. */
    data class Lost(val index: Int) : Pick

    /** Somebody who is with you, and is down. */
    data class Friend(val id: SurvivorId) : Pick

    /** Something that stands in a room, to look through or to pull over. */
    data class Tall(val room: RoomId, val index: Int) : Pick

    /** In the pack, or on the floor of this room. */
    data class Thing(val item: ItemTypeId, val onFloor: Boolean) : Pick

    /** A place on the floor. */
    data class Spot(val at: Place) : Pick

    /** A line in the list of what can be built. */
    data class Plan(val number: Int) : Pick

    /** Something in hand, about to be thrown: at one of the dead, or [to] a place where it breaks. */
    data class Throw(val item: ItemTypeId, val target: EnemyId? = null, val to: Place? = null) : Pick
}

/** One of the buttons. It stays in its place when it can't be used, and then says why. */
data class Deed(
    val name: String,
    /** One short line. In red when it is a [warning]. */
    val line: String,
    val picture: Int,
    val turns: Int,
    val noise: Int,
    val price: Price,
    /** Null when it can't be used now. */
    val choice: Choice?,
    val warning: Boolean = false,
    /** A tap is too easy for something this final. */
    val hold: Boolean = false,
    /** Where the noise will be once it is done. */
    val noiseAfter: Int? = null,
    /** So loud that it draws somebody, or wakes them. */
    val isLoud: Boolean = false,
    /** All of it in words, for a screen reader. */
    val words: String,
    /** Only at home. */
    val hours: Int = 0,
    /** This much work makes no sound at all, which is worth saying at home. */
    val quiet: Boolean = false,
    /** Also only at home. */
    val scrap: Int = 0,
    /** It does nothing yet, but asks for more on the map. Then [choice] is only one of all that it could lead to. */
    val aims: Pick? = null,
    /** The health that bites take from everybody in the turn that this takes. When it can fail, it is the worse of both. */
    val bites: Int = 0,
    /** Those bites can kill somebody. */
    val isDeadly: Boolean = false,
    /** What a small button says instead of the [line]. */
    val brief: String = line,
    /** It opens these in the place of the buttons, and does nothing itself. */
    val opens: List<Deed> = emptyList(),
)

/** One of the orders, and whether it counts now for everybody that it is meant for. */
data class OrderView(val to: SurvivorId?, val deed: Deed, val isOn: Boolean)

/** What can be done with whatever is chosen: a [head] with one [line], and the buttons. At home there are two of them, and in a building there can be [more]. */
data class Offer(
    val head: String,
    val line: String,
    val left: Deed?,
    val right: Deed?,
    val more: List<Deed> = emptyList(),
) {
    val deeds get() = listOfNotNull(left, right) + more
}

/** Something to build, or boards to take down. [missing] says what it takes that isn't there. */
data class BuildPlan(val offer: Offer, val picture: Int, val missing: String?)

/** Whom it is meant for, or null for what is meant for nobody. */
internal val FightAction.target: EnemyId? get() = when (this) {
    is FightAction.Strike -> target
    is FightAction.Shove -> target
    is FightAction.Shoot -> target
    is FightAction.Special -> target
    is FightAction.ThrowAt -> target
    is FightAction.Walk, is FightAction.ThrowTo, is FightAction.Call, is FightAction.Guard -> null
}

/** Works out what the buttons offer. Only the engine knows what is allowed and what it costs. */
internal class OfferMaker(
    private val state: GameState, private val engine: Engine, private val content: GameContent, private val legal: Set<GameAction>, private val fighting: Boolean, private val dead: List<Dead>,
    /** The health that bites take from everybody if nobody does anything. */
    private val risks: Map<SurvivorId, Int>,
) {
    private val raid = state.raid
    private val rules = content.rules
    private val you = state.you
    private val rooms = raid.building.rooms.associateBy { it.id }
    private val seen = raid.inSight()
    private val stand = raid.crowd?.people?.get(you)
    private val weapon = engine.strikesWith(state)

    /** Whoever is with you. */
    private val other: Survivor? = raid.crowd?.people?.keys?.firstOrNull { it != you }?.let(state.people::getValue)

    private val ground by lazy { engine.ground(state) }
    private val ways by lazy { engine.ways(state, you) }

    private fun offer(head: String, line: String, vararg deeds: Deed?): Offer = deeds.filterNotNull().let { Offer(head, line, it.getOrNull(0), it.getOrNull(1), it.drop(2)) }

    /** Not everything far away is in the list of all that can be done. */
    private fun can(action: GameAction) = action in legal || engine.isLegal(state, action)

    /** What keeps them from doing this at any distance. */
    private fun whyNot(action: GameAction): String = when {
        action is FightAction && action !is FightAction.Walk -> "Does nothing to it"
        fighting && engine.cost(state, action).turns > 1 -> "Not in a fight"
        else -> "There’s no way to it"
    }

    /** The same for something close by and for something far away, with the walk there. [blocked] is only asked when there is no way to do it. */
    private fun reaching(action: GameAction, name: String, line: String, blocked: (GameAction) -> String = ::whyNot, weapon: ItemTypeId? = null, warning: Boolean = false): Deed =
        deed(action, name, line, blocked = if (can(action)) null else blocked(action), weapon = weapon, warning = warning)

    private fun deed(
        action: GameAction, name: String, line: String, blocked: String? = null, warning: Boolean = false, hold: Boolean = false, weapon: ItemTypeId? = null, allowed: Boolean = can(action), price: Price? = null, odds: Boolean = true,
    ): Deed {
        val choice = if (allowed && blocked == null) Choice(action, engine.chance(state, action)) else null
        if (choice == null) {
            val reason = blocked ?: "Not now"
            return Deed(name, reason, Art.of(action, weapon), 0, 0, FREE, null, words = "$name, $reason")
        }
        val cost = engine.cost(state, action)
        val paid = price ?: engine.price(state, action)
        val ahead = engine.noiseAhead(state, action)
        val mark = if (action is IndoorAction.Leave || cost.noise == 0 && cost.turns == 0) null else ahead.passes?.let(::markWords)
        // In a fight what it does matters more, and its noise is red already.
        val saysMark = mark != null && action !is FightAction
        val shown = listOfNotNull(choice.chance?.takeIf { odds }?.let { "$it%." }, line.ifEmpty { null }).joinToString(" ")
        val bites = if (fighting) engine.bitesAfter(state, action).values.groupBy { it.who }.mapValues { (_, all) -> all.sumOf { it.damage } }.filterValues { it > 0 } else emptyMap()
        val killed = bites.entries.firstOrNull { (who, damage) -> damage >= state.people.getValue(who).health - if (who == you) paid.health else 0 }?.key
        return Deed(
            name, if (saysMark && !warning && !hold) mark else shown, Art.of(action, weapon), cost.turns, cost.noise, paid, choice,
            warning = warning, hold = hold, bites = bites.values.sum(), isDeadly = killed != null, noiseAfter = ahead.to, isLoud = mark != null,
            words = listOfNotNull(
                name, shown.ifEmpty { null }, mark,
                if (cost.turns == 0) null else turns(cost.turns),
                if (cost.noise > 0) "${cost.noise} noise" else "silent",
                if (paid.energy > 0) "${paid.energy} energy" else null,
                if (paid.health > 0) "costs ${paid.health} health" else null,
                if (bites.isNotEmpty()) "bites take ${bites.values.sum()} health" else null,
                killed?.let { "they can kill ${if (it == you) "you" else state.people.getValue(it).name}" },
            ).joinToString(),
        )
    }

    private fun markWords(mark: Int) = when (mark) {
        rules.noise.wakeSleepers.at -> "Wakes sleepers"
        else -> "Draws a group"
    }

    /** What the hour takes, which falls due at the end of it. */
    private fun priceOfTheHour() = state.survivor.energy.let { energy -> rules.hour.energy.let { Price(minOf(it, energy), (it - energy).coerceAtLeast(0)) } }

    /** Time that passes until the hour strikes. It says so when that would be the end. */
    private fun untilTheHour(action: IndoorAction, name: String, line: String, blocked: String? = null, warning: Boolean = false): Deed {
        val price = priceOfTheHour()
        val kills = price.health >= state.survivor.health
        return deed(action, name, if (kills) "The hour takes your last health" else line, blocked, warning = warning || kills, hold = kills && action == IndoorAction.Wait, price = price)
    }

    /** Nothing at all. In a fight that is one turn, and all that the marks say happens. */
    fun end(): Deed {
        if (!fighting) return untilTheHour(IndoorAction.Wait, "Wait", "Until something happens, or the hour")
        val risk = risks[you] ?: 0
        val theirs = other?.let { risks[it.id] } ?: 0
        val kills = risk >= state.survivor.health
        val line = when {
            kills -> if (engine.fallsLeft(state) > 0) "The bites put you down" else "The bites kill you"
            risk > 0 -> "You lose $risk" + if (theirs > 0) ", ${other!!.name} $theirs" else ""
            theirs > 0 -> "${other!!.name} loses $theirs"
            else -> "Nobody gets bitten"
        }
        return deed(IndoorAction.Wait, if (kills) "Hold to wait" else "Wait", line, warning = risk + theirs > 0, hold = kills, price = if (engine.nextHour(state) - state.turn == 1) priceOfTheHour() else null)
    }

    /** Nobody bites until the next choice. */
    fun guard(): Deed? = if (!fighting) null else deed(FightAction.Guard(you), "Guard", "No bites. The first falls", blocked = if (FightAction.Guard(you) in legal) null else "Too tired for it").let { if (it.choice == null) it else it.copy(brief = "No bites") }

    private fun call(): Deed? = if (other == null || !fighting && FightAction.Call(you) !in legal) null else FightAction.Call(you).let { action ->
        deed(action, "Call them", "To you, not ${other.name}", blocked = if (action in legal) null else "All come for you")
    }

    /** Whoever was found here, and what they have to say. */
    fun somebody(meeting: Meeting): Offer {
        val name = meeting.person.name
        fun talk(action: IndoorAction, name: String, line: String) = reaching(action, name, line)
        return offer(name, "“${meeting.line}”", talk(IndoorAction.BringAlong(you), "Take along", "Comes with you"), talk(IndoorAction.LeaveBehind(you), "Leave", "You won’t meet again"))
    }

    /** A pack that lies in here, and perhaps whoever carried it. */
    fun lost(index: Int): Offer {
        val lost = raid.packs[index]
        val action = IndoorAction.TakePack(you, index)
        val things = lost.pack.joinToString { content.nameOf(it) }
        return offer(lost.title(state.survivor), things, reaching(action, "Take it", "All that fits", { if (can(FightAction.Walk(you, lost.at)) || ground.canTouch(stand!!.at, lost.at)) "No room in the pack" else whyNot(it) }))
    }

    /** Somebody who can't get up alone. */
    fun friend(id: SurvivorId): Offer {
        val action = IndoorAction.HelpUp(you, id)
        return offer(state.people.getValue(id).name, "Down", reaching(action, "Help up", "Stands with ${rules.company.helpedHealth} health", blocked = { if (raid.crowd!!.dead.any { it.after == you && ground.canTouch(it.at, stand!!.at) }) "They have hold of you" else "There’s no way to it" }))
    }

    /** What you can shout [to] one of them, or to everybody. */
    fun orders(to: SurvivorId?): List<OrderView> = Order.entries.map { order ->
        val those = raid.crowd?.people.orEmpty().filterKeys { it != you && (to == null || it == to) }
        OrderView(to, deed(IndoorAction.Shout(order, to), order.words, ""), isOn = those.values.all { it.job.order == order })
    }

    /** With a search that was broken off, the turns [left] of it. */
    fun here(head: String, line: String, left: Int?): Offer {
        fun search(care: SearchCare, name: String, line: String) = deed(
            IndoorAction.Search(you, care), name, line,
            blocked = if (IndoorAction.Search(you, care) in legal) null else "Not from a doorway",
        )
        val searches = searches(rooms.getValue(raid.room), ::search)
        return offer(head, line, *searches.toTypedArray(), call(), if (fighting) null else lieLow())
    }

    /** The ways to look through this [room], or to go on with it. */
    private fun searches(room: Room, search: (SearchCare, String, String) -> Deed): List<Deed> {
        fun more() = search(SearchCare.CAREFUL, "Slow search", if (room.search == SearchState.UNTOUCHED) "Finds it all" else "Finds the rest")
        val left = room.searching?.finds?.size
        return when {
            left != null -> listOf(search(room.searching!!.care, "Finish searching", "${turns(left)} left").let { if (it.isLoud) it.copy(line = "${turns(left)} left. ${it.line}") else it })
            room.search == SearchState.UNTOUCHED -> listOf(more(), search(SearchCare.FAST, "Fast search", findsAbout(rules.actions.searchFast.findsPercent)))
            room.search == SearchState.SEARCHED_FAST -> listOf(more())
            else -> emptyList()
        }
    }

    /** For as long as nobody sees you. It goes on until it is quiet. */
    private fun lieLow(): Deed = deed(IndoorAction.LieLow, "Lie low", if (raid.noise == 0) "It is quiet already" else "Until it is quiet", blocked = if (IndoorAction.LieLow in legal) null else "They see you")

    fun prize(head: String, where: String): Offer {
        val here = raid.building.prize.room == raid.room
        val lever = engine.feature(state) as? Lever
        val action = IndoorAction.OpenPrize(you)
        return offer(
            head, if (here && engine.feature(state) is Alarm) "An alarm goes off" else if (here) "Teaches something" else where,
            reaching(
                action, if (lever == null) "Open it" else "Force it", if (lever == null) "All of it to take" else "Or pull the lever",
                { if (!here && !isSeen(raid.building.prize.room)) "Not in this room" else if (here) "Not from a doorway" else whyNot(it) },
            ),
        )
    }

    private val featureIsHere = raid.building.feature?.room == raid.room

    val canUseFeature = IndoorAction.UseFeature(you) in legal

    fun feature(type: FeatureType): Offer {
        val held = state.survivor.inHand?.let(content.items::getValue)
        val busy = if (canUseFeature) null else "Not from here"
        fun roomName(id: RoomTypeId) = content.rooms.getValue(id).name.lowercase()
        fun use(name: String, line: String, blocked: String? = null, weapon: ItemTypeId? = null) =
            (if (canUseFeature || blocked != null && blocked != busy) deed(IndoorAction.UseFeature(you), name, line, blocked, weapon = weapon) else reaching(IndoorAction.UseFeature(you), name, line, { blocked ?: whyNot(it) }, weapon = weapon)).copy(picture = checkNotNull(Art.of(type)))
        return when (type) {
            is Bell -> offer(type.name, "Wakes all of the dead", use("Ring it", "All go to the ${roomName(type.to)}", busy))
            is Lever -> offer(type.name, "Opens the ${prizeName.lowercase()}", use("Pull it", "Opens ${type.cells} cells too", busy))
            is Alarm -> offer(type.name, "${type.noise} more noise every turn", use("Smash it", "Stops it for good", busy))
            is Bench -> offer(
                type.name, "For one weapon",
                use(
                    "Work on it", "${held?.name ?: ""} hits ${type.moreDamage} harder",
                    blocked = when {
                        held == null || ItemTag.MELEE !in held.tags -> "Hold a blade or a club"
                        !engine.canImprove(state, held.id) -> "Can’t get any better"
                        else -> busy
                    },
                ),
            )
            is Gas -> offer(type.name, "Fills the ${roomName(type.room)}", use("Shoot in", "Burns all in there", if (held?.ammo == null || state.survivor.pack.none { it.item == held.ammo }) "Needs a loaded gun" else busy, weapon = held?.id?.takeIf { held.ammo != null }))
            is Crane -> offer(type.name, "Drops its load on the ${roomName(type.over)}", use("Let go", "Hits all in the middle", if (canUseFeature) null else if (raid.building.rooms.none { it.type == type.over && it.seen }) "Look in there first" else if (featureIsHere) "A friend is under it" else busy))
            is Loft -> offer(type.name, "A way out, and it hurts", use("Jump out", "−${type.hurts} health, and you are out", busy))
            is SleepingWard, is Cellar, is Glass, is Vault, is ThickWalls, is Dominoes -> error("There is nothing to use")
        }
    }

    private val prizeName = content.prizeName(raid.building)

    private fun findsAbout(percent: Int) = if (percent == 50) "Finds about half" else "Finds about $percent%"

    /** Whatever is possible at this door or window, and where it leads. */
    fun way(way: Passage, head: String, to: String): Offer {
        val beyond = beyond(way)
        val line = when {
            way is Door && way.boards > 0 && way.shut -> "Shut, holds ${more(way.boards)}"
            way is Door && way.boards > 0 -> "Boarded up, holds ${more(way.boards)}"
            way is Door && way.state == DoorState.LOCKED -> "Locked"
            way is Door && way.state == DoorState.BRACED -> "Something heavy holds it shut"
            beyond == null -> streetLine()
            rooms.getValue(beyond).seen -> "$to. ${searchedWords(beyond)}"
            rooms.getValue(beyond).under != null -> "Down through the floor"
            else -> "Nobody can see inside"
        }
        val deeds = when {
            way is Window && !way.broken -> listOf(atDoor(IndoorAction.SmashWindow(you, way.id), "Break it", "Makes a way out"))
            way is Door && way.shut -> listOf(atDoor(IndoorAction.Open(you, way.id), "Open it", ""))
            way is Door && way.boards > 0 -> listOf(boardUp(way, "Finish the boards").takeIf { way.halfBoarded && it.choice != null }, atDoor(IndoorAction.TakeDownBoards(you, way.id), "Take down", "Opens it again"))
            way is Door && (way.state == DoorState.LOCKED || way.state == DoorState.BRACED) -> {
                val unlock = IndoorAction.Unlock(you, way.id)
                val pick = IndoorAction.PickLock(you, way.id)
                listOf(
                    if (way.state == DoorState.LOCKED) atDoor(unlock, "Unlock", "Keeps the key", blocked = if (way.key != null && state.survivor.pack.none { it.item == way.key }) "Needs its key" else null) else null,
                    if (pick in legal) atDoor(pick, if (way.picked > 0) "Finish the lock" else "Pick the lock", if (way.picked > 0) "${turns(engine.cost(state, pick).turns)} left" else "Without its key") else null,
                    atDoor(IndoorAction.Force(you, way.id), "Force it", "Breaks the door", ),
                )
            }
            else -> listOf(
                if (beyond == null) leave(way) else through(way, beyond),
                if (way is Door && way.state != DoorState.BROKEN) atDoor(IndoorAction.Shut(you, way.id), "Shut it", "Holds ${more(rules.fight.shutDoorHolds)}") else null,
                if (way is Door) boardUp(way, "Board it up").takeIf { it.choice != null } else null,
            )
        }
        return offer(head, line, *deeds.toTypedArray())
    }

    /** What is on the other side of it. For a way that isn't in this room, that is the side that is farther to walk. */
    fun beyond(way: Passage): RoomId? = when {
        way.to == null || way.to == raid.room -> if (way.to == null) null else way.from
        way.from == raid.room -> way.to
        else -> listOf(way.from, way.to).maxBy { room -> ground.doorsteps(way).filter { ground.roomAt(it)?.id == room }.mapNotNull(ways::lengthTo).minOrNull() ?: Int.MAX_VALUE }
    }

    private fun isSeen(room: RoomId) = rooms.getValue(room).seen

    private fun more(blows: Int) = if (blows == 1) "1 hit" else "$blows hits"

    private fun atDoor(action: IndoorAction.AtDoor, name: String, line: String, blocked: String? = null): Deed =
        if (blocked != null) deed(action, name, line, blocked) else reaching(action, name, line)

    /** Whoever would stay behind is named first. Then a tap is not enough. */
    private fun leave(way: Passage): Deed {
        val action = IndoorAction.Leave(you, way.id)
        val left = engine.leftBehind(state, way.id).map { state.people.getValue(it).name }
        if (left.isEmpty()) return atDoor(action, "Get out", if (other != null) "${other.name} comes too" else if (raid.building.prize.opened) "With the prize" else "No prize yet")
        return deed(action, "Hold to leave", "Without ${left.joinToString(" and ")}", blocked = if (can(action)) null else whyNot(action), warning = true, hold = true)
    }

    private fun boardUp(way: Door, name: String): Deed {
        val recipe = content.recipes.values.first { it.makes is Product.Barricade }
        return reaching(IndoorAction.BoardUp(you, way.id), name, "Holds ${more((recipe.makes as Product.Barricade).holdsBlows)}")
    }

    /** Into the next room, one step past the door. */
    private fun through(way: Passage, beyond: RoomId): Deed {
        val inside = ground.doorsteps(way).filter { ground.roomAt(it)?.id == beyond }
        return walkTo(inside.filter { it in ways }.minWithOrNull(compareBy({ ways.lengthTo(it) }, { it.y }, { it.x })) ?: inside.first(), "Go through")
    }

    /** To a place on the floor, however far it is. */
    private fun walkTo(to: Place, name: String): Deed = reaching(FightAction.Walk(you, to), name, "", { "Something is in the way" })

    /** Whatever isn't in this room. Null when nothing can be done about it. */
    fun far(pick: Pick): Offer? = when (pick) {
        is Pick.Spot -> spot(pick.at)
        is Pick.Tall -> thing(pick)
        is Pick.Way -> raid.building.passages.firstOrNull { way -> way.id == pick.id && listOfNotNull(way.from, way.to).any { isSeen(it) } }?.let { way ->
            way(way, if (way.id == raid.building.frontDoor) "Front door" else way.look().title, beyond(way)?.let { if (isSeen(it)) content.rooms.getValue(rooms.getValue(it).type).name else UNSEEN } ?: "Street")
        }
        is Pick.Lost -> raid.packs.getOrNull(pick.index)?.takeIf { isSeen(it.room) && it.pack.isNotEmpty() }?.let { lost(pick.index) }
        is Pick.Prize -> prize(prizeName, "In the ${content.rooms.getValue(rooms.getValue(raid.building.prize.room).type).name.lowercase()}").takeIf { isSeen(raid.building.prize.room) && !raid.building.prize.opened }
        is Pick.Feature -> engine.feature(state)?.takeIf { Art.of(it) != null && raid.building.feature?.room?.let(::isSeen) == true && (it !is Alarm || raid.building.prize.opened) }?.let(::feature)
        else -> null
    }

    /** A place on the floor that was tapped. */
    fun spot(at: Place): Offer? {
        if (at !in ways || at == stand?.at) return null
        return offer("Over there", "", walkTo(at, "Go there"))
    }

    /** Something that stands in a room that has been seen. */
    fun thing(pick: Pick.Tall): Offer? {
        val room = rooms.getValue(pick.room).takeIf { it.seen } ?: return null
        val furniture = room.furniture.getOrNull(pick.index) ?: return null
        val pull = IndoorAction.PullOver(you, pick.room, pick.index)
        val pulls = if (can(pull)) reaching(pull, "Pull it over", "Takes ${rules.fight.topple.damage} health") else null
        fun search(care: SearchCare, name: String, line: String) = reaching(IndoorAction.Search(you, care, pick.room, pick.index), name, line, ::whyNot)
        val searches = searches(room, ::search)
        if (pulls == null && searches.isEmpty()) return null
        return offer(content.furniture.getValue(furniture.type).name, if (pulls != null) "It falls on whoever is in front of it" else searchedWords(pick.room), *(if (fighting) listOf(pulls) + searches else searches + pulls).toTypedArray())
    }

    private fun streetLine(): String {
        val hours = state.home.hour + (state.turn - raid.startedAt) / rules.hour.turns + 1 + content.town.hours(raid.building.id, null)
        return if (hours > rules.day.light) "The way out, home after dark" else "The way out, home with ${rules.day.light - hours} h of light"
    }

    private fun searchedWords(room: RoomId) = when (rooms.getValue(room).search) {
        SearchState.UNTOUCHED -> "Not searched"
        SearchState.SEARCHED_FAST -> "Searched fast"
        SearchState.SEARCHED_CAREFULLY -> "Nothing more to find"
    }

    /** It can be hit from right here. */
    fun touches(id: EnemyId): Boolean = FightAction.Strike(you, id).let { can(it) && engine.placeFor(state, it) == stand?.at }

    fun dead(enemy: Dead, head: String, next: String): Offer = blowsAt(enemy).run { offer(head, "$next.", strike, shove, technique, shoot, call()?.takeIf { it.choice != null }) }

    /** All that hits one of the dead. */
    private class Blows(val strike: Deed, val shove: Deed, val technique: Deed?, val shoot: Deed?)

    private fun blow(enemy: Dead, action: FightAction.Blow, name: String, weapon: ItemTypeId?, blocked: String): Deed {
        val blow = if (can(action)) engine.blow(state, action) else null
        val does = deed(action, name, blow?.words(enemy).orEmpty(), blocked = if (blow == null) blocked else null, weapon = weapon, warning = blow?.bursts(near = action !is FightAction.ThrowAt && (weapon != gun || touches(enemy.id))) == true)
        return if (blow == null) does else does.copy(brief = listOfNotNull(does.choice?.chance?.let { "$it%" }, blow.brief()).joinToString(", ").replaceFirstChar { it.uppercase() })
    }

    private fun blowsAt(enemy: Dead): Blows {
        val out = if (touches(enemy.id)) "Does nothing to it" else "There’s no way to it"
        return Blows(
            blow(enemy, FightAction.Strike(you, enemy.id), "Strike", weapon, out),
            blow(enemy, FightAction.Shove(you, enemy.id), "Shove", null, if (rules.fight.kinds.getValue(enemy.kind).isHeavy) "Too heavy" else if (enemy.isDown) "It is down already" else out),
            state.survivor.inHand?.let { engine.technique(state.survivor, it) }?.let { (move, left) ->
                val special = FightAction.Special(you, move.id, enemy.id)
                if (left == 0) blow(enemy, special, move.name, state.survivor.inHand, whyNot(move, out)) else cannot(move.name, "$left more", Art.of(special, state.survivor.inHand)).copy(words = "${move.name}, $left more to learn it")
            },
            if (gun == null) null else blow(enemy, FightAction.Shoot(you, enemy.id), "Shoot", gun, if (rounds == 0) "Not loaded" else "Something is in the way"),
        )
    }

    /** The same in two or three words. */
    private fun Blow.brief(): String? = when (this) {
        is Blow.Hit -> if (healthLeft == 0) "kills it" else null
        is Blow.Push -> if (falls.size > 1) "${falls.size} fall" else null
        is Blow.Many -> if (done.size > 1) "${done.size} of them" else if (done.first().healthLeft == 0) "kills it" else null
    }

    private fun cannot(name: String, why: String, picture: Int) = Deed(name, why, picture, 0, 0, FREE, null, words = "$name, $why")

    private fun tactics(deeds: List<Deed>) = Deed("Tactics", "", R.drawable.icon_throw, 0, 0, FREE, null, brief = deeds.take(2).joinToString { it.name.lowercase() }.replaceFirstChar { it.uppercase() }, opens = deeds, words = "Tactics")

    /** The five buttons about one of the dead. They are always the same ones, in the same places. */
    fun against(id: EnemyId): List<Deed> {
        val enemy = dead.first { it.id == id }
        val blows = blowsAt(enemy)
        // One of each kind comes first. The rest is in the pack.
        val thrown = throws(enemy)
        val others = listOfNotNull(blows.shoot) + thrown.take(1) + listOfNotNull(pull(), shut(), call()?.takeIf { it.choice != null }) + thrown.drop(1)
        return listOf(
            blows.strike, blows.shove, blows.technique ?: cannot("Technique", "Needs a weapon", R.drawable.icon_strike),
            guard() ?: cannot("Guard", "Nobody is after you", R.drawable.icon_guard),
            tactics(others.filter { it.choice != null }.take(MOST - 2) + end()),
        )
    }

    /** The five buttons while nobody is after you. */
    fun calm(): List<Deed> {
        val room = rooms.getValue(raid.room)
        val searches = searches(room) { care, name, line -> deed(IndoorAction.Search(you, care), name, line, blocked = if (IndoorAction.Search(you, care) in legal) null else "Not from a doorway") }
        val others = searches.drop(1) + listOfNotNull(call()?.takeIf { it.choice != null }, pull(), Deed("Build", "", R.drawable.icon_build, 0, 0, FREE, Choice(IndoorAction.Wait), words = "Build", aims = Pick.Plan(0)))
        return listOf(
            searches.firstOrNull()?.let { it.copy(name = if (it.name == "Slow search") "Search" else "Finish") } ?: cannot("Search", "Nothing more in here", R.drawable.icon_search_slow),
            lieLow(), patchUp(), tactics(others.take(MOST - 2) + end()), nearestExit(),
        )
    }

    /** What is thrown goes at the one that is chosen, and what only makes a noise goes as far away from everybody as it can. */
    private fun throws(at: Dead): List<Deed> = state.survivor.pack.map { it.item }.distinct().mapNotNull { item ->
        val throws = content.items.getValue(item).throws ?: return@mapNotNull null
        if (!throws.draws) return@mapNotNull blow(at, FightAction.ThrowAt(you, item, at.id), "Throw", item, "")
        val living = raid.crowd!!.people.values.map { it.at }
        engine.throwsTo(state, you, item).maxWithOrNull(compareBy({ place -> living.minOf { it.away(place) } }, { it.y }, { it.x }))?.let { deed(FightAction.ThrowTo(you, item, it), "Throw", "Draws them away") }
    }

    private fun Place.away(other: Place) = (x - other.x) * (x - other.x) + (y - other.y) * (y - other.y)

    /** The nearest thing that falls on somebody. */
    private fun pull(): Deed? = pulls().map { deed(it, "Pull over", "Falls on them") }.filter { it.turns <= CLOSE_BY }.minByOrNull { it.turns }

    /** The nearest door that can be shut. */
    private fun shut(): Deed? = raid.building.passages.filter { it is Door && (it.from == raid.room || it.to == raid.room) }.map { IndoorAction.Shut(you, it.id) }.filter(::can)
        .map { deed(it, "Shut door", "Holds ${more(rules.fight.shutDoorHolds)}") }.filter { it.turns <= CLOSE_BY }.minByOrNull { it.turns }

    /** The best there is in the pack against what is missing: wounds first, and then hunger. */
    private fun patchUp(): Deed {
        val limits = engine.limits(state)
        val hurt = limits.health - state.survivor.health
        val tired = limits.energy - state.survivor.energy
        val uses = state.survivor.pack.mapNotNull { stack -> stack.item.takeIf { content.items.getValue(it).use != null }?.let { it to engine.use(state, it) } }.filter { (item, _) -> IndoorAction.Use(you, item) in legal }
        val heals = uses.filter { (_, use) -> use.health > 0 && hurt > 0 }.maxByOrNull { (_, use) -> minOf(use.health, hurt) }
        val feeds = uses.filter { (_, use) -> use.energy > 0 && tired >= use.energy }.maxByOrNull { (_, use) -> use.energy }
        val (item, use) = heals ?: feeds ?: return cannot("Patch up", if (hurt == 0) "You are not hurt" else "Nothing for it", R.drawable.icon_bandage)
        return deed(IndoorAction.Use(you, item), if (use.health > 0) "Patch up" else "Eat", givesBack(use.health, use.energy))
    }

    /** By the way that takes the fewest turns. */
    private fun nearestExit(): Deed = raid.building.passages.filter { it.to == null }.map(::leave).filter { it.choice != null }.minWithOrNull(compareBy({ it.turns }, { it.noise }))?.let { if (it.hold) it else it.copy(name = "Leave") }
        ?: cannot("Leave", "No open way out", R.drawable.icon_walk)

    private val gun = state.survivor.inHand?.takeIf { content.items.getValue(it).ammo != null }
    private val rounds = gun?.let { held -> state.survivor.pack.filter { it.item == content.items.getValue(held).ammo }.sumOf { it.count } } ?: 0

    private fun whyNot(move: Move, out: String) = when {
        gun != null && rounds == 0 -> "Not loaded"
        gun != null && rounds < move.rounds -> "Needs ${move.rounds} rounds"
        move.reach == Reach.SIGHT -> "Something is in the way"
        else -> out
    }

    /** What is left of one that dies hurts whoever is [near]. */
    private fun Blow.bursts(near: Boolean) = near && when (this) {
        is Blow.Hit -> bursts > 0 && healthLeft == 0
        is Blow.Push -> false
        is Blow.Many -> done.any { it.bursts > 0 }
    }

    /** Whoever can be hit with it from here, the nearest first. */
    fun targets(item: ItemTypeId): List<EnemyId> = dead.filter { FightAction.ThrowAt(you, item, it.id) in legal }
        .sortedBy { one -> stand?.at?.let { (it.x - one.at.x) * (it.x - one.at.x) + (it.y - one.at.y) * (it.y - one.at.y) } }.map { it.id }

    /** With this in hand, what the player has aimed at so far. */
    fun throwing(pick: Pick.Throw): Offer {
        val draws = content.items.getValue(pick.item).throws?.draws == true
        val name = content.items.getValue(pick.item).name
        val notNow = Deed("Not now", "Keep it", Art.of(IndoorAction.Drop(you, pick.item)), 0, 0, FREE, Choice(IndoorAction.Wait), words = "Not now, keep it", aims = Pick.Here)
        val action = if (draws) pick.to?.let { FightAction.ThrowTo(you, pick.item, it) } else pick.target?.let { FightAction.ThrowAt(you, pick.item, it) }
        val target = dead.firstOrNull { it.id == pick.target }
        val line = when {
            action == null -> if (draws) "Tap where it should land" else "Tap one of them"
            draws -> "Draws whoever isn’t on you"
            else -> target?.let { engine.blow(state, action)?.words(it) }.orEmpty()
        }
        val throws = if (action == null) Deed("Throw", line, checkNotNull(Art.of(pick.item)), 0, 0, FREE, null, words = "Throw, $line") else deed(action, "Throw", line, allowed = engine.isLegal(state, action))
        return Offer(name, if (target != null) "At the ${target.kind.title.lowercase()}." else if (pick.to != null) "Over there." else "$line.", throws, notNow)
    }

    /** The button in the pack that asks for a target. */
    private fun aim(item: ItemTypeId): Deed {
        val draws = checkNotNull(content.items.getValue(item).throws).draws
        val target = if (draws) null else targets(item).firstOrNull()
        val action = if (draws) stand?.let { FightAction.ThrowTo(you, item, it.at) }?.takeIf { engine.isLegal(state, it) } else target?.let { FightAction.ThrowAt(you, item, it) }
        val line = if (draws) "Choose where" else "Choose who"
        if (action == null) return "Nobody in reach".let { Deed("Throw", it, R.drawable.icon_throw, 0, 0, FREE, null, words = "Throw, $it") }
        val noise = engine.cost(state, action).noise
        return Deed("Throw", line, R.drawable.icon_throw, 0, noise, FREE, Choice(action), noiseAfter = engine.noiseAhead(state, action).to, words = "Throw, $line, $noise noise", aims = Pick.Throw(item, target))
    }

    /** What happens to it when this works. */
    private fun Blow.words(enemy: Dead): String = when (this) {
        is Blow.Hit -> when {
            healthLeft == 0 && bursts > 0 -> "Kills it, bursts for $bursts"
            healthLeft == 0 -> "Kills it"
            else -> "Health ${enemy.health} to $healthLeft"
        }
        is Blow.Push -> if (falls.size > 1) "${falls.size} of them fall" else if (falls.isNotEmpty()) "It falls" else "A step back"
        is Blow.Many -> {
            val first = done.first()
            val others = done.drop(1)
            val health = if (first.damage == 0) null else if (first.healthLeft == 0) "Kills it" else "Health ${enemy.health} to ${first.healthLeft}"
            val ends = (if (first.falls) "falls" else if (first.to != null) "flies back" else null)?.let { if (health == null) "It $it" else it }
            val more = if (others.isEmpty()) null else "${others.size} more ${if (others.any { it.damage > 0 }) "hit" else if (others.size == 1) "falls" else "fall"}"
            val bursts = done.sumOf { it.bursts }.let { if (it > 0) "bursts for $it" else null }
            listOfNotNull(health, ends, more, bursts).joinToString().replaceFirstChar { it.uppercase() }
        }
    }

    fun pulls(): List<IndoorAction.PullOver> = legal.filterIsInstance<IndoorAction.PullOver>().filter { it.who == you }

    fun packed(item: ItemTypeId, head: String, purpose: String): Offer {
        val type = content.items.getValue(item)
        fun quick(action: GameAction, name: String, line: String, not: String) = deed(action, name, line, blocked = if (action in legal) null else if (fighting) "Not in a fight" else not)
        val use = when {
            type.use != null -> quick(IndoorAction.Use(you, item), "Use", engine.use(state, item).let { givesBack(it.health, it.energy) }, "Not needed now")
            type.attack != null -> deed(IndoorAction.Hold(you, item), "Hold", leaves(item) ?: "Takes it in hand", blocked = if (item == state.survivor.inHand) "In hand already" else null)
            type.armor != null && item in state.survivor.worn -> quick(IndoorAction.TakeOff(you, item), "Take off", leaves(item) ?: "Back in the pack", "Not now")
            ItemTag.CLOTHING in type.tags -> quick(IndoorAction.Wear(you, item), "Wear", leaves(item) ?: "Helps while worn", if (item in state.survivor.worn) "Worn already" else "Not now")
            else -> null
        }
        val drop = quick(IndoorAction.Drop(you, item), "Drop", "Free and silent", "Not from a doorway")
        if (type.throws != null && (fighting || use == null)) return Offer(head, purpose, use ?: aim(item), if (use == null) drop else aim(item))
        // An empty place on the left keeps the right one where it always is.
        return Offer(head, purpose, use, drop, if (type.throws != null) listOf(aim(item)) else emptyList())
    }

    /** A free hand takes a weapon. Something to wear goes on right away when there is no room for it in the pack. */
    private fun intoWhat(item: ItemTypeId): String {
        val hasRoom = engine.slotsUsed(state) + engine.slotsUsed(ItemStack(item, 1)) <= engine.limits(state).packSlots
        return if (content.items.getValue(item).attack != null && state.survivor.inHand == null) "Into your hand" else if (!hasRoom && ItemTag.CLOTHING in content.items.getValue(item).tags) "Puts it on" else "Into the pack"
    }

    /** What has no room in the pack after that, said before it is done. */
    private fun leaves(item: ItemTypeId): String? = engine.leaves(state, item)?.let { "${shortName(it).replaceFirstChar(Char::uppercase)} stays on the floor" }

    fun lying(item: ItemTypeId, head: String, purpose: String): Offer =
        Offer(head, purpose, deed(IndoorAction.PickUp(you, item), "Take", intoWhat(item), blocked = if (IndoorAction.PickUp(you, item) in legal) null else if (fighting) "Not in a fight" else "No room for it"), null)

    /** Everything the survivor knows how to build, whether or not it can be done now, and every door with boards on it. */
    fun plans(letters: Map<PassageId, String>): List<BuildPlan> {
        val pack = state.survivor.pack
        val made = content.recipes.values.flatMap { recipe ->
            val short = recipe.uses.filter { part -> pack.none { it.item == part.item && it.count >= part.count } }.map { shortName(it.item) } +
                (if (recipe.tools.isEmpty() || pack.any { it.item in recipe.tools }) emptyList() else listOf("a " + recipe.tools.joinToString(" or ") { shortName(it) }))
            val missing = if (short.isEmpty()) null else "Missing: ${short.joinToString()}"
            val picture = Art.of(recipe.id)
            val does = when (val product = recipe.makes) {
                is Product.Barricade -> "Holds ${product.holdsBlows} hits"
                is Product.Lure -> "Loud ${turns(product.goesOffAfterTurns)} later"
                is Product.Item -> "Goes in the pack"
            }
            val isBarricade = recipe.makes is Product.Barricade
            val doors: List<PassageId?> = if (isBarricade) legal.filterIsInstance<IndoorAction.BoardUp>().map { it.door }.sortedBy { letters[it] }.ifEmpty { listOf(null) } else listOf(null)
            doors.map { door ->
                val action = if (door != null) IndoorAction.BoardUp(you, door) else IndoorAction.Make(you, recipe.id)
                val nowhere = if (isBarricade && door == null) "No open door here" else null
                val name = recipe.name + if (isBarricade) door?.let { " door ${letters[it]}" } ?: " a door" else ""
                val fight = "Not in a fight".takeIf { fighting && action !in legal }
                val reason = missing?.let { "Something is missing" } ?: fight ?: nowhere
                BuildPlan(Offer(name, missing ?: "Uses ${content.partsOf(recipe)}", deed(action, "Build", does, blocked = reason).copy(picture = picture), null), picture, missing ?: fight ?: nowhere)
            }
        }
        val boards = raid.building.passages.filter { (it.from == raid.room || it.to == raid.room) && it is Door && it.boards > 0 && !it.shut }.map { door ->
            val action = IndoorAction.TakeDownBoards(you, door.id)
            val fight = "Not in a fight".takeIf { fighting }
            BuildPlan(Offer("Take down door ${letters.getValue(door.id)}", "The boards break", deed(action, "Take down", "Opens it again", blocked = fight), null), Art.of(action), fight)
        }
        return made + boards
    }

    private fun shortName(item: ItemTypeId) = content.items.getValue(item).name.substringAfterLast(" of ").lowercase()

    private companion object {
        val FREE = Price(0, 0)

        /** So many buttons fit in one row. */
        const val MOST = 5

        /** In a fight nobody has the time for a door or a shelf that is more turns away than this. A tap on it still does it. */
        const val CLOSE_BY = 3
    }
}

/**
 * What is chosen when a turn starts: in a fight whoever bites or is nearest. Else whatever only just turned up here, which is somebody to talk to
 * or to help up, or the prize, and otherwise nothing. One that was chosen [before] stays so while it is still there.
 */
internal fun RaidView.startPick(before: Pick?, last: RaidView? = null): Pick {
    val dead = subjects.filter { it.foe != null }
    if (fighting && dead.isNotEmpty()) {
        val near = dead.filter { it.foe!!.near }
        val was = dead.firstOrNull { it.pick == before }
        if (was != null && (near.isEmpty() || was in near)) return was.pick
        return (near.ifEmpty { dead }).first().pick
    }
    // Whoever chose one that hasn't noticed them wants to get to it.
    if (before is Pick.Dead && dead.any { it.pick == before }) return before
    val known = if (last == null || last.fighting) emptySet() else last.subjects.map { it.pick }.toSet() - setOfNotNull(before)
    return if (fighting) Pick.Here else subjects.map { it.pick }.filter { it == Pick.Somebody || it is Pick.Friend || it is Pick.Lost || it == Pick.Prize }.firstOrNull { it !in known } ?: Pick.Here
}

/** Null when it is not there any more. */
internal fun RaidView.offerFor(pick: Pick): Offer? = when (pick) {
    is Pick.Thing -> (if (pick.onFloor) floorItems else packItems).firstOrNull { it.pick == pick }?.offer
    is Pick.Plan -> plans.getOrNull(pick.number)?.offer
    is Pick.Prize -> prize?.offer
    // Only the engine knows what comes of it.
    is Pick.Throw -> null
    else -> subjects.firstOrNull { it.pick == pick }?.offer
}
