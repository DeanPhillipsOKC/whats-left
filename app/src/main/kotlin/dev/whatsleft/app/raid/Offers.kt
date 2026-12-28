package dev.whatsleft.app.raid

import dev.whatsleft.content.Alarm
import dev.whatsleft.content.Bell
import dev.whatsleft.content.Bench
import dev.whatsleft.content.Cellar
import dev.whatsleft.content.FeatureType
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Gas
import dev.whatsleft.content.ItemHelp
import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.Lever
import dev.whatsleft.content.Product
import dev.whatsleft.content.SleepingWard
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.Price
import dev.whatsleft.engine.inSight
import dev.whatsleft.model.Door
import dev.whatsleft.model.DoorState
import dev.whatsleft.model.Enemy
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Pace
import dev.whatsleft.model.Passage
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.RoomTypeId
import dev.whatsleft.model.SearchCare
import dev.whatsleft.model.SearchState
import dev.whatsleft.model.Window

/** What the player has chosen. The big buttons act on it. Choosing never takes a turn. */
sealed interface Pick {
    data object Here : Pick

    /** What this building is known for. */
    data object Prize : Pick

    /** What only this kind of building has. */
    data object Feature : Pick
    data class Way(val id: PassageId) : Pick
    data class Dead(val id: EnemyId) : Pick

    /** In the pack, or on the floor of this room. */
    data class Thing(val item: ItemTypeId, val onFloor: Boolean) : Pick

    /** A line in the list of what can be built. */
    data class Plan(val number: Int) : Pick
}

/** One of the two big buttons. It stays in its place when it can't be used, and then says why. */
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
    /** All of it in words, for a screen reader. */
    val words: String,
)

/** What can be done with whatever is chosen: a [head] with one [line], and at most two buttons. */
data class Offer(
    val head: String,
    val line: String,
    val left: Deed?,
    val right: Deed?,
    /** Other ways to do what the left button does, such as shooting. A small switch on it goes through them. */
    val lefts: List<Swap> = emptyList(),
    /** The same for the right button: every door to shove somebody through. */
    val rights: List<Swap> = emptyList(),
) {
    val deeds get() = (listOfNotNull(left, right) + (lefts + rights).map { it.deed }).distinct()
}

/** One of the things a button can do. The switch that leads to it shows [picture], or else the [letter] of a door, and [words] say it. */
data class Swap(val kind: Kind, val deed: Deed, val words: String, val picture: Int? = null, val letter: String? = null) {
    /** What stays chosen from turn to turn. */
    enum class Kind { STRIKE, SHOOT, SURE, DOOR }
}

/** Something to build, or boards to take down. [missing] says what it takes that isn't there. */
data class BuildPlan(val offer: Offer, val picture: Int, val missing: String?)

/** Works out what the dock offers. Only the engine knows what is allowed and what it costs. */
internal class OfferMaker(private val state: GameState, private val engine: Engine, private val content: GameContent, private val choices: List<Choice>) {
    private val raid = state.raid
    private val rules = content.rules
    private val fighting = engine.isFight(state)
    private val rooms = raid.building.rooms.associateBy { it.id }
    private val seen = raid.inSight()

    private fun deed(action: GameAction, name: String, line: String, blocked: String? = null, warning: Boolean = false, hold: Boolean = false, weapon: ItemTypeId? = null): Deed {
        val choice = choices.firstOrNull { it.action == action }.takeIf { blocked == null }
        val cost = engine.cost(state, action)
        val price = engine.price(state, action)
        val ahead = if (choice == null) null else engine.noiseAhead(state, action)
        val mark = if (action is GameAction.Leave) null else ahead?.passes?.let(::markWords)
        val odds = choice?.chance?.let { "$it%" }
        val reason = blocked ?: if (choice == null) "Would kill you".takeIf { price.health >= state.survivor.health } ?: "Not now" else null
        val shown = when {
            reason != null -> reason
            // What it does to the survivor matters more than who hears it.
            mark != null && !hold -> if (odds == null) mark else "$odds, ${mark.replaceFirstChar { it.lowercase() }}"
            else -> line
        }
        return Deed(
            name, shown, Art.of(action, weapon), cost.turns, cost.noise, price, choice,
            warning = reason == null && (mark != null || warning), hold = hold && choice != null, noiseAfter = ahead?.to,
            words = listOfNotNull(
                name, shown, line.takeIf { it != shown && reason == null }, choice?.damage?.let { "$it damage" }, choice?.effect,
                if (cost.turns == 0) "no time" else turns(cost.turns),
                if (cost.noise > 0) "${cost.noise} noise" else "silent",
                if (price.energy > 0) "${price.energy} energy" else null,
                if (price.health > 0) "costs ${price.health} health" else null,
            ).joinToString(),
        )
    }

    private fun markWords(mark: Int) = when (mark) {
        rules.noise.wakeSleepers.at -> "Wakes sleepers"
        rules.noise.drawRunner.at -> "Draws a runner"
        rules.noise.drawGroup.at -> "Draws a group"
        else -> "Draws a swarm"
    }

    fun here(head: String, line: String): Offer {
        val search = rooms.getValue(raid.room).search
        val sleepers = engine.wokenBySearch(state)
        val wakes = if (sleepers == 1) "Wakes the sleeper" else "Wakes $sleepers sleepers"
        val done = if (search == SearchState.SEARCHED_CAREFULLY) "Nothing left" else null
        return Offer(
            head, line,
            deed(
                GameAction.Search(SearchCare.CAREFUL), "Slow search", if (sleepers > 0) wakes else if (search == SearchState.UNTOUCHED) "Finds it all" else "Finds the rest",
                blocked = done, warning = sleepers > 0,
            ),
            if (search != SearchState.UNTOUCHED) lieLow() else deed(
                GameAction.Search(SearchCare.FAST), "Fast search", if (sleepers > 0) wakes else findsAbout(rules.actions.searchFast.findsPercent),
                warning = sleepers > 0,
            ),
        )
    }

    /** The button promises that nobody comes, or says what is in the way of that. */
    private fun lieLow(): Deed {
        val then = engine.noiseAhead(state, GameAction.LieLow).to
        val safe = engine.hides(state)
        return deed(
            GameAction.LieLow, "Lie low", if (safe) "Until the hour. Nobody finds you" else "Too loud: $then noise by the hour",
            blocked = if (allowed(GameAction.LieLow)) null else "One of them is up", warning = !safe,
        )
    }

    fun prize(head: String, where: String): Offer {
        val here = raid.building.prize.room == raid.room
        val sleepers = if (here) engine.wokenBySearch(state) else 0
        val lever = engine.feature(state) as? Lever
        val line = if (sleepers == 0) (if (lever == null) "All of it is yours" else "Or pull the lever") else if (sleepers == 1) "Wakes the sleeper" else "Wakes $sleepers sleepers"
        return Offer(
            head, if (here && engine.feature(state) is Alarm) "An alarm goes off" else if (here) "Teaches you something" else where,
            deed(GameAction.OpenPrize, if (lever == null) "Open it" else "Force it", line, blocked = if (!here) "Not in this room" else if (fighting) "Not in a fight" else null, warning = sleepers > 0), null,
        )
    }

    fun feature(type: FeatureType): Offer {
        val weapon = state.survivor.inHand?.let(content.items::getValue)
        fun roomName(id: RoomTypeId) = content.rooms.getValue(id).name.lowercase()
        fun use(name: String, line: String, blocked: String? = null, weapon: ItemTypeId? = null) =
            deed(GameAction.UseFeature, name, line, blocked, weapon = weapon).let { it.copy(picture = checkNotNull(Art.of(type))) }
        return when (type) {
            is Bell -> Offer(type.name, "Wakes all of the dead", use("Ring it", "All go to the ${roomName(type.to)}"), null)
            is Lever -> Offer(type.name, "Opens the ${prizeName.lowercase()}", use("Pull it", "Opens ${type.cells} cells too"), null)
            is Alarm -> Offer(type.name, "${type.noise} more noise every turn", use("Smash it", "Stops it for good"), null)
            is Bench -> Offer(
                type.name, "For one weapon",
                use(
                    "Work on it", "${weapon?.name ?: ""} hits ${type.moreDamage} harder",
                    blocked = when {
                        weapon == null || ItemTag.MELEE !in weapon.tags -> "Hold a blade or a club"
                        weapon.id in state.survivor.honed -> "Can’t get any better"
                        else -> null
                    },
                ),
                null,
            )
            is Gas -> Offer(type.name, "Fills the ${roomName(type.room)}", use("Shoot in", "Burns all in there", blocked = if (allowed(GameAction.UseFeature)) null else "Hold a loaded gun", weapon = weapon?.id?.takeIf { weapon.ammo != null }), null)
            is SleepingWard, is Cellar -> error("There is nothing to use")
        }
    }

    private val prizeName = content.buildings.getValue(raid.building.type).prize.name

    private fun findsAbout(percent: Int) = if (percent == 50) "Finds about half" else "Finds about $percent%"

    fun way(way: Passage, head: String): Offer {
        val beyond = if (way.from == raid.room) way.to else way.from
        val street = beyond == null
        val cellar = beyond != null && rooms.getValue(beyond).under != null
        val slip = GameAction.SlipPast(way.id)
        if (choices.any { it.action == slip }) return past(way, head)
        val open = way.isOpen
        val line = when {
            way is Door && way.boards > 0 -> "Boarded up"
            way is Door && way.state == DoorState.LOCKED -> "Locked"
            way is Door && way.state == DoorState.BRACED -> "Something heavy holds it shut"
            way is Window && !way.broken -> "A window"
            street -> streetLine()
            cellar && !rooms.getValue(beyond).seen -> "Down through the floor"
            beyond != null && !rooms.getValue(beyond).seen -> "You can’t see inside"
            else -> searchedWords(beyond)
        }
        if (way is Door && way.shut) {
            return Offer(head, "Holds ${if (way.boards == 1) "1 more hit" else "${way.boards} more hits"}", deed(GameAction.TakeDownBoards(way.id), "Open it", "Quietly"), null)
        }
        if (way is Door && way.boards > 0) {
            val blows = way.boards
            return Offer(head, "$line, holds ${if (blows == 1) "1 more hit" else "$blows more hits"}", deed(GameAction.TakeDownBoards(way.id), "Take down", "Opens it again"), null)
        }
        if (way is Door && !open) {
            val locked = way.state == DoorState.LOCKED
            val hasKey = engine.hasKey(state, way.id)
            val picks = state.survivor.pack.map { content.items.getValue(it.item) }.firstOrNull { it.help == ItemHelp.PICK_LOCK }
            return Offer(
                head, line,
                deed(GameAction.UnlockDoor(way.id), "Unlock", if (hasKey || picks == null) "Keeps your key" else "With the ${picks.name.lowercase()}", blocked = if (!locked) "It has no lock" else if (hasKey || picks != null) null else "You have no key"),
                deed(GameAction.ForceDoor(way.id), "Force it", "Breaks the door"),
            )
        }
        if (way is Window && !open) return Offer(head, line, deed(GameAction.BreakWindow(way.id), "Break it", "Makes a way out"), null)
        if (street) {
            val short = tooFew() > 0
            val worth = engine.worth(state)
            val leave = deed(
                GameAction.Leave(way.id), "Leave", if (short) "Hold: won’t count" else if (worth > 1) "Counts double" else if (raid.building.prize.opened) "With the prize" else "Without the prize",
                warning = short, hold = short,
            )
            return Offer(head, line, null, leave)
        }
        return Offer(head, line, deed(GameAction.Move(way.id, Pace.SNEAK), "Sneak", sneakLine(way, beyond)), deed(GameAction.Move(way.id, Pace.WALK), "Walk", walkLine()))
    }

    private fun tooFew() = if (engine.worth(state) > 0) 0 else rules.run.roomsToCount - raid.roomsSearched

    private fun streetLine(): String = tooFew().let { if (it == 0) "The way out" else "$it more ${if (it == 1) "room" else "rooms"} to count" }

    fun sleep(): Deed = deed(
        GameAction.Sleep, "Sleep", "+${engine.sleepHealth(state)} health",
        blocked = if (allowed(GameAction.Sleep)) null else if (state.run.slept) "Not twice" else if (state.survivor.health == engine.limits(state).health) "Not hurt" else "Eat first",
    )

    fun road(action: GameAction.GoOn, risky: Boolean): Deed = deed(action, "Go there", if (risky) "Counts double" else "")

    private fun searchedWords(room: RoomId) = when (rooms.getValue(room).search) {
        SearchState.UNTOUCHED -> "Not searched"
        SearchState.SEARCHED_FAST -> "Searched fast"
        SearchState.SEARCHED_CAREFULLY -> "Nothing more to find"
    }

    /** Odds only for a room already seen. For any other they would give away that somebody is there. */
    private fun sneakLine(way: Passage, beyond: RoomId): String {
        if (beyond !in seen) return "Can surprise"
        return engine.ambushChance(state, GameAction.Move(way.id, Pace.SNEAK))?.let { "$it% to surprise" } ?: "Quieter"
    }

    private fun walkLine(): String {
        val awake = raid.enemies.filter { it.awake && it.room in seen }
        if (awake.isEmpty()) return "Quicker"
        val them = if (awake.size == 1) "it" else "them"
        return if (awake.all { engine.walkingOutruns(it.kind) }) "Outruns $them" else "Won’t outrun $them"
    }

    private fun past(way: Passage, head: String): Offer {
        val here = raid.enemies.count { it.room == raid.room && it.awake && !it.staggered }
        val sprint = GameAction.SprintPast(way.id)
        val chance = choices.first { it.action == GameAction.SlipPast(way.id) }.chance
        return Offer(
            head, if (here == 0) "The swarm is outside" else "$here ${if (here == 1) "is" else "are"} in the way",
            deed(GameAction.SlipPast(way.id), "Slip past", "$chance% to get by"),
            deed(sprint, "Sprint past", "Always works"),
        )
    }

    fun dead(enemy: Enemy, head: String, next: String): Offer {
        val near = enemy.room == raid.room
        val far = if (near) null else "Out of reach"
        fun hits(action: GameAction): String = choices.firstOrNull { it.action == action }?.let { "${it.chance}%, ${it.damage} damage" }.orEmpty()
        val strike = GameAction.Strike(enemy.id)
        val shoot = GameAction.Shoot(enemy.id)
        val speed = if (!enemy.awake) null else if (enemy.kind == EnemyKind.SCREAMER) "+${rules.enemies.screamer.screams} noise a turn" else if (engine.walkingOutruns(enemy.kind)) "slow" else "fast"
        val hit = deed(strike, "Strike", if (enemy.kind == EnemyKind.BLOATER && near) "${choices.first { it.action == strike }.chance}%, bursts on you" else hits(strike), blocked = far, weapon = engine.strikesWith(state))
        val shot = when {
            choices.none { it.action == shoot } -> null
            engine.feature(state) is Gas && raid.building.feature?.room == raid.room -> deed(shoot, "Shoot", "Hold: burns you too", warning = true, hold = true, weapon = state.survivor.inHand)
            else -> deed(shoot, "Shoot", hits(shoot), weapon = state.survivor.inHand)
        }
        val sure = GameAction.Strike(enemy.id, sure = true)
        val certain = if (near) deed(sure, "Sure strike", engine.damage(state, sure)!!.max.let { if (it >= enemy.health) "Kills it" else "Always hits for $it" }, weapon = engine.strikesWith(state)) else null
        val shoves = doors(enemy)
        return Offer(
            head, listOfNotNull(next, speed).joinToString(" · "), hit,
            shoves.firstOrNull()?.deed ?: deed(
                GameAction.Shove(enemy.id), "Shove", "${rules.combat.shove.chance}%, stops it",
                blocked = far ?: if (!enemy.awake) "It’s asleep" else if (enemy.staggered) "It’s off balance" else null,
            ),
            lefts = if (certain == null) emptyList() else listOfNotNull(
                Swap(Swap.Kind.STRIKE, hit, "Strike instead", hit.picture),
                shot?.let { Swap(Swap.Kind.SHOOT, it, "Shoot instead", it.picture) },
                Swap(Swap.Kind.SURE, certain, "Sure strike instead"),
            ),
            rights = shoves,
        )
    }

    /** Every door this one can be shoved through. Those to rooms with nothing left in them come first. */
    private fun doors(enemy: Enemy): List<Swap> {
        val letters = wayLetters(raid)
        val ways = choices.mapNotNull { (it.action as? GameAction.Shove)?.takeIf { shove -> shove.enemy == enemy.id }?.through }
        return ways.sortedBy { letters.getValue(it) }.sortedBy { id ->
            val way = raid.building.passages.first { it.id == id }
            rooms.getValue(checkNotNull(if (way.from == raid.room) way.to else way.from)).search == SearchState.UNTOUCHED
        }.map { id ->
            val letter = letters.getValue(id)
            Swap(Swap.Kind.DOOR, deed(GameAction.Shove(enemy.id, id), "Shove", "${rules.combat.shove.chance}%, by door $letter"), "Out by door $letter instead", letter = letter)
        }
    }

    fun packed(item: ItemTypeId, head: String, purpose: String): Offer {
        val type = content.items.getValue(item)
        // Out in the street there is only time to eat and to see to wounds.
        if (raid.status != RaidStatus.ACTIVE) {
            val use = type.use?.let { deed(GameAction.UseItem(item), "Use", givesBack(it.health, it.energy), blocked = if (allowed(GameAction.UseItem(item))) null else "Not needed now") }
            return Offer(head, purpose, use, null)
        }
        val drop = deed(GameAction.DropItem(item), "Drop", "Free and silent", blocked = if (fighting) "Not in a fight" else null)
        val fight = if (fighting) "Not in a fight" else null
        val use = when {
            type.use != null -> deed(
                GameAction.UseItem(item), "Use", givesBack(type.use!!.health, type.use!!.energy), blocked = fight ?: if (allowed(GameAction.UseItem(item))) null else "Not needed now",
            )
            type.attack != null -> deed(GameAction.HoldItem(item), "Hold", "Takes it in hand", blocked = if (item == state.survivor.inHand) "In your hand" else null)
            type.armor != null && item in state.survivor.worn -> deed(GameAction.TakeOffItem(item), "Take off", "Quieter without it", blocked = fight)
            ItemTag.CLOTHING in type.tags -> deed(GameAction.WearItem(item), "Wear", "Helps while worn", blocked = fight ?: if (item in state.survivor.worn) "You wear it" else null)
            else -> null
        }
        return Offer(head, purpose, use, drop)
    }

    fun lying(item: ItemTypeId, head: String, purpose: String): Offer =
        Offer(head, purpose, deed(GameAction.TakeItem(item), "Take", "Into your pack", blocked = if (fighting) "Not in a fight" else if (allowed(GameAction.TakeItem(item))) null else "No room for it"), null)

    private fun allowed(action: GameAction) = choices.any { it.action == action }

    /** Everything the survivor knows how to build, whether or not it can be done now, and every door with boards on it. */
    fun plans(letters: Map<PassageId, String>): List<BuildPlan> {
        val fight = if (fighting) "Not in a fight" else null
        val pack = state.survivor.pack
        val made = content.recipes.values.flatMap { recipe ->
            val short = recipe.uses.filter { part -> pack.none { it.item == part.item && it.count >= part.count } }.map { shortName(it.item) } +
                (if (recipe.tools.isEmpty() || pack.any { it.item in recipe.tools }) emptyList() else listOf("a " + recipe.tools.joinToString(" or ") { shortName(it) }))
            val missing = if (short.isEmpty()) null else "Missing: ${short.joinToString()}"
            val picture = Art.of(GameAction.Craft(recipe.id, null))
            val does = when (val product = recipe.makes) {
                is Product.Barricade -> "Holds ${product.holdsBlows} hits"
                is Product.Lure -> "Loud ${turns(product.goesOffAfterTurns)} later"
                is Product.Item -> "Goes in your pack"
            }
            val doors: List<PassageId?> = if (recipe.makes is Product.Barricade) {
                choices.mapNotNull { (it.action as? GameAction.Craft)?.takeIf { made -> made.recipe == recipe.id }?.door }.ifEmpty { listOf(null) }
            } else {
                listOf(null)
            }
            doors.map { door ->
                val action = GameAction.Craft(recipe.id, door)
                val nowhere = if (recipe.makes is Product.Barricade && door == null) "No open door here" else null
                val name = recipe.name + if (recipe.makes is Product.Barricade) door?.let { " door ${letters.getValue(it)}" } ?: " a door" else ""
                val reason = fight ?: missing?.let { "Something is missing" } ?: nowhere
                BuildPlan(Offer(name, missing ?: "Uses ${content.partsOf(recipe)}", deed(action, "Build", does, blocked = reason), null), picture, missing ?: fight ?: nowhere)
            }
        }
        val boards = raid.building.passages.filter { (it.from == raid.room || it.to == raid.room) && it is Door && it.boards > 0 && !it.shut }.map { door ->
            val action = GameAction.TakeDownBoards(door.id)
            BuildPlan(Offer("Take down door ${letters.getValue(door.id)}", "The boards break", deed(action, "Take down", "Opens it again", blocked = fight), null), Art.of(action), fight)
        }
        return made + boards
    }

    private fun shortName(item: ItemTypeId) = content.items.getValue(item).name.substringAfterLast(" of ").lowercase()

    private val Passage.isOpen get() = when (this) {
        is Door -> boards == 0 && (state == DoorState.UNLOCKED || state == DoorState.BROKEN)
        is Window -> broken
    }
}

/**
 * What is chosen when a turn starts: the most urgent of the dead in a fight, else the prize if it is here, else this room if it isn't searched, else
 * the only way on. Otherwise it stays what it was, if that is still there.
 */
internal fun RaidView.startPick(before: Pick?): Pick {
    val near = subjects.filter { it.foe != null && it.foe.near && it.foe.awake }
    if (near.isNotEmpty()) {
        val soonest = near.minOf { it.foe!!.wait }
        return (near.firstOrNull { it.pick == before && it.foe!!.wait == soonest } ?: near.first { it.foe!!.wait == soonest }).pick
    }
    subjects.firstOrNull { it.pick == Pick.Feature && it.urgent }?.let { return it.pick }
    if (prize?.choices?.isNotEmpty() == true) return Pick.Prize
    if (unsearched) return Pick.Here
    ways.filter { it.leadsOn }.singleOrNull()?.let { return it.pick }
    return before?.takeIf { it !is Pick.Thing && it !is Pick.Plan && offerFor(it) != null } ?: Pick.Here
}

/** Null when it is not there any more. */
internal fun RaidView.offerFor(pick: Pick): Offer? = when (pick) {
    is Pick.Thing -> (if (pick.onFloor) floorItems else packItems).firstOrNull { it.pick == pick }?.offer
    is Pick.Plan -> plans.getOrNull(pick.number)?.offer
    is Pick.Prize -> prize?.offer
    else -> chips.firstOrNull { it.pick == pick }?.offer
}
