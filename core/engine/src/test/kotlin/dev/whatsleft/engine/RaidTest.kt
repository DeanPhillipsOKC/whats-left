package dev.whatsleft.engine

import dev.whatsleft.content.Job
import dev.whatsleft.content.Outcome
import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.model.*

/**
 * The test building. Room 4 is three rooms from the entry.
 *
 *     street =0= [0 entry] =1= [1 hall] =2 locked= [2 office] =3 braced= [4 store] =5 window= street
 *                                  |=4= [3 kitchen]
 */
abstract class RaidTest {
    protected val content = loadContent()
    protected val rules = content.rules
    /** The same two each day, only with new numbers. */
    protected val neighborhood = Neighborhood { home -> listOf(building(2 * home.day, "pharmacy"), building(2 * home.day + 1, "clinic", risky = true)) }
    protected val engine = Engine(content, neighborhood)

    protected fun building(id: Int, type: String, risky: Boolean = false): Raid = start().raid.let {
        it.copy(building = it.building.copy(BuildingId(id), BuildingTypeId("building.$type")), risky = risky)
    }

    protected val officeKey = ItemTypeId("item.office_key")
    protected val beans = ItemTypeId("item.canned_beans")
    protected val jug = ItemTypeId("item.water_jug")

    protected val rounds = ItemTypeId("item.pistol_rounds")
    protected val pistol = listOf(ItemStack(ItemTypeId("item.pistol"), 1), ItemStack(rounds, 2))
    protected val bat = listOf(ItemStack(ItemTypeId("item.baseball_bat"), 1))

    protected val frontDoor = PassageId(0)
    protected val hallDoor = PassageId(1)
    protected val lockedDoor = PassageId(2)
    protected val bracedDoor = PassageId(3)
    protected val window = PassageId(5)

    /** The rules do not care where a door sits in its wall. */
    protected val spot = WallSpot(0, 0, Side.TOP)

    /** The same building as another type, with what only that type has in this [room]. */
    protected fun GameState.withFeature(type: String, room: Int, prize: Prize = raid.building.prize) =
        copy(raid = raid.copy(building = raid.building.copy(type = BuildingTypeId("building.$type"), feature = Feature(RoomId(room)), prize = prize)))

    protected fun start(
        room: Int = 0,
        noise: Int = 0,
        turn: Int = 0,
        health: Int = 10,
        energy: Int = 10,
        pack: List<ItemStack> = emptyList(),
        inHand: ItemTypeId? = pack.map { it.item }.firstOrNull { content.items.getValue(it).attack != null },
        worn: Set<ItemTypeId> = emptySet(),
        loot: List<ItemStack> = emptyList(),
        floor: List<ItemStack> = emptyList(),
        enemies: List<Enemy> = emptyList(),
        arrivals: List<Arrival> = emptyList(),
        lures: List<Lure> = emptyList(),
        places: List<Raid> = emptyList(),
        stash: List<ItemStack> = emptyList(),
        hour: Int = rules.day.road,
    ) = GameState.alone(
        turn = turn,
        survivor = Survivor(SurvivorId(1), "Mara", health, energy, rules.survivor.stats, pack, inHand, worn),
        raid = Raid(
            building = Building(
                BuildingId(1),
                BuildingTypeId("building.house"),
                rooms = listOf("entry_hall", "living_room", "office", "kitchen", "storeroom").mapIndexed { i, type ->
                    Room(RoomId(i), RoomTypeId("room.$type"), seen = i == room, SearchState.UNTOUCHED, loot, floor, Area(i, 0, 1, 1))
                },
                passages = listOf(
                    Door(frontDoor, RoomId(0), null, DoorState.UNLOCKED, key = null, spot),
                    Door(hallDoor, RoomId(0), RoomId(1), DoorState.UNLOCKED, key = null, spot),
                    Door(lockedDoor, RoomId(1), RoomId(2), DoorState.LOCKED, key = officeKey, spot),
                    Door(bracedDoor, RoomId(2), RoomId(4), DoorState.BRACED, key = null, spot),
                    Door(PassageId(4), RoomId(1), RoomId(3), DoorState.UNLOCKED, key = null, spot),
                    Window(window, RoomId(4), null, broken = false, spot),
                ),
                frontDoor = frontDoor,
                meal = Meal(RoomId(1), ItemTypeId("item.jerky")),
                prize = Prize(RoomId(3), listOf(ItemStack(ItemTypeId("item.shotgun"), 1), ItemStack(ItemTypeId("item.shotgun_shells"), 4))),
            ),
            risky = false,
            room = RoomId(room),
            noise = noise,
            startedAt = 0,
            enemies = enemies,
            nextEnemy = EnemyId(100),
            arrivals = arrivals,
            lures = lures,
            status = RaidStatus.ACTIVE,
        ),
        home = Home(seed = 1, day = 1, hour, danger = 1, stash, searched = emptyMap(), places),
    )

    /** On the first morning at home, with two places to go to. */
    protected fun home(health: Int = 10, energy: Int = 10, pack: List<ItemStack> = emptyList(), stash: List<ItemStack> = emptyList(), hour: Int = 0): GameState =
        start(health = health, energy = energy, pack = pack, stash = stash, hour = hour, places = listOf(building(2, "pharmacy"), building(3, "clinic", risky = true)))
            .let { it.copy(raid = it.raid.copy(status = RaidStatus.LEFT, team = emptyList())) }

    protected fun GameState.after(action: GameAction, seed: Long = 1) =
        engine.reduce(this, action, RandomStreams.fromSeed(seed))

    /** The job with this short name, as somebody would choose it. */
    protected fun work(id: String, on: ItemTypeId? = null) = HomeAction.Work(JobId("job.$id"), on)

    protected fun job(id: String): Job = content.jobs.getValue(JobId("job.$id"))

    protected inline fun <reified R : Outcome> GameAction.leadsTo(): Boolean = this is HomeAction.Work && content.jobs.getValue(job).result is R

    protected fun sleeper(id: Int, room: Int) =
        Enemy(EnemyId(id), EnemyKind.SLEEPER, RoomId(room), health = 3, awake = false, waits = 2, staggered = false)

    protected fun awake(id: Int, room: Int, kind: EnemyKind = EnemyKind.SHAMBLER, waits: Int = 2) =
        Enemy(EnemyId(id), kind, RoomId(room), health = 3, awake = true, waits = waits, staggered = false)

    protected inline fun <reified T : GameEvent> Step.all(): List<T> = events.filterIsInstance<T>()

    /** Plays until [next] gives no action. Returns where it ended, and everything that happened. */
    protected fun play(from: Snapshot, next: (GameState) -> GameAction?): Pair<Snapshot, List<GameEvent>> {
        val random = RandomStreams(from.random)
        val events = mutableListOf<GameEvent>()
        var state = from.state
        while (true) {
            val action = next(state) ?: return Snapshot(state, random.positions()) to events
            val step = engine.reduce(state, action, random)
            state = step.state
            events += step.events
        }
    }
}
