package dev.whatsleft.simulator

import dev.whatsleft.content.loadContent
import kotlin.system.exitProcess

/** Usage: `[runs per bot] [first seed]`. The same arguments always give the same report. */
fun main(args: Array<String>) {
    val numbers = args.map { it.toLongOrNull() }
    val runs = numbers.getOrElse(0) { 10_000L }
    val firstSeed = numbers.getOrElse(1) { 1L }
    if (args.size > 2 || runs == null || firstSeed == null || runs !in 1..1_000_000) {
        System.err.println("Usage: [runs per bot, 1 to 1000000] [first seed]")
        exitProcess(2)
    }
    val content = loadContent()
    val simulator = Simulator(content)
    val results = Style.entries.associateWith { simulator.play(it, firstSeed..<firstSeed + runs) }
    println(report(results) { content.buildings.getValue(it).name })
    if (results.values.flatten().any { it.isBroken }) exitProcess(1)
}
