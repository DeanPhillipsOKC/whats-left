package dev.whatsleft.simulator

import dev.whatsleft.content.loadContent
import kotlin.system.exitProcess

/** Usage: `[raids per bot] [first seed]`. The same arguments always give the same report. */
fun main(args: Array<String>) {
    val numbers = args.map { it.toLongOrNull() }
    val raids = numbers.getOrElse(0) { 10_000L }
    val firstSeed = numbers.getOrElse(1) { 1L }
    if (args.size > 2 || raids == null || firstSeed == null || raids !in 1..1_000_000) {
        System.err.println("Usage: [raids per bot, 1 to 1000000] [first seed]")
        exitProcess(2)
    }
    val content = loadContent()
    val simulator = Simulator(content)
    val results = Style.entries.associateWith { simulator.play(it, firstSeed..<firstSeed + raids) }
    println(report(results) { content.buildings.getValue(it.building).name })
    if (results.values.flatten().any { it.isBroken }) exitProcess(1)
}
