package dev.whatsleft.engine.fight

import dev.whatsleft.content.Gas
import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.movement.isOpen
import dev.whatsleft.engine.raid.featureOf
import dev.whatsleft.engine.walking.Ground
import dev.whatsleft.engine.walking.squaredTo
import dev.whatsleft.engine.walking.waysFrom
import dev.whatsleft.model.*
import dev.whatsleft.worldgen.RaidGenerator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private val YOU = SurvivorId(1)

/** One person against two, three and four, in real buildings. Each bot is a way to play, so the numbers say whether any of them is all that is needed. */
class AloneTest {
    private val content = loadContent()
    private val rules = content.rules.fight
    private val generator = RaidGenerator(content)
    private val engine = Engine(content, generator)
    private val weapons = content.items.values.filter { it.attack != null }
    private val kinds = listOf(EnemyKind.SHAMBLER, EnemyKind.SHAMBLER, EnemyKind.SHAMBLER, EnemyKind.SHAMBLER, EnemyKind.RUNNER, EnemyKind.RUNNER, EnemyKind.SLEEPER, EnemyKind.SLEEPER, EnemyKind.SCREAMER, EnemyKind.BLOATER, EnemyKind.CRAWLER, EnemyKind.RIOT_DEAD)

    /**
     * Two rooms with an open door between them. You are in one of them, and so many of the dead stand in the other. In every second fight they are after you already.
     * You have any one of the weapons, a brick and a bottle.
     */
    private fun fight(seed: Long, count: Int): GameState {
        val random = RandomStream(seed * 10 + count)
        while (true) {
            val state = generator.start(random.nextInt(1_000_000).toLong(), content.buildings.keys.toList()[random.nextInt(content.buildings.size)]).state
            val raid = state.raid
            val ground = content.groundOf(raid)
            val doors = raid.building.passages.filter { it is Door && it.isOpen() && it.to != null && ground.doorsteps(it).none { step -> step.below } }
            val door = doors.ifEmpty { null }?.let { it[random.nextInt(it.size)] } ?: continue
            val (yours, theirs) = random.shuffled(listOf(door.from, door.to!!)).map { id -> raid.building.rooms.first { it.id == id } }
            val taken = mutableListOf<Place>()
            fun placeIn(room: Room, isGood: (Place) -> Boolean): Place? = random.shuffled(ground.placesIn(room)).firstOrNull { place -> taken.none { it.squaredTo(place) < Ground.CLOSEST } && isGood(place) }?.also { taken += it }
            val you = placeIn(yours) { ground.connects(it, ground.doorsteps(door).first()) } ?: continue
            val hunt = seed % 2 == 0L
            val dead = List(count) { index ->
                val kind = if (index == 0) kinds[random.nextInt(kinds.size)] else COMMON[random.nextInt(COMMON.size)]
                val at = placeIn(theirs) { ground.connects(it, you) && (hunt || !ground.canSee(it, you)) && it.squaredTo(you) > 300 } ?: return@List null
                Dead(EnemyId(index), kind, at, Facing(random.nextInt(7) - 3, if (random.nextInt(2) == 0) 1 else -1), rules.kinds.getValue(kind).health, if (hunt) Mood.HUNTING else Mood.IDLE, YOU.takeIf { hunt })
            }.filterNotNull()
            if (dead.size < count) continue
            val weapon = weapons[random.nextInt(weapons.size)]
            val pack = listOfNotNull(weapon.id to 1, weapon.ammo?.let { it to 4 }, ItemTypeId("item.brick") to 1, ItemTypeId("item.glass_bottle") to 1).map { (item, many) -> ItemStack(item, many) }
            val crowd = Crowd(mapOf(YOU to Stand(you, Facing(0, 1), rules.actions)), dead)
            val seen = with(crowd) { copy(known = this.dead.filter { ground.canSee(it.at, you) }.map { it.id }.toSet()) }
            return state.copy(
                people = mapOf(YOU to state.survivor.copy(id = YOU, pack = pack, inHand = weapon.id)),
                raid = raid.copy(room = yours.id, enemies = emptyList(), arrivals = emptyList(), nextEnemy = EnemyId(count), crowd = seen.copy(met = seen.known), team = listOf(YOU), building = raid.building.copy(rooms = raid.building.rooms.map { if (it.id == yours.id || it.id == theirs.id) it.copy(seen = true) else it })),
            )
        }
    }

    private data class End(val died: Boolean, val lost: Int, val used: List<String>)

    private fun play(start: GameState, seed: Long, bot: (Moment) -> GameAction): End {
        var state = start
        val random = RandomStreams.fromSeed(seed)
        val used = mutableListOf<String>()
        while (state.raid.status == RaidStatus.ACTIVE && state.raid.crowd!!.dead.isNotEmpty() && state.turn - start.turn < 60 && used.size < 200) {
            val action = bot(Moment(state))
            used += action::class.simpleName!!
            // Only those who are here count, so nobody hears it from outside.
            state = engine.reduce(state, action, random).state.let { it.copy(raid = it.raid.copy(noise = 0, arrivals = emptyList())) }
        }
        val died = state.raid.status == RaidStatus.DIED
        return End(died, start.survivor.health - state.survivor.health, used)
    }

    /** What a bot sees. */
    private inner class Moment(val state: GameState) {
        val crowd = state.raid.crowd!!
        val stand = crowd.people.getValue(YOU)
        val ground = content.groundOf(state.raid)
        val legal = engine.legalActions(state)
        val fights = engine.isFight(state)
        val seen = engine.deadInView(state)
        val bites = engine.deadMoves(state).filterValues { it is DeadMove.Bite && it.damage > 0 }.keys
        val end: GameAction get() = if (fights) FightAction.EndTurn else IndoorAction.Wait
        val guard = FightAction.Guard(YOU).takeIf { it in legal && engine.price(state, it).health == 0 }
        fun goes(action: GameAction) = engine.placeFor(state, action) != stand.at
        fun kills(action: FightAction): Int = when (val blow = engine.blow(state, action)) {
            is Blow.Hit -> if (blow.healthLeft == 0) 1 else 0
            is Blow.Many -> blow.done.count { it.healthLeft == 0 }
            else -> 0
        }
        val strikes = legal.filterIsInstance<FightAction.Strike>().sortedBy { strike -> crowd.dead.first { it.id == strike.target }.at.squaredTo(stand.at) }
    }

    /** Goes for the nearest, and keeps the last action for a guard. */
    private fun guardAndStrike(now: Moment): GameAction =
        now.guard?.takeIf { now.bites.isNotEmpty() && now.stand.actions == 1 } ?: now.strikes.firstOrNull() ?: search(now) ?: now.end

    /** Nothing but what their weapon does best, for as long as there is energy for it. */
    private fun ownMove(now: Moment): GameAction =
        now.legal.firstOrNull { it is FightAction.Special && engine.price(now.state, it).health == 0 } ?: now.strikes.firstOrNull() ?: search(now) ?: now.end

    /** Lets them come, and strikes whoever is there. */
    private fun waitAndStrike(now: Moment): GameAction = now.strikes.firstOrNull { !now.goes(it) } ?: now.end

    /** The nearest place next to a door where nobody sees them. */
    private fun ambush(now: Moment): GameAction {
        now.strikes.firstOrNull { !now.goes(it) }?.let { return it }
        return hide(now) ?: now.end
    }

    private fun hide(now: Moment): GameAction? {
        val crowd = now.crowd
        fun isGood(place: Place) = crowd.dead.none { now.ground.canSee(it.at, place) } && now.state.raid.building.passages.any { way ->
            way.to != null && now.ground.doorsteps(way).any { now.ground.roomAt(it)?.id == now.ground.roomAt(place)?.id && it != place && now.ground.canTouch(it, place) } && !now.ground.isInDoorway(place, way)
        }
        if (isGood(now.stand.at)) return null
        val pace = if (now.fights) Pace.WALK else Pace.SNEAK
        val ways = engine.reach(now.state, YOU, pace)
        return ways.keys.filter(::isGood).minByOrNull { it.squaredTo(now.stand.at) }?.let { FightAction.Walk(YOU, it, pace) }
    }

    /** Nobody is in view, so they go where somebody is. */
    private fun search(now: Moment): GameAction? {
        if (now.seen.isNotEmpty() && now.fights) return null
        val goal = now.crowd.dead.minBy { it.at.squaredTo(now.stand.at) }.at
        val ways = now.ground.waysFrom(goal)
        val pace = if (now.fights) Pace.WALK else Pace.SNEAK
        val here = ways.lengthTo(now.stand.at) ?: return null
        return engine.reach(now.state, YOU, pace).keys.filter { (ways.lengthTo(it) ?: here) < here }.minByOrNull { ways.lengthTo(it)!! }?.let { FightAction.Walk(YOU, it, pace) }
    }

    /** Everything there is: from behind, a shut door and whoever comes through it, something thrown, furniture, the weapon's own move, and a guard for the last moment. */
    private fun everything(now: Moment): GameAction {
        val energy = now.state.survivor.energy
        val inGas = content.featureOf(now.state.raid) is Gas
        class Option(val action: FightAction, blow: Blow) {
            val price = engine.price(now.state, action)
            val chance = blow.chance
            val kills = now.kills(action)
            val falls = when (blow) { is Blow.Push -> blow.falls.size; is Blow.Many -> blow.done.count { it.falls }; is Blow.Hit -> 0 }
            val damage = when (blow) { is Blow.Push -> 0; is Blow.Many -> blow.done.sumOf { it.damage }; is Blow.Hit -> blow.damage }
            val goes = now.goes(action)
        }
        val loses = (now.state.survivor.inHand?.let { content.items.getValue(it).move }?.let(content.moves::getValue)?.flies == true) && now.crowd.dead.size > 1
        // About two for each of them: one to kill it, and one for a guard.
        val needed = 2 * (now.crowd.dead.size - 1)
        val options = now.legal.filterIsInstance<FightAction>().mapNotNull { action -> engine.blow(now.state, action)?.let { Option(action, it) } }
            // Nobody strikes themselves dead, burns, or throws away what they still need. What may fail and costs energy has to be worth it.
            .filter { it.price.health == 0 && !(inGas && (it.action is FightAction.Shoot || it.action is FightAction.Special)) && !(loses && it.action is FightAction.Special) }
            .filter { it.price.energy == 0 || it.chance == 100 && it.kills > 0 || energy - it.price.energy >= needed || it.kills + it.falls > it.price.energy && energy - it.price.energy >= 2 }
        val last = now.stand.actions == 1
        val bitten = now.bites.isNotEmpty()
        options.filter { it.chance == 100 && it.kills > 0 && !(it.goes && bitten) }.maxWithOrNull(compareBy({ it.kills }, { -it.price.energy }, { !it.goes }))?.let { return it.action }
        // One goes down and a guard stops the next. Any more than that, and it is time to go.
        if (!last && now.bites.size > if (now.guard != null) 2 else 1) getAway(now)?.let { return it }
        now.legal.filterIsInstance<IndoorAction.PullOver>().firstOrNull { !(now.goes(it) && bitten) }?.let { return it }
        if (last && bitten) {
            // A shove costs nothing, so it saves what little is left.
            val shoves = options.filter { !it.goes && it.action is FightAction.Shove && now.bites.size == 1 && it.action.target in now.bites }
            if (energy <= 3) shoves.firstOrNull()?.let { return it.action }
            now.guard?.let { return it }
            options.filter { !it.goes }.maxWithOrNull(compareBy({ it.kills + it.falls }, { it.chance }))?.let { return it.action }
        }
        // Nothing gets through to it, so they stay out of its way.
        if (!last && bitten && options.none { !it.goes && (it.damage > 0 || it.falls > 0) }) getAway(now)?.let { return it }
        if (!last || !bitten) {
            // Several at once: the more it gets, the better. One: down it goes, and then nobody misses it.
            options.filter { !it.goes && (it.falls > 0 && !last || it.kills > 0 || it.damage > 2) }.maxWithOrNull(compareBy({ it.kills * 3 + it.falls * 2 + it.damage }, { it.chance }, { -it.price.energy }))?.let { return it.action }
        }
        if (now.fights && !bitten && now.seen.count { it.mood == Mood.HUNTING } >= 2) shut(now)?.let { return it }
        options.filter { !it.goes && it.damage > 0 }.maxWithOrNull(compareBy({ it.damage }, { it.chance }))?.let { return it.action }
        if (now.fights) return now.end
        if (now.crowd.dead.any { it.mood == Mood.HUNTING }) return hide(now) ?: now.end
        return search(now) ?: now.end
    }

    /** As far from all of them as they get, if that is far enough. */
    private fun getAway(now: Moment): GameAction? {
        val dead = now.crowd.dead.filter { !it.isDown && it.mood == Mood.HUNTING && !it.isHidden }.map { it.at }
        val to = engine.reach(now.state, YOU, Pace.WALK).keys.maxByOrNull { place -> dead.minOf { it.squaredTo(place) } } ?: return null
        return FightAction.Walk(YOU, to).takeIf { dead.minOf { it.squaredTo(to) } > 60 }
    }

    /** A door between them and everybody who comes. */
    private fun shut(now: Moment): GameAction? = now.legal.filterIsInstance<IndoorAction.Shut>().firstOrNull { shut ->
        val after = engine.reduce(now.state, shut, RandomStreams.fromSeed(1)).state
        !engine.isFight(after)
    }

    private fun table(): Map<String, Map<Int, List<End>>> {
        val bots = mapOf<String, (Moment) -> GameAction>("guard and strike" to ::guardAndStrike, "wait and strike" to ::waitAndStrike, "ambush" to ::ambush, "own move and strike" to ::ownMove, EVERYTHING to ::everything)
        return bots.mapValues { (_, bot) -> (2..4).associateWith { count -> (1L..FIGHTS).toList().parallelStream().map { seed -> play(fight(seed, count), seed, bot) }.toList() } }
    }

    /** Done when, W-106. The table it prints is the one in the outcome. */
    @Test
    fun `no single way to fight is as good as using everything`() {
        val table = table()
        fun List<End>.died() = count { it.died } * 100.0 / size
        fun List<End>.lost() = map { it.lost }.average()
        for ((name, all) in table) println("%-20s".format(name) + all.entries.joinToString("   ") { (count, ends) -> "$count: died %4.1f%% lost %.1f".format(ends.died(), ends.lost()) })
        val best = table.getValue(EVERYTHING)
        val used = best.values.flatten().flatMap { it.used }.toSet()
        assertEquals(emptySet(), setOf("Strike", "Shove", "Guard", "Special", "ThrowAt", "PullOver", "Shut", "Shoot", "Walk") - used)
        for (count in 2..4) for ((name, all) in table - EVERYTHING) {
            assertTrue(all.getValue(count).lost() > 1.5 * best.getValue(count).lost(), "$name against $count")
            assertTrue(all.getValue(count).died() > best.getValue(count).died(), "$name against $count")
        }
    }

    private companion object {
        const val FIGHTS = 500L
        const val EVERYTHING = "everything"

        /** No more than one of a fight is of a rare kind, as in a building of the game. */
        val COMMON = listOf(EnemyKind.SHAMBLER, EnemyKind.SHAMBLER, EnemyKind.SLEEPER, EnemyKind.RUNNER)
    }
}
