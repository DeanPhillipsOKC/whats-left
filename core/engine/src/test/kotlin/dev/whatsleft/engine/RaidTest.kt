package dev.whatsleft.engine

import dev.whatsleft.content.Job
import dev.whatsleft.content.Outcome
import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.indoors.Heed
import dev.whatsleft.engine.indoors.Look
import dev.whatsleft.engine.indoors.passTurn
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.indoors.inView
import dev.whatsleft.model.*

/**
 * The test building. Every room has 4 by 4 squares and no furniture. Room 4 is three rooms from the entry.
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

    /** Nobody has gone in yet. */
    protected fun building(id: Int, type: String, risky: Boolean = false): Raid = start().raid.let {
        it.copy(crowd = null, building = it.building.copy(BuildingId(id), BuildingTypeId("building.$type")), risky = risky)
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

    protected val you = SurvivorId(1)

    private val corners = listOf(0 to 0, 4 to 0, 8 to 0, 4 to 4, 12 to 0)

    /** Where you stand in each room, in a corner. Nobody looks from there into another room. */
    protected fun yourPlace(room: Int) = corners[room].let { (x, y) -> Place(8 * x + 6, 8 * y + 26) }

    /** Where the dead are in each room, two and a half steps from [yourPlace] and in view of it. The [nth] one is so many steps higher up. */
    protected fun theirPlace(room: Int, nth: Int = 0) = yourPlace(room).let { Place(it.x + 18, it.y - 4 * nth) }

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
        dead: List<Dead> = emptyList(),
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
                    Room(RoomId(i), RoomTypeId("room.$type"), seen = i == room, SearchState.UNTOUCHED, loot, floor, corners[i].let { (x, y) -> Area(x, y, 4, 4) })
                },
                passages = listOf(
                    Door(frontDoor, RoomId(0), null, DoorState.UNLOCKED, key = null, WallSpot(1, 0, Side.TOP)),
                    Door(hallDoor, RoomId(0), RoomId(1), DoorState.UNLOCKED, key = null, WallSpot(3, 1, Side.RIGHT)),
                    Door(lockedDoor, RoomId(1), RoomId(2), DoorState.LOCKED, key = officeKey, WallSpot(7, 1, Side.RIGHT)),
                    Door(bracedDoor, RoomId(2), RoomId(4), DoorState.BRACED, key = null, WallSpot(11, 1, Side.RIGHT)),
                    Door(PassageId(4), RoomId(1), RoomId(3), DoorState.UNLOCKED, key = null, WallSpot(6, 3, Side.BOTTOM)),
                    Window(window, RoomId(4), null, broken = false, WallSpot(15, 1, Side.RIGHT)),
                ),
                frontDoor = frontDoor,
                meal = Meal(RoomId(1), ItemTypeId("item.jerky")),
                prize = Prize(RoomId(3), listOf(ItemStack(ItemTypeId("item.shotgun"), 1), ItemStack(ItemTypeId("item.shotgun_shells"), 4))),
            ),
            risky = false,
            room = RoomId(room),
            noise = noise,
            startedAt = 0,
            enemies = emptyList(),
            nextEnemy = EnemyId(100),
            arrivals = arrivals,
            lures = lures,
            status = RaidStatus.ACTIVE,
            crowd = Crowd(mapOf(SurvivorId(1) to Stand(yourPlace(room), Facing(1, 0))), dead),
        ),
        home = Home(seed = 1, day = 1, hour, danger = 1, stash, searched = emptyMap(), places),
    ).let { state ->
        // Whoever is in view was seen before.
        val seen = checkNotNull(state.raid.crowd).inView(content.groundOf(state.raid)).map { it.id }.toSet()
        state.changed { it.copy(met = seen) }
    }

    /** Where the first fall is the end. */
    protected fun GameState.mortal() = copy(home = home.copy(falls = 0))

    protected fun GameState.crowd() = checkNotNull(raid.crowd)

    protected fun GameState.changed(change: (Crowd) -> Crowd) = copy(raid = raid.copy(crowd = change(crowd())))

    /** With you right in front of this door or window, in the room that you are in. */
    protected fun GameState.at(door: PassageId): GameState {
        val ground = content.groundOf(raid)
        val step = ground.doorsteps(raid.passage(door)).first { ground.roomAt(it)?.id == raid.room }
        return changed { it.copy(people = it.people + (you to it.people.getValue(you).copy(at = step))) }
    }

    /** A turn in which nobody does anything. */
    internal fun GameState.passes(seed: Long = 1): Step {
        val draft = Draft(this)
        draft.passTurn(content, RandomStreams.fromSeed(seed), Look(this, content.groundOf(raid)), Heed.WORKING)?.let(draft::record)
        return Step(draft.state, draft.events)
    }

    protected fun GameState.walking(to: Place) = after(FightAction.Walk(you, to))

    /** With this against the back wall of the hall. */
    protected fun GameState.withFurniture(type: FurnitureId) = copy(
        raid = raid.copy(building = raid.building.copy(rooms = raid.building.rooms.map { if (it.id == RoomId(1)) it.copy(furniture = listOf(Furniture(type, Box(36, 1, 14, 4), Side.TOP))) else it })),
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

    protected fun dead(id: Int, room: Int, kind: EnemyKind = EnemyKind.SHAMBLER, mood: Mood = Mood.HUNTING, at: Place = theirPlace(room)) =
        Dead(EnemyId(id), kind, at, Facing(-1, 0), rules.fight.kinds.getValue(kind).health, mood, SurvivorId(1).takeIf { mood == Mood.HUNTING })

    protected fun sleeper(id: Int, room: Int, at: Place = theirPlace(room)) = dead(id, room, EnemyKind.SLEEPER, Mood.ASLEEP, at)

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
