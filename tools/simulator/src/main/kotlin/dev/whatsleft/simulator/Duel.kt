package dev.whatsleft.simulator

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.model.BuildingTypeId
import dev.whatsleft.model.Enemy
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Pace
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.worldgen.RaidGenerator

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
fun duel(content: GameContent, kind: EnemyKind, way: Way, duels: Int): DuelResult {
    val generator = RaidGenerator(content)
    val engine = Engine(content, generator)
    var health = 0
    var noise = 0
    for (seed in 1L..duels) {
        val start = generator.start(seed, BuildingTypeId("building.house"))
        val random = RandomStreams(start.random)
        val pack = listOfNotNull(way.weapon?.let { ItemStack(ItemTypeId(it), 1) }, way.ammo?.let { ItemStack(ItemTypeId(it), 12) })
        var state = start.state.let { state ->
            val pace = if (engine.walkingOutruns(kind)) 2 else 1
            val enemy = Enemy(EnemyId(0), kind, state.raid.room, engine.healthOf(kind), awake = true, waits = pace, staggered = false)
            state.copy(
                survivor = state.survivor.copy(pack = pack, inHand = way.weapon?.let(::ItemTypeId)),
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
                Way.PISTOL -> GameAction.Shoot(enemy.id)
                Way.GO -> listOf(GameAction.Leave(out), GameAction.Move(out, Pace.WALK), legal.firstOrNull { it is GameAction.Shove }).firstOrNull { it in legal } ?: GameAction.SlipPast(out)
                else -> GameAction.Strike(enemy.id)
            }
            state = engine.reduce(state, action, random).state
            loudest = maxOf(loudest, state.raid.noise)
        }
        health += before - state.survivor.health
        noise += loudest
    }
    return DuelResult(health.toDouble() / duels, noise.toDouble() / duels)
}

/** Bare hands hardly get through riot armor, so somebody has to stop them. */
private const val MOST_TURNS = 40
