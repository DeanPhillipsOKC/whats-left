package dev.whatsleft.model

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.lang.reflect.Modifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SavedGameTest {
    private val bandage = ItemTypeId("item.bandage")
    private val knife = ItemTypeId("item.kitchen_knife")
    private val gloves = ItemTypeId("item.work_gloves")
    private val officeKey = ItemTypeId("item.office_key")

    private val spots = List(5) { WallSpot(x = it, y = 0, Side.entries[it % 4]) }

    private val raid = Raid(
        building = Building(
            id = BuildingId(4),
            type = BuildingTypeId("building.house"),
            rooms = SearchState.entries.mapIndexed { index, search ->
                Room(
                    id = RoomId(index),
                    type = RoomTypeId("room.office"),
                    seen = index != 2,
                    search = search,
                    loot = if (index == 1) listOf(ItemStack(officeKey, 1)) else emptyList(),
                    floor = if (index == 0) listOf(ItemStack(bandage, 2)) else emptyList(),
                    area = Area(x = index * 2, y = 0, width = 2, height = 3),
                )
            },
            passages = listOf(
                Door(PassageId(0), RoomId(0), null, DoorState.UNLOCKED, key = null, spots[0]),
                Door(PassageId(1), RoomId(0), RoomId(1), DoorState.BROKEN, key = null, spots[1], boards = 3),
                Door(PassageId(2), RoomId(1), RoomId(2), DoorState.LOCKED, key = officeKey, spots[2]),
                Door(PassageId(3), RoomId(2), RoomId(0), DoorState.BRACED, key = null, spots[3]),
                Window(PassageId(4), RoomId(2), null, broken = false, spots[4]),
            ),
            frontDoor = PassageId(0),
            meal = Meal(RoomId(1), bandage),
            prize = Prize(RoomId(2), listOf(ItemStack(bandage, 2))),
        ),
        risky = true,
        room = RoomId(1),
        noise = 31,
        startedAt = 5,
        enemies = EnemyKind.entries.mapIndexed { index, kind ->
            Enemy(EnemyId(index), kind, RoomId(2), health = 3, awake = index > 0, waits = 2, staggered = index == 2)
        },
        nextEnemy = EnemyId(3),
        arrivals = ArrivalKind.entries.map { Arrival(it, PassageId(0), turn = 17) },
        lures = listOf(Lure(RoomId(1), noise = 15, from = 14, until = 22)),
        status = RaidStatus.ACTIVE,
        team = listOf(SurvivorId(1)),
    )

    private val state = GameState(
        turn = 12,
        people = listOf(Survivor(
            SurvivorId(1), "Mara", health = 8, energy = 6, Stats(strength = 3, aim = 2, stealth = 4),
            pack = listOf(ItemStack(bandage, 2), ItemStack(knife, 1), ItemStack(gloves, 1)), inHand = knife, worn = setOf(gloves),
        ), Survivor(SurvivorId(2), "Jonas", health = 3, energy = 9, Stats(3, 3, 3), pack = emptyList(), inHand = null, worn = emptySet(), movedIn = 2)).associateBy { it.id },
        you = SurvivorId(1),
        raid = raid,
        home = Home(seed = 7, day = 3, hour = 2, danger = 3, stash = listOf(ItemStack(knife, 1)), searched = mapOf(BuildingId(4) to 3), places = listOf(raid.copy(noise = 0, team = emptyList())),
            noise = 45, garden = 2, things = listOf(knife), boards = mapOf(FenceSide.LEFT to 2, FenceSide.FRONT to 0)),
    )

    private inline fun <reified T> roundTrip(value: T): T =
        Json.decodeFromString(Json.encodeToString(value))

    @Test
    fun `state and random positions survive JSON`() {
        val snapshot = Snapshot(state, RandomStreams.fromSeed(-7).positions())
        assertEquals(snapshot, roundTrip(snapshot))
    }

    @Test
    fun `a damaged save is refused`() {
        val json = Json.encodeToString(state)
        assertFailsWith<SerializationException> {
            Json.decodeFromString<GameState>(json.replace("\"noise\":31,", ""))
        }
        assertFailsWith<IllegalArgumentException> { ItemStack(bandage, 0) }
        assertFailsWith<IllegalArgumentException> { state.survivor.copy(pack = emptyList()) }
        assertFailsWith<IllegalArgumentException> { state.copy(you = SurvivorId(3)) }
        assertFailsWith<IllegalArgumentException> { state.copy(raid = raid.copy(team = listOf(SurvivorId(3)))) }
        // You and two others is the most.
        assertFailsWith<IllegalArgumentException> { raid.copy(team = List(4) { SurvivorId(it) }) }
    }

    @Test
    fun `everything but the random streams is immutable`() {
        val root = File(GameState::class.java.protectionDomain.codeSource.location.toURI())
        val classes = root.walk().filter { it.extension == "class" }
            .map { Class.forName(it.relativeTo(root).path.removeSuffix(".class").replace(File.separatorChar, '.')) }
            .toList()
        assertTrue(classes.size > 30, "Found only ${classes.size} classes in $root")
        val mutable = classes.filter { it != RandomStream::class.java }
            .flatMap { it.declaredFields.toList() }
            .filter { !Modifier.isFinal(it.modifiers) && !it.isSynthetic }
        assertEquals(emptyList(), mutable)
    }
}
