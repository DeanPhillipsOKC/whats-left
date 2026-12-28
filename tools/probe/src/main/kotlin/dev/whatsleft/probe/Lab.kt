package dev.whatsleft.probe

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/** W-70: what the tests of the AI lab share. See docs/ai-lab/PLAN.md, which fixed the pass marks before this was written. */
class Lab(val bench: Bench) {
    /** Every request of this run, for the speed test at the end. */
    val timings = mutableListOf<Timing>()
    private var failedInARow = 0

    /** [firstTextMs] is null when no words came. */
    data class Timing(val test: String, val shape: Shape, val firstTextMs: Long?, val cost: NanoDollars, val network: String)

    /** [fields] is null when the reply cannot be used, and then [wrong] says why. */
    class Answer(val fields: JsonObject?, val wrong: String?)

    /** Sends one request, once. Throws [LabEnded] when the ones after it would fail too. */
    suspend fun ask(test: String, request: AiRequest): Answer {
        bench.awaitOnScreen()
        val network = bench.network()
        val start = bench.nowMs()
        var firstText: Long? = null
        fun time(cost: NanoDollars) {
            timings += Timing(test, request.shape, firstText?.let { it - start }, cost, network)
        }
        val reply = try {
            bench.model.reply(request) { firstText = bench.nowMs() }
        } catch (e: AiError) {
            if (e.problem == AiProblem.KEY || e.problem == AiProblem.LIMIT) throw LabEnded(e.code + e.message?.let { ". $it" }.orEmpty())
            time(cost = 0)
            if (++failedInARow == GIVE_UP_AFTER) throw LabEnded("$GIVE_UP_AFTER failures in a row, the last one: ${e.code}")
            return Answer(null, e.code)
        }
        failedInARow = 0
        time(Price.of(reply))
        val wrong = when (reply.ending) {
            Ending.REFUSED -> "refused"
            Ending.CUT_OFF -> "cut off"
            Ending.FINISHED -> request.shape.problemWith(reply.text)?.let { "wrong format: $it" }
        }
        return Answer(if (wrong == null) Json.parseToJsonElement(reply.text).jsonObject else null, wrong)
    }

    companion object {
        /** Without a connection there is no point in going on. */
        const val GIVE_UP_AFTER = 5

        /** All tests of the lab, in order. [FirstWords] is last, because it looks at the requests of the others. */
        fun proofs(bench: Bench): List<Proof> = with(Lab(bench)) {
            listOf(TypedActions(this), BehindTheDoor(this), InventedBuildings(this), FirstWords(this))
        }
    }
}

class LabEnded(reason: String) : Exception(reason)

/** Runs [test], and writes [summary] whatever happens, so a run that was stopped keeps its results. */
suspend fun Lab.runTest(summary: () -> List<String>, test: suspend () -> Unit): Boolean {
    var ending = "stopped early"
    try {
        test()
        ending = "finished"
        return true
    } catch (e: LabEnded) {
        ending = "ended by ${e.message}"
        return false
    } finally {
        bench.log("Summary ($ending)")
        summary().forEach(bench.log)
    }
}

fun JsonObject.word(name: String): String = (getValue(name) as JsonPrimitive).content

/** The least that is at least [percent] of [all]. */
fun needed(percent: Int, all: Int): Int = (all * percent + 99) / 100

/** Are the first words there within 2 seconds for 95% of all requests of the lab? A failed one counts as too slow. */
class FirstWords(private val lab: Lab) : Proof {
    override val name = "Speed of the first words"
    override val calls = 0

    override suspend fun run(): Boolean {
        val log = lab.bench.log
        val all = lab.timings
        if (all.isEmpty()) return true
        for ((test, those) in all.groupBy { it.test }) {
            val times = those.mapNotNull { it.firstTextMs }.sorted()
            val middle = times.getOrNull(times.size / 2)?.let(::exactSeconds) ?: "?"
            log("$test: ${those.count(::quick)} of ${those.size} in time, middle $middle, slowest ${times.lastOrNull()?.let(::exactSeconds) ?: "?"}")
        }
        // The service prepares each reply format once, which can make its first request slower.
        val firsts = all.distinctBy { it.shape }
        log("The first request of each reply format: ${firsts.joinToString { it.firstTextMs?.let(::exactSeconds) ?: "failed" }}")
        log("Network: ${all.map { it.network }.distinct().joinToString(" / ")}")
        log("Cost of these ${all.size} calls: ${dollars(all.sumOf { it.cost })}")
        val inTime = all.count(::quick)
        val need = needed(PERCENT, all.size)
        val tests = all.map { it.test }.distinct().size
        log(
            when {
                tests < TESTS -> "RESULT: only $tests of the $TESTS tests, so it does not count"
                inTime >= need -> "RESULT: PASS"
                else -> "RESULT: MISS"
            } + " ($inTime of ${all.size} within ${exactSeconds(WITHIN_MS)}, needs $need)",
        )
        return true
    }

    private fun quick(timing: Lab.Timing) = timing.firstTextMs != null && timing.firstTextMs <= WITHIN_MS

    companion object {
        const val WITHIN_MS = 2_000L
        const val PERCENT = 95
        private const val TESTS = 3
    }
}
