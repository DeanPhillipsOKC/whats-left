package dev.whatsleft.engine

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.engine.gear.GearAction
import dev.whatsleft.engine.gear.GearEvent
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.home.HomeEvent
import dev.whatsleft.engine.home.SideVisit
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.indoors.IndoorEvent
import dev.whatsleft.engine.indoors.Interruption
import dev.whatsleft.engine.indoors.Line
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.town.TownAction
import dev.whatsleft.engine.town.TownEvent
import dev.whatsleft.model.*
import java.lang.reflect.Modifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString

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

    override fun cost(action: TuneAction, state: GameState, content: GameContent) = ActionCost(turns = 0, noise = 10)

    override fun price(action: TuneAction, state: GameState, content: GameContent) = priceOf(1, state.survivor)

    override fun chance(action: TuneAction, state: GameState, content: GameContent) = 40

    override fun Draft.perform(action: TuneAction, turn: Turn) = when (action) {
        is TuneAction.Whistle -> record(TuneEvent.Whistled(action.times))
    }
}

/** Every kind of action there is. It stops when a part is missing. */
internal val everyAction: Set<Class<*>> = listOf(FightAction::class, IndoorAction::class, HomeAction::class, TownAction::class, GearAction::class).also { check(it.size == PARTS.size) }
    .flatMap { it.java.kinds() }.toSet()

/** Everything that is one of these, also through another list of them. */
internal fun Class<*>.kinds(): List<Class<*>> = if (isSealed) permittedSubclasses.flatMap { it.kinds() } else listOf(this)

class PartsTest : RaidTest() {
    /** Done when, W-94. All of it is in the part above, and its place in this list. */
    @Test
    fun `a new action needs its part and a place in the list, and nothing else`() {
        val parts = PARTS + TunePart
        val whistling = Engine(content, neighborhood, parts)
        val state = start()
        val whistle = TuneAction.Whistle(2)
        assertEquals(engine.legalActions(state) + whistle, whistling.legalActions(state))
        assertEquals(ActionCost(0, 10) to 40, whistling.cost(state, whistle) to whistling.chance(state, whistle))
        val step = whistling.reduce(state, whistle, RandomStreams.fromSeed(1))
        // It is paid for and it happens.
        assertEquals(listOf(SharedEvent.EnergySpent(1, 0, Toll.DEED, state.you), TuneEvent.Whistled(2)), step.events)
        assertEquals(state.survivor.energy - 1, step.state.survivor.energy)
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
        FightAction.Walk(you, Place(12, 7)),
        FightAction.Strike(you, EnemyId(0)),
        FightAction.Shove(you, EnemyId(0)),
        FightAction.Shoot(you, EnemyId(0)),
        FightAction.Special(you, MoveId("move.hook_leg"), EnemyId(0)),
        FightAction.ThrowAt(you, bandage, EnemyId(0)),
        FightAction.ThrowTo(you, bandage, Place(12, 7)),
        FightAction.Call(you),
        FightAction.Guard(you),
        IndoorAction.Search(you, SearchCare.CAREFUL),
        IndoorAction.Use(you, bandage),
        IndoorAction.Make(you, boardUp),
        IndoorAction.OpenPrize(you),
        IndoorAction.UseFeature(you),
        IndoorAction.Hold(you, knife),
        IndoorAction.Wear(you, gloves),
        IndoorAction.TakeOff(you, gloves),
        IndoorAction.Drop(you, bandage),
        IndoorAction.PickUp(you, bandage),
        IndoorAction.Unlock(you, PassageId(2)),
        IndoorAction.PickLock(you, PassageId(2)),
        IndoorAction.Force(you, PassageId(2)),
        IndoorAction.SmashWindow(you, PassageId(4)),
        IndoorAction.Shut(you, PassageId(1)),
        IndoorAction.Open(you, PassageId(1)),
        IndoorAction.BoardUp(you, PassageId(1)),
        IndoorAction.TakeDownBoards(you, PassageId(1)),
        IndoorAction.Leave(you, PassageId(0)),
        IndoorAction.PullOver(you, RoomId(2), index = 3),
        IndoorAction.BringAlong(you),
        IndoorAction.LeaveBehind(you),
        IndoorAction.TakePack(you, index = 0),
        IndoorAction.LieLow,
        IndoorAction.Shout(Order.SEARCH, to = SurvivorId(2)),
        IndoorAction.HelpUp(you, SurvivorId(2)),
        IndoorAction.Wait,
        HomeAction.Sleep,
        GearAction.UseItem(bandage),
        GearAction.HoldItem(knife),
        GearAction.WearItem(gloves),
        GearAction.TakeOffItem(gloves),
        TownAction.GoOut(BuildingId(4)),
        TownAction.GoHome,
        GearAction.PutAway(bandage),
        work("nap"),
        work("cook", bandage),
        HomeAction.MoveIn,
        HomeAction.WakeUp,
        HomeAction.GoOnAs(SurvivorId(2)),
        HomeAction.AllowFalls(0),
        HomeAction.Settle(BackgroundId("background.nurse")),
        GearAction.TakeAlong(bandage),
        HomeAction.Learn(SkillId("skill.tough")),
    )

    private val events = listOf<GameEvent>(
        RaidEvent.TurnPassed(12),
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
        RaidEvent.NoiseMade(you, 7, Sound.BLOW),
        RaidEvent.NoiseChanged(29, 31),
        RaidEvent.NoiseThresholdCrossed(30, Noise(Sound.BLOW, you)),
        RaidEvent.ArrivalExpected(Arrival(PassageId(0), turn = 17, to = Place(4, 5))),
        RaidEvent.ArrivalReached(Arrival(PassageId(0), turn = 17)),

        SharedEvent.OddsRolled(FightAction.Strike(you, EnemyId(1)), chance = 70, success = true),
        GearEvent.ItemUsed(bandage),
        GearEvent.ItemHeld(knife),
        GearEvent.ItemWorn(gloves),
        GearEvent.ItemTakenOff(gloves),
        SharedEvent.SurvivorRestored(health = 2, energy = 0, SurvivorId(1)),
        FightEvent.PersonWalked(you, listOf(Place(12, 7), Place(12, 8))),
        FightEvent.PersonGuards(you),
        FightEvent.PersonStruck(FightAction.Strike(you, EnemyId(1))),
        FightEvent.PersonCalled(you, listOf(EnemyId(1))),
        FightEvent.DeadHurt(EnemyId(1), 2, dies = false),
        FightEvent.DeadPushed(EnemyId(1), Place(12, 7)),
        FightEvent.Thrown(you, bandage, Place(12, 7), EnemyId(1)),
        FightEvent.DeadFell(EnemyId(1)),
        FightEvent.DeadGotUp(EnemyId(1)),
        FightEvent.DeadNoticed(EnemyId(1), you),
        FightEvent.DeadLost(EnemyId(1)),
        FightEvent.DeadWalked(EnemyId(1), listOf(Place(12, 7, below = true))),
        FightEvent.PersonBitten(you, EnemyId(1), 2, blocked = 1),
        FightEvent.BiteStopped(you, EnemyId(1)),
        FightEvent.DeadBurst(EnemyId(1)),
        FightEvent.PersonHurt(you, EnemyId(1), 2),
        FightEvent.PersonFell(you),
        FightEvent.TechniqueLearned(you, MoveId("move.hook_leg"), knife),
        IndoorEvent.Stopped(Interruption.WOKE, EnemyId(1), turnsLeft = 2),
        IndoorEvent.DeadHeard(EnemyId(1)),
        IndoorEvent.DeadStirred(EnemyId(1)),
        IndoorEvent.SearchedAt(you, listOf(Place(3, 4)), Place(2, 4)),
        IndoorEvent.DeadScreamed(EnemyId(1)),
        IndoorEvent.DeadFreed(EnemyId(1), EnemyKind.SHAMBLER, Place(12, 7)),
        IndoorEvent.PulledOver(you, RoomId(1), index = 2),
        IndoorEvent.BoardsPutUp(PassageId(1), half = true),
        IndoorEvent.PersonJumped(you, 2),
        IndoorEvent.PersonLeft(you, PassageId(1)),
        IndoorEvent.PersonFound("Nora", RoomId(1)),
        IndoorEvent.PersonJoined(SurvivorId(2)),
        IndoorEvent.PersonLeftBehind("Nora"),
        IndoorEvent.Shouted(Order.OUT),
        IndoorEvent.Said(SurvivorId(2), Line.HURT),
        IndoorEvent.PersonGave(SurvivorId(2), listOf(ItemStack(bandage, 1))),
        IndoorEvent.PersonStands(SurvivorId(2), Place(3, 4)),
        IndoorEvent.PersonLost("Nora", wasDown = true),
        IndoorEvent.SaidGoodbye("Nora", listOf(ItemStack(bandage, 1))),
        IndoorEvent.DeadCameIn(EnemyId(1), EnemyKind.RUNNER, Place(12, 7), PassageId(0)),
        RaidEvent.FeatureUsed(RoomId(1)),
        RaidEvent.AlarmRang(RoomId(1)),
        RaidEvent.RoomBurned(RoomId(1)),
        HomeEvent.SkillLearned(SkillId("skill.tough")),
        RaidEvent.SurvivorFell(SurvivorId(1), RoomId(1), by = "Nora"),
        IndoorEvent.PackTaken(you, "Nora", listOf(ItemStack(bandage, 1)), emptyList()),
        HomeEvent.WokeUp(you, by = null),
        HomeEvent.GoesOn(SurvivorId(2)),
        RaidEvent.SurvivorDied(SurvivorId(1), RoomId(1)),
        RaidEvent.SurvivorLeft(PassageId(0)),
        TownEvent.BuildingEntered(BuildingId(4)),
        TownEvent.CameHome(6),
        HomeEvent.HoursPassed(2),
        HomeEvent.WorkDone(SurvivorId(2), JobId("job.tend")),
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
        HomeEvent.Settled(you, BackgroundId("background.nurse")),
        HomeEvent.WeaponImproved(knife),
        HomeEvent.ItemMade(knife),
        HomeEvent.FenceBuilt(2),
        GearEvent.ItemTakenAlong(bandage),
        RaidEvent.DoorShut(PassageId(1)),
        SharedEvent.EnergySpent(energy = 1, health = 2, Toll.CLOCK, SurvivorId(1)),
    )

    private val news = listOf(RaidEvent::class, FightEvent::class, IndoorEvent::class, HomeEvent::class, TownEvent::class, GearEvent::class, SharedEvent::class)

    @Test
    fun `every action and event survives JSON`() {
        // Java's list of permitted types catches a new action or event missing from the samples.
        assertEquals(everyAction, actions.map { it.javaClass }.toSet<Any>())
        assertEquals(news.flatMap { it.java.kinds() }.toSet(), events.map { it.javaClass }.toSet<Any>())
        assertEquals(actions, GameJson.decodeFromString<List<GameAction>>(GameJson.encodeToString(actions)))
        assertEquals(events, GameJson.decodeFromString<List<GameEvent>>(GameJson.encodeToString(events)))
    }

    @Test
    fun `saved names do not depend on class names`() {
        assertEquals("""{"type":"step_to","who":1,"to":{"x":12,"y":7}}""", GameJson.encodeToString(actions.first()))
    }

    @Test
    fun `actions and events are immutable`() {
        val mutable = (actions + events).map { it.javaClass }.flatMap { it.declaredFields.toList() }.filter { !Modifier.isFinal(it.modifiers) && !it.isSynthetic }
        assertEquals(emptyList(), mutable)
    }
}
