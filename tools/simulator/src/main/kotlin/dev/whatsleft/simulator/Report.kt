package dev.whatsleft.simulator

import dev.whatsleft.model.BuildingTypeId
import java.util.Locale

private val RAID_HEADINGS = listOf("Raids", "Died", "Turns", "Peak noise", "Loot found", "For energy", "No use yet", "Energy spent", "Restored", "Ran dry")

/** Few runs get further than this, so later buildings have no table of their own. */
private const val PLACES = 8

/** The results as text: how far the runs got, then the first buildings of a run, and then each type of building. */
fun report(results: Map<Style, List<RunResult>>, nameOf: (BuildingTypeId) -> String): String = buildString {
    appendLine("${number(results.values.maxOf { it.size })} runs by each bot, on the same seeds")
    appendLine("Averages, with the middle 80% in brackets. Loot is items, not counting keys.")
    appendRuns(results)
    for (place in 0..<minOf(PLACES, results.values.flatten().maxOf { it.raids.size })) {
        appendRaids("Building ${place + 1}", results) { index, _ -> index == place }
    }
    for (risky in listOf(false, true)) {
        appendRaids(if (risky) "Risky" else "Usual", results) { _, raid -> raid.risky == risky }
    }
    for (type in results.values.flatten().flatMap { it.raids }.map { it.building }.distinct().sortedBy(nameOf)) {
        appendRaids(nameOf(type), results) { _, raid -> raid.building == type }
    }
    appendLine()
    append(problems(results))
}

/** The runs that should be impossible, with what is needed to play them again. */
private fun problems(results: Map<Style, List<RunResult>>): String {
    val broken = results.flatMap { (style, runs) -> runs.filter { it.isBroken }.map { style to it } }
    if (broken.isEmpty()) return "Every run ended, and none ran out of legal actions."
    return broken.joinToString("\n", prefix = "PROBLEM: runs that went wrong: ${number(broken.size)}\n") { (style, run) ->
        "  ${run.ending} in building ${run.raids.size} after ${run.turns} turns: ${style.name.lowercase()}, seed ${run.seed}"
    }
}

val RunResult.isBroken: Boolean get() = ending == Ending.STUCK || ending == Ending.NEVER_ENDED
val RunResult.turns: Int get() = raids.sumOf { it.turns }

private fun StringBuilder.appendRuns(results: Map<Style, List<RunResult>>) {
    val most = minOf(PLACES, results.values.flatten().maxOf { it.raids.size })
    val recipes = results.values.flatten().flatMap { it.couldMake }.distinct().sorted()
    val headings = (2..most).map { "Entered $it" } + listOf("Entered", "Score", "Best score", "Starved", "Health paid", "Turns", "Loot found", "Damage taken", "Wore armor", "Armor stopped") +
        recipes.map { "Could ${it.lowercase()}" }
    appendTable(listOf("Whole runs") + headings, results) { runs ->
        fun share(matches: (RunResult) -> Boolean) = percent(runs.count(matches), runs.size)
        (2..most).map { place -> share { it.raids.size >= place } } + listOf(
            spread(runs.map { it.raids.size }),
            spread(runs.map { it.score }),
            number(runs.maxOf { it.score }),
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

/** Only the raids that [matches] picks, by their place in the run. */
private fun StringBuilder.appendRaids(
    title: String,
    results: Map<Style, List<RunResult>>,
    matches: (index: Int, raid: RaidResult) -> Boolean,
) = appendTable(
    listOf(title) + RAID_HEADINGS,
    results.mapValues { (_, runs) -> runs.flatMap { it.raids.filterIndexed(matches) } },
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
    )
}

/** One row for each bot that has any results. */
private fun <T> StringBuilder.appendTable(headings: List<String>, results: Map<Style, List<T>>, cells: (List<T>) -> List<String>) {
    val rows = listOf(headings) + results.filterValues { it.isNotEmpty() }.map { (style, those) ->
        listOf(style.name.lowercase().replaceFirstChar(Char::uppercase)) + cells(those)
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
