package dev.whatsleft.model

import java.io.File
import java.lang.reflect.Modifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.serialization.SerializationException

class SavedGameTest {
    private val bandage = ItemTypeId("item.bandage")
    private val knife = ItemTypeId("item.kitchen_knife")
    private val gloves = ItemTypeId("item.work_gloves")
    private val boardUp = RecipeId("recipe.board_up")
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

    private val actions = listOf(
        GameAction.Move(PassageId(1), Pace.SNEAK),
        GameAction.Search(SearchCare.CAREFUL),
        GameAction.OpenPrize,
        GameAction.UseFeature,
        GameAction.LieLow,
        GameAction.Sleep,
        GameAction.UnlockDoor(PassageId(2)),
        GameAction.ForceDoor(PassageId(2)),
        GameAction.BreakWindow(PassageId(4)),
        GameAction.Leave(PassageId(0)),
        GameAction.Strike(EnemyId(0)),
        GameAction.Shove(EnemyId(0)),
        GameAction.Shove(EnemyId(0), PassageId(2)),
        GameAction.Strike(EnemyId(0), sure = true),
        GameAction.Shoot(EnemyId(0)),
        GameAction.SlipPast(PassageId(3)),
        GameAction.SprintPast(PassageId(3)),
        GameAction.UseItem(bandage),
        GameAction.HoldItem(knife),
        GameAction.WearItem(gloves),
        GameAction.TakeOffItem(gloves),
        GameAction.DropItem(bandage),
        GameAction.TakeItem(bandage),
        GameAction.Craft(boardUp, PassageId(1)),
        GameAction.TakeDownBoards(PassageId(1)),
        GameAction.GoOut(BuildingId(4)),
        GameAction.PutAway(bandage),
        GameAction.Nap,
        GameAction.Read(BookId("book.first_aid")),
        GameAction.Tend(Way.LOUD),
        GameAction.Harvest,
        GameAction.Cook(bandage),
        GameAction.BreakUp(knife),
        GameAction.MoveIn,
        GameAction.BuildBench(Way.QUIET),
        GameAction.Improve(knife, Way.LOUD),
        GameAction.Make(knife, Way.QUIET),
        GameAction.Fortify(Way.LOUD),
        GameAction.TakeAlong(bandage),
        GameAction.Learn(SkillId("skill.tough")),
    )

    private val events = listOf(
        GameEvent.TurnPassed(12),
        GameEvent.SurvivorMoved(RoomId(0), RoomId(1), PassageId(1)),
        GameEvent.RoomSeen(RoomId(1)),
        GameEvent.RoomSearched(RoomId(1), SearchCare.FAST),
        GameEvent.PrizeOpened(RoomId(2)),
        GameEvent.ItemFound(RoomId(1), ItemStack(bandage, 1)),
        GameEvent.ItemLeftBehind(RoomId(1), ItemStack(bandage, 1)),
        GameEvent.ItemDropped(RoomId(1), bandage),
        GameEvent.ItemTaken(RoomId(1), bandage),
        GameEvent.DoorChanged(PassageId(2), DoorState.UNLOCKED),
        GameEvent.Crafted(boardUp, RoomId(0), PassageId(1)),
        GameEvent.BoardsTakenDown(PassageId(1)),
        GameEvent.BoardsStruck(PassageId(1), EnemyId(1), left = 2),
        GameEvent.LureWentOff(RoomId(1)),
        GameEvent.WindowBroken(PassageId(4)),
        GameEvent.NoiseChanged(29, 31),
        GameEvent.NoiseThresholdCrossed(30),
        GameEvent.ArrivalExpected(Arrival(ArrivalKind.GROUP, PassageId(0), turn = 17)),
        GameEvent.ArrivalReached(Arrival(ArrivalKind.SWARM, PassageId(0), turn = 17)),
        GameEvent.ArrivalPassed(Arrival(ArrivalKind.SWARM, PassageId(0), turn = 17)),
        GameEvent.EnemyAppeared(EnemyId(2), EnemyKind.RUNNER, RoomId(0), PassageId(0)),
        GameEvent.EnemyWoke(EnemyId(1)),
        GameEvent.EnemyMoved(EnemyId(1), RoomId(2), RoomId(1), PassageId(2)),
        GameEvent.OddsRolled(GameAction.Strike(EnemyId(1)), chance = 70, success = true),
        GameEvent.ItemUsed(bandage),
        GameEvent.ItemHeld(knife),
        GameEvent.ItemWorn(gloves),
        GameEvent.ItemTakenOff(gloves),
        GameEvent.SurvivorRestored(health = 2, energy = 0),
        GameEvent.EnemyStaggered(EnemyId(1)),
        GameEvent.EnemyRecovered(EnemyId(1)),
        GameEvent.EnemyHurt(EnemyId(1), 2),
        GameEvent.EnemyDied(EnemyId(1)),
        GameEvent.EnemyScreamed(EnemyId(1)),
        GameEvent.EnemyBurst(EnemyId(1)),
        GameEvent.FeatureUsed(RoomId(1)),
        GameEvent.AlarmRang(RoomId(1)),
        GameEvent.RoomBurned(RoomId(1)),
        GameEvent.EnemyFreed(EnemyId(1), EnemyKind.SHAMBLER, RoomId(1)),
        GameEvent.SurvivorHurt(EnemyId(0), 2, blocked = 1),
        GameEvent.EnemyMissed(EnemyId(0)),
        GameEvent.SkillLearned(SkillId("skill.tough")),
        GameEvent.SneakedUpOn(EnemyId(0), caught = true),
        GameEvent.SurvivorDied(SurvivorId(1), RoomId(1)),
        GameEvent.SurvivorLeft(PassageId(0)),
        GameEvent.BuildingEntered(BuildingId(4)),
        GameEvent.HoursPassed(2),
        GameEvent.DayBegan(2),
        GameEvent.ItemPutAway(ItemStack(bandage, 2)),
        GameEvent.HomeNoiseChanged(20, 45),
        GameEvent.NightVisit(listOf(SideVisit(FenceSide.LEFT, dead = 2, boards = 1)), growth = 1, took = listOf(ItemStack(bandage, 1))),
        GameEvent.BookRead(BookId("book.first_aid"), finished = false),
        GameEvent.GardenGrew(3),
        GameEvent.GardenHarvested(ItemStack(bandage, 4)),
        GameEvent.MealCooked(bandage),
        GameEvent.ThingAdded(knife),
        GameEvent.ScrapChanged(-1),
        GameEvent.HomeDamaged(null),
        GameEvent.MovedIn("Jonas"),
        GameEvent.WeaponImproved(knife),
        GameEvent.ItemMade(knife),
        GameEvent.FenceBuilt(2),
        GameEvent.ItemTakenAlong(bandage),
        GameEvent.DoorShut(PassageId(1)),
        GameEvent.EnergySpent(energy = 1, health = 2, Toll.CLOCK),
    )

    private inline fun <reified T> roundTrip(value: T): T =
        GameJson.decodeFromString(GameJson.encodeToString(value))

    @Test
    fun `state and random positions survive JSON`() {
        val snapshot = Snapshot(state, RandomStreams.fromSeed(-7).positions())
        assertEquals(snapshot, roundTrip(snapshot))
    }

    @Test
    fun `every action and event survives JSON`() {
        // Java's list of permitted types catches a new action or event missing from the samples.
        assertEquals(GameAction::class.java.permittedSubclasses.toSet(), actions.map { it.javaClass }.toSet())
        assertEquals(GameEvent::class.java.permittedSubclasses.toSet(), events.map { it.javaClass }.toSet())
        assertEquals(actions, roundTrip<List<GameAction>>(actions))
        assertEquals(events, roundTrip<List<GameEvent>>(events))
    }

    @Test
    fun `saved names do not depend on class names`() {
        assertEquals(
            """{"type":"move","through":1,"pace":"sneak"}""",
            GameJson.encodeToString<GameAction>(actions.first()),
        )
    }

    @Test
    fun `a damaged save is refused`() {
        val json = GameJson.encodeToString(state)
        assertFailsWith<SerializationException> {
            GameJson.decodeFromString<GameState>(json.replace("\"noise\":31,", ""))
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
