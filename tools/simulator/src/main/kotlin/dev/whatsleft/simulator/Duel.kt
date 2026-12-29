package dev.whatsleft.simulator

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.combat.CombatAction
import dev.whatsleft.engine.raid.RaidAction
import dev.whatsleft.model.BuildingTypeId
import dev.whatsleft.model.Enemy
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Pace
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.model.Snapshot
import dev.whatsleft.model.withPerson
import dev.whatsleft.worldgen.RaidGenerator
import java.util.stream.LongStream

/** One way to deal with one of the dead, and nothing else. */
enum class Way(internal val weapon: String?, internal val ammo: String? = null) {
    HANDS(null),
    KNIFE("item.kitchen_knife"),
    AXE("item.fire_axe"),
    PISTOL("item.pistol", "item.pistol_rounds"),

    /** Shove it until it reels, and then walk out. */
    GO(null),
}

/** What it costs a fresh survivor on average: the health lost, and the noise made. */
data class DuelResult(val health: Double, val noise: Double) {
    /** In health, so that ways can be compared. Noise 70 draws two shamblers, who cost about 2.3 between them. */
    val price: Double get() = health + noise / NOISE_FOR_ONE_HEALTH

    private companion object {
        const val NOISE_FOR_ONE_HEALTH = 30
    }
}

/** A survivor by the front door, with one of the [kind] awake in the same room. It ends when one of them is gone. */
class Duels(content: GameContent, private val duels: Int) {
    private val generator = RaidGenerator(content)
    private val engine = Engine(content, generator)

    /** The same for every kind and way, because making a building takes far longer than the fight in it. */
    private val starts = LongStream.rangeClosed(1, duels.toLong()).parallel().mapToObj { generator.start(it, BuildingTypeId("building.house")) }.toList()

    fun fight(kind: EnemyKind, way: Way): DuelResult {
        val results = starts.parallelStream().map { fight(it, kind, way) }.toList()
        return DuelResult(results.sumOf { it.first }.toDouble() / duels, results.sumOf { it.second }.toDouble() / duels)
    }

    /** The health it took, and the loudest it got. */
    private fun fight(start: Snapshot, kind: EnemyKind, way: Way): Pair<Int, Int> {
        val random = RandomStreams(start.random)
        val pack = listOfNotNull(way.weapon?.let { ItemStack(ItemTypeId(it), 1) }, way.ammo?.let { ItemStack(ItemTypeId(it), 12) })
        var state = start.state.let { state ->
            val pace = if (engine.walkingOutruns(kind)) 2 else 1
            val enemy = Enemy(EnemyId(0), kind, state.raid.room, engine.healthOf(kind), awake = true, waits = pace, staggered = false)
            state.copy(
                people = state.people.withPerson(state.survivor.copy(pack = pack, inHand = way.weapon?.let(::ItemTypeId))),
                raid = state.raid.copy(enemies = listOf(enemy), nextEnemy = EnemyId(1)),
            )
        }
        val before = state.survivor.health
        var loudest = 0
        for (turn in 1..MOST_TURNS) {
            val enemy = state.raid.enemies.firstOrNull { it.id == EnemyId(0) }
            if (enemy == null || state.raid.status != RaidStatus.ACTIVE) break
            val legal = engine.legalActions(state)
            val out = state.raid.building.frontDoor
            val action = when (way) {
                Way.PISTOL -> CombatAction.Shoot(enemy.id)
                Way.GO -> listOf(RaidAction.Leave(out), RaidAction.Move(out, Pace.WALK), legal.firstOrNull { it is CombatAction.Shove }).firstOrNull { it in legal } ?: CombatAction.SlipPast(out)
                else -> CombatAction.Strike(enemy.id)
            }
            state = engine.reduce(state, action, random).state
            loudest = maxOf(loudest, state.raid.noise)
        }
        return before - state.survivor.health to loudest
    }
}

/** Bare hands hardly get through riot armor, so somebody has to stop them. */
private const val MOST_TURNS = 40
