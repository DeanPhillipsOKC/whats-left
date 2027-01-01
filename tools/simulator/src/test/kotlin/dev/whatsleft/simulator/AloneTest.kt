package dev.whatsleft.simulator

import dev.whatsleft.content.ItemType
import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.movement.isOpen
import dev.whatsleft.engine.walking.waysFrom
import dev.whatsleft.model.*
import dev.whatsleft.testing.many
import dev.whatsleft.testing.onlyWhenDeep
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

    /** The eight kinds from before W-130, and those since. Each group has the same number of fights, so a new kind only adds some, and never reshuffles the old ones. */
    private val groups = content.buildings.keys.toList().let { listOf(it.take(8), it.drop(8)) }
    private val kinds = listOf(EnemyKind.SHAMBLER, EnemyKind.SHAMBLER, EnemyKind.SHAMBLER, EnemyKind.SHAMBLER, EnemyKind.RUNNER, EnemyKind.RUNNER, EnemyKind.SLEEPER, EnemyKind.SLEEPER, EnemyKind.SCREAMER, EnemyKind.BLOATER, EnemyKind.CRAWLER, EnemyKind.RIOT_DEAD)

    /**
     * Two rooms with an open door between them. You are in one of them, and so many of the dead stand in the other. In every second fight they are after you already.
     * You have any one of the weapons, a brick and a bottle.
     */
    private fun fight(seed: Long, count: Int, buildings: List<BuildingTypeId>, weapons: List<ItemType> = this.weapons): GameState {
        val random = RandomStream(seed * 10 + count)
        while (true) {
            val state = generator.start(random.nextInt(1_000_000).toLong(), buildings[random.nextInt(buildings.size)]).state
            val raid = state.raid
            val ground = engine.ground(state)
            val doors = raid.building.passages.filter { it is Door && it.isOpen() && it.to != null && ground.doorsteps(it).none { step -> step.below } }
            val door = doors.ifEmpty { null }?.let { it[random.nextInt(it.size)] } ?: continue
            val (yours, theirs) = random.shuffled(listOf(door.from, door.to!!)).map { id -> raid.building.rooms.first { it.id == id } }
            val taken = mutableListOf<Place>()
            val near = ground.waysFrom(ground.doorsteps(door).first()).places
            fun placeIn(room: Room, isGood: (Place) -> Boolean): Place? = random.shuffled(near.filter { ground.roomAt(it)?.id == room.id }).firstOrNull { place -> taken.none { it.away(place) < CLOSEST } && isGood(place) }?.also { taken += it }
            val you = placeIn(yours) { true } ?: continue
            val hunt = seed % 2 == 0L
            val dead = List(count) { index ->
                val kind = if (index == 0) kinds[random.nextInt(kinds.size)] else COMMON[random.nextInt(COMMON.size)]
                val at = placeIn(theirs) { (hunt || !ground.canSee(it, you)) && it.away(you) > 300 } ?: return@List null
                Dead(EnemyId(index), kind, at, Facing(random.nextInt(7) - 3, if (random.nextInt(2) == 0) 1 else -1), rules.kinds.getValue(kind).health, if (hunt) Mood.HUNTING else Mood.IDLE, YOU.takeIf { hunt })
            }.filterNotNull()
            if (dead.size < count) continue
            val weapon = weapons[random.nextInt(weapons.size)]
            val pack = listOfNotNull(weapon.id to 1, weapon.ammo?.let { it to 4 }, ItemTypeId("item.brick") to 1, ItemTypeId("item.glass_bottle") to 1).map { (item, many) -> ItemStack(item, many) }
            val crowd = Crowd(mapOf(YOU to Stand(you, Facing(0, 1))), dead)
            val met = dead.filter { ground.canSee(it.at, you) }.map { it.id }.toSet()
            return state.copy(
                people = mapOf(YOU to state.survivor.copy(id = YOU, pack = pack, inHand = weapon.id, techniques = content.moves.keys.toList())),
                raid = raid.copy(room = yours.id, enemies = emptyList(), arrivals = emptyList(), nextEnemy = EnemyId(count), crowd = crowd.copy(met = met), team = listOf(YOU), building = raid.building.copy(rooms = raid.building.rooms.map { if (it.id == yours.id || it.id == theirs.id) it.copy(seen = true) else it })),
            )
        }
    }

    private data class End(val died: Boolean, val lost: Int, val used: List<String>)

    private fun play(start: GameState, seed: Long, bot: (GameState, View) -> GameAction): End {
        var state = start
        val random = RandomStreams.fromSeed(seed)
        val used = mutableListOf<String>()
        while (state.raid.status == RaidStatus.ACTIVE && state.raid.crowd!!.dead.isNotEmpty() && state.turn - start.turn < 60 && used.size < 200) {
            val action = bot(state, View(state, engine))
            used += action::class.simpleName!!
            // Only those who are here count, so nobody hears it from outside.
            state = engine.reduce(state, action, random).state.let { it.copy(raid = it.raid.copy(noise = 0, arrivals = emptyList())) }
        }
        // A fall is a lost fight too, even though it is no death any more.
        val died = state.raid.status == RaidStatus.DIED || state.raid.status == RaidStatus.FELL
        return End(died, start.survivor.health - state.survivor.health, used)
    }

    private fun View.strikes(state: GameState) = legal.filterIsInstance<FightAction.Strike>().sortedBy { strike -> state.raid.crowd!!.dead.first { it.id == strike.target }.at.away(at) }

    /** Goes for the nearest, and guards when more than one bites. */
    private fun guardAndStrike(state: GameState, now: View): GameAction =
        FightAction.Guard(YOU).takeIf { now.bites.size > 1 && it in now.legal && now.price(it).health == 0 } ?: now.strikes(state).firstOrNull() ?: search(state, now) ?: IndoorAction.Wait

    /** Nothing but what their weapon does best, for as long as there is energy for it. */
    private fun ownMove(state: GameState, now: View): GameAction =
        now.legal.firstOrNull { it is FightAction.Special && now.price(it).health == 0 } ?: now.strikes(state).firstOrNull() ?: search(state, now) ?: IndoorAction.Wait

    /** Lets them come, and strikes whoever is there. */
    private fun waitAndStrike(state: GameState, now: View): GameAction = now.strikes(state).firstOrNull { now.turns(it) == 1 } ?: IndoorAction.Wait

    /** The nearest place next to a door where nobody sees them. */
    private fun ambush(state: GameState, now: View): GameAction = now.strikes(state).firstOrNull { now.turns(it) == 1 } ?: hide(state, now) ?: IndoorAction.Wait

    private fun hide(state: GameState, now: View): GameAction? {
        fun isGood(place: Place) = state.raid.crowd!!.dead.none { now.ground.canSee(it.at, place) } && state.raid.building.passages.any { way ->
            way.to != null && now.ground.doorsteps(way).any { now.ground.roomAt(it)?.id == now.ground.roomAt(place)?.id && it != place && now.ground.canTouch(it, place) } && !now.ground.isInDoorway(place, way)
        }
        if (isGood(now.at)) return null
        return now.near.filter(::isGood).minByOrNull { it.away(now.at) }?.let { FightAction.Walk(YOU, it) }
    }

    /** Nobody is in view, so they go where somebody is. */
    private fun search(state: GameState, now: View): GameAction? {
        if (now.deadSeen.isNotEmpty() && now.isFight) return null
        val ways = now.ground.waysFrom(state.raid.crowd!!.dead.minBy { it.at.away(now.at) }.at)
        val here = ways.lengthTo(now.at) ?: return null
        return now.near.filter { (ways.lengthTo(it) ?: here) < here }.minByOrNull { ways.lengthTo(it)!! }?.let { FightAction.Walk(YOU, it) }
    }

    private val fighter = Fighter(content)

    /** The good bot of the simulator, which hides or goes looking when nobody is there to fight. */
    private fun everything(state: GameState, now: View): GameAction = fighter.choose(now)
        ?: (if (now.isFight) null else if (state.raid.crowd!!.dead.any { it.mood == Mood.HUNTING }) hide(state, now) else search(state, now)) ?: IndoorAction.Wait

    /** So many fights in each of the [groups]. */
    private fun inEach(fights: Long, play: (List<BuildingTypeId>, Long) -> End): List<End> =
        groups.flatMap { buildings -> (1L..fights).toList().parallelStream().map { seed -> play(buildings, seed) }.toList() }

    private fun table(): Map<String, Map<Int, List<End>>> {
        val bots = mapOf<String, (GameState, View) -> GameAction>("guard and strike" to ::guardAndStrike, "wait and strike" to ::waitAndStrike, "ambush" to ::ambush, "own move and strike" to ::ownMove, EVERYTHING to ::everything)
        return bots.mapValues { (_, bot) -> (2..4).associateWith { count -> inEach(MANY) { buildings, seed -> play(fight(seed, count, buildings), seed, bot) } } }
    }

    /** Done when, W-106. The table it prints is the one in the outcome. */
    @Test
    fun `no single way to fight is as good as using everything`() {
        onlyWhenDeep()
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

    /** Done when, W-118. With what most people have in their hands: a gun is worth nothing to somebody who only strikes with it. */
    @Test
    fun `one against one, everybody wins`() {
        val bots = listOf<(GameState, View) -> GameAction>(::guardAndStrike, ::waitAndStrike, ::ownMove, ::everything)
        val ends = bots.map { bot -> inEach(FIGHTS) { buildings, seed -> play(fight(seed, 1, buildings, weapons.filter { it.ammo == null }), seed, bot) } }
        println("One against one: died ${ends.map { all -> all.count { it.died } }} of ${ends.first().size}, lost ${ends.map { all -> all.map { it.lost }.average() }}")
        assertTrue(ends.all { all -> all.none { it.died } })
    }

    private companion object {
        val FIGHTS = many(deep = 500, everyday = 100)

        /** To tell two good ways to fight apart: against two of them, hardly anybody falls. */
        const val MANY = 1_000L

        /** Nobody stands closer to somebody else, in points, squared. */
        const val CLOSEST = 9
        const val EVERYTHING = "everything"

        /** No more than one of a fight is of a rare kind, as in a building of the game. */
        val COMMON = listOf(EnemyKind.SHAMBLER, EnemyKind.SHAMBLER, EnemyKind.SLEEPER, EnemyKind.RUNNER)
    }
}
