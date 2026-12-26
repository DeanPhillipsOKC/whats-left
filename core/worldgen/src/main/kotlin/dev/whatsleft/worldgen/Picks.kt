package dev.whatsleft.worldgen

import dev.whatsleft.content.Span
import dev.whatsleft.model.RandomStream

internal fun RandomStream.pick(span: Span): Int = span.min + nextInt(span.max - span.min + 1)

internal fun <T> RandomStream.pick(list: List<T>): T = list[nextInt(list.size)]

internal fun <T> RandomStream.pickWeighted(list: List<T>, weight: (T) -> Int): T {
    var left = nextInt(list.sumOf(weight))
    return list.first {
        left -= weight(it)
        left < 0
    }
}

internal fun RandomStream.chance(percent: Int): Boolean = nextInt(100) < percent

internal fun <T> RandomStream.shuffled(list: List<T>): List<T> {
    val result = list.toMutableList()
    for (last in result.lastIndex downTo 1) {
        val other = nextInt(last + 1)
        result[last] = result[other].also { result[other] = result[last] }
    }
    return result
}
