package dev.whatsleft.app.raid

import dev.whatsleft.app.R
import dev.whatsleft.content.Alarm
import dev.whatsleft.content.Bell
import dev.whatsleft.content.Bench
import dev.whatsleft.content.Cellar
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
import dev.whatsleft.engine.goal.GoalAction
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.raid.inSight
import dev.whatsleft.model.Dead
import dev.whatsleft.model.Door
import dev.whatsleft.model.DoorState
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Meeting
import dev.whatsleft.model.Mood
import dev.whatsleft.model.Pace
import dev.whatsleft.model.Passage
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.Place
import dev.whatsleft.model.Raid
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
    /** The same at the other pace. */
    val sneaking: Deed? = null,
    /** Only at home. */
    val hours: Int = 0,
    /** This much work makes no sound at all, which is worth saying at home. */
    val quiet: Boolean = false,
    /** Also only at home. */
    val scrap: Int = 0,
    /** It does nothing yet, but asks for more on the map. Then [choice] is only one of all that it could lead to. */
    val aims: Pick? = null,
    /** The health that bites take from everybody if this is the last thing done in this turn. When it can fail, it is the worse of both. */
    val bites: Int = 0,
    /** Those bites can kill somebody. */
    val isDeadly: Boolean = false,
)

/** What can be done with whatever is chosen: a [head] with one [line], and the buttons. At home there are two of them, and in a building there can be [more]. [guard] is on the way there in a fight, and has a place of its own. */
data class Offer(
    val head: String,
    val line: String,
    val left: Deed?,
    val right: Deed?,
    val more: List<Deed> = emptyList(),
    val guard: Deed? = null,
) {
    val deeds get() = listOfNotNull(left, right) + more
}

/** Something to build, or boards to take down. [missing] says what it takes that isn't there. */
data class BuildPlan(val offer: Offer, val picture: Int, val missing: String?)

/** More than one is inside, or only somebody who came along. */
internal fun Raid.isShared(yours: SurvivorId, played: SurvivorId): Boolean = (crowd?.people?.size ?: 0) > 1 || played != yours

/** Whom it is meant for, or null for what is meant for nobody. */
internal val FightAction.target: EnemyId? get() = when (this) {
    is FightAction.Strike -> target
    is FightAction.Shove -> target
    is FightAction.Hold -> target
    is FightAction.Shoot -> target
    is FightAction.Special -> target
    is FightAction.ThrowAt -> target
    is FightAction.Walk, is FightAction.ThrowTo, is FightAction.Call, is FightAction.Guard, is FightAction.EndTurn -> null
}

/** Works out what the buttons offer. Only the engine knows what is allowed and what it costs. */
internal class OfferMaker(
    private val state: GameState, private val engine: Engine, private val content: GameContent, private val legal: Set<GameAction>, private val fighting: Boolean, private val dead: List<Dead>,
    /** Who you really are, whoever is played now. */
    private val yours: SurvivorId = state.you,
) {
    private val raid = state.raid
    private val rules = content.rules
    private val you = state.you
    private val rooms = raid.building.rooms.associateBy { it.id }
    private val seen = raid.inSight()
    private val stand = raid.crowd?.people?.get(you)
    private val weapon = engine.strikesWith(state)

    /** With more than one inside, everybody goes by name. */
    private val called: String? = state.survivor.name.takeIf { raid.isShared(yours, you) }

    /** Whoever is inside too, and isn't played now. */
    private val other: Survivor? = raid.crowd?.people?.keys?.firstOrNull { it != you }?.let(state.people::getValue)

    /** Everywhere that can be walked to. Only asked for when a door is open. */
    private val reach by lazy { engine.reach(state, you, Pace.WALK) }
    private val quietReach by lazy { engine.reach(state, you, Pace.SNEAK) }
    private val ground by lazy { engine.ground(state) }
    private val ways by lazy { engine.ways(state, you) }

    /** What they are on their way to do. */
    private val goal: GameAction? = stand?.goal

    /** What they are on their way to do comes first, so that going on is always the same button. */
    private fun offer(head: String, line: String, vararg deeds: Deed?, guard: Deed? = null): Offer =
        deeds.filterNotNull().sortedBy { goal == null || it.choice?.action?.let { action -> (action as? GoalAction.GoFor)?.takeIf { go -> !go.guarded }?.what ?: action } != goal }
            .let { Offer(head, line, it.getOrNull(0), it.getOrNull(1), it.drop(2), guard) }

    /** A search that begins somewhere isn't in the list of everything. */
    private fun can(action: GameAction) = action in legal || action is IndoorAction.Search && action.room != null && engine.isLegal(state, action)

    /** What keeps them from doing this at any distance. */
    private fun whyNot(action: GameAction): String = when {
        stand?.actions == 0 -> NOTHING_LEFT
        engine.there(state, action) == null -> if (action is IndoorAction.AtDoor || action is IndoorAction.Deed) "There’s no way to it" else "Does nothing to it"
        fighting && isOnYou -> onYou
        fighting -> "It takes a whole turn"
        else -> "Something is in the way"
    }

    private val onYou = "One of them is on ${called ?: "you"}"
    private val isOnYou by lazy { fighting && dead.any { it.mood == Mood.HUNTING && !it.isDown && it.heldBy == null && touches(it.id) } }

    /**
     * The same for something close by and for something far away: now if it can be done in this turn, or else on the way there. [all] says
     * what they go on with when they are on their way already. [blocked] is only asked when there is no way to do it.
     */
    private fun reaching(action: GameAction, name: String, line: String, blocked: (GameAction) -> String = ::whyNot, all: String = name, go: String = name, weapon: ItemTypeId? = null, warning: Boolean = false): Deed {
        val far = !can(action)
        fun at(pace: Pace): Deed? {
            val what = if (action is FightAction.Walk) action.copy(pace = pace) else action
            val way = GoalAction.GoFor(you, what, pace)
            if (!engine.isLegal(state, way) || engine.isThere(state, way) && what != goal) return null
            val turns = turns(checkNotNull(engine.turnsFor(state, way)))
            return if (what.isGoal()) deed(way, "Keep going", "$all${engine.chance(state, way)?.let { " $it%" }.orEmpty()}, ${turns.replace(" ", " more ")}", weapon = weapon, allowed = true, odds = false) else deed(way, go, turns, weapon = weapon, allowed = true)
        }
        if (far) at(Pace.WALK)?.let { return it.copy(sneaking = at(Pace.SNEAK)) }
        // After something broke it off, a walk across the room goes on in the same way.
        if (!far && !fighting && action.isGoal()) return deed(action, "Keep going", all, weapon = weapon, allowed = true)
        return deed(action, name, line, blocked = if (far) blocked(action) else null, weapon = weapon, allowed = !far, warning = warning)
    }

    private fun GameAction.isGoal() = this == goal || this is FightAction.Walk && goal is FightAction.Walk && goal.to == to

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
        // What was loud before in this turn is only heard when it ends, so nothing else that is silent warns of it.
        val isHeard = cost.noise > 0 || cost.turns > 0 || action == FightAction.EndTurn
        val mark = if (action is IndoorAction.Leave || !isHeard) null else ahead.passes?.let(::markWords)
        // In a fight what it does matters more, and its noise is red already.
        val saysMark = mark != null && action !is FightAction
        // In a fight there can be a walk before it, and nothing of the turn is left after that.
        val both = fighting && action !is GoalAction && action !is FightAction.Walk && action !is FightAction.EndTurn && stand?.actions == rules.fight.actions && (isLong(action) || engine.placeFor(state, action).let { it != null && it != stand.at })
        val far = action is GoalAction.GoFor
        val shown = listOfNotNull(choice.chance?.takeIf { odds }?.let { "$it%." }, line.ifEmpty { null }, "${rules.fight.actions} actions".takeIf { both }).fold("") { all, part -> if (all.isEmpty()) part else if (all.endsWith("%.")) "$all $part" else "$all, ${part.replaceFirstChar { it.lowercase() }}" }
        // The turn is over when nobody has anything left to do. Its own button says all of it in words.
        val bites = if (!fighting || action == FightAction.EndTurn) emptyMap() else engine.bitesAfter(state, action).values.groupBy { it.who }.mapValues { (_, all) -> all.sumOf { it.damage } }.filterValues { it > 0 }
        val killed = bites.entries.firstOrNull { (who, damage) -> damage >= state.people.getValue(who).health - if (who == you) paid.health else 0 }?.key
        return Deed(
            name, if (saysMark && !warning && !hold && !far) mark else shown, Art.of((action as? GoalAction.GoFor)?.what ?: action, weapon), if (far) 0 else cost.turns, cost.noise, paid, choice,
            warning = warning, hold = hold, bites = bites.values.sum(), isDeadly = killed != null, noiseAfter = ahead.to, isLoud = mark != null,
            words = listOfNotNull(
                name, shown.ifEmpty { null }, mark,
                if (cost.turns == 0) null else turns(cost.turns),
                if (cost.noise > 0) "${cost.noise} noise" else "silent",
                if (paid.energy > 0) "${paid.energy} energy" else null,
                if (paid.health > 0) "costs ${paid.health} health" else null,
                if (bites.isNotEmpty()) "bites take ${bites.values.sum()} health" else null,
                killed?.let { "they can kill ${if (called == null) "you" else state.people.getValue(it).name}" },
            ).joinToString(),
        )
    }

    /** Takes both actions by itself. */
    private fun isLong(action: GameAction) = action is FightAction.Special && content.moves.getValue(action.move).actions == rules.fight.actions

    private fun markWords(mark: Int) = when (mark) {
        rules.noise.wakeSleepers.at -> "Wakes sleepers"
        rules.noise.drawRunner.at -> "Draws a runner"
        rules.noise.drawGroup.at -> "Draws a group"
        else -> "Draws a swarm"
    }

    /** What the hour takes, which falls due at the end of it. */
    private fun priceOfTheHour(who: Survivor = state.survivor) = who.energy.let { energy -> rules.hour.energy.let { Price(minOf(it, energy), (it - energy).coerceAtLeast(0)) } }

    /** Time that passes until the hour strikes. It says so when that would be the end. */
    private fun untilTheHour(action: IndoorAction, name: String, line: String, blocked: String? = null, warning: Boolean = false): Deed {
        val price = priceOfTheHour()
        val whose = if (price.health >= state.survivor.health) (called?.let { "$it’s" } ?: "your") else other?.takeIf { priceOfTheHour(it).health >= it.health }?.let { "${it.name}’s" }
        val kills = whose != null
        return deed(action, name, if (kills) "The hour takes $whose last health" else line, blocked, warning = warning || kills, hold = kills && action == IndoorAction.Wait, price = price)
    }

    /** The turn is over, and all that the arrows say happens. Without a fight there is time to wait. */
    fun end(risks: Map<SurvivorId, Int>): Deed {
        if (!fighting) return untilTheHour(IndoorAction.Wait, "Wait", "Until something happens, or the hour")
        val left = stand?.actions ?: 0
        val more = other?.let { raid.crowd?.people?.get(it.id)?.actions } ?: 0
        val last = engine.nextHour(state) - state.turn == 1
        val risk = risks[you] ?: 0
        val theirs = other?.let { risks[it.id] } ?: 0
        val kills = risk >= state.survivor.health || other != null && theirs >= other.health
        fun actions(count: Int) = "$count ${if (count == 1) "action" else "actions"} left"
        val line = when {
            risk >= state.survivor.health -> "The bites kill ${called ?: "you"}"
            kills -> "The bites kill ${other!!.name}"
            risk > 0 -> (if (called == null) "You lose $risk" else "$called loses $risk") + if (theirs > 0) ", ${other!!.name} $theirs" else ""
            theirs > 0 -> "${other!!.name} loses $theirs"
            left > 0 -> if (called == null || more == 0) actions(left) else "$called $left, ${other!!.name} $more actions"
            more > 0 -> "${other!!.name}: ${actions(more)}"
            else -> "Nobody gets bitten"
        }
        return deed(FightAction.EndTurn, if (kills) "Hold to end turn" else "End turn", line, warning = risk + theirs > 0, hold = kills, price = if (last) priceOfTheHour() else null)
    }

    /** On the way to [what] when that is farther than this turn, or else on the spot. */
    fun guard(what: GameAction? = null): Deed? = if (!fighting) null else goGuarded(what) ?: deed(
        FightAction.Guard(you), "Guard", "Stops the next bite",
        blocked = if (FightAction.Guard(you) in legal) null else if (stand?.guards == true) "On guard already" else if (stand?.actions == 0) NOTHING_LEFT else "Too tired for it",
    )

    private fun goGuarded(what: GameAction?): Deed? {
        val way = GoalAction.GoFor(you, what?.takeIf { !can(it) } ?: return null, guarded = true)
        if (!engine.isLegal(state, way)) return null
        return deed(way, "Go guarded", if (engine.guards(state, way)) "Stops the next bite" else "No guard needed yet", allowed = true, odds = false).copy(picture = R.drawable.icon_guard)
    }

    /** What only two can do. */
    private fun holdBack(enemy: Dead, isHeavy: Boolean, out: String): Deed? {
        if (other == null || !fighting) return null
        val action = FightAction.Hold(you, enemy.id)
        val reason = when {
            isHeavy -> "Too heavy"
            enemy.isDown -> "It is down already"
            enemy.heldBy == you -> "${called ?: "You"} ${if (called == null) "have" else "has"} it"
            enemy.heldBy != null -> "${other.name} has it"
            enemy.mood == Mood.ASLEEP -> "It is asleep"
            else -> out
        }
        return reaching(action, if (action in legal && engine.placeFor(state, action) != stand?.at) "Go hold it" else "Hold it", "Can’t bite, easy to hit", { reason }, all = "Hold it", go = "Go hold it")
    }

    private fun call(): Deed? = if (other == null || !fighting) null else FightAction.Call(you).let { action ->
        deed(action, "Call them", "To ${called ?: "you"}, not ${other.name}", blocked = if (action in legal) null else if (stand?.actions == 0) NOTHING_LEFT else "All come for ${called ?: "you"}")
    }

    /** Whoever was found here, and what they have to say. */
    fun somebody(meeting: Meeting): Offer {
        val name = meeting.person.name
        fun talk(action: IndoorAction, name: String, line: String) = reaching(action, name, line)
        return offer(name, "“${meeting.line}”", talk(IndoorAction.BringAlong(you), "Take along", "You play both of you"), talk(IndoorAction.LeaveBehind(you), "Leave", "You won’t meet again"), guard = guard(IndoorAction.BringAlong(you)))
    }

    /** With a search that was broken off, the turns [left] of it. */
    fun here(head: String, line: String, left: Int?): Offer {
        val search = rooms.getValue(raid.room).search
        fun search(care: SearchCare, name: String, line: String) = deed(
            IndoorAction.Search(you, care), name, line,
            blocked = if (IndoorAction.Search(you, care) in legal) null else if (fighting) "It takes a whole turn" else "Not from a doorway",
        )
        val searches = searches(rooms.getValue(raid.room), ::search)
        return offer(head, line, *searches.toTypedArray(), call(), if (search != SearchState.UNTOUCHED && !fighting) lieLow() else null)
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

    /** The button promises that nobody comes, or says what is in the way of that. */
    private fun lieLow(): Deed {
        val isAllowed = IndoorAction.LieLow in legal
        val safe = isAllowed && engine.hides(state)
        val then = if (isAllowed) engine.noiseAhead(state, IndoorAction.LieLow).to else 0
        return untilTheHour(
            IndoorAction.LieLow, "Lie low", if (safe && raid.crowd!!.people.size > 1) "Nobody finds either of them" else if (safe) "Until the hour. Nobody finds you" else "Too loud${if ((raid.crowd?.people?.size ?: 0) > 1) " for both" else ""}: $then noise by the hour",
            blocked = if (isAllowed) null else if (dead.isEmpty()) "Not from a doorway" else "One of them is up", warning = !safe,
        )
    }

    fun prize(head: String, where: String): Offer {
        val here = raid.building.prize.room == raid.room
        val lever = engine.feature(state) as? Lever
        val action = IndoorAction.OpenPrize(you)
        return offer(
            head, if (here && engine.feature(state) is Alarm) "An alarm goes off" else if (here) "Teaches something" else where,
            reaching(
                action, if (lever == null) "Open it" else "Force it", if (lever == null) "All of it to take" else "Or pull the lever",
                { if (!here && !isSeen(raid.building.prize.room)) "Not in this room" else if (fighting && here) "It takes a whole turn" else if (here) "Not from a doorway" else whyNot(it) },
            ),
            guard = guard(action),
        )
    }

    val canUseFeature = IndoorAction.UseFeature(you) in legal

    fun feature(type: FeatureType): Offer {
        val held = state.survivor.inHand?.let(content.items::getValue)
        val busy = if (canUseFeature) null else if (fighting) "It takes a whole turn" else "Not from here"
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
            is SleepingWard, is Cellar -> error("There is nothing to use")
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
                if (beyond == null) atDoor(IndoorAction.Leave(you, way.id), if (you == yours) "Go home" else "Go out", if (other != null) "${other.name} is still inside" else if (you != yours) "The last one out" else if (raid.building.prize.opened) "With the prize" else "Without the prize") else through(way, beyond),
                if (way is Door && way.state != DoorState.BROKEN) atDoor(IndoorAction.Shut(you, way.id), "Shut it", "Holds ${more(rules.fight.shutDoorHolds)}") else null,
                if (way is Door) boardUp(way, "Board it up").takeIf { it.choice != null } else null,
            )
        }
        return offer(head, line, *deeds.toTypedArray(), guard = guard(deeds.firstOrNull { it?.choice != null }?.choice?.action?.let { (it as? GoalAction.GoFor)?.what }))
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
        if (blocked != null) deed(action, name, line, blocked) else reaching(action, name, line, all = name)

    private fun boardUp(way: Door, name: String): Deed {
        val recipe = content.recipes.values.first { it.makes is Product.Barricade }
        return reaching(IndoorAction.BoardUp(you, way.id), name, "Holds ${more((recipe.makes as Product.Barricade).holdsBlows)}")
    }

    /** Into the next room, one step past the door. */
    private fun through(way: Passage, beyond: RoomId): Deed {
        val steps = ground.doorsteps(way)
        // Whoever is on the way through goes on to the same side of it, wherever they are by now.
        val inside = (goal as? FightAction.Walk)?.to?.takeIf { it in steps }?.let(::listOf) ?: steps.filter { ground.roomAt(it)?.id == beyond }
        fun walk(pace: Pace, reach: Map<Place, Int>): Deed {
            val to = inside.filter { it in reach }.minWithOrNull(compareBy({ reach.getValue(it) }, { it.y }, { it.x }))
            val far = inside.filter { it in ways }.minWithOrNull(compareBy({ ways.lengthTo(it) }, { it.y }, { it.x }))
            return walkTo(to ?: far ?: inside.first(), pace, "Go through", all = "Go through the door", now = to != null)
        }
        return walk(Pace.WALK, reach).copy(sneaking = walk(Pace.SNEAK, quietReach))
    }

    /** To a place on the floor, however far it is. */
    private fun walkTo(to: Place, pace: Pace, name: String, all: String, now: Boolean): Deed {
        val walk = FightAction.Walk(you, to, pace)
        val isGoal = goal is FightAction.Walk && goal.to == to
        val line = if (pace == Pace.SNEAK) "Without a sound" else ""
        if (now) return deed(walk, if (isGoal && !fighting) "Keep going" else name, if (isGoal && !fighting) all else line, allowed = true)
        val way = GoalAction.GoFor(you, walk, pace)
        if (!engine.isLegal(state, way)) return deed(walk, name, line, blocked = whyNot(walk).let { if (it == "Does nothing to it") "Something is in the way" else it }, allowed = false)
        val turns = turns(checkNotNull(engine.turnsFor(state, way)))
        return if (isGoal) deed(way, "Keep going", "$all, ${turns.replace(" ", " more ")}", allowed = true) else deed(way, name, turns, allowed = true)
    }

    /** Whatever isn't in this room. Null when nothing can be done about it. */
    fun far(pick: Pick): Offer? = when (pick) {
        is Pick.Spot -> spot(pick.at)
        is Pick.Tall -> thing(pick)
        is Pick.Way -> raid.building.passages.firstOrNull { way -> way.id == pick.id && listOfNotNull(way.from, way.to).any { isSeen(it) } }?.let { way ->
            way(way, if (way.id == raid.building.frontDoor) "Front door" else way.look().title, beyond(way)?.let { if (isSeen(it)) content.rooms.getValue(rooms.getValue(it).type).name else UNSEEN } ?: "Street")
        }
        is Pick.Prize -> prize(prizeName, "In the ${content.rooms.getValue(rooms.getValue(raid.building.prize.room).type).name.lowercase()}").takeIf { isSeen(raid.building.prize.room) && !raid.building.prize.opened }
        is Pick.Feature -> engine.feature(state)?.takeIf { it !is SleepingWard && it !is Cellar && raid.building.feature?.room?.let(::isSeen) == true && (it !is Alarm || raid.building.prize.opened) }?.let(::feature)
        else -> null
    }

    /** A place on the floor that was tapped. */
    fun spot(at: Place): Offer? {
        if (at !in ways || at == stand?.at) return null
        fun walk(pace: Pace, reach: Map<Place, Int>) = walkTo(at, pace, "Go there", all = "Walk there", now = at in reach)
        return offer("Over there", "", walk(Pace.WALK, reach).copy(sneaking = walk(Pace.SNEAK, quietReach)), guard = guard(FightAction.Walk(you, at).takeIf { at !in reach }))
    }

    /** Something that stands in a room that has been seen. */
    fun thing(pick: Pick.Tall): Offer? {
        val room = rooms.getValue(pick.room).takeIf { it.seen } ?: return null
        val furniture = room.furniture.getOrNull(pick.index) ?: return null
        val pull = IndoorAction.PullOver(you, pick.room, pick.index)
        val pulls = if (pull in legal || engine.isLegal(state, GoalAction.GoFor(you, pull))) reaching(pull, "Pull it over", "Takes ${rules.fight.topple.damage} health") else null
        fun search(care: SearchCare, name: String, line: String) = reaching(IndoorAction.Search(you, care, pick.room, pick.index), name, line, { if (fighting) "It takes a whole turn" else whyNot(it) }, all = name)
        val searches = searches(room, ::search)
        if (pulls == null && searches.isEmpty()) return null
        return offer(content.furniture.getValue(furniture.type).name, if (pulls != null) "It falls on whoever is in front of it" else searchedWords(pick.room), *(if (fighting) listOf(pulls) + searches else searches + pulls).toTypedArray(), guard = guard((if (pulls != null) pull else null) ?: searches.firstOrNull()?.choice?.action?.let { (it as? GoalAction.GoFor)?.what }))
    }

    private fun streetLine(): String {
        val hours = state.home.hour + (state.turn - raid.startedAt) / rules.hour.turns + 1 + rules.day.road
        return if (hours > rules.day.light) "The way out, home after dark" else "The way out, home with ${rules.day.light - hours} h of light"
    }

    private fun searchedWords(room: RoomId) = when (rooms.getValue(room).search) {
        SearchState.UNTOUCHED -> "Not searched"
        SearchState.SEARCHED_FAST -> "Searched fast"
        SearchState.SEARCHED_CAREFULLY -> "Nothing more to find"
    }

    /** It can be hit from right here. */
    fun touches(id: EnemyId): Boolean = FightAction.Strike(you, id).let { it in legal && engine.placeFor(state, it) == stand?.at }

    fun dead(enemy: Dead, head: String, next: String): Offer {
        val near = engine.reaches(state, you, enemy.id)
        val out = if (stand?.actions == 0) NOTHING_LEFT else if (near) "Does nothing to it" else if (isOnYou) onYou else "There’s no way to it"
        fun blow(action: FightAction, name: String, weapon: ItemTypeId?, blocked: String): Deed {
            val blow = if (action in legal) engine.blow(state, action) else null
            val goes = blow != null && engine.placeFor(state, action) != stand?.at
            // The same odds as from close by, and how long it takes.
            if (blow == null && !near && stand?.actions != 0 && GoalAction.GoFor(you, action).let { engine.isLegal(state, it) && (action == goal || !engine.isThere(state, it)) }) {
                return reaching(action, name, "", all = name, go = if (action is FightAction.Special) name else "Go ${name.lowercase()}", weapon = weapon)
            }
            return deed(action, if (goes && action !is FightAction.Special) "Go ${name.lowercase()}" else name, blow?.words(enemy).orEmpty(), blocked = if (blow == null) blocked else null, weapon = weapon, warning = blow?.bursts(near = action !is FightAction.ThrowAt && (weapon != gun || touches(enemy.id))) == true)
        }
        val kind = rules.fight.kinds.getValue(enemy.kind)
        val strike = blow(FightAction.Strike(you, enemy.id), "Strike", weapon, out)
        val shove = blow(FightAction.Shove(you, enemy.id), "Shove", null, if (kind.isHeavy) "Too heavy" else if (enemy.isDown) "It is down already" else out)
        val special = engine.moves(state, you).firstOrNull()?.let { move -> FightAction.Special(you, move.id, enemy.id).let { blow(it, move.name, state.survivor.inHand, whyNot(move, out)) } }
        val target = (goal as? FightAction)?.takeIf { it.target == enemy.id } ?: FightAction.Strike(you, enemy.id)
        val shoot = if (gun == null) null else blow(FightAction.Shoot(you, enemy.id), "Shoot", gun, if (stand?.actions == 0) NOTHING_LEFT else if (rounds == 0) "Not loaded" else "Something is in the way")
        val isOpen = (engine.blow(state, FightAction.Strike(you, enemy.id)) as? Blow.Hit)?.opening != null
        // With a gun in hand, its own move is worth more than a strike, but for one that is easy to hit.
        val blows = if (gun == null || rounds == 0 || isOpen || enemy.isDown || kind.isHeavy) listOf(strike, shove, special, shoot) else listOf(special, shove, shoot, strike)
        return offer(head, "$next.", *blows.toTypedArray(), holdBack(enemy, kind.isHeavy, out), call()?.takeIf { it.choice != null }, guard = guard(target))
    }

    private val gun = state.survivor.inHand?.takeIf { content.items.getValue(it).ammo != null }
    private val rounds = gun?.let { held -> state.survivor.pack.filter { it.item == content.items.getValue(held).ammo }.sumOf { it.count } } ?: 0

    private fun whyNot(move: Move, out: String) = when {
        stand?.actions == 0 -> NOTHING_LEFT
        (stand?.actions ?: 0) < move.actions -> "Takes both actions"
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
        val notNow = Deed("Not now", "Keep it", Art.of(IndoorAction.Drop(you, pick.item)), 0, 0, FREE, Choice(FightAction.EndTurn), words = "Not now, keep it", aims = Pick.Here)
        val action = if (draws) pick.to?.let { FightAction.ThrowTo(you, pick.item, it) } else pick.target?.let { FightAction.ThrowAt(you, pick.item, it) }
        val target = dead.firstOrNull { it.id == pick.target }
        val line = when {
            action == null -> if (draws) "Tap where it should land" else "Tap one of them"
            draws -> "Draws whoever isn’t on ${called ?: "you"}"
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
        if (action == null) return (if (stand?.actions == 0) NOTHING_LEFT else "Nobody in reach").let { Deed("Throw", it, R.drawable.icon_throw, 0, 0, FREE, null, words = "Throw, $it") }
        val noise = engine.cost(state, action).noise
        return Deed("Throw", line, R.drawable.icon_throw, 0, noise, FREE, Choice(action), noiseAfter = engine.noiseAhead(state, action).to, words = "Throw, $line, $noise noise", aims = Pick.Throw(item, target))
    }

    /** What happens to it when this works. */
    private fun Blow.words(enemy: Dead): String = when (this) {
        is Blow.Hit -> when {
            healthLeft == 0 && bursts > 0 -> "Kills it, bursts for $bursts"
            healthLeft == 0 -> "Kills it"
            damage == 0 -> "Its armor stops that"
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
            type.use != null -> quick(IndoorAction.Use(you, item), "Use", givesBack(type.use!!.health, type.use!!.energy), "Not needed now")
            type.attack != null -> deed(IndoorAction.Hold(you, item), "Hold", "Takes it in hand", blocked = if (item == state.survivor.inHand) "In hand already" else if (stand?.actions == 0) NOTHING_LEFT else null)
            type.armor != null && item in state.survivor.worn -> quick(IndoorAction.TakeOff(you, item), "Take off", "Quieter without it", "Not now")
            ItemTag.CLOTHING in type.tags -> quick(IndoorAction.Wear(you, item), "Wear", "Helps while worn", if (item in state.survivor.worn) "Worn already" else "Not now")
            else -> null
        }
        val drop = quick(IndoorAction.Drop(you, item), "Drop", "Free and silent", "Not from a doorway")
        if (type.throws != null && (fighting || use == null)) return Offer(head, purpose, use ?: aim(item), if (use == null) drop else aim(item))
        // An empty place on the left keeps the right one where it always is.
        return Offer(head, purpose, use, drop, if (type.throws != null) listOf(aim(item)) else emptyList())
    }

    fun lying(item: ItemTypeId, head: String, purpose: String): Offer =
        Offer(head, purpose, deed(IndoorAction.PickUp(you, item), "Take", "Into the pack", blocked = if (IndoorAction.PickUp(you, item) in legal) null else if (fighting) "Not in a fight" else "No room for it"), null)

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
        const val NOTHING_LEFT = "No action left"
        val FREE = Price(0, 0)
    }
}

/**
 * What is chosen when a turn starts: in a fight whoever bites or is nearest, else the prize if it is here, else this room if it isn't
 * searched, else the only way on. One that was chosen before stays so while it is still within reach.
 */
internal fun RaidView.startPick(before: Pick?): Pick {
    // Whoever is on their way goes on with that, unless somebody says otherwise.
    if (goal != null) return goal
    val dead = subjects.filter { it.foe != null }
    if (fighting && dead.isNotEmpty()) {
        val near = dead.filter { it.foe!!.near }
        val was = dead.firstOrNull { it.pick == before }
        if (was != null && (near.isEmpty() || was in near)) return was.pick
        return (near.ifEmpty { dead }).first().pick
    }
    if (!fighting && subjects.any { it.pick == Pick.Somebody }) return Pick.Somebody
    // Whoever chose one that hasn't noticed them wants to get to it.
    if (before is Pick.Dead && dead.any { it.pick == before }) return before
    if (prize != null && subjects.any { it.pick == Pick.Prize }) return Pick.Prize
    return Pick.Here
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
