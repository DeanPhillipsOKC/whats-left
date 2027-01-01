package dev.whatsleft.director

import dev.whatsleft.content.DOOR_SLOT
import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.model.*
import dev.whatsleft.testing.many
import dev.whatsleft.worldgen.RaidGenerator
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StoryTellerTest {
    private val content = loadContent()
    private val stories = content.stories
    private val teller = StoryTeller(content)
    private val engine = Engine(content, RaidGenerator(content))

    private fun raid(seed: Long, type: BuildingTypeId) = RaidGenerator(content).start(seed, type).state.raid

    private fun tell(seed: Long, type: BuildingTypeId) =
        teller.tell(raid(seed, type).building, RandomStreams.fromSeed(seed).stories)

    @Test
    fun `every room has a line that fits it, and no two are the same`() {
        content.buildings.keys.flatMap { type -> (1L..many(deep = 2_000, everyday = 100)).map { type to it } }.parallelStream().forEach { (type, seed) ->
            val building = raid(seed, type).building
            val story = teller.tell(building, RandomStreams.fromSeed(seed).stories)
            val template = stories.buildings.single { it.opening == story.opening }
            assertEquals(type, template.building)
            val rooms = building.rooms
            assertEquals(rooms.map { it.id }.toSet(), story.rooms.keys)
            assertEquals(rooms.size, story.rooms.values.toSet().size, "${type.value} from seed $seed")
            for (room in rooms) {
                assertTrue(story.rooms[room.id] in template.rooms[room.type].orEmpty() + stories.rooms.getValue(room.type))
            }
            // The story leaves its traces wherever it has any.
            for ((room, lines) in template.rooms) {
                if (rooms.any { it.type == room }) assertTrue(lines.any { it in story.rooms.values })
            }
        }
    }

    @Test
    fun `the same seed gives the same story, and every story turns up`() {
        for (type in content.buildings.keys) {
            for (seed in 1L..many(deep = 200, everyday = 50)) assertEquals(tell(seed, type), tell(seed, type))
            val told = (1L..500L).map { tell(it, type).opening }.toSet()
            assertEquals(stories.buildings.filter { it.building == type }.map { it.opening }.toSet(), told)
        }
    }

    private fun Raid.roomOf(dead: Dead): RoomId? = building.rooms.firstOrNull { room ->
        (room.under != null) == dead.at.below && room.area.box().run { dead.at.x in x + 1..<right && dead.at.y in y + 1..<bottom }
    }?.id

    private fun Raid.beyond(door: PassageId): Room {
        val passage = building.passages.single { it.id == door }
        assertTrue(passage is Door)
        assertTrue(room == passage.from || room == passage.to, "The door is not in this room")
        val other = if (passage.from == room) passage.to else passage.from
        return building.rooms.single { it.id == other }
    }

    @Test
    fun `everything noticed is true, through whole raids`() {
        val told = ConcurrentHashMap.newKeySet<String>()
        content.buildings.keys.flatMap { type -> (1L..many(deep = 500, everyday = 60)).map { type to it } }.parallelStream().forEach { (type, seed) ->
            val start = RaidGenerator(content).start(seed, type)
            val random = RandomStreams(start.random)
            val dice = RandomStream(seed)
            var state = engine.withPlaces(start.state, random)
            var entered = true
            while (true) {
                val raid = state.raid
                if (entered && raid.status == RaidStatus.ACTIVE) teller.sense(raid, random.stories)?.let { sense ->
                    told += sense.text
                    val door = sense.door
                    val where = if (door == null) raid.room else raid.beyond(door).id
                    val there = raid.crowd!!.dead.filter { raid.roomOf(it) == where }
                    assertEquals(door != null, DOOR_SLOT in sense.text)
                    if (door != null) assertTrue(!raid.beyond(door).seen)
                    when (sense.text) {
                        in stories.clues.awake, in stories.here.awake -> assertTrue(there.any { it.mood != Mood.ASLEEP })
                        in stories.clues.asleep, in stories.here.asleep -> assertTrue(there.any { it.mood == Mood.ASLEEP })
                        else -> error("Unknown text: ${sense.text}")
                    }
                }
                if (state.isOver || state.hasFallen || !state.isInside || state.turn > 100) break
                val actions = engine.legalActions(state).let { all -> all.filter { it !is IndoorAction.Leave }.ifEmpty { all } }
                // Half of the time somewhere else, or it would never see much of the building.
                val places = if (dice.nextInt(2) == 0) emptyList() else engine.ways(state, state.you).places.toList()
                val walk = if (places.isEmpty()) null else FightAction.Walk(state.you, places[dice.nextInt(places.size)])
                val action = walk?.takeIf { engine.isLegal(state, it) } ?: actions[dice.nextInt(actions.size)]
                val step = engine.reduce(state, action, random)
                entered = step.state.raid.room != raid.room
                state = step.state
            }
        }
        val all = with(stories) { clues.awake + clues.asleep + here.awake + here.asleep }
        assertEquals(all.toSet(), told.toSet())
    }

    @Test
    fun `a clue comes about as often as the content says, so silence proves nothing`() {
        val type = content.buildings.keys.first()
        val start = raid(1, type)
        val door = start.building.passages.first { it is Door && it.to != null && (it.from == start.room || it.to == start.room) }
        val beyond = start.beyond(door.id).id
        val sleeper = Dead(EnemyId(0), EnemyKind.SLEEPER, start.building.rooms.single { it.id == beyond }.area.box().run { Place(x + 4, y + 4) }, Facing(0, 1), health = 3, Mood.ASLEEP, after = null)
        val quiet = start.copy(crowd = Crowd(emptyMap(), emptyList()))
        val raid = quiet.copy(crowd = Crowd(emptyMap(), listOf(sleeper)))
        val random = RandomStream(1)
        val heard = (1..10_000).count { teller.sense(raid, random) != null }
        assertTrue(heard / 100 in stories.clues.percent - 2..stories.clues.percent + 2, "$heard of 10,000")

        // Once the map shows the room, there is nothing left to hint at.
        val seen = raid.copy(
            building = start.building.copy(rooms = start.building.rooms.map { it.copy(seen = true) }),
        )
        assertTrue((1..100).all { teller.sense(seen, random) == null })
        assertTrue((1..100).all { teller.sense(quiet, random) == null })
    }
}
