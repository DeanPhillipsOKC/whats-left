package dev.whatsleft.engine

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.combat.CombatAction
import dev.whatsleft.engine.combat.CombatEvent
import dev.whatsleft.engine.gear.GearAction
import dev.whatsleft.engine.gear.GearEvent
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.home.HomeEvent
import dev.whatsleft.engine.home.SideVisit
import dev.whatsleft.engine.raid.RaidAction
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.town.TownAction
import dev.whatsleft.engine.town.TownEvent
import dev.whatsleft.model.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import java.lang.reflect.Modifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Something no part of the game has, made up here to see what a new one takes. */
@Serializable
sealed interface TuneAction : GameAction {
    @Serializable
    @SerialName("whistle")
    data class Whistle(val times: Int) : TuneAction
}

@Serializable
sealed interface TuneEvent : GameEvent {
    @Serializable
    @SerialName("whistled")
    data class Whistled(val times: Int) : TuneEvent
}

private object TunePart : Part<TuneAction>(TuneAction::class) {
    override val written = jsonFor<TuneAction, TuneEvent>()

    override fun offers(moment: Moment, state: GameState, content: GameContent) = if (moment == Moment.RAID) listOf(TuneAction.Whistle(2)) else emptyList()

    override fun cost(action: TuneAction, state: GameState, content: GameContent) = ActionCost(turns = 3, noise = 10)

    override fun price(action: TuneAction, state: GameState, content: GameContent) = priceOf(1, state.survivor)

    override fun chance(action: TuneAction, state: GameState, content: GameContent) = 40

    override fun Draft.perform(action: TuneAction, turn: Turn) = when (action) {
        is TuneAction.Whistle -> record(TuneEvent.Whistled(action.times))
    }
}

/** Every kind of action there is. It stops when a part is missing. */
internal val everyAction: Set<Class<*>> = listOf(RaidAction::class, CombatAction::class, HomeAction::class, TownAction::class, GearAction::class).also { check(it.size == PARTS.size) }
    .flatMap { it.java.permittedSubclasses.toList() }.toSet()

class PartsTest : RaidTest() {
    /** Done when, W-94. All of it is in the part above, and its place in this list. */
    @Test
    fun `a new action needs its part and a place in the list, and nothing else`() {
        val parts = PARTS + TunePart
        val whistling = Engine(content, neighborhood, parts)
        val state = start()
        val whistle = TuneAction.Whistle(2)
        assertEquals(engine.legalActions(state) + whistle, whistling.legalActions(state))
        assertEquals(ActionCost(3, 10) to 40, whistling.cost(state, whistle) to whistling.chance(state, whistle))
        val step = whistling.reduce(state, whistle, RandomStreams.fromSeed(1))
        // It is paid for, it happens, time passes, and it is heard.
        assertEquals(listOf(SharedEvent.EnergySpent(1, 0, Toll.DEED), TuneEvent.Whistled(2), RaidEvent.TurnPassed(1)), step.events.take(3))
        assertEquals(listOf(state.turn + 3, state.survivor.energy - 1, whistling.noiseAhead(state, whistle).to), step.state.run { listOf(turn, survivor.energy, raid.noise) })
        val json = jsonOf(parts)
        assertEquals("""{"type":"whistle","times":2}""", json.encodeToString<GameAction>(whistle))
        assertEquals(step.events, json.decodeFromString<List<GameEvent>>(json.encodeToString(step.events)))
        assertFailsWith<IllegalArgumentException> { engine.reduce(state, whistle, RandomStreams.fromSeed(1)) }
        assertFailsWith<SerializationException> { GameJson.encodeToString<GameAction>(whistle) }
    }

    @Test
    fun `every action belongs to one part`() {
        for (action in actions) assertEquals(1, PARTS.count { it.has(action) }, "$action")
    }

    private val bandage = ItemTypeId("item.bandage")
    private val knife = ItemTypeId("item.kitchen_knife")
    private val gloves = ItemTypeId("item.work_gloves")
    private val boardUp = RecipeId("recipe.board_up")

    private val actions = listOf<GameAction>(
        RaidAction.Move(PassageId(1), Pace.SNEAK),
        RaidAction.Search(SearchCare.CAREFUL),
        RaidAction.OpenPrize,
        RaidAction.UseFeature,
        RaidAction.LieLow,
        HomeAction.Sleep,
        RaidAction.UnlockDoor(PassageId(2)),
        RaidAction.ForceDoor(PassageId(2)),
        RaidAction.BreakWindow(PassageId(4)),
        RaidAction.Leave(PassageId(0)),
        CombatAction.Strike(EnemyId(0)),
        CombatAction.Shove(EnemyId(0)),
        CombatAction.Shove(EnemyId(0), PassageId(2)),
        CombatAction.Strike(EnemyId(0), sure = true),
        CombatAction.Shoot(EnemyId(0)),
        CombatAction.SlipPast(PassageId(3)),
        CombatAction.SprintPast(PassageId(3)),
        GearAction.UseItem(bandage),
        GearAction.HoldItem(knife),
        GearAction.WearItem(gloves),
        GearAction.TakeOffItem(gloves),
        GearAction.DropItem(bandage),
        GearAction.TakeItem(bandage),
        GearAction.Craft(boardUp, PassageId(1)),
        RaidAction.TakeDownBoards(PassageId(1)),
        TownAction.GoOut(BuildingId(4)),
        GearAction.PutAway(bandage),
        HomeAction.Nap,
        HomeAction.Read(BookId("book.first_aid")),
        HomeAction.Tend(Way.LOUD),
        HomeAction.Harvest,
        HomeAction.Cook(bandage),
        HomeAction.BreakUp(knife),
        HomeAction.MoveIn,
        HomeAction.BuildBench(Way.QUIET),
        HomeAction.Improve(knife, Way.LOUD),
        HomeAction.Make(knife, Way.QUIET),
        HomeAction.Fortify(Way.LOUD),
        GearAction.TakeAlong(bandage),
        HomeAction.Learn(SkillId("skill.tough")),
    )

    private val events = listOf<GameEvent>(
        RaidEvent.TurnPassed(12),
        RaidEvent.SurvivorMoved(RoomId(0), RoomId(1), PassageId(1)),
        RaidEvent.RoomSeen(RoomId(1)),
        RaidEvent.RoomSearched(RoomId(1), SearchCare.FAST),
        RaidEvent.PrizeOpened(RoomId(2)),
        RaidEvent.ItemFound(RoomId(1), ItemStack(bandage, 1)),
        RaidEvent.ItemLeftBehind(RoomId(1), ItemStack(bandage, 1)),
        GearEvent.ItemDropped(RoomId(1), bandage),
        GearEvent.ItemTaken(RoomId(1), bandage),
        RaidEvent.DoorChanged(PassageId(2), DoorState.UNLOCKED),
        GearEvent.Crafted(boardUp, RoomId(0), PassageId(1)),
        RaidEvent.BoardsTakenDown(PassageId(1)),
        RaidEvent.BoardsStruck(PassageId(1), EnemyId(1), left = 2),
        RaidEvent.LureWentOff(RoomId(1)),
        RaidEvent.WindowBroken(PassageId(4)),
        RaidEvent.NoiseChanged(29, 31),
        RaidEvent.NoiseThresholdCrossed(30),
        RaidEvent.ArrivalExpected(Arrival(ArrivalKind.GROUP, PassageId(0), turn = 17)),
        RaidEvent.ArrivalReached(Arrival(ArrivalKind.SWARM, PassageId(0), turn = 17)),
        RaidEvent.ArrivalPassed(Arrival(ArrivalKind.SWARM, PassageId(0), turn = 17)),
        CombatEvent.EnemyAppeared(EnemyId(2), EnemyKind.RUNNER, RoomId(0), PassageId(0)),
        CombatEvent.EnemyWoke(EnemyId(1)),
        CombatEvent.EnemyMoved(EnemyId(1), RoomId(2), RoomId(1), PassageId(2)),
        SharedEvent.OddsRolled(CombatAction.Strike(EnemyId(1)), chance = 70, success = true),
        GearEvent.ItemUsed(bandage),
        GearEvent.ItemHeld(knife),
        GearEvent.ItemWorn(gloves),
        GearEvent.ItemTakenOff(gloves),
        SharedEvent.SurvivorRestored(health = 2, energy = 0),
        CombatEvent.EnemyStaggered(EnemyId(1)),
        CombatEvent.EnemyRecovered(EnemyId(1)),
        CombatEvent.EnemyHurt(EnemyId(1), 2),
        CombatEvent.EnemyDied(EnemyId(1)),
        CombatEvent.EnemyScreamed(EnemyId(1)),
        CombatEvent.EnemyBurst(EnemyId(1)),
        RaidEvent.FeatureUsed(RoomId(1)),
        RaidEvent.AlarmRang(RoomId(1)),
        RaidEvent.RoomBurned(RoomId(1)),
        CombatEvent.EnemyFreed(EnemyId(1), EnemyKind.SHAMBLER, RoomId(1)),
        CombatEvent.SurvivorHurt(EnemyId(0), 2, blocked = 1),
        CombatEvent.EnemyMissed(EnemyId(0)),
        HomeEvent.SkillLearned(SkillId("skill.tough")),
        CombatEvent.SneakedUpOn(EnemyId(0), caught = true),
        RaidEvent.SurvivorDied(SurvivorId(1), RoomId(1)),
        RaidEvent.SurvivorLeft(PassageId(0)),
        TownEvent.BuildingEntered(BuildingId(4)),
        HomeEvent.HoursPassed(2),
        HomeEvent.DayBegan(2),
        GearEvent.ItemPutAway(ItemStack(bandage, 2)),
        HomeEvent.HomeNoiseChanged(20, 45),
        HomeEvent.NightVisit(listOf(SideVisit(FenceSide.LEFT, dead = 2, boards = 1)), growth = 1, took = listOf(ItemStack(bandage, 1))),
        HomeEvent.BookRead(BookId("book.first_aid"), finished = false),
        HomeEvent.GardenGrew(3),
        HomeEvent.GardenHarvested(ItemStack(bandage, 4)),
        HomeEvent.MealCooked(bandage),
        HomeEvent.ThingAdded(knife),
        HomeEvent.ScrapChanged(-1),
        HomeEvent.HomeDamaged(null),
        HomeEvent.MovedIn("Jonas"),
        HomeEvent.WeaponImproved(knife),
        HomeEvent.ItemMade(knife),
        HomeEvent.FenceBuilt(2),
        GearEvent.ItemTakenAlong(bandage),
        RaidEvent.DoorShut(PassageId(1)),
        SharedEvent.EnergySpent(energy = 1, health = 2, Toll.CLOCK),
    )

    private val news = listOf(RaidEvent::class, CombatEvent::class, HomeEvent::class, TownEvent::class, GearEvent::class, SharedEvent::class)

    @Test
    fun `every action and event survives JSON`() {
        // Java's list of permitted types catches a new action or event missing from the samples.
        assertEquals(everyAction, actions.map { it.javaClass }.toSet<Any>())
        assertEquals(news.flatMap { it.java.permittedSubclasses.toList() }.toSet(), events.map { it.javaClass }.toSet<Any>())
        assertEquals(actions, GameJson.decodeFromString<List<GameAction>>(GameJson.encodeToString(actions)))
        assertEquals(events, GameJson.decodeFromString<List<GameEvent>>(GameJson.encodeToString(events)))
    }

    @Test
    fun `saved names do not depend on class names`() {
        assertEquals("""{"type":"move","through":1,"pace":"sneak"}""", GameJson.encodeToString(actions.first()))
    }

    @Test
    fun `actions and events are immutable`() {
        val mutable = (actions + events).map { it.javaClass }.flatMap { it.declaredFields.toList() }.filter { !Modifier.isFinal(it.modifiers) && !it.isSynthetic }
        assertEquals(emptyList(), mutable)
    }
}
