package dev.whatsleft.simulator

import dev.whatsleft.model.BuildingTypeId
import java.util.Locale

private val RAID_HEADINGS = listOf("Raids", "Died", "Turns", "Peak noise", "Loot found", "For energy", "No use yet", "Energy spent", "Restored", "Ran dry", "Dead met", "Came after it", "Killed unknowing", "Health lost")

/** So many buildings are counted one by one. */
private const val PLACES = 8

/** The results as text: how long the runs lasted, and then each type of building. */
fun report(results: Map<String, List<RunResult>>, nameOf: (BuildingTypeId) -> String): String = buildString {
    appendLine("${number(results.values.maxOf { it.size })} runs by each bot, on the same seeds")
    appendLine("Averages, with the middle 80% in brackets. Loot is items, not counting keys.")
    appendRuns(results)
    appendEnds(results)
    appendCounts("Health lost in a raid", results) { it.hurt }
    appendCounts("Broken off in a raid", results) { tally -> tally.stops.mapKeys { (why, _) -> why.name.lowercase().replace('_', ' ').replaceFirstChar(Char::uppercase) } + ("Finished later" to tally.finished) }
    appendCounts("Done in a raid", results) { it.moves }
    for (danger in 1..3) appendRaids("Danger $danger", results) { it.danger == danger }
    for (type in results.values.flatten().flatMap { it.raids }.map { it.building }.distinct().sortedBy(nameOf)) {
        appendRaids(nameOf(type), results) { it.building == type }
    }
    appendLine()
    append(problems(results))
}

/** The runs that should be impossible, with what is needed to play them again. */
private fun problems(results: Map<String, List<RunResult>>): String {
    val unseen = results.values.flatten().sumOf { run -> run.raids.sumOf { it.tally.unseenBites } }
    if (unseen > 0) return "PROBLEM: bites that nobody could see coming: $unseen"
    val broken = results.flatMap { (style, runs) -> runs.filter { it.isBroken }.map { style to it } }
    if (broken.isEmpty()) return "Every run ended or reached the last day, and none ran out of legal actions."
    return broken.joinToString("\n", prefix = "PROBLEM: runs that went wrong: ${number(broken.size)}\n") { (style, run) ->
        "  ${run.ending} on day ${run.days} after ${run.turns} turns: ${style.lowercase()}, seed ${run.seed}"
    }
}

val RunResult.isBroken: Boolean get() = ending == Ending.STUCK || ending == Ending.NEVER_ENDED
val RunResult.turns: Int get() = raids.sumOf { it.turns }

private fun StringBuilder.appendRuns(results: Map<String, List<RunResult>>) {
    val most = minOf(PLACES, results.values.flatten().maxOf { it.raids.size })
    val recipes = results.values.flatten().flatMap { it.couldMake }.distinct().sorted()
    val headings = (2..most).map { "Entered $it" } + listOf("Entered", "Days", "Most days", "Alive", "Starved", "Health paid", "Turns", "Loot found", "Damage taken", "Wore armor", "Armor stopped") +
        recipes.map { "Could ${it.lowercase()}" }
    appendTable(listOf("Whole runs") + headings, results) { runs ->
        fun share(matches: (RunResult) -> Boolean) = percent(runs.count(matches), runs.size)
        (2..most).map { place -> share { it.raids.size >= place } } + listOf(
            spread(runs.map { it.raids.size }),
            spread(runs.map { it.days }),
            number(runs.maxOf { it.days }),
            share { it.ending == Ending.ALIVE },
            share { it.starved },
            average(runs.map { it.bled }),
            spread(runs.map { it.turns }),
            spread(runs.map { run -> run.raids.sumOf { it.found } }),
            average(runs.map { it.damageTaken }),
            share { it.woreArmor },
            average(runs.map { it.damageBlocked }),
        ) + recipes.map { recipe -> share { recipe in it.couldMake } }
    }
}

/** How the raids went for everybody in them. */
private fun StringBuilder.appendEnds(results: Map<String, List<RunResult>>) =
    appendTable(listOf("How raids end", "Raids", "With two") + Out.entries.map { it.title }, results.mapValues { (_, runs) -> runs.flatMap { it.raids } }) { raids ->
        val two = raids.count { it.tally.out != Out.ALONE && it.tally.out != Out.ALONE_DEAD }
        listOf(number(raids.size), percent(two, raids.size)) + Out.entries.map { out ->
            // Of those that were alone, or of those with two.
            val whole = if (out == Out.ALONE || out == Out.ALONE_DEAD) raids.size - two else two
            if (whole == 0) "-" else percent(raids.count { it.tally.out == out }, whole)
        }
    }

/** The average of each thing in a raid, one row for each thing and one column for each bot. */
private fun StringBuilder.appendCounts(title: String, results: Map<String, List<RunResult>>, counts: (Tally) -> Map<String, Int>) {
    val all = results.mapValues { (_, runs) -> runs.flatMap { it.raids }.map { counts(it.tally) } }.filterValues { it.isNotEmpty() }
    val sums = all.mapValues { (_, raids) -> raids.flatMap { it.entries }.groupingBy { it.key }.fold(0) { sum, entry -> sum + entry.value } }
    val names = sums.values.flatMap { it.keys }.distinct().sortedByDescending { name -> sums.values.sumOf { it[name] ?: 0 } }
    appendTable(listOf(title) + all.keys, names.associateWith { listOf(it) }) { (name) ->
        all.map { (bot, raids) -> "%.2f".format(Locale.ROOT, sums.getValue(bot).getOrDefault(name, 0).toDouble() / raids.size) }
    }
}

/** Only the raids that [matches] picks. */
private fun StringBuilder.appendRaids(
    title: String,
    results: Map<String, List<RunResult>>,
    matches: (RaidResult) -> Boolean,
) = appendTable(
    listOf(title) + RAID_HEADINGS,
    results.mapValues { (_, runs) -> runs.flatMap { it.raids.filter(matches) } },
) { raids ->
    listOf(
        number(raids.size),
        percent(raids.count { it.died }, raids.size),
        spread(raids.map { it.turns }),
        spread(raids.map { it.peakNoise }),
        spread(raids.map { it.found }),
        average(raids.map { it.foundForEnergy }),
        average(raids.map { it.foundWithNoUse }),
        average(raids.map { it.energySpent }),
        average(raids.map { it.energyRestored }),
        percent(raids.count { it.ranDry }, raids.size),
        average(raids.map { it.tally.met }),
        percent(raids.sumOf { it.tally.came }, raids.sumOf { it.tally.met }.coerceAtLeast(1)),
        percent(raids.sumOf { it.tally.unknowing }, raids.sumOf { it.tally.met }.coerceAtLeast(1)),
        average(raids.map { it.tally.lost }),
    )
}

/** One row for each bot that has any results. */
private fun <T> StringBuilder.appendTable(headings: List<String>, results: Map<String, List<T>>, cells: (List<T>) -> List<String>) {
    val rows = listOf(headings) + results.filterValues { it.isNotEmpty() }.map { (style, those) ->
        listOf(style) + cells(those)
    }
    val widths = headings.indices.map { column -> rows.maxOf { it[column].length } }
    appendLine()
    for (row in rows) {
        appendLine(
            row.mapIndexed { column, cell ->
                if (column == 0) cell.padEnd(widths[column]) else cell.padStart(widths[column])
            }.joinToString("   "),
        )
    }
}

private fun percent(part: Int, whole: Int): String = "%.1f%%".format(Locale.ROOT, 100.0 * part / whole)

/** The average, then the values a tenth of the way in from each end. */
private fun spread(values: List<Int>): String {
    val sorted = values.sorted()
    val low = sorted[(sorted.size - 1) / 10]
    val high = sorted[(sorted.size - 1) * 9 / 10]
    return "%.1f (%d-%d)".format(Locale.ROOT, values.average(), low, high)
}

private fun average(values: List<Int>): String = "%.2f".format(Locale.ROOT, values.average())

private fun number(value: Int) = "%,d".format(Locale.ROOT, value)

/** So many single raids by each bot at each danger: whether the dead come, and what it costs. */
fun dangers(simulator: Simulator, raids: Long): String = buildString {
    for (danger in 1..3) {
        val results = Style.entries.associate { style -> style.title to (1L..raids).toList().parallelStream().map { simulator.raid(style, danger, it) }.toList() }
        val moves = listOf("Strike", "Shove", "Guard", "Special", "ThrowAt")
        appendTable(listOf("Danger $danger", "Dead met", "Came after it", "Killed unknowing", "Health lost", "Went down", "Prize or loot", "Turns") + moves, results) { all ->
            val met = all.sumOf { it.tally.met }.coerceAtLeast(1)
            listOf(average(all.map { it.tally.met }), percent(all.sumOf { it.tally.came }, met), percent(all.sumOf { it.tally.unknowing }, met), average(all.map { it.tally.lost }), percent(all.count { it.died }, all.size), average(all.map { it.found }), average(all.map { it.turns })) +
                moves.map { move -> average(all.map { it.tally.moves[move] ?: 0 }) }
        }
    }
}
