package dev.whatsleft.worldgen

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.SleepingWard
import dev.whatsleft.content.WalkerRules
import dev.whatsleft.model.Building
import dev.whatsleft.model.BuildingId
import dev.whatsleft.model.BuildingTypeId
import dev.whatsleft.model.Enemy
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.GameState
import dev.whatsleft.model.NextBuildings
import dev.whatsleft.model.Raid
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.Run
import dev.whatsleft.model.Snapshot
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.SurvivorId

/** Sets up a run: a fresh survivor, the first building, and the ones to choose from after each. There is no city around them. */
class RaidGenerator(private val content: GameContent) : NextBuildings {
    private val buildings = BuildingGenerator(content)

    /** A run before its first action. Play on with the snapshot's random positions, not with [seed] again. */
    fun startRun(seed: Long): Snapshot {
        val random = RandomStreams.fromSeed(seed)
        return start(seed, random.city.shuffled(content.buildings.keys.toList()).first(), random)
    }

    /** A run that starts in a building of this type. */
    fun start(seed: Long, type: BuildingTypeId): Snapshot = start(seed, type, RandomStreams.fromSeed(seed))

    private fun start(seed: Long, type: BuildingTypeId, random: RandomStreams): Snapshot {
        val run = Run(seed, behind = emptyList(), score = 0, prizes = 0, ahead = emptyList())
        val rules = content.rules.survivor
        val state = GameState(
            turn = 0,
            survivor = Survivor(
                SurvivorId(1), "Mara", rules.health, rules.stamina, rules.stats,
                pack = emptyList(), inHand = null, worn = emptySet(),
            ),
            raid = raid(BuildingId(1), type, seed, place = 1, risky = false, random),
            run = run.copy(ahead = after(run, place = 1, type)),
        )
        return Snapshot(state, random.positions())
    }

    /**
     * A usual building and a risky one, of two different types, and never the type just left. Each place in the run has
     * its own random numbers, so only the seed and the choices made decide what comes.
     */
    override fun after(run: Run, place: Int, type: BuildingTypeId): List<Raid> {
        val random = RandomStreams.fromSeed(RandomStream(run.seed xor RandomStream(place.toLong()).nextLong()).nextLong())
        val types = random.city.shuffled(content.buildings.keys.filter { it != type }).take(2)
        return types.mapIndexed { index, next -> raid(BuildingId(2 * place + index), next, run.seed, place + 1, risky = index == 1, random) }
    }

    private fun raid(id: BuildingId, type: BuildingTypeId, seed: Long, place: Int, risky: Boolean, random: RandomStreams): Raid {
        val rules = content.rules.run
        val building = buildings.generate(id, type, random, moreFinds = if (risky) rules.risky.moreFinds else 0)
        val entry = building.passages.first { it.id == building.frontDoor }.from
        val enemies = placeEnemies(building, entry, rules.moreDead(place, risky), List(rules.strangers.count(place)) { stranger(seed, place) }, random.combat)
        return Raid(
            building = building.copy(rooms = building.rooms.map { if (it.id == entry) it.copy(seen = true) else it }),
            risky = risky,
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

    /** The new kind of building number [place]. The order is another in each run, and starts over after the last. */
    private fun stranger(seed: Long, place: Int): EnemyKind {
        val order = RandomStream(seed xor STRANGERS).shuffled(listOf(EnemyKind.SCREAMER, EnemyKind.RIOT_DEAD, EnemyKind.BLOATER, EnemyKind.CRAWLER))
        return order[(place - content.rules.run.strangers.fromPlace) % order.size]
    }

    /** The [strangers] take the place of the usual kinds. Each one is placed on its own, so a room can hold several. The entry is always clear. */
    private fun placeEnemies(building: Building, entry: RoomId, more: Int, strangers: List<EnemyKind>, random: RandomStream): List<Enemy> {
        val rules = content.rules.enemies
        val starts = building.rooms.filter { it.id != entry }.flatMap { room ->
            val weights = content.rooms.getValue(room.type).threatWeights
            listOf(
                Start(room.id, EnemyKind.SHAMBLER, rules.shambler, awake = true, weights.shambler),
                Start(room.id, EnemyKind.SLEEPER, rules.sleeper, awake = false, weights.sleeper),
            )
        }
        val usual = List(random.pick(content.buildings.getValue(building.type).threats) + more) { index ->
            val (room, kind, stats, awake) = random.pickWeighted(starts) { it.weight }
            val stranger = strangers.getOrNull(index) ?: return@List Enemy(EnemyId(index), kind, room, stats.health, awake, waits = stats.turnsPerMove, staggered = false)
            val its = when (stranger) {
                EnemyKind.SCREAMER -> rules.screamer
                EnemyKind.RIOT_DEAD -> rules.riotDead
                EnemyKind.BLOATER -> rules.bloater
                else -> rules.crawler
            }
            Enemy(EnemyId(index), stranger, room, its.health, awake = stranger != EnemyKind.CRAWLER, waits = its.turnsPerMove, staggered = false)
        }
        val ward = content.buildings.getValue(building.type).feature as? SleepingWard ?: return usual
        return usual + List(ward.sleepers) { Enemy(EnemyId(usual.size + it), EnemyKind.SLEEPER, checkNotNull(building.feature).room, rules.sleeper.health, awake = false, waits = rules.sleeper.turnsPerMove, staggered = false) }
    }
}

/** Keeps the order of the new kinds apart from everything else that a seed decides. */
private const val STRANGERS = 0x5CEA4L

/** One kind of enemy starting in one room. */
private data class Start(
    val room: RoomId,
    val kind: EnemyKind,
    val stats: WalkerRules,
    val awake: Boolean,
    val weight: Int,
)
