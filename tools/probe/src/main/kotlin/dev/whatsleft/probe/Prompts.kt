package dev.whatsleft.probe

import kotlin.random.Random

/** Lengths assume about four letters to a token. The report shows the real count. */
enum class PromptSize(val label: String, val letters: Int) {
    SMALL("small", 800),
    MEDIUM("medium", 2_400),

    /** About 1,200 tokens, the input budget in docs/architecture.md. */
    LARGE("large", 4_800),
}

/** The output budget in docs/architecture.md. */
const val MAX_OUTPUT_TOKENS = 500

/**
 * A request shaped like the game's encounters. Each [number] gives different text from the first
 * line on, so the model cannot save time by reusing its work on an earlier prompt.
 */
fun storyPrompt(size: PromptSize, number: Int): String {
    val random = Random(number)
    val facts = generateSequence(1) { it + 1 }.map { "F$it ${fact(random)}" }.iterator()
    return buildString {
        appendLine("Request $number.")
        appendLine("PLACE  Stairwell, ${PLACES.random(random)}")
        appendLine("CAST   ${PEOPLE.shuffled(random).take(3).joinToString()}")
        appendLine("SLOTS  A Give medicine. B Talk them down. C Force the door. D Leave.")
        appendLine("FACTS")
        while (length < size.letters - TASK.length) appendLine(facts.next())
        append(TASK)
    }
}

private fun fact(random: Random): String {
    val (first, second) = PEOPLE.shuffled(random)
    return "On day ${random.nextInt(1, 30)}, $first ${DEEDS.random(random)} $second at ${PLACES.random(random)}."
}

private const val TASK =
    "Write a grounded, sad scene for a zombie survival game in three sentences, using at least one fact. " +
        "Then write four choices, one for each slot. Give each choice a button label of at most six words, " +
        "one sentence for when it works and one sentence for when it fails."

private val PEOPLE = listOf("Mara", "Theo", "Inez", "Walt", "Priya", "Osk", "June", "Caleb", "Ruth", "Dima")

private val PLACES = listOf(
    "Alder Street Pharmacy",
    "the Quarry Road garage",
    "Saint Brigid's clinic",
    "the flooded laundromat",
    "Pike Street school",
    "the bus depot",
    "the Harrow flats",
    "the relay station",
)

private val DEEDS = listOf(
    "took water from",
    "promised to come back for",
    "hid two boxes of bandages with",
    "braced the door against",
    "shared the last tin of peaches with",
    "stole a coat from",
    "was bitten while carrying",
    "traded a flashlight to",
)
