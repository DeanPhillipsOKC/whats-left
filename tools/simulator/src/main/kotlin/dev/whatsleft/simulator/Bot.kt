package dev.whatsleft.simulator

import dev.whatsleft.content.Alarm
import dev.whatsleft.content.Bell
import dev.whatsleft.content.Bench
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Crane
import dev.whatsleft.content.Gas
import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.Lever
import dev.whatsleft.content.Loft
import dev.whatsleft.content.NoiseRules
import dev.whatsleft.content.Outcome
import dev.whatsleft.content.Product
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.gear.GearAction
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.movement.isOpen
import dev.whatsleft.engine.town.TownAction
import dev.whatsleft.engine.walking.waysFrom
import dev.whatsleft.model.Dead
import dev.whatsleft.model.Door
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Mood
import dev.whatsleft.model.Order
import dev.whatsleft.model.Passage
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.SearchCare
import dev.whatsleft.model.SearchState

/** What a bot does about a sleeper in a room it wants to search. Searching wakes it. */
enum class Sleepers { LEAVE_ALONE, ATTACK, IGNORE }

/** What a bot goes into a building for. All of them open the prize when they are in the room with it. */
enum class Goal {
    /** Every room worth searching. */
    EVERYTHING,

    /** The first two rooms, whatever they are. */
    TWO_ROOMS,

    /** The shortest way to the prize, and out again. */
    PRIZE,
}

/** What a bot does in a fight. */
enum class Fights {
    /** Everything there is, see [Fighter]. */
    WITH_EVERYTHING,

    /** Strikes, and guards against the last bite. */
    STRIKE_AND_GUARD,

    /** Shoots and strikes until nobody is left. */
    STRIKE,
}

/** How a bot plays. These describe players, not the game, so they are here and not in the content. */
enum class Style(
    val search: SearchCare,
    val sleepers: Sleepers,
    val forcesDoors: Boolean,
    val breaksWindowsToLeave: Boolean,
    val fights: Fights,
    /** Goes where it is worst, and on to the next building, when its health is above this share of the maximum. */
    val takesRisksAbovePercent: Int,
    /** Heads out once health is at or below this share of the maximum, or at one hit less than it came in with. */
    val leavesAtHealthPercent: Int,
    /** Heads out when this many of the dead are awake in the room. */
    val leavesAtAwake: Int,
    /** Heads out once noise reaches this, or never for null. Tied to the thresholds, so it follows any tuning. */
    val leavesAtNoise: (NoiseRules) -> Int?,
    val goal: Goal = Goal.EVERYTHING,
) {
    /** Quiet and thorough, and gone at the first sign of trouble. */
    CAREFUL(
        SearchCare.CAREFUL, Sleepers.LEAVE_ALONE,
        forcesDoors = false, breaksWindowsToLeave = false, Fights.WITH_EVERYTHING,
        takesRisksAbovePercent = 100, leavesAtHealthPercent = 60, leavesAtAwake = 2, leavesAtNoise = { it.draws.at / 2 },
    ),

    /** Wants everything in the building. Fights sensibly for it, and stays until a group is on its way. */
    GREEDY(
        SearchCare.CAREFUL, Sleepers.ATTACK,
        forcesDoors = true, breaksWindowsToLeave = false, Fights.WITH_EVERYTHING,
        takesRisksAbovePercent = 60, leavesAtHealthPercent = 40, leavesAtAwake = 3, leavesAtNoise = { it.draws.at * 9 / 10 },
    ),

    /** Fights whatever it meets, as somebody new to the game does. It searches everything, and no noise ever sends it home. */
    FIGHTER(
        SearchCare.CAREFUL, Sleepers.ATTACK,
        forcesDoors = true, breaksWindowsToLeave = false, Fights.STRIKE_AND_GUARD,
        takesRisksAbovePercent = 100, leavesAtHealthPercent = 30, leavesAtAwake = 4, leavesAtNoise = { null },
    ),

    /** Fast and loud. Only leaves when it is nearly dead, full, or out of rooms. */
    RECKLESS(
        SearchCare.FAST, Sleepers.IGNORE,
        forcesDoors = true, breaksWindowsToLeave = true, Fights.STRIKE,
        takesRisksAbovePercent = 0, leavesAtHealthPercent = 20, leavesAtAwake = Int.MAX_VALUE, leavesAtNoise = { null },
    ),

    /** Out again after two rooms. */
    QUICK(
        SearchCare.CAREFUL, Sleepers.ATTACK,
        forcesDoors = true, breaksWindowsToLeave = false, Fights.WITH_EVERYTHING,
        takesRisksAbovePercent = 100, leavesAtHealthPercent = 40, leavesAtAwake = 3, leavesAtNoise = { it.draws.at * 7 / 10 }, goal = Goal.TWO_ROOMS,
    ),

    /** The same as [QUICK] in every other way, so that the two can be compared. */
    PRIZE(
        SearchCare.CAREFUL, Sleepers.ATTACK,
        forcesDoors = true, breaksWindowsToLeave = false, Fights.WITH_EVERYTHING,
        takesRisksAbovePercent = 100, leavesAtHealthPercent = 40, leavesAtAwake = 3, leavesAtNoise = { it.draws.at * 7 / 10 }, goal = Goal.PRIZE,
    ),
    ;

    val title: String get() = name.lowercase().replaceFirstChar(Char::uppercase)
}

/** Chooses the next action. It must be one of [View.legal], which is never empty when this is called. */
fun interface Player {
    fun choose(view: View): GameAction
}

/** Plays one run in one style, or fights in another way than that. It never rolls dice, so a run can be repeated from its seed. */
class Bot(private val style: Style, private val content: GameContent, private val usesFeatures: Boolean = true, private val goesOut: Boolean = true, private val takesAlong: Boolean = true, private val fights: Fights = style.fights, private val order: Order = Order.PROTECT, private val wasSomebody: Boolean = true) : Player {
    private val fighter = Fighter(content)
    private val guards = fights != Fights.STRIKE

    /** Stays true until the next building, so noise that settles does not lure the bot back in. */
    private var leaving = false
    private val leftAlone = mutableSetOf<RoomId>()

    /** Doors that nothing here opens. */
    private val givenUp = mutableSetOf<PassageId>()

    /** Health at the door of this building, or 0 before the first look at it. */
    private var cameInWith = 0

    /** The turn in which it last shouted something. */
    private var shouted = -SHOUTS_AGAIN

    override fun choose(view: View): GameAction = decide(view).let { action -> company(view, action) ?: action }

    /** What it does for whoever is along, before the [action] that it is about to do. */
    private fun company(view: View, action: GameAction): GameAction? {
        if (view.others.isEmpty() && view.fallen.isEmpty()) {
            shouted = -SHOUTS_AGAIN
            return null
        }
        // Nobody holds still anywhere but in a fight.
        val wanted = if (order != Order.OUT && leaving || order == Order.STAY && !view.isFight) Order.PROTECT else order
        val isDeaf = view.others.none { (who, stand) -> stand.job.order != wanted && !(view.healthOf(who) <= content.rules.company.hurtAt && wanted == Order.SEARCH) }
        if (!isDeaf && (wanted != Order.SEARCH || view.turn - shouted >= SHOUTS_AGAIN)) {
            shouted = view.turn
            return IndoorAction.Shout(wanted)
        }
        if (view.isFight) return null
        view.legal.firstOrNull { it is IndoorAction.HelpUp }?.let { return it }
        if (action !is IndoorAction.Leave || !view.staysBehind(action)) return null
        return view.others.values.filter { it.at.away(view.at) > BESIDE }.firstNotNullOfOrNull { stand -> view.walkWhere { it.away(stand.at) <= BESIDE } }
    }

    private fun decide(view: View): GameAction {
        view.legal.firstOrNull { it is HomeAction.WakeUp || it is HomeAction.GoOnAs || it is HomeAction.MoveIn }?.let { return it }
        if (view.isHome || view.isOutside) {
            leaving = false
            leftAlone.clear()
            givenUp.clear()
            cameInWith = 0
            return if (view.isHome) atHome(view) else outside(view)
        }
        if (cameInWith == 0) cameInWith = view.survivor.health
        val sleeping = view.deadSeen.filter { it.mood == Mood.ASLEEP || it.mood == Mood.IDLE }
        if (style.sleepers == Sleepers.LEAVE_ALONE) leftAlone += sleeping.mapNotNull { view.ground.roomAt(it.at)?.id }
        if (view.isFight) {
            leaving = leaving || wantsOut(view)
            return fight(view) ?: IndoorAction.Wait
        }
        view.legal.firstOrNull { if (takesAlong) it is IndoorAction.BringAlong else it is IndoorAction.LeaveBehind }?.let { return it }
        val here = view.here ?: return view.walkTo(view.raidRoom) ?: getThrough(view)
        makeRoom(view)?.let { return it }
        if (!leaving) lieLow(view)?.let { return it }
        leaving = leaving || wantsOut(view)
        if (!leaving) {
            if (style.sleepers == Sleepers.ATTACK) sleeping.firstOrNull { view.ground.roomAt(it.at)?.id == here }?.let { attack(view, it) }?.let { return it }
            useFeature(view)?.let { return it }
            equip(view)?.let { return it }
            useItem(view)?.let { return it }
            view.legal.firstOrNull { it is IndoorAction.TakePack }?.let { return it }
            view.legal.firstOrNull { it is IndoorAction.OpenPrize }?.let { return it }
            if (style.goal == Goal.PRIZE) headForPrize(view, here)?.let { return it }
            explore(view, here)?.let { return it }
            leaving = true
        }
        if (view.feature is Alarm) view.legal.firstOrNull { it is IndoorAction.UseFeature }?.let { return it }
        return leave(view, here)
    }

    /** Learns and eats, leaves at home what is of no use outside, and goes out again while there is time and health for it. */
    private fun atHome(view: View): GameAction {
        // All bots learn whatever comes first, which mixes everything over many runs.
        // Everybody was something before. Which one belongs to the home, so that a run can be repeated.
        view.legal.filterIsInstance<HomeAction.Settle>().let { all -> if (all.isNotEmpty() && wasSomebody) return all[view.homeNumber.mod(all.size)] }
        view.legal.firstOrNull { it is HomeAction.Learn }?.let { return it }
        equip(view)?.let { return it }
        useItem(view)?.let { return it }
        view.survivor.pack.firstOrNull { stays(view, it.item) }?.let { return GearAction.PutAway(it.item) }
        if (!hasFood(view)) view.legal.firstOrNull { it is GearAction.TakeAlong && isFood(it.item) }?.let { return it }
        val fit = view.survivor.health * 100 > style.leavesAtHealthPercent * view.limits.health
        if (view.places.isEmpty() || view.lightLeft < SHORTEST_TRIP || !fit || !goesOut) return chore(view) ?: HomeAction.Sleep
        // Whoever knows where a pack lies goes for that first.
        view.left.firstOrNull()?.let { return it }
        return choose(view, view.places.keys.filter { view.hoursLeftAfter(it) >= 0 }) ?: chore(view) ?: HomeAction.Sleep
    }

    /** The worst of these places for the brave, and the easiest for everybody else. Of those that are as bad, another one each day. */
    private fun choose(view: View, places: List<TownAction.GoOut>): TownAction.GoOut? {
        val brave = view.survivor.health * 100 > style.takesRisksAbovePercent * view.limits.health
        val danger = places.map(view.places::getValue).let { if (brave) it.maxOrNull() else it.minOrNull() } ?: return null
        return places.filter { view.places[it] == danger }.let { same -> same[(view.homeNumber + view.day * ANOTHER).mod(same.size)] }
    }

    /**
     * On to the next building while there is time and health for it, if that is how it plays. Never back into the one it just came out of: with a
     * pack left in there it stays open, and a bot with no room for that pack would go in and out forever.
     */
    private fun outside(view: View): GameAction {
        val fit = view.survivor.health * 100 > style.takesRisksAbovePercent * view.limits.health
        return if (fit && goesOut) choose(view, view.places.keys.filter { it.to != view.outOf && view.hoursLeftAfter(it) >= SPARE }) ?: TownAction.GoHome else TownAction.GoHome
    }

    /** Whatever the light is still good for, always the quiet way. The fence comes first. */
    private fun chore(view: View): GameAction? {
        val quiet = view.legal.filterIsInstance<HomeAction.Work>().map { it to content.jobs.getValue(it.job) }.filter { (_, job) -> job.noise == 0 }
        return USEFUL.firstNotNullOfOrNull { kind -> quiet.firstOrNull { (_, job) -> kind.isInstance(job.result) } }?.first
    }

    /** One of everything that helps in a building comes along, and the rest is safe at home. */
    private fun stays(view: View, item: ItemTypeId): Boolean {
        val held = view.survivor
        if (item == held.inHand || item in held.worn) return view.has(item, 2)
        val type = content.items.getValue(item)
        return !content.worksInARaid(item) || type.attack != null && type.ammo == null || type.armor != null || view.has(item, 2) && (isFood(item) || type.use != null)
    }

    /** Lies low once it has become loud, or somebody is on the way, until it is quiet again. */
    private fun lieLow(view: View): GameAction? = IndoorAction.LieLow.takeIf { guards && (view.noise >= content.rules.noise.draws.at / 3 || view.isDrawn) && it in view.legal }

    private fun wantsOut(view: View): Boolean {
        val tooLoud = style.leavesAtNoise(content.rules.noise)?.let { view.noise >= it } ?: false
        return tooLoud || isDone(view) || view.deadSeen.count { it.mood == Mood.HUNTING } >= style.leavesAtAwake || isSpent(view)
    }

    private fun isDone(view: View) = when (style.goal) {
        Goal.EVERYTHING -> false
        Goal.TWO_ROOMS -> hasEnough(view)
        Goal.PRIZE -> view.hasPrize
    }

    /** Searches what is on the way, and then takes the door nearest to where the prize is said to be. */
    private fun headForPrize(view: View, here: RoomId): GameAction? {
        if (worthSearching(view, here)) return null
        view.prizeRoom?.let { view.walkTo(it) }?.let { return it }
        val ways = view.passages.filter { it.to != null && it.id !in givenUp && !view.goesDown(it) }.mapNotNull { way ->
            val (near, far) = listOf(way.from, way.to!!).let { if (it[0] in view.distances) it[0] to it[1] else it[1] to it[0] }
            if (near !in view.distances || (view.isSeen(far) && far != view.prizeRoom)) null else Triple(way, near, far)
        }.sortedWith(compareBy({ view.awayFromPrize(it.first) + view.distances.getValue(it.second) }, { it.first.id.value }))
        return ways.firstNotNullOfOrNull { (way, near, far) -> if (way.isOpen()) view.walkTo(far) else openFrom(view, here, way, near) }
    }

    /**
     * Too hurt to look further, or with no room to carry more once there is enough. One who came in hurt still has to look for food, and
     * turning around at the door would only mean starving later, so then it takes a wound to send them out.
     */
    private fun isSpent(view: View): Boolean {
        val health = view.survivor.health
        return (health * 100 <= style.leavesAtHealthPercent * view.limits.health && health < cameInWith) || (hasEnough(view) && isFull(view))
    }

    private fun hasEnough(view: View) = view.hasPrize || view.roomsSearched >= ENOUGH_ROOMS

    private fun isFull(view: View): Boolean = view.survivor.pack.sumOf {
        it.count * if (content.items.getValue(it.item).heavy) content.rules.pack.heavyItemSlots else 1
    } >= view.limits.packSlots

    private fun View.has(item: ItemTypeId, count: Int) = survivor.pack.any { it.item == item && it.count >= count }

    private fun isFood(item: ItemTypeId) = ItemTag.FOOD in content.items.getValue(item).tags

    private fun hasFood(view: View): Boolean = view.survivor.pack.any { isFood(it.item) }

    /** A full pack with no food in it means starving, so whatever is worth the least is left here. Nothing in use goes, but a spare one does. */
    private fun makeRoom(view: View): GameAction? {
        if (!isFull(view) || hasFood(view)) return null
        return view.legal.filterIsInstance<IndoorAction.Drop>().filter { (it.item != view.survivor.inHand && it.item !in view.survivor.worn) || view.has(it.item, 2) }
            .minWithOrNull(compareBy({ content.items.getValue(it.item).let { item -> (item.use?.health ?: 0) + if (content.worksInARaid(item.id)) 1 else 0 } }, { it.item.value }))
    }

    /** Heals, eats and drinks once nothing would go to waste, or before health has to pay. The same for every style. */
    private fun useItem(view: View): GameAction? {
        val missing = view.limits.health - view.survivor.health
        val tired = view.limits.energy - view.survivor.energy
        return view.legal.firstOrNull { action ->
            val use = action.used()?.let { content.items.getValue(it).use } ?: return@firstOrNull false
            use.health in 1..missing || use.energy in 1..tired || (use.energy > 0 && view.survivor.energy < content.rules.fight.guardEnergy)
        }
    }

    private fun GameAction.used(): ItemTypeId? = (this as? GearAction.UseItem)?.item ?: (this as? IndoorAction.Use)?.item

    private fun GameAction.worn(): ItemTypeId? = (this as? GearAction.WearItem)?.item ?: (this as? IndoorAction.Wear)?.item

    private fun GameAction.held(): ItemTypeId? = (this as? GearAction.HoldItem)?.item ?: (this as? IndoorAction.Hold)?.item

    /** What only this kind of building has, where it looks worth its noise. An alarm always is, once it rings. */
    private fun useFeature(view: View): GameAction? {
        val feature = view.feature ?: return null
        val use = view.legal.firstOrNull { it is IndoorAction.UseFeature }
        if (feature is Alarm) return use
        if (!usesFeatures) return null
        fun quietEnough(noise: Int) = style.leavesAtNoise(content.rules.noise)?.let { view.noise + noise < it } ?: true
        return when (feature) {
            is Bench -> use?.takeIf { style.goal == Goal.EVERYTHING && quietEnough(feature.use.noise) }
            // Three more of the dead are a high price, so only where forcing the lock would be too loud.
            is Lever -> use?.takeIf { !view.hasPrize && style.goal != Goal.TWO_ROOMS && !quietEnough(feature.forced.noise) }
            // Only to draw off somebody who is up already.
            is Bell -> use?.takeIf { view.deadSeen.any { dead -> dead.mood != Mood.ASLEEP } && quietEnough(feature.use.noise) }
            is Gas -> {
                if (view.deadSeen.count { view.ground.roomAt(it.at)?.id == view.featureRoom } < 2) return null
                use ?: view.legal.firstOrNull { hold -> hold.held()?.let { content.items.getValue(it).ammo }.let { ammo -> ammo != null && view.has(ammo, 1) } }
            }
            // Whoever is out there gets it, and the crash draws the others away.
            is Crane -> use?.takeIf { view.deadSeen.count { dead -> view.ground.roomAt(dead.at)?.type == feature.over } >= 1 && quietEnough(feature.crash) }
            // With the prize in the pack, and the way down is not free.
            is Loft -> use?.takeIf { view.hasPrize && view.survivor.health > feature.hurts && view.deadSeen.any { dead -> dead.mood == Mood.HUNTING } }
            else -> null
        }
    }

    /**
     * Wears everything and the best armor, makes some when there is none, and holds the weapon that does the most on average. A bot that guards strikes far more
     * than it shoots, so it takes a gun only when it has nothing else.
     */
    private fun equip(view: View): GameAction? {
        val armor = view.survivor.worn.maxOfOrNull { content.items.getValue(it).armor?.blocks ?: 0 } ?: 0
        view.legal.firstOrNull { action -> action.worn()?.let { content.items.getValue(it).armor.let { new -> new == null || new.blocks > armor } } ?: false }?.let { return it }
        if (armor == 0) {
            view.legal.firstOrNull { it is IndoorAction.Make && (content.recipes.getValue(it.recipe).makes as? Product.Item)?.let { made -> content.items.getValue(made.item).armor } != null }?.let { return it }
        }
        val best = view.survivor.pack.map { content.items.getValue(it.item) }
            .filter { item -> item.attack != null && (item.ammo == null || view.survivor.pack.any { it.item == item.ammo }) }
            .maxWithOrNull(
                compareBy({ (it.ammo == null) == guards }, { it.attack!!.run { chance * hits } }, { it.id.value }),
            )
        return best?.let { view.legal.firstOrNull { hold -> hold.held() == it.id } }
    }

    /** One choice, and what the dead do after it is known. Null when nothing is worth doing. */
    private fun fight(view: View): GameAction? {
        if (leaving) view.legal.firstOrNull { it is IndoorAction.Leave && view.turns(it) == 1 }?.let { return it }
        if (leaving && view.bites.isEmpty()) runAway(view)?.let { return it }
        if (fights == Fights.WITH_EVERYTHING) {
            fighter.choose(view)?.let { return it }
            // Nothing gets through to it.
            if (view.bites.isNotEmpty()) leaving = true
            return null
        }
        // A screamer first, and whatever bursts last.
        val targets = view.deadSeen.sortedWith(compareBy({ it.kind != EnemyKind.SCREAMER }, { it.kind == EnemyKind.BLOATER }, { it.id !in view.bites }, { it.health }, { it.id.value }))
        for (dead in targets) {
            val shot = view.shot(dead)
            if (shot != null && (!guards || dead.kind in SHOT_AT_ONCE) && !(view.feature is Gas && view.featureRoom == view.here)) return shot
        }
        val strikes = targets.mapNotNull { view.strike(it) }.filterNot { strike -> view.hit(strike).bursts >= view.survivor.health }
        // More than one at once is too much for it.
        if (guards && view.bites.size > 1) view.legal.firstOrNull { it is FightAction.Guard && view.price(it).health == 0 }?.let { return it }
        (strikes.firstOrNull { it.target in view.bites } ?: strikes.minByOrNull { view.turns(it) })?.let { return it }
        // Nothing gets through to it.
        if (view.bites.isNotEmpty()) {
            leaving = true
            view.legal.firstOrNull { it is FightAction.Shove && it.target in view.bites }?.let { return it }
        }
        return null
    }

    /** As near to the way out as they get in this turn. */
    private fun runAway(view: View): GameAction? {
        val room = view.nearestExit() ?: return null
        val door = view.exits.first { it.from == room }
        val spot = view.ground.doorsteps(door).first()
        val left = view.ground.waysFrom(spot)
        val now = left.lengthTo(view.at) ?: return null
        val best = view.near.filter { it in left }.minWithOrNull(compareBy({ left.lengthTo(it) }, { it.x }, { it.y })) ?: return null
        return if (left.lengthTo(best)!! < now) FightAction.Walk(view.you, best) else null
    }

    /** Goes to one that hasn't noticed anything, and strikes it. */
    private fun attack(view: View, dead: Dead): GameAction? = view.strike(dead)

    /** Search here, or else head for the nearest room worth it, or else open a door. Null when nothing is left. */
    private fun explore(view: View, here: RoomId): GameAction? {
        if (worthSearching(view, here)) view.legal.filterIsInstance<IndoorAction.Search>().let { all -> all.firstOrNull { it.care == style.search } ?: all.firstOrNull() }?.let { return it }
        byDistance(view, view.distances.keys.filter { it != here && worthSearching(view, it) }).firstNotNullOfOrNull { view.walkTo(it) }?.let { return it }
        val doors = view.passages.filterIsInstance<Door>().filter { !it.isOpen() && it.to != null && it.id !in givenUp }.mapNotNull { door ->
            val side = listOf(door.from, door.to!!).firstOrNull { view.isSeen(it) && it in view.distances } ?: return@mapNotNull null
            val other = if (side == door.from) door.to!! else door.from
            if (view.isSeen(other)) null else door to side
        }.sortedWith(compareBy({ view.distances.getValue(it.second) }, { it.second.value }, { it.first.id.value }))
        return doors.firstNotNullOfOrNull { (door, side) -> openFrom(view, here, door, side) }
    }

    /** Opens the [door] from the room on this [side] of it, or goes there first. What can't be opened from there is given up. */
    private fun openFrom(view: View, here: RoomId, door: Passage, side: RoomId): GameAction? {
        if (side != here) return view.walkTo(side)
        val ways = view.legal.filterIsInstance<IndoorAction.AtDoor>().filter { it.door == door.id }
        val open = ways.firstOrNull { it is IndoorAction.Open || it is IndoorAction.Unlock || it is IndoorAction.PickLock }
            // A room is not worth blood.
            ?: ways.firstOrNull { it is IndoorAction.Force && style.forcesDoors && view.price(it).health == 0 }
        if (open == null) givenUp += door.id
        return open
    }

    private fun worthSearching(view: View, room: RoomId): Boolean = room !in leftAlone && !isAvoided(view, room) && when (view.search(room)) {
        null, SearchState.UNTOUCHED -> true
        SearchState.SEARCHED_FAST -> style.search == SearchCare.CAREFUL
        SearchState.SEARCHED_CAREFULLY -> false
    }

    /** One that leaves sleepers alone does not walk in on the dead it can see from here either. */
    private fun isAvoided(view: View, room: RoomId) =
        style.sleepers == Sleepers.LEAVE_ALONE && room != view.here && view.deadSeen.any { view.ground.roomAt(it.at)?.id == room }

    /** By the nearest open exit. The way in never shuts, so there always is one, but somebody can stand in the way. */
    private fun leave(view: View, here: RoomId): GameAction {
        view.legal.firstOrNull { it is IndoorAction.Leave }?.let { return it }
        if (style.breaksWindowsToLeave) view.legal.firstOrNull { it is IndoorAction.SmashWindow && view.exits.any { exit -> exit.id == it.door } }?.let { return it }
        view.nearestExit()?.let { view.walkTo(it) }?.let { return it }
        return view.legal.firstOrNull { it is IndoorAction.Open } ?: getThrough(view)
    }

    /** Something stands in the only way. */
    private fun getThrough(view: View): GameAction =
        view.deadSeen.firstNotNullOfOrNull { attack(view, it) } ?: view.legal.firstOrNull { it is IndoorAction.TakeDownBoards } ?: IndoorAction.Wait

    private fun byDistance(view: View, rooms: List<RoomId>): List<RoomId> = rooms.sortedWith(compareBy({ view.distances.getValue(it) }, { it.value }))

    private companion object {
        /** What a day at home is good for, the most useful first. */
        val USEFUL = listOf(Outcome.Harvest::class, Outcome.Strengthen::class, Outcome.Build::class, Outcome.Study::class, Outcome.Grow::class, Outcome.Rest::class)

        /** What [Goal.TWO_ROOMS] means, and what is enough to go home with a full pack. */
        const val ENOUGH_ROOMS = 2

        /** So many hours have to be left after the next building, for what goes wrong in there. */
        const val SPARE = 1

        /** Any odd number that isn't a small one. */
        const val ANOTHER = 7_919L

        /** The road both ways and an hour or two inside. */
        const val SHORTEST_TRIP = 4

        /** What the game itself advises to shoot. */
        val SHOT_AT_ONCE = setOf(EnemyKind.RIOT_DEAD, EnemyKind.BLOATER)

        /** In percent. */
        const val SURE = 100

        /** Nobody says the same thing on every turn. */
        const val SHOUTS_AGAIN = 10

        /** Two steps, squared, in points. */
        const val BESIDE = 64
    }
}
