package dev.whatsleft.app.raid

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.SharedEvent
import dev.whatsleft.engine.Step
import dev.whatsleft.engine.Toll
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.engine.gear.GearEvent
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.indoors.IndoorEvent
import dev.whatsleft.engine.indoors.Interruption
import dev.whatsleft.engine.order.doneBy
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.model.*
import dev.whatsleft.testing.many
import dev.whatsleft.worldgen.RaidGenerator
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The same moment at a door, with somebody else at it. */
internal fun RaidGame.changing(content: GameContent, change: (Survivor) -> Survivor): RaidGame =
    checkNotNull(door).run { RaidGame.at(copy(snapshot = snapshot.copy(state = snapshot.state.let { it.copy(people = it.people.withPerson(change(it.survivor))) })), content) }

/** What is played once for all the tests of a class. Afterwards it has to go, or the next class in the same process runs out of memory. */
internal class Kept<T>(private val play: () -> List<T>) {
    private var kept: List<T>? = null
    val all get() = kept ?: play().also { kept = it }

    fun letGo() {
        kept = null
    }
}

/** Runs that nobody planned, and fights that were set up. */
abstract class RaidRuns {
    protected val content = loadContent()
    protected val engine = Engine(content, RaidGenerator(content))

    /** Random runs, which start in every building type. [check] sees each moment of them. */
    protected fun forEveryMoment(runs: Long = 150, everyday: Long = (runs + 9) / 10, check: (state: GameState, view: RaidView) -> Unit) = play(runs, everyday) { _, now -> if (now.view.status == RaidStatus.ACTIVE) check(now.state, now.view) }

    /** Plays a run by tapping anything. [check] sees each step. */
    protected fun playToTheEnd(seed: Long, energy: Int? = null, check: (before: RaidGame, now: RaidGame) -> Unit = { _, _ -> }): RaidGame {
        val dice = RandomStream(seed)
        var game = RaidGame.start(content, seed)
        if (energy != null) {
            val state = game.snapshot.state
            game = RaidGame.enter(state.copy(people = state.people.withPerson(state.survivor.copy(energy = energy))), RandomStreams.fromSeed(seed), Tally(), content)
        }
        while (game.summary == null) {
            val next = if (game.isBetween) game.onward(content, dice.nextInt(3)) else game.after(checkNotNull(game.tap(dice)))
            check(game, next)
            game = next
        }
        return game
    }

    /** Plays random runs, a tenth of them in the everyday check unless what is looked for is rare, and leaves only when nothing else is possible. */
    protected fun play(runs: Long, everyday: Long = (runs + 9) / 10, check: (before: RaidGame?, now: RaidGame) -> Unit) {
        for (seed in 1L..many(deep = runs, everyday = everyday)) {
            val dice = RandomStream(seed)
            var game = RaidGame.start(content, seed)
            // Every other one of them has nothing left to learn.
            if (seed % 2 == 0L) game = game.changing(content) { it.copy(techniques = content.moves.keys.toList()) }
            check(null, game)
            while (game.summary == null && game.view.turn < 200) {
                val action = if (game.isBetween) null else checkNotNull(game.tap(dice, leaves = false))
                val next = if (action == null) game.onward(content) else game.after(action)
                check(game, next)
                game = next
            }
        }
    }

    /** Nobody but the survivor, in the middle of the first room, with these of the dead around them. Each stands so many steps to the right. */
    protected fun raidWith(vararg dead: Dead, pack: List<String> = emptyList(), energy: Int = 10): GameState {
        val state = (1L..50L).asSequence().flatMap { seed -> content.buildings.keys.map { engine.withPlaces(RaidGenerator(content).start(seed, it).state, RandomStreams.fromSeed(seed)) } }
            .first { state -> state.raid.building.rooms.first { it.id == state.raid.room }.area.width >= 4 }
        val crowd = state.raid.crowd!!
        val bare = state.raid.building.copy(rooms = state.raid.building.rooms.map { it.copy(furniture = emptyList()) })
        val here = bare.rooms.first { it.id == state.raid.room }.area
        val middle = Place(here.x * 8 + 8, (here.y * 8 + here.height * 4).let { it - it % 4 })
        return state.copy(
            people = state.people.withPerson(state.survivor.copy(pack = pack.map { ItemStack(ItemTypeId("item.$it"), 1) }, health = 5, energy = energy, techniques = content.moves.keys.toList())),
            raid = state.raid.copy(
                building = bare,
                crowd = crowd.copy(
                    people = crowd.people.mapValues { (_, stand) -> stand.copy(at = middle, facing = Facing(1, 0)) },
                    dead = dead.mapIndexed { index, one -> one.copy(id = EnemyId(index + 1), at = Place(middle.x + one.at.x, middle.y + one.at.y)) },
                ),
            ),
        )
    }

    protected fun dead(kind: EnemyKind = EnemyKind.SHAMBLER, right: Int = 4, down: Int = 0, mood: Mood = Mood.HUNTING, after: Boolean = true, isDown: Boolean = false): Dead {
        val template = engine.withPlaces(RaidGenerator(content).start(1, content.buildings.keys.first()).state, RandomStreams.fromSeed(1))
        return Dead(EnemyId(0), kind, Place(right, down), Facing(-1, 0), engine.healthOf(kind), mood, after = template.you.takeIf { after && mood == Mood.HUNTING }, down = if (isDown) 1 else 0)
    }

    protected fun view(state: GameState) = raidView(state, engine, content)

    protected fun news(state: GameState, vararg events: GameEvent) = describe(state, Step(state, events.toList()), content, state.raid.crowd!!.dead.map { it.id }.toSet())

    protected fun RaidGame.isTogether() = view.status == RaidStatus.ACTIVE && view.people.size == 2

    /** The buttons for one of the dead, with the first of these in hand. */
    protected fun armed(vararg pack: String, enemy: Dead = dead()) = raidWith(enemy, pack = pack.toList()).let { state -> state.copy(people = state.people.withPerson(state.survivor.copy(inHand = ItemTypeId("item.${pack[0]}")))) }
        .let { view(it) }.subjects.first { it.foe != null }.offer!!.deeds
}
