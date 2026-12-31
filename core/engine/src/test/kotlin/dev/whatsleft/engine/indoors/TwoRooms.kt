package dev.whatsleft.engine.indoors

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.Step
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.engine.fight.FightPart
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.model.*
import dev.whatsleft.worldgen.RaidGenerator


internal val YOU = SurvivorId(1)
internal val MARA = SurvivorId(2)
internal val KNIFE = ItemTypeId("item.kitchen_knife")
internal val BANDAGE = ItemTypeId("item.bandage")
internal val BEANS = ItemTypeId("item.canned_beans")
internal val PEACHES = ItemTypeId("item.canned_peaches")

/** Two rooms side by side, each of 4 by 4 squares, with a door in the middle of the wall between them. */
abstract class TwoRooms {
    internal val content: GameContent = loadContent()
    internal val rules = content.rules.fight
    internal val generator = RaidGenerator(content)
    internal val engine = Engine(content, generator, listOf(FightPart, IndoorPart))
    internal val built = generator.start(1, BuildingTypeId("building.house")).state
    internal val careful = IndoorAction.Search(YOU, SearchCare.CAREFUL)
    internal val way = Door(PassageId(0), RoomId(0), RoomId(1), DoorState.UNLOCKED, key = null, WallSpot(3, 1, Side.RIGHT))

    internal fun dead(id: Int, x: Int, y: Int, kind: EnemyKind = EnemyKind.SHAMBLER, mood: Mood = Mood.HUNTING, facing: Facing = Facing(-1, 0)) =
        Dead(EnemyId(id), kind, Place(x, y), facing, rules.kinds.getValue(kind).health, mood, YOU.takeIf { mood == Mood.HUNTING })

    /** You are in the room on the left. Everybody of the [dead] who can be seen has been seen. */
    internal fun rooms(you: Place, vararg dead: Dead, door: Door = way, loot: List<ItemStack> = listOf(ItemStack(BEANS, 2), ItemStack(PEACHES, 1)), search: SearchState = SearchState.UNTOUCHED, mara: Place? = null): GameState {
        val first = built.raid.building.rooms.first().copy(id = RoomId(0), area = Area(0, 0, 4, 4), furniture = emptyList(), seen = true, loot = loot, search = search)
        val second = first.copy(id = RoomId(1), area = Area(4, 0, 4, 4), seen = false, loot = emptyList())
        val armed = built.survivor.copy(pack = listOf(ItemStack(KNIFE, 1), ItemStack(BANDAGE, 1)), inHand = KNIFE)
        val people = listOfNotNull(armed, mara?.let { armed.copy(id = MARA) }).associateBy { it.id }
        val stands = listOfNotNull(YOU to you, mara?.let { MARA to it }).associate { (id, at) -> id to Stand(at, Facing(1, 0)) }
        val building = built.raid.building.copy(rooms = listOf(first, second), passages = listOf(door), prize = built.raid.building.prize.copy(room = second.id))
        val state = built.copy(people = people, raid = built.raid.copy(building = building, room = first.id, enemies = emptyList(), nextEnemy = EnemyId(9), crowd = Crowd(stands, dead.toList()), team = people.keys.toList()))
        val seen = state.crowd().inView(content.groundOf(state.raid)).map { it.id }.toSet()
        return state.with { it.copy(met = seen) }
    }

    /** Where the first fall is the end. */
    internal fun GameState.mortal() = copy(home = home.copy(falls = 0))

    internal fun GameState.crowd() = raid.crowd!!

    internal fun GameState.with(change: (Crowd) -> Crowd) = copy(raid = raid.copy(crowd = change(crowd())))

    internal fun GameState.dead(id: Int) = crowd().dead.first { it.id == EnemyId(id) }

    internal fun GameState.room(id: Int = 0) = raid.building.rooms.first { it.id == RoomId(id) }

    internal fun GameState.does(action: GameAction, seed: Long = 1): Step = engine.reduce(this, action, RandomStreams.fromSeed(seed))

    /** A turn in which nobody does anything. */
    internal fun GameState.passes(seed: Long = 1): Step {
        val draft = Draft(this)
        draft.passTurn(content, RandomStreams.fromSeed(seed), Look(this, content.groundOf(raid)), Heed.WORKING)?.let(draft::record)
        return Step(draft.state, draft.events)
    }

    internal fun Step.stop() = events.filterIsInstance<IndoorEvent.Stopped>().singleOrNull()

    internal fun Step.turns() = events.count { it is RaidEvent.TurnPassed }

    internal fun Step.bites() = events.filterIsInstance<FightEvent.PersonBitten>()
}
