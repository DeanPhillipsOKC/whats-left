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
import dev.whatsleft.model.Snapshot
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.SurvivorId

/** Sets up a raid on its own: a fresh survivor in a new building, with no city around it. */
class RaidGenerator(private val content: GameContent) {
    private val buildings = BuildingGenerator(content)

    /** The raid before its first action. Play on with the snapshot's random positions, not with [seed] again. */
    fun start(seed: Long, type: BuildingTypeId): Snapshot {
        val random = RandomStreams.fromSeed(seed)
        val building = buildings.generate(BuildingId(1), type, random)
        val entry = building.passages.first { it.id == building.frontDoor }.from
        val enemies = placeEnemies(building, entry, random.combat)
        val rules = content.rules.survivor
        val state = GameState(
            turn = 0,
            survivor = Survivor(
                SurvivorId(1), "Mara", rules.health, rules.stamina, rules.stats,
                pack = emptyList(), inHand = null, worn = emptySet(),
            ),
            raid = Raid(
                building = building.copy(rooms = building.rooms.map { if (it.id == entry) it.copy(seen = true) else it }),
                room = entry,
                noise = 0,
                enemies = enemies,
                nextEnemy = EnemyId(enemies.size),
                arrivals = emptyList(),
                status = RaidStatus.ACTIVE,
            ),
        )
        return Snapshot(state, random.positions())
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
