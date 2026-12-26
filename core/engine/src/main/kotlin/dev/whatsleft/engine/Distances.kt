package dev.whatsleft.engine

import dev.whatsleft.model.Building
import dev.whatsleft.model.Passage
import dev.whatsleft.model.RoomId

/** Rooms to walk through from [start] to each room, going only through what [canPass] allows. */
internal fun distancesFrom(start: RoomId, building: Building, canPass: (Passage) -> Boolean): Map<RoomId, Int> {
    val passages = building.passages.filter(canPass)
    val distances = mutableMapOf(start to 0)
    val queue = ArrayDeque(listOf(start))
    while (queue.isNotEmpty()) {
        val room = queue.removeFirst()
        for (passage in passages) {
            val next = when (room) {
                passage.from -> passage.to
                passage.to -> passage.from
                else -> null
            }
            if (next != null && next !in distances) {
                distances[next] = distances.getValue(room) + 1
                queue += next
            }
        }
    }
    return distances
}
