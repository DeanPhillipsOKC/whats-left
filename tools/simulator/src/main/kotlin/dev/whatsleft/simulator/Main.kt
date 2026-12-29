package dev.whatsleft.simulator

import dev.whatsleft.content.loadContent
import dev.whatsleft.model.EnemyKind
import java.io.File
import kotlin.system.exitProcess

/** Usage: `journal [file]` for what somebody played, or `[runs per bot] [first seed] [plain]`. With "plain", no bot uses what only one kind of building has, to see what it is worth. The same arguments always give the same report. */
fun main(args: Array<String>) {
    if (args.firstOrNull() == "journal") return readJournal(args.drop(1))
    val plain = args.lastOrNull() == "plain"
    val numbers = (if (plain) args.dropLast(1) else args.toList()).map { it.toLongOrNull() }
    val runs = numbers.getOrElse(0) { 1_000L }
    val firstSeed = numbers.getOrElse(1) { 1L }
    if (numbers.size > 2 || runs == null || firstSeed == null || runs !in 1..1_000_000) {
        System.err.println("Usage: journal [file], or [runs per bot, 1 to 1000000] [first seed] [plain]")
        exitProcess(2)
    }
    val content = loadContent()
    val simulator = Simulator(content)
    val results = Style.entries.associateWith { simulator.play(it, firstSeed..<firstSeed + runs, usesFeatures = !plain) }
    println(report(results) { content.buildings.getValue(it).name })
    val duels = Duels(content, 2_000)
    println("\nOne of the dead, one way to deal with it: health lost + noise made")
    println("%-10s".format("") + Way.entries.joinToString("") { "%14s".format(it.name.lowercase()) })
    for (kind in EnemyKind.entries) {
        println("%-10s".format(kind.name.lowercase()) + Way.entries.joinToString("") { way -> duels.fight(kind, way).run { "%14s".format("%.1f + %.0f".format(health, noise)) } })
    }
    if (results.values.flatten().any { it.isBroken }) exitProcess(1)
}

/** Plays a shared journal again, and says for each raid how hard it was, how the luck was, and what each turn cost. */
private fun readJournal(args: List<String>) {
    val file = args.singleOrNull()?.let(::File)
    if (file?.isFile != true) {
        System.err.println("Usage: journal [file]")
        exitProcess(2)
    }
    println(JournalReader(loadContent()).report(file.readLines()))
}
