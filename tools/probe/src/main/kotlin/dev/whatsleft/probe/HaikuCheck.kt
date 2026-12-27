package dev.whatsleft.probe

/** W-13: is Haiku fast and reliable enough on the phone? The pass mark was set before this was written. */
class HaikuCheck(private val bench: Bench) : Proof {
    override val name = "Haiku speed and format"
    override val calls = SHORT + LONG

    private enum class Size(val label: String) { SHORT("short"), LONG("long") }

    /** [totalMs] is null when no whole reply came. [wrong] is null for valid JSON that fits. */
    private data class Try(
        val size: Size,
        val network: String,
        val firstTextMs: Long?,
        val totalMs: Long?,
        val cost: NanoDollars?,
        val wrong: String?,
    )

    override suspend fun run(): Boolean {
        val tries = mutableListOf<Try>()
        var ending = "stopped early"
        try {
            // Mixed, so a run stopped early still covers both.
            val order = List(LONG) { List(SHORT / LONG) { Size.SHORT } + Size.LONG }.flatten()
            for ((index, size) in order.withIndex()) {
                bench.awaitOnScreen()
                val number = tries.count { it.size == size } + 1
                val result = try {
                    send(size, number)
                } catch (e: AiError) {
                    bench.log("${index + 1}/$calls ${size.label}: ${e.code}${e.message?.let { ". $it" }.orEmpty()}")
                    if (e.problem == AiProblem.KEY || e.problem == AiProblem.LIMIT) {
                        ending = "ended by ${e.code}"
                        return false
                    }
                    tries += Try(size, bench.network(), null, null, null, e.code)
                    continue
                }
                tries += result
                bench.log("${index + 1}/$calls ${size.label}: ${result.line()}")
            }
            ending = "finished"
            return true
        } finally {
            bench.log("Summary ($ending)")
            summary(tries).forEach(bench.log)
        }
    }

    private suspend fun send(size: Size, number: Int): Try {
        // The clock is part of the prompt, so no two runs send the same one.
        val request = if (size == Size.SHORT) talk(number) else scene((bench.nowMs() % Int.MAX_VALUE).toInt())
        val network = bench.network()
        val start = bench.nowMs()
        var firstText: Long? = null
        val reply = bench.model.reply(request) { firstText = bench.nowMs() }
        val end = bench.nowMs()
        val wrong = when (reply.ending) {
            Ending.REFUSED -> "refused"
            Ending.CUT_OFF -> "cut off"
            Ending.FINISHED -> request.shape.problemWith(reply.text)?.let { "wrong format: $it" }
        }
        val after = bench.network()
        return Try(
            size, if (after == network) network else "$network, then $after",
            firstText?.let { it - start }, end - start, Price.of(reply), wrong,
        )
    }

    private fun Try.line() = "${wrong ?: "valid"}, ${times()}, ${cost?.let(::dollars) ?: "?"}"

    private fun Try.times() = "first words ${firstTextMs?.let(::exactSeconds) ?: "?"}, total ${totalMs?.let(::exactSeconds) ?: "?"}"

    private fun summary(tries: List<Try>): List<String> = buildList {
        val networks = tries.map { it.network }.distinct()
        add("Network: ${networks.joinToString(" / ").ifEmpty { "unknown" }}")
        for (size in Size.entries) {
            val those = tries.filter { it.size == size }
            if (those.isEmpty()) continue
            // The service prepares each reply format once, which can make its first request slower.
            add("First ${size.label} request: ${those.first().times()}")
            add(
                "${size.label}: ${those.count { it.wrong == null }} of ${those.size} valid, " +
                    "middle first words ${middle(those.map { it.firstTextMs })}, middle total ${middle(those.map { it.totalMs })}, " +
                    "slowest ${slowest(those.map { it.totalMs })}",
            )
        }
        val wrong = tries.mapNotNull { it.wrong }.groupingBy { it }.eachCount().map { (what, count) -> "$count $what" }
        add("Not valid: ${wrong.joinToString().ifEmpty { "none" }}")
        val costs = tries.mapNotNull { it.cost }
        if (costs.isNotEmpty()) add("Cost: ${dollars(costs.sum())} in all, ${dollars(costs.sum() / costs.size)} for each reply")

        val valid = tries.count { it.wrong == null }
        val shortMs = middleOf(tries.filter { it.size == Size.SHORT }.map { it.totalMs })
        add(
            when {
                tries.size < calls -> "RESULT: not complete, so it does not count"
                networks.size > 1 -> "RESULT: the network changed on the way, so it does not count"
                valid >= VALID_NEEDED && shortMs != null && shortMs < SHORT_UNDER_MS -> "RESULT: PASS on ${networks.single()}"
                else -> "RESULT: MISS on ${networks.single()}"
            } + " ($valid of $calls valid, needs $VALID_NEEDED; middle short reply ${shortMs?.let(::exactSeconds) ?: "failed"}, " +
                "needs under ${exactSeconds(SHORT_UNDER_MS)})",
        )
    }

    companion object {
        const val SHORT = 15
        const val LONG = 5
        const val VALID_NEEDED = 19
        const val SHORT_UNDER_MS = 2_000L

        /** One line of a conversation, as in W-31. */
        val SHORT_SHAPE = Fields(
            "says" to Text("What Mara says out loud. One or two short sentences."),
            "mood" to OneOf(listOf("scared", "angry", "calm", "hopeful")),
            "opens_door" to OneOf(listOf("yes", "no")),
        )

        /** The encounter from docs/architecture.md. */
        val LONG_SHAPE = Fields(
            "scene" to Text("What the survivor sees. Two or three sentences, present tense."),
            "choices" to ListOf(
                Fields(
                    "label" to Text("Button text, at most six words"),
                    "effect" to OneOf(listOf("A", "B", "C", "D")),
                    "success" to Text("One sentence if it works"),
                    "failure" to Text("One sentence if it fails"),
                ),
                2..4,
            ),
            "usedFacts" to ListOf(Text("The label of a fact this scene relies on, such as F3"), 0..100),
        )

        private const val MARA =
            "You play Mara, a survivor in a zombie survival game. She has locked herself in a storeroom with the last of her " +
                "medicine and her sick brother Theo. She has been robbed before and does not trust strangers. She opens the door " +
                "only to someone who gives her a good reason. Someone is speaking to her through the door. Answer as Mara, out " +
                "loud, in plain words."

        private val LINES = listOf(
            "Hello? I heard someone in there. I'm not one of them.",
            "I have bandages. Do you need any?",
            "Open the door or I'll break it down.",
            "How many of you are in there?",
            "I just want to get through to the back exit.",
            "They're coming up the stairs. Please, let me in.",
            "What's your brother's name?",
            "I'll slide some food under the door. No strings.",
            "Did you hear the shot earlier? That was me. Sorry.",
            "I used to be a nurse. Let me look at him.",
            "You can keep the medicine. I only need somewhere to sit down.",
            "Who robbed you?",
            "I can hear him coughing. How long has he been sick?",
            "There's a way out through the roof. We could go together.",
            "Fine. I'll leave you alone. Is there anything you want me to know?",
        )

        private fun talk(number: Int) =
            AiRequest(MARA, "The stranger says: \"${LINES[number - 1]}\"", SHORT_SHAPE, maxOutputTokens = 300)

        private fun scene(number: Int) = AiRequest(
            "You write encounters for a zombie survival game. Give exactly one choice for each slot.",
            storyPrompt(PromptSize.LARGE, number), LONG_SHAPE, maxOutputTokens = 1_200,
        )
    }
}

/** A failed one counts as slower than all others, so failing never makes the middle look better. */
private fun middleOf(times: List<Long?>): Long? {
    if (times.isEmpty()) return null
    val sorted = times.sortedBy { it ?: Long.MAX_VALUE }
    return sorted[sorted.size / 2]
}

private fun middle(times: List<Long?>): String = middleOf(times)?.let(::exactSeconds) ?: "failed"

private fun slowest(times: List<Long?>): String = times.filterNotNull().maxOrNull()?.let(::exactSeconds) ?: "?"
