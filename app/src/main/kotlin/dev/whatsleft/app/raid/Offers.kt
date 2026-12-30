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

    /** Something that can be pulled over. */
    data class Tall(val room: RoomId, val index: Int) : Pick

    /** In the pack, or on the floor of this room. */
    data class Thing(val item: ItemTypeId, val onFloor: Boolean) : Pick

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
)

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

private fun offer(head: String, line: String, vararg deeds: Deed?): Offer = deeds.filterNotNull().let { Offer(head, line, it.getOrNull(0), it.getOrNull(1), it.drop(2)) }

/** Something to build, or boards to take down. [missing] says what it takes that isn't there. */
data class BuildPlan(val offer: Offer, val picture: Int, val missing: String?)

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

    /** Whoever is inside too, and isn't played now. */
    private val other: Survivor? = raid.crowd?.people?.keys?.firstOrNull { it != you }?.let(state.people::getValue)

    /** Everywhere that can be walked to. Only asked for when a door is open. */
    private val reach by lazy { engine.reach(state, you, Pace.WALK) }
    private val quietReach by lazy { engine.reach(state, you, Pace.SNEAK) }
    private val ground by lazy { engine.ground(state) }

    private fun deed(
        action: GameAction, name: String, line: String, blocked: String? = null, warning: Boolean = false, hold: Boolean = false, weapon: ItemTypeId? = null, allowed: Boolean = action in legal, price: Price? = null,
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
        // What a blow does matters more, and its noise is red already.
        val saysMark = mark != null && choice.chance == null && action !is FightAction.ThrowTo && (action !is FightAction || engine.blow(state, action) == null)
        // In a fight there can be a walk before it, and nothing of the turn is left after that.
        val both = fighting && action !is FightAction.Walk && action !is FightAction.EndTurn && stand?.actions == rules.fight.actions && (isLong(action) || engine.placeFor(state, action).let { it != null && it != stand.at })
        val shown = listOfNotNull(choice.chance?.let { "$it%." }, line.ifEmpty { null }, "${rules.fight.actions} actions".takeIf { both }).fold("") { all, part -> if (all.isEmpty()) part else if (all.endsWith("%.")) "$all $part" else "$all, ${part.replaceFirstChar { it.lowercase() }}" }
        return Deed(
            name, if (saysMark && !warning && !hold) mark else shown, Art.of(action, weapon), cost.turns, cost.noise, paid, choice,
            warning = warning || saysMark, hold = hold, noiseAfter = ahead.to, isLoud = mark != null,
            words = listOfNotNull(
                name, shown.ifEmpty { null }, mark,
                if (cost.turns == 0) null else turns(cost.turns),
                if (cost.noise > 0) "${cost.noise} noise" else "silent",
                if (paid.energy > 0) "${paid.energy} energy" else null,
                if (paid.health > 0) "costs ${paid.health} health" else null,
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
        val whose = if (price.health >= state.survivor.health) "your" else other?.takeIf { priceOfTheHour(it).health >= it.health }?.let { "${it.name}’s" }
        val kills = whose != null
        return deed(action, name, if (kills) "The hour takes $whose last health" else line, blocked, warning = warning || kills, hold = kills, price = price)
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
            risk >= state.survivor.health -> "The bites kill you"
            kills -> "The bites kill ${other!!.name}"
            risk > 0 -> "You lose $risk" + if (theirs > 0) ", ${other!!.name} $theirs" else ""
            theirs > 0 -> "${other!!.name} loses $theirs"
            left > 0 -> actions(left)
            more > 0 -> "${other!!.name}: ${actions(more)}"
            else -> "Nobody gets bitten"
        }
        return deed(FightAction.EndTurn, "End turn", line, warning = risk + theirs > 0, hold = kills, price = if (last) priceOfTheHour() else null)
    }

    private fun guard() = if (!fighting) null else deed(
        FightAction.Guard(you), "Guard", "Stops the next bite",
        blocked = if (FightAction.Guard(you) in legal) null else if (stand?.guards == true) "You are on guard" else if (stand?.actions == 0) NOTHING_LEFT else "You are too tired",
    )

    /** What only two can do. It takes the place of guarding, which can still be done with this room chosen. */
    private fun holdOrGuard(enemy: Dead, isHeavy: Boolean, out: String): Deed? {
        if (other == null || !fighting) return guard()
        val action = FightAction.Hold(you, enemy.id)
        val reason = when {
            isHeavy -> "Too heavy"
            enemy.isDown -> "It is down already"
            enemy.heldBy == you -> "You have it"
            enemy.heldBy != null -> "${other.name} has it"
            enemy.mood == Mood.ASLEEP -> "It is asleep"
            else -> out
        }
        return deed(action, if (action in legal && engine.placeFor(state, action) != stand?.at) "Go hold it" else "Hold it", "Can’t bite, easy to hit", blocked = if (action in legal) null else reason)
    }

    private fun call(): Deed? = if (other == null || !fighting) null else FightAction.Call(you).let { action ->
        deed(action, "Call them", "They come for you, not ${other.name}", blocked = if (action in legal) null else if (stand?.actions == 0) NOTHING_LEFT else "All are after you")
    }

    /** Whoever was found here, and what they have to say. */
    fun somebody(meeting: Meeting): Offer {
        val name = meeting.person.name
        fun talk(action: IndoorAction, name: String, line: String) = deed(action, name, line, blocked = if (action in legal) null else if (stand?.actions == 0) NOTHING_LEFT else if (fighting) "Too far for this turn" else "You can’t get there")
        return offer(name, "“${meeting.line}”", talk(IndoorAction.BringAlong(you), "Take along", "You play both of you"), talk(IndoorAction.LeaveBehind(you), "Leave", "You won’t meet again"), guard())
    }

    /** With a search that was broken off, the turns [left] of it. */
    fun here(head: String, line: String, left: Int?): Offer {
        val search = rooms.getValue(raid.room).search
        fun search(care: SearchCare, name: String, line: String) = deed(
            IndoorAction.Search(you, care), name, line,
            blocked = if (IndoorAction.Search(you, care) in legal) null else if (fighting) "It takes a whole turn" else "Not from a doorway",
        )
        val more = search(SearchCare.CAREFUL, "Slow search", if (search == SearchState.UNTOUCHED) "Finds it all" else "Finds the rest")
        val searches = when {
            left != null -> listOf(search(rooms.getValue(raid.room).searching!!.care, "Finish searching", "${turns(left)} left").let { if (it.isLoud) it.copy(line = "${turns(left)} left. ${it.line}") else it })
            search == SearchState.UNTOUCHED -> listOf(more, search(SearchCare.FAST, "Fast search", findsAbout(rules.actions.searchFast.findsPercent)))
            search == SearchState.SEARCHED_FAST -> listOf(more)
            else -> emptyList()
        }
        return offer(head, line, *searches.toTypedArray(), guard(), call(), if (search != SearchState.UNTOUCHED && !fighting) lieLow() else null)
    }

    /** The button promises that nobody comes, or says what is in the way of that. */
    private fun lieLow(): Deed {
        val isAllowed = IndoorAction.LieLow in legal
        val safe = isAllowed && engine.hides(state)
        val then = if (isAllowed) engine.noiseAhead(state, IndoorAction.LieLow).to else 0
        return untilTheHour(
            IndoorAction.LieLow, "Lie low", if (safe) "Until the hour. Nobody finds you" else "Too loud: $then noise by the hour",
            blocked = if (isAllowed) null else if (dead.isEmpty()) "Not from a doorway" else "One of them is up", warning = !safe,
        )
    }

    fun prize(head: String, where: String): Offer {
        val here = raid.building.prize.room == raid.room
        val lever = engine.feature(state) as? Lever
        val action = IndoorAction.OpenPrize(you)
        return offer(
            head, if (here && engine.feature(state) is Alarm) "An alarm goes off" else if (here) "Teaches you something" else where,
            deed(
                action, if (lever == null) "Open it" else "Force it", if (lever == null) "All of it is yours" else "Or pull the lever",
                blocked = if (!here) "Not in this room" else if (action in legal) null else if (fighting) "It takes a whole turn" else "Not from a doorway",
            ),
            guard(),
        )
    }

    val canUseFeature = IndoorAction.UseFeature(you) in legal

    fun feature(type: FeatureType): Offer {
        val held = state.survivor.inHand?.let(content.items::getValue)
        fun roomName(id: RoomTypeId) = content.rooms.getValue(id).name.lowercase()
        fun use(name: String, line: String, blocked: String? = null, weapon: ItemTypeId? = null) =
            deed(IndoorAction.UseFeature(you), name, line, blocked, weapon = weapon).copy(picture = checkNotNull(Art.of(type)))
        val busy = if (canUseFeature) null else if (fighting) "It takes a whole turn" else "Not from here"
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
        val beyond = if (way.from == raid.room) way.to else way.from
        val line = when {
            way is Door && way.boards > 0 && way.shut -> "Shut, holds ${more(way.boards)}"
            way is Door && way.boards > 0 -> "Boarded up, holds ${more(way.boards)}"
            way is Door && way.state == DoorState.LOCKED -> "Locked"
            way is Door && way.state == DoorState.BRACED -> "Something heavy holds it shut"
            beyond == null -> streetLine()
            rooms.getValue(beyond).seen -> "$to. ${searchedWords(beyond)}"
            rooms.getValue(beyond).under != null -> "Down through the floor"
            else -> "You can’t see inside"
        }
        val deeds = when {
            way is Window && !way.broken -> listOf(atDoor(IndoorAction.SmashWindow(you, way.id), "Break it", "Makes a way out"))
            way is Door && way.shut -> listOf(atDoor(IndoorAction.Open(you, way.id), "Open it", ""))
            way is Door && way.boards > 0 -> listOf(boardUp(way, "Finish the boards").takeIf { way.halfBoarded && it.choice != null }, atDoor(IndoorAction.TakeDownBoards(you, way.id), "Take down", "Opens it again"))
            way is Door && (way.state == DoorState.LOCKED || way.state == DoorState.BRACED) -> {
                val unlock = IndoorAction.Unlock(you, way.id)
                val pick = IndoorAction.PickLock(you, way.id)
                listOf(
                    if (way.state == DoorState.LOCKED) atDoor(unlock, "Unlock", "Keeps your key", blocked = if (way.key != null && state.survivor.pack.none { it.item == way.key }) "You have no key" else null) else null,
                    if (pick in legal) atDoor(pick, if (way.picked > 0) "Finish the lock" else "Pick the lock", if (way.picked > 0) "${turns(engine.cost(state, pick).turns)} left" else "Without its key") else null,
                    atDoor(IndoorAction.Force(you, way.id), "Force it", "Breaks the door", blocked = if (IndoorAction.Force(you, way.id) in legal || fighting) null else "You can’t get there"),
                )
            }
            else -> listOf(
                if (beyond == null) atDoor(IndoorAction.Leave(you, way.id), if (you == yours) "Go home" else "Go out", if (other != null) "${other.name} is still inside" else if (you != yours) "The last one out" else if (raid.building.prize.opened) "With the prize" else "Without the prize") else through(way, beyond),
                if (way is Door && way.state != DoorState.BROKEN) atDoor(IndoorAction.Shut(you, way.id), "Shut it", "Holds ${more(rules.fight.shutDoorHolds)}", blocked = if (IndoorAction.Shut(you, way.id) in legal || fighting) null else "Something is in the way") else null,
                if (way is Door) boardUp(way, "Board it up").takeIf { it.choice != null } else null,
            )
        }
        return offer(head, line, *deeds.toTypedArray(), guard())
    }

    private fun more(blows: Int) = if (blows == 1) "1 hit" else "$blows hits"

    private fun atDoor(action: IndoorAction.AtDoor, name: String, line: String, blocked: String? = null): Deed =
        deed(action, name, line, blocked = blocked ?: if (action in legal) null else if (stand?.actions == 0) NOTHING_LEFT else if (fighting) "Too far for this turn" else "You can’t get there")

    private fun boardUp(way: Door, name: String): Deed {
        val recipe = content.recipes.values.first { it.makes is Product.Barricade }
        return deed(IndoorAction.BoardUp(you, way.id), name, "Holds ${more((recipe.makes as Product.Barricade).holdsBlows)}")
    }

    /** Into the next room, one step past the door. */
    private fun through(way: Passage, beyond: RoomId): Deed {
        val inside = ground.doorsteps(way).filter { ground.roomAt(it)?.id == beyond }
        fun walk(pace: Pace, reach: Map<Place, Int>): Deed {
            val to = inside.filter { it in reach }.minWithOrNull(compareBy({ reach.getValue(it) }, { it.y }, { it.x }))
            val walk = FightAction.Walk(you, to ?: inside.first(), pace)
            return deed(walk, "Go through", if (pace == Pace.SNEAK) "Without a sound" else "", blocked = if (to != null) null else if (stand?.actions == 0) NOTHING_LEFT else if (fighting) "Too far for this turn" else "Something is in the way", allowed = to != null)
        }
        return walk(Pace.WALK, reach).copy(sneaking = walk(Pace.SNEAK, quietReach))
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
        val out = if (stand?.actions == 0) NOTHING_LEFT else if (engine.reaches(state, you, enemy.id)) "Does nothing to it" else "Too far for this turn"
        fun blow(action: FightAction, name: String, weapon: ItemTypeId?, blocked: String): Deed {
            val blow = if (action in legal) engine.blow(state, action) else null
            val goes = blow != null && engine.placeFor(state, action) != stand?.at
            return deed(action, if (goes && action !is FightAction.Special) "Go ${name.lowercase()}" else name, blow?.words(enemy).orEmpty(), blocked = if (blow == null) blocked else null, weapon = weapon, warning = blow?.bursts(near = action !is FightAction.ThrowAt && (weapon != gun || touches(enemy.id))) == true)
        }
        val kind = rules.fight.kinds.getValue(enemy.kind)
        val strike = blow(FightAction.Strike(you, enemy.id), "Strike", weapon, out)
        val shove = blow(FightAction.Shove(you, enemy.id), "Shove", null, if (kind.isHeavy) "Too heavy" else if (enemy.isDown) "It is down already" else out)
        val special = engine.moves(state, you).firstOrNull()?.let { move -> FightAction.Special(you, move.id, enemy.id).let { blow(it, move.name, state.survivor.inHand, whyNot(move, out)) } }
        val last = holdOrGuard(enemy, kind.isHeavy, if (stand?.actions == 0) NOTHING_LEFT else "Too far for this turn")
        if (gun == null) return offer(head, "$next.", strike, shove, special, last)
        val shoot = blow(FightAction.Shoot(you, enemy.id), "Shoot", gun, if (stand?.actions == 0) NOTHING_LEFT else if (rounds == 0) "Not loaded" else "Something is in the way")
        // There are never more than four of them, so a gun leaves out what is worth the least against this one.
        val isOpen = (engine.blow(state, FightAction.Strike(you, enemy.id)) as? Blow.Hit)?.opening != null
        return when {
            enemy.isDown || kind.isHeavy -> offer(head, "$next.", strike, special.takeIf { rounds > 0 } ?: shove, shoot, last)
            isOpen || rounds == 0 -> offer(head, "$next.", strike, shove, shoot, last)
            else -> offer(head, "$next.", special, shove, shoot, last)
        }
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

    fun pull(pull: IndoorAction.PullOver, head: String) = offer(head, "It falls on whoever is in front of it", deed(pull, "Pull it over", "Takes ${rules.fight.topple.damage} health"), guard())

    fun packed(item: ItemTypeId, head: String, purpose: String): Offer {
        val type = content.items.getValue(item)
        fun quick(action: GameAction, name: String, line: String, not: String) = deed(action, name, line, blocked = if (action in legal) null else if (fighting) "Not in a fight" else not)
        val use = when {
            type.use != null -> quick(IndoorAction.Use(you, item), "Use", givesBack(type.use!!.health, type.use!!.energy), "Not needed now")
            type.attack != null -> deed(IndoorAction.Hold(you, item), "Hold", "Takes it in hand", blocked = if (item == state.survivor.inHand) "In your hand" else if (stand?.actions == 0) NOTHING_LEFT else null)
            type.armor != null && item in state.survivor.worn -> quick(IndoorAction.TakeOff(you, item), "Take off", "Quieter without it", "Not now")
            ItemTag.CLOTHING in type.tags -> quick(IndoorAction.Wear(you, item), "Wear", "Helps while worn", if (item in state.survivor.worn) "You wear it" else "Not now")
            else -> null
        }
        val drop = quick(IndoorAction.Drop(you, item), "Drop", "Free and silent", "Not from a doorway")
        if (type.throws != null && (fighting || use == null)) return Offer(head, purpose, use ?: aim(item), if (use == null) drop else aim(item))
        // An empty place on the left keeps the right one where it always is.
        return Offer(head, purpose, use, drop, if (type.throws != null) listOf(aim(item)) else emptyList())
    }

    fun lying(item: ItemTypeId, head: String, purpose: String): Offer =
        Offer(head, purpose, deed(IndoorAction.PickUp(you, item), "Take", "Into your pack", blocked = if (IndoorAction.PickUp(you, item) in legal) null else if (fighting) "Not in a fight" else "No room for it"), null)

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
                is Product.Item -> "Goes in your pack"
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
