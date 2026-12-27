package dev.whatsleft.worldgen

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.WalkerRules
import dev.whatsleft.model.Building
import dev.whatsleft.model.BuildingId
import dev.whatsleft.model.BuildingTypeId
import dev.whatsleft.model.Enemy
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Raid
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.Run
import dev.whatsleft.model.Snapshot
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.SurvivorId

/** Sets up a run: a fresh survivor and a row of new buildings, with no city around them. */
class RaidGenerator(private val content: GameContent) {
    private val buildings = BuildingGenerator(content)

    /**
     * A whole run before its first action. Play on with the snapshot's random positions, not with [seed] again.
     * Every building is made now, so the seed alone decides all of them, whatever the player does.
     */
    fun startRun(seed: Long): Snapshot {
        val random = RandomStreams.fromSeed(seed)
        // Each type at most once, so going on always leads somewhere different.
        val types = random.city.shuffled(content.buildings.keys.toList()).take(content.rules.run.buildings)
        return start(types, random)
    }

    /** A run of only one building, of this type. */
    fun start(seed: Long, type: BuildingTypeId): Snapshot = start(listOf(type), RandomStreams.fromSeed(seed))

    private fun start(types: List<BuildingTypeId>, random: RandomStreams): Snapshot {
        val raids = types.mapIndexed { index, type -> raid(BuildingId(index + 1), type, random) }
        val rules = content.rules.survivor
        val state = GameState(
            turn = 0,
            survivor = Survivor(
                SurvivorId(1), "Mara", rules.health, rules.stamina, rules.stats,
                pack = emptyList(), inHand = null, worn = emptySet(),
            ),
            raid = raids.first(),
            run = Run(behind = emptyList(), ahead = raids.drop(1), stopped = false),
        )
        return Snapshot(state, random.positions())
    }

    private fun raid(id: BuildingId, type: BuildingTypeId, random: RandomStreams): Raid {
        val building = buildings.generate(id, type, random)
        val entry = building.passages.first { it.id == building.frontDoor }.from
        val enemies = placeEnemies(building, entry, random.combat)
        return Raid(
            building = building.copy(rooms = building.rooms.map { if (it.id == entry) it.copy(seen = true) else it }),
            room = entry,
            noise = 0,
            startedAt = 0,
            enemies = enemies,
            nextEnemy = EnemyId(enemies.size),
            arrivals = emptyList(),
            lures = emptyList(),
            status = RaidStatus.ACTIVE,
        )
    }

    /** Each one is placed on its own, so a room can hold several. The entry is always clear. */
    private fun placeEnemies(building: Building, entry: RoomId, random: RandomStream): List<Enemy> {
        val rules = content.rules.enemies
        val starts = building.rooms.filter { it.id != entry }.flatMap { room ->
            val weights = content.rooms.getValue(room.type).threatWeights
            listOf(
                Start(room.id, EnemyKind.SHAMBLER, rules.shambler, awake = true, weights.shambler),
                Start(room.id, EnemyKind.SLEEPER, rules.sleeper, awake = false, weights.sleeper),
            )
        }
        return List(random.pick(content.buildings.getValue(building.type).threats)) { index ->
            val (room, kind, stats, awake) = random.pickWeighted(starts) { it.weight }
            Enemy(EnemyId(index), kind, room, stats.health, awake, waits = stats.turnsPerMove, staggered = false)
        }
    }
}

/** One kind of enemy starting in one room. */
private data class Start(
    val room: RoomId,
    val kind: EnemyKind,
    val stats: WalkerRules,
    val awake: Boolean,
    val weight: Int,
)
