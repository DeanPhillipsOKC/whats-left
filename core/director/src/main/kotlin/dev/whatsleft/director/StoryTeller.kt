package dev.whatsleft.director

import dev.whatsleft.content.GameContent
import dev.whatsleft.model.Building
import dev.whatsleft.model.Dead
import dev.whatsleft.model.Door
import dev.whatsleft.model.Mood
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.Place
import dev.whatsleft.model.Raid
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.Room
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.box

/** Who was in a building and what happened. It is written once, before the raid, and never changes. */
data class BuildingStory(val opening: String, val rooms: Map<RoomId, String>)

/** Something the survivor notices on entering a room. With a [door], [text] has a slot for that door's name. */
data class Sense(val text: String, val door: PassageId?)

/** Tells about a raid with hand-written text. It reads the state and never changes it. Pass in the stories stream. */
class StoryTeller(private val content: GameContent) {
    private val stories = content.stories

    /** Every room gets a line now, so what the survivor does later cannot change it. */
    fun tell(building: Building, random: RandomStream): BuildingStory {
        val story = random.pick(stories.buildings.filter { it.building == building.type })
        val used = mutableSetOf<String>()
        val rooms = building.rooms.associate { room ->
            val own = story.rooms[room.type].orEmpty().filter { it !in used }
            val lines = own.ifEmpty {
                val usual = stories.rooms.getValue(room.type)
                usual.filter { it !in used }.ifEmpty { usual }
            }
            room.id to random.pick(lines).also { used += it }
        }
        return BuildingStory(story.opening, rooms)
    }

    /**
     * What the survivor notices in the room they are now in, or null. The dead behind a door come first,
     * because the map already shows the ones in here.
     */
    fun sense(raid: Raid, random: RandomStream): Sense? {
        behindADoor(raid, random)?.let { return it }
        val here = dead(raid)[raid.room].orEmpty()
        val lines = when {
            here.any { it.mood != Mood.ASLEEP } -> stories.here.awake
            here.isNotEmpty() -> stories.here.asleep
            else -> return null
        }
        return Sense(random.pick(lines), door = null)
    }

    /** All of them that anybody could know of, by the room they are in. One in a doorway is in neither. */
    private fun dead(raid: Raid): Map<RoomId, List<Dead>> {
        val rooms = raid.building.rooms
        return raid.crowd?.dead.orEmpty().filter { !it.isHidden }.mapNotNull { dead -> rooms.firstOrNull { it.holds(dead.at) }?.let { it.id to dead } }.groupBy({ it.first }, { it.second })
    }

    /** Only for rooms the map does not show yet. */
    private fun behindADoor(raid: Raid, random: RandomStream): Sense? {
        val unseen = raid.building.rooms.filter { !it.seen }.map { it.id }
        val dead = dead(raid)
        val behind = raid.building.passages.filterIsInstance<Door>().mapNotNull { door ->
            val beyond = when (raid.room) {
                door.from -> door.to
                door.to -> door.from
                else -> null
            }
            if (beyond in unseen) dead[beyond]?.let { door.id to it } else null
        }
        if (behind.isEmpty() || random.nextInt(100) >= stories.clues.percent) return null
        val (door, enemies) = random.pick(behind)
        val lines = if (random.pick(enemies).mood != Mood.ASLEEP) stories.clues.awake else stories.clues.asleep
        return Sense(random.pick(lines), door)
    }
}

private fun <T> RandomStream.pick(list: List<T>): T = list[nextInt(list.size)]

private fun Room.holds(place: Place): Boolean = (under != null) == place.below && area.box().run { place.x in x + 1..<right && place.y in y + 1..<bottom }
