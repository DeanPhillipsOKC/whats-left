package dev.whatsleft.model

import kotlinx.serialization.Serializable

/**
 * One repeatable sequence of random numbers.
 *
 * This is SplitMix64, written out here because Kotlin's own generator may change between versions
 * and would then break saved games. [position] is all there is to save.
 */
class RandomStream(position: Long) {
    var position: Long = position
        private set

    fun nextLong(): Long {
        position += STEP
        var z = position
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }

    /** An even pick from 0 up to, but not including, [bound]. */
    fun nextInt(bound: Int): Int {
        require(bound > 0) { "The bound must be above 0, got $bound" }
        while (true) {
            val bits = nextLong() ushr 1
            val pick = bits % bound
            // Overflow means the pick came from the short last block, which would favour low numbers.
            if (bits - pick + (bound - 1) >= 0) return pick.toInt()
        }
    }

    private companion object {
        const val STEP = -0x61c8864680b583ebL
    }
}

/**
 * The game's four streams. Drawing from one never moves another, so an extra loot roll cannot
 * change the city or the next fight. The streams move as they are used; [positions] saves them.
 */
class RandomStreams(start: StreamPositions) {
    val city = RandomStream(start.city)
    val loot = RandomStream(start.loot)
    val combat = RandomStream(start.combat)
    val stories = RandomStream(start.stories)

    fun positions() = StreamPositions(
        city = city.position,
        loot = loot.position,
        combat = combat.position,
        stories = stories.position,
    )

    companion object {
        fun fromSeed(seed: Long): RandomStreams {
            // The draw order fixes each stream's start. A new stream must be drawn last.
            val starts = RandomStream(seed)
            return RandomStreams(
                StreamPositions(
                    city = starts.nextLong(),
                    loot = starts.nextLong(),
                    combat = starts.nextLong(),
                    stories = starts.nextLong(),
                ),
            )
        }
    }
}

@Serializable
data class StreamPositions(val city: Long, val loot: Long, val combat: Long, val stories: Long)

fun <T> RandomStream.shuffled(list: List<T>): List<T> {
    val result = list.toMutableList()
    for (last in result.lastIndex downTo 1) {
        val other = nextInt(last + 1)
        result[last] = result[other].also { result[other] = result[last] }
    }
    return result
}
