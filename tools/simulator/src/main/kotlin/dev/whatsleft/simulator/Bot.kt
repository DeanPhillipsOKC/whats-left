package dev.whatsleft.simulator

import dev.whatsleft.content.Alarm
import dev.whatsleft.content.Bell
import dev.whatsleft.content.Bench
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Gas
import dev.whatsleft.content.ItemHelp
import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.Lever
import dev.whatsleft.content.NoiseRules
import dev.whatsleft.content.Product
import dev.whatsleft.engine.movement.isOpen
import dev.whatsleft.model.Door
import dev.whatsleft.model.DoorState
import dev.whatsleft.model.Enemy
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.Hold
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Pace
import dev.whatsleft.model.Passage
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.SearchCare
import dev.whatsleft.model.SearchState
import dev.whatsleft.model.Way
import dev.whatsleft.model.Window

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

/** How a bot plays. These describe players, not the game, so they are here and not in the content. */
enum class Style(
    /** Used until it decides to leave. Every bot walks on the way out. */
    val pace: Pace,
    val search: SearchCare,
    val sleepers: Sleepers,
    val forcesDoors: Boolean,
    val breaksWindowsToLeave: Boolean,
    /** Saves shoves and shots for an enemy that is about to hit. Without this it shoots or strikes every turn. */
    val guards: Boolean,
    /** Picks the risky building of the three when its health is above this share of the maximum. */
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
        Pace.SNEAK, SearchCare.CAREFUL, Sleepers.LEAVE_ALONE,
        forcesDoors = false, breaksWindowsToLeave = false, guards = true,
        takesRisksAbovePercent = 100, leavesAtHealthPercent = 60, leavesAtAwake = 2, leavesAtNoise = { it.wakeSleepers.at },
    ),

    /** Wants everything in the building. Fights sensibly for it, and stays until a swarm is on its way. */
    GREEDY(
        Pace.WALK, SearchCare.CAREFUL, Sleepers.ATTACK,
        forcesDoors = true, breaksWindowsToLeave = false, guards = true,
        takesRisksAbovePercent = 60, leavesAtHealthPercent = 40, leavesAtAwake = 3, leavesAtNoise = { it.swarm.at },
    ),

    /** Fights whatever it meets, as somebody new to the game does. It searches everything, and no noise ever sends it home. */
    FIGHTER(
        Pace.WALK, SearchCare.CAREFUL, Sleepers.ATTACK,
        forcesDoors = true, breaksWindowsToLeave = false, guards = true,
        takesRisksAbovePercent = 100, leavesAtHealthPercent = 30, leavesAtAwake = 4, leavesAtNoise = { null },
    ),

    /** Fast and loud. Only leaves when it is nearly dead, full, or out of rooms. */
    RECKLESS(
        Pace.WALK, SearchCare.FAST, Sleepers.IGNORE,
        forcesDoors = true, breaksWindowsToLeave = true, guards = false,
        takesRisksAbovePercent = 0, leavesAtHealthPercent = 20, leavesAtAwake = Int.MAX_VALUE, leavesAtNoise = { null },
    ),

    /** Out again after two rooms. */
    QUICK(
        Pace.SNEAK, SearchCare.CAREFUL, Sleepers.ATTACK,
        forcesDoors = true, breaksWindowsToLeave = false, guards = true,
        takesRisksAbovePercent = 100, leavesAtHealthPercent = 40, leavesAtAwake = 3, leavesAtNoise = { it.drawGroup.at }, goal = Goal.TWO_ROOMS,
    ),

    /** The same as [QUICK] in every other way, so that the two can be compared. */
    PRIZE(
        Pace.SNEAK, SearchCare.CAREFUL, Sleepers.ATTACK,
        forcesDoors = true, breaksWindowsToLeave = false, guards = true,
        takesRisksAbovePercent = 100, leavesAtHealthPercent = 40, leavesAtAwake = 3, leavesAtNoise = { it.drawGroup.at }, goal = Goal.PRIZE,
    ),
}

/** Chooses the next action. It must be one of [View.legal], which is never empty when this is called. */
fun interface Player {
    fun choose(view: View): GameAction
}

/** Plays one run in one style. It never rolls dice, so a run can be repeated from its seed. */
class Bot(private val style: Style, private val content: GameContent, private val usesFeatures: Boolean = true, private val goesOut: Boolean = true) : Player {
    /** Stays true until the next building, so noise that settles does not lure the bot back in. */
    private var leaving = false
    private val leftAlone = mutableSetOf<RoomId>()

    /** Health at the door of this building, or null before the first look at it. */
    private var cameInWith: Int? = null

    override fun choose(view: View): GameAction {
        if (GameAction.MoveIn in view.legal) return GameAction.MoveIn
        if (view.isHome) {
            leaving = false
            leftAlone.clear()
            cameInWith = null
            return atHome(view)
        }
        cameInWith = cameInWith ?: view.survivor.health
        makeRoom(view)?.let { return it }
        val awake = view.deadHere.filter { it.awake }
        if (style.sleepers == Sleepers.LEAVE_ALONE && view.deadHere.any { !it.awake }) leftAlone += view.here
        if (!leaving) lieLow(view)?.let { return it }
        leaving = leaving || wantsOut(view, awake.size)
        if (!leaving) {
            if (awake.isNotEmpty()) return fight(view, awake)
            useFeature(view)?.let { return it }
            equip(view)?.let { return it }
            useItem(view)?.let { return it }
            GameAction.OpenPrize.takeIf { it in view.legal }?.let { return it }
            if (style.goal == Goal.PRIZE) headForPrize(view)?.let { return it }
            explore(view)?.let { return it }
            leaving = true
        }
        if (awake.isEmpty() && view.feature is Alarm && GameAction.UseFeature in view.legal) return GameAction.UseFeature
        return leave(view)
    }

    /** Learns and eats, leaves at home what is of no use outside, and goes out again while there is time and health for it. */
    private fun atHome(view: View): GameAction {
        // The dead in the yard come before everything else.
        view.legal.firstOrNull { it is GameAction.Defend }?.let { return it }
        holdFence(view)?.let { return it }
        // All bots learn whatever comes first, which mixes everything over many runs.
        view.legal.firstOrNull { it is GameAction.Learn }?.let { return it }
        equip(view)?.let { return it }
        useItem(view)?.let { return it }
        view.survivor.pack.firstOrNull { stays(view, it.item) }?.let { return GameAction.PutAway(it.item) }
        if (!hasFood(view)) view.legal.firstOrNull { it is GameAction.TakeAlong && isFood(it.item) }?.let { return it }
        val fit = view.survivor.health * 100 > style.leavesAtHealthPercent * view.limits.health
        if (view.places.isEmpty() || view.lightLeft < SHORTEST_TRIP || !fit || !goesOut) return chore(view) ?: if (GameAction.FaceHerd in view.legal) GameAction.FaceHerd else GameAction.Sleep
        val brave = view.survivor.health * 100 > style.takesRisksAbovePercent * view.limits.health
        return view.places.entries.firstOrNull { it.value == brave }?.key ?: view.places.keys.first()
    }

    /** Whatever the light is still good for, always the quiet way. The fence comes first. */
    private fun chore(view: View): GameAction? =
        listOf(GameAction.Harvest, GameAction.Fortify(Way.QUIET), GameAction.BuildBench(Way.QUIET)).firstOrNull { it in view.legal }
            ?: view.legal.firstOrNull { it is GameAction.Read }
            ?: listOf(GameAction.Tend(Way.QUIET), GameAction.Nap).firstOrNull { it in view.legal }

    /** Goes to where most of them are, or where the fence is weakest, and leaves by the back door before it is too late. */
    private fun holdFence(view: View): GameAction? {
        val herd = view.herd ?: return null
        fun can(side: FenceSide, how: Hold) = GameAction.HoldFence(side, how).takeIf { it in view.legal }
        fun threat(side: FenceSide) = herd.here.count { it.side == side } + herd.coming.count { it.side == side && it.turn == herd.turn + 1 } - view.boards.getValue(side)
        val worst = FenceSide.entries.maxBy(::threat)
        val hurts = FenceSide.entries.sumOf { side -> threat(side).coerceAtLeast(0) }
        if (view.survivor.health <= hurts) return GameAction.Flee
        val here = herd.here.count { it.side == worst }
        if (here > 1) can(worst, Hold.TANK)?.let { return it }
        if (here > 0 && view.survivor.energy > 0) can(worst, Hold.STRIKE)?.let { return it }
        if (here > 0) can(worst, Hold.LURE)?.let { return it }
        if (view.survivor.energy > 0) (can(worst, Hold.BOARDS) ?: can(worst, Hold.NAIL))?.let { return it }
        return can(worst, Hold.BREATHE)
    }

    /** One of everything that helps in a building comes along, and the rest is safe at home. */
    private fun stays(view: View, item: ItemTypeId): Boolean {
        val held = view.survivor
        if (item == held.inHand || item in held.worn) return view.has(item, 2)
        val type = content.items.getValue(item)
        return !content.worksInARaid(item) || type.attack != null && type.ammo == null || type.armor != null || view.has(item, 2) && (isFood(item) || type.use != null)
    }

    /** Lies low when one more fight would draw somebody, or somebody is about to walk in, as long as the button says that nobody will. */
    private fun lieLow(view: View): GameAction? {
        val marks = content.rules.noise.run { listOf(wakeSleepers.at, drawRunner.at, drawGroup.at, swarm.at) }
        val close = marks.any { view.noise in it - NOISE_OF_A_FIGHT..<it } || (view.deadWithTheHour > 0 && view.turnsToHour <= SOON)
        return GameAction.LieLow.takeIf { style.guards && close && it in view.legal && view.hides }
    }

    private fun wantsOut(view: View, awake: Int): Boolean {
        val tooLoud = style.leavesAtNoise(content.rules.noise)?.let { view.noise >= it } ?: false
        return tooLoud || isDone(view) || awake >= style.leavesAtAwake || isSpent(view)
    }

    private fun isDone(view: View) = when (style.goal) {
        Goal.EVERYTHING -> false
        Goal.TWO_ROOMS -> hasEnough(view)
        Goal.PRIZE -> view.hasPrize
    }

    /** Searches what is on the way, and then takes the door nearest to where the prize is said to be. */
    private fun headForPrize(view: View): GameAction? {
        if (worthSearching(view, view.here)) return null
        view.prizeRoom?.takeIf { it in view.distances }?.let { return go(view, view.firstStepTo(it), style.pace) }
        val ways = view.passages.filter { it.to != null && !view.goesDown(it) }.mapNotNull { way ->
            val (near, far) = listOf(way.from, way.to!!).let { if (it[0] in view.distances) it[0] to it[1] else it[1] to it[0] }
            if (near !in view.distances || (view.isSeen(far) && far != view.prizeRoom)) return@mapNotNull null
            val open = if (way.isOpen()) GameAction.Move(way.id, style.pace) else (way as? Door)?.let { unlock(view, it) ?: force(view, it) }
            open?.let { Triple(way, near, it) }
        }
        val (_, near, open) = ways.minWithOrNull(compareBy({ view.awayFromPrize(it.first) + view.distances.getValue(it.second) }, { it.first.id.value })) ?: return null
        return if (near == view.here) open else go(view, view.firstStepTo(near), style.pace)
    }

    /**
     * Too hurt to look further, or with no room to carry more once there is enough. One who came in hurt still has to look for food, and
     * turning around at the door would only mean starving later, so then it takes a wound to send them out.
     */
    private fun isSpent(view: View): Boolean {
        val health = view.survivor.health
        return (health * 100 <= style.leavesAtHealthPercent * view.limits.health && health < checkNotNull(cameInWith)) || (hasEnough(view) && isFull(view))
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
        return view.legal.filterIsInstance<GameAction.DropItem>().filter { (it.item != view.survivor.inHand && it.item !in view.survivor.worn) || view.has(it.item, 2) }
            .minWithOrNull(compareBy({ content.items.getValue(it.item).let { item -> (item.use?.health ?: 0) + if (content.worksInARaid(item.id)) 1 else 0 } }, { it.item.value }))
    }

    /** Heals, eats and drinks once nothing would go to waste, or before health has to pay for a shove. The same for every style. */
    private fun useItem(view: View): GameAction? {
        val rules = content.rules
        val missing = view.limits.health - view.survivor.health
        val tired = view.limits.energy - view.survivor.energy
        return view.legal.filterIsInstance<GameAction.UseItem>().firstOrNull {
            val use = checkNotNull(content.items.getValue(it.item).use)
            use.health in 1..missing || use.energy in 1..tired || (use.energy > 0 && view.survivor.energy < rules.energyCosts.shove)
        }
    }

    /** What only this kind of building has, where it looks worth its noise. An alarm always is, once it rings. */
    private fun useFeature(view: View): GameAction? {
        val use = GameAction.UseFeature
        val feature = view.feature ?: return null
        if (feature is Alarm) return use.takeIf { it in view.legal }
        if (!usesFeatures) return null
        fun quietEnough(noise: Int) = style.leavesAtNoise(content.rules.noise)?.let { view.noise + noise < it } ?: true
        return when (feature) {
            is Bench -> use.takeIf { it in view.legal && style.goal == Goal.EVERYTHING && quietEnough(feature.use.noise) }
            // Three more of the dead are a high price, so only where forcing the lock would be too loud.
            is Lever -> use.takeIf { it in view.legal && !view.hasPrize && style.goal != Goal.TWO_ROOMS && !quietEnough(feature.forced.noise) }
            // Only to draw off somebody who is up already.
            is Bell -> use.takeIf { it in view.legal && view.deadSeen.any { dead -> dead.awake } && quietEnough(feature.use.noise) }
            is Gas -> {
                if (!view.canShootIn || view.deadSeen.count { it.room == view.featureRoom } < 2) return null
                use.takeIf { it in view.legal } ?: view.legal.filterIsInstance<GameAction.HoldItem>().firstOrNull { hold ->
                    content.items.getValue(hold.item).ammo.let { ammo -> ammo != null && view.has(ammo, 1) }
                }
            }
            else -> null
        }
    }

    /**
     * Wears everything and the best armor, makes some when there is none, and holds the weapon that does the most on average. A bot that guards strikes far more
     * than it shoots, so it takes a gun only when it has nothing else.
     */
    private fun equip(view: View): GameAction? {
        val armor = view.survivor.worn.maxOfOrNull { content.items.getValue(it).armor?.blocks ?: 0 } ?: 0
        view.legal.firstOrNull { it is GameAction.WearItem && content.items.getValue(it.item).armor.let { new -> new == null || new.blocks > armor } }?.let { return it }
        if (armor == 0) {
            view.legal.firstOrNull { it is GameAction.Craft && (content.recipes.getValue(it.recipe).makes as? Product.Item)?.let { made -> content.items.getValue(made.item).armor } != null }?.let { return it }
        }
        val best = view.survivor.pack.map { content.items.getValue(it.item) }
            .filter { item -> item.attack != null && (item.ammo == null || view.survivor.pack.any { it.item == item.ammo }) }
            .maxWithOrNull(
                compareBy({ (it.ammo == null) == style.guards }, { it.attack!!.run { chance * (damage.min + damage.max) } }, { it.id.value }),
            )
        return best?.let { GameAction.HoldItem(it.id) }?.takeIf { it in view.legal }
    }

    private fun fight(view: View, awake: List<Enemy>): GameAction {
        // A screamer first, and whatever bursts last.
        val target = awake.minWith(compareBy({ content.rules.enemies.screamer.screams == 0 || it.kind != EnemyKind.SCREAMER }, { it.kind == EnemyKind.BLOATER }, { it.health }, { it.id.value }))
        val shot = GameAction.Shoot(target.id).takeIf { it in view.legal && !(view.feature is Gas && view.featureRoom == view.here) }
        val strike = GameAction.Strike(target.id)
        if (shot != null && target.kind in SHOT_AT_ONCE) return shot
        // Bare hands do next to nothing to armor, and nobody low on health bursts a bloater.
        if (view.mostDamage(strike) < 2) return leave(view)
        if (target.kind == EnemyKind.BLOATER && view.survivor.health <= content.rules.enemies.bloater.bursts) return leave(view)
        if (style.guards) {
            val threat = view.aboutToHit.firstOrNull() ?: return strike
            if (target.id == threat.id) sureKill(view, target)?.let { return it }
            view.legal.firstOrNull { it is GameAction.Shove && it.enemy == threat.id && view.price(it).health == 0 }?.let { return it }
        }
        return shot ?: strike
    }

    /** Ends it before it hits, when an ordinary strike might not and there is energy to spare. */
    private fun sureKill(view: View, target: Enemy): GameAction? = GameAction.Strike(target.id, sure = true).takeIf {
        it in view.legal && view.mostDamage(it) >= target.health && view.price(it).run { health == 0 && view.survivor.energy - energy >= content.rules.energyCosts.shove }
    }

    /** Search here, or else head for the nearest room worth it, or else open a door. Null when nothing is left. */
    private fun explore(view: View): GameAction? {
        if (worthSearching(view, view.here)) {
            val sleeper = view.deadHere.firstOrNull()
            return if (sleeper != null && style.sleepers == Sleepers.ATTACK) {
                GameAction.Strike(sleeper.id)
            } else {
                GameAction.Search(style.search)
            }
        }
        nearest(view, view.distances.keys.filter { worthSearching(view, it) })?.let {
            return go(view, view.firstStepTo(it), style.pace)
        }
        return openDoor(view, ::unlock) ?: openDoor(view, ::force)
    }

    private fun worthSearching(view: View, room: RoomId): Boolean = room !in leftAlone && !isAvoided(view, room) && when (view.search(room)) {
        null, SearchState.UNTOUCHED -> true
        SearchState.SEARCHED_FAST -> style.search == SearchCare.CAREFUL
        SearchState.SEARCHED_CAREFULLY -> false
    }

    /** One that leaves sleepers alone does not walk in on the dead it can see from here either. */
    private fun isAvoided(view: View, room: RoomId) =
        style.sleepers == Sleepers.LEAVE_ALONE && room != view.here && view.deadSeen.any { it.room == room }

    /** Goes to the nearest door to an unseen room that [open] can deal with, and opens it. */
    private fun openDoor(view: View, open: (View, Door) -> GameAction?): GameAction? {
        val doors = view.passages.filterIsInstance<Door>().filter { !it.isOpen() }.mapNotNull { door ->
            val to = door.to ?: return@mapNotNull null
            val side = if (view.isSeen(door.from)) door.from else to
            val other = if (side == door.from) to else door.from
            val action = open(view, door)
            if (view.isSeen(other) || side !in view.distances || action == null) null else side to action
        }
        val side = nearest(view, doors.map { it.first }) ?: return null
        if (side != view.here) return go(view, view.firstStepTo(side), style.pace)
        return doors.first { it.first == side }.second
    }

    private fun unlock(view: View, door: Door): GameAction? =
        GameAction.UnlockDoor(door.id).takeIf { door.state == DoorState.LOCKED && view.survivor.pack.any { it.item == door.key || content.items.getValue(it.item).help == ItemHelp.PICK_LOCK } }

    private fun force(view: View, door: Door): GameAction? = GameAction.ForceDoor(door.id).takeIf {
        // A room is not worth blood.
        style.forcesDoors && door.boards == 0 && view.price(it).health == 0
    }

    /** By the nearest open exit. The way in never shuts, so there always is one. */
    private fun leave(view: View): GameAction {
        val exits = view.passages.filter { it.to == null }
        exits.firstOrNull { it.from == view.here && it.isOpen() }?.let { return go(view, it.id, Pace.WALK) }
        if (style.breaksWindowsToLeave) {
            exits.filterIsInstance<Window>().map { GameAction.BreakWindow(it.id) }.firstOrNull { it in view.legal }
                ?.let { return it }
        }
        val room = checkNotNull(nearest(view, exits.filter(Passage::isOpen).map { it.from })) { "No way out is known" }
        return go(view, view.firstStepTo(room), Pace.WALK)
    }

    private fun nearest(view: View, rooms: List<RoomId>): RoomId? =
        rooms.filter { it in view.distances }.minWithOrNull(compareBy({ view.distances.getValue(it) }, { it.value }))

    /** Slips or sprints past when something is in the way, because then nothing else is allowed. */
    private fun go(view: View, through: PassageId, pace: Pace): GameAction =
        listOf(GameAction.Leave(through), GameAction.Move(through, pace)).firstOrNull { it in view.legal }
            ?: GameAction.SprintPast(through).takeIf { it in view.legal && view.price(it).health == 0 && view.chance(GameAction.SlipPast(through)) < RUNS_BELOW }
            ?: GameAction.SlipPast(through)

    private companion object {
        /** What [Goal.TWO_ROOMS] means, and what is enough to go home with a full pack. */
        const val ENOUGH_ROOMS = 2

        /** The road both ways and an hour or two inside. */
        const val SHORTEST_TRIP = 4

        /** About what one more strike adds. */
        const val NOISE_OF_A_FIGHT = 10

        /** When the screen turns the clock red. */
        const val SOON = 3

        /** What the game itself advises to shoot. */
        val SHOT_AT_ONCE = setOf(EnemyKind.RIOT_DEAD, EnemyKind.BLOATER)

        /** Any lower chance of slipping past is worth the energy for a sprint. */
        const val RUNS_BELOW = 65
    }
}
