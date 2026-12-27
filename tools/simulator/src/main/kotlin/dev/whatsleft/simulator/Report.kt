package dev.whatsleft.simulator

import java.util.Locale

private val HEADINGS = listOf("Died", "Turns", "Peak noise", "Loot found", "For stamina", "No use yet", "Carried out")

/** The results as text: every building together, and then each on its own. */
fun report(results: Map<Style, List<RaidResult>>, buildingName: (RaidResult) -> String): String = buildString {
    val raids = results.values.maxOf { it.size }
    appendLine("${number(raids)} raids by each bot, on the same seeds")
    appendLine("Averages per raid, with the middle 80% of raids in brackets. Loot is items, not counting keys.")
    appendLine("Those who died carried out 0.")
    appendTable("All buildings", results)
    val names = results.values.flatten().map(buildingName).distinct().sorted()
    for (name in names) {
        appendTable(name, results.mapValues { (_, raids) -> raids.filter { buildingName(it) == name } })
    }
    appendLine()
    append(problems(results))
}

/** The raids that should be impossible, with what is needed to play them again. */
private fun problems(results: Map<Style, List<RaidResult>>): String {
    val broken = results.flatMap { (style, raids) -> raids.filter { it.isBroken }.map { style to it } }
    if (broken.isEmpty()) return "Every raid ended, and none ran out of legal actions."
    return broken.joinToString("\n", prefix = "PROBLEM: raids that went wrong: ${number(broken.size)}\n") { (style, raid) ->
        "  ${raid.ending} after ${raid.turns} turns: ${style.name.lowercase()}, ${raid.building.value}, seed ${raid.seed}"
    }
}

val RaidResult.isBroken: Boolean get() = ending == Ending.STUCK || ending == Ending.NEVER_ENDED

private fun StringBuilder.appendTable(title: String, results: Map<Style, List<RaidResult>>) {
    val rows = listOf(listOf(title) + HEADINGS) + results.filterValues { it.isNotEmpty() }.map { (style, raids) ->
        listOf(
            style.name.lowercase().replaceFirstChar(Char::uppercase),
            "%.1f%%".format(Locale.ROOT, 100.0 * raids.count { it.ending == Ending.DIED } / raids.size),
            spread(raids.map { it.turns }),
            spread(raids.map { it.peakNoise }),
            spread(raids.map { it.found }),
            average(raids.map { it.foundForStamina }),
            average(raids.map { it.foundWithNoUse }),
            spread(raids.map { it.carriedOut }),
        )
    }
    val widths = rows.first().indices.map { column -> rows.maxOf { it[column].length } }
    appendLine()
    for (row in rows) {
        appendLine(
            row.mapIndexed { column, cell ->
                if (column == 0) cell.padEnd(widths[column]) else cell.padStart(widths[column])
            }.joinToString("   "),
        )
    }
}

/** The average, then the values a tenth of the way in from each end. */
private fun spread(values: List<Int>): String {
    val sorted = values.sorted()
    val low = sorted[(sorted.size - 1) / 10]
    val high = sorted[(sorted.size - 1) * 9 / 10]
    return "%.1f (%d-%d)".format(Locale.ROOT, values.average(), low, high)
}

private fun average(values: List<Int>): String = "%.2f".format(Locale.ROOT, values.average())

private fun number(value: Int) = "%,d".format(Locale.ROOT, value)
