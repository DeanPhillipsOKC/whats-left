package dev.whatsleft.probe

import kotlinx.coroutines.delay
import java.util.Locale

/** The three tests of the model on the phone. Each result goes to [log] at once, so stopping or crashing loses nothing. */
class Probe(
    private val model: PhoneModel,
    private val nowMs: () -> Long,
    private val log: (String) -> Unit,
    /** Returns once the app is on screen. The phone refuses requests from an app that is not. */
    private val awaitOnScreen: suspend () -> Unit,
) {
    suspend fun describe() {
        log("Status: ${orError { model.status() }}")
        log("Base model: ${orError { model.baseModelName() }}")
        log("Token limit: ${orError { model.tokenLimit().toString() }}")
        try {
            val features = model.features()
            log("Features: ${features.sorted().joinToString().ifEmpty { "none" }}")
            log("Structured output: ${if (STRUCTURED_OUTPUT in features) "supported" else "not supported"}")
        } catch (e: ModelError) {
            log("Features: ${e.describe()}")
            log("Structured output: unknown")
        }
    }

    /** Takes turns between the sizes, so a run stopped early still covers all three. */
    suspend fun speedRun() {
        val results = PromptSize.entries.associateWith { mutableListOf<Attempt>() }
        var ending = "stopped early"
        try {
            for (round in 1..SPEED_ROUNDS) {
                for (size in PromptSize.entries) {
                    val attempt = attempt(size)
                    results.getValue(size) += attempt
                    log("${size.label} $round/$SPEED_ROUNDS: ${attempt.line()}")
                    val error = (attempt as? Attempt.Failed)?.error ?: continue
                    when (error.kind) {
                        ErrorKind.QUOTA, ErrorKind.BACKGROUND -> {
                            ending = "ended by ${error.code}"
                            return
                        }
                        ErrorKind.BUSY -> delay((error.retryAfterMs ?: BUSY_WAIT_MS).coerceIn(0, MAX_WAIT_MS))
                        ErrorKind.OTHER -> Unit
                    }
                }
            }
            ending = "finished"
        } finally {
            log("Speed summary ($ending)")
            results.forEach { (size, attempts) -> log(summary(size, attempts)) }
        }
    }

    /** Sends requests one after another until the phone says no. */
    suspend fun quotaRun() {
        val start = nowMs()
        var succeeded = 0
        var otherFailures = 0
        var failuresInARow = 0
        var ending = "Stopped before any limit"
        try {
            for (number in 1..QUOTA_MAX_REQUESTS) {
                val attempt = attempt(PromptSize.MEDIUM)
                log("quota $number: ${attempt.line()}")
                if (attempt !is Attempt.Failed) {
                    succeeded++
                    failuresInARow = 0
                    continue
                }
                val error = attempt.error
                if (error.kind == ErrorKind.BUSY || error.kind == ErrorKind.QUOTA) {
                    ending = "Limit reached: ${error.code}, wait given: ${error.retryAfterMs?.let(::seconds) ?: "none"}"
                    return
                }
                otherFailures++
                failuresInARow++
                if (error.kind == ErrorKind.BACKGROUND || failuresInARow == GIVE_UP_AFTER) {
                    ending = "Gave up before any limit: ${error.code}"
                    return
                }
            }
            ending = "No limit reached in $QUOTA_MAX_REQUESTS requests"
        } finally {
            log("Quota summary: $ending")
            log("Requests that worked: $succeeded, other failures: $otherFailures, time: ${seconds(nowMs() - start)}")
        }
    }

    /** Waits and tries again if the app left the screen, since that says nothing about the model. */
    private suspend fun attempt(size: PromptSize): Attempt {
        repeat(GIVE_UP_AFTER - 1) {
            val attempt = attemptOnce(size)
            if ((attempt as? Attempt.Failed)?.error?.kind != ErrorKind.BACKGROUND) return attempt
            log("Paused: the app was not on screen")
            awaitOnScreen()
        }
        return attemptOnce(size)
    }

    private suspend fun attemptOnce(size: PromptSize): Attempt {
        // The clock numbers the prompts, so a second run does not repeat the first one's.
        val prompt = storyPrompt(size, number = (nowMs() % Int.MAX_VALUE).toInt())
        val start = nowMs()
        var firstText: Long? = null
        return try {
            val reply = model.generate(prompt, MAX_OUTPUT_TOKENS) {
                if (firstText == null) firstText = nowMs()
            }
            val end = nowMs()
            Attempt.Worked(
                inputTokens = reply.inputTokens ?: countOrNull(prompt),
                outputTokens = reply.outputTokens ?: countOrNull(reply.text),
                firstTextMs = firstText?.let { it - start },
                totalMs = end - start,
                cutOff = reply.cutOff,
            )
        } catch (e: ModelError) {
            Attempt.Failed(e, nowMs() - start)
        }
    }

    private suspend fun countOrNull(text: String): Int? =
        try {
            model.countTokens(text)
        } catch (_: ModelError) {
            null
        }

    private suspend fun orError(read: suspend () -> String): String =
        try {
            read()
        } catch (e: ModelError) {
            e.describe()
        }

    companion object {
        const val SPEED_ROUNDS = 20

        /** Over 40 game days of stories, which is as good as no limit. */
        const val QUOTA_MAX_REQUESTS = 300
        const val GIVE_UP_AFTER = 3
        private const val BUSY_WAIT_MS = 10_000L
        private const val MAX_WAIT_MS = 60_000L
    }
}

private sealed interface Attempt {
    data class Worked(
        val inputTokens: Int?,
        val outputTokens: Int?,
        val firstTextMs: Long?,
        val totalMs: Long,
        val cutOff: Boolean,
    ) : Attempt {
        /** Writing speed only: the wait for the first words is left out. */
        val tokensPerSecond: Double?
            get() {
                val writingMs = totalMs - (firstTextMs ?: return null)
                return if (outputTokens == null || writingMs <= 0) null else outputTokens * 1000.0 / writingMs
            }
    }

    data class Failed(val error: ModelError, val afterMs: Long) : Attempt
}

private fun Attempt.line(): String = when (this) {
    is Attempt.Failed -> "FAILED after ${seconds(afterMs)}, ${error.describe()}"
    is Attempt.Worked ->
        "${inputTokens ?: "?"} in, ${outputTokens ?: "?"} out, first words ${firstTextMs?.let(::seconds) ?: "?"}, " +
            "total ${seconds(totalMs)}, ${tokensPerSecond?.let(::oneDecimal) ?: "?"} tokens/s" +
            if (cutOff) ", cut off" else ""
}

private fun summary(size: PromptSize, attempts: List<Attempt>): String {
    val worked = attempts.filterIsInstance<Attempt.Worked>()
    val failed = attempts.filterIsInstance<Attempt.Failed>()
    val failures = failed.groupingBy { it.error.code }.eachCount()
        .map { (code, count) -> "$count $code" }.joinToString().ifEmpty { "none" }
    val counts = "${size.label}: ${worked.size} of ${attempts.size} worked, failures: $failures"
    if (worked.isEmpty()) return counts
    return counts + ", cut off: ${worked.count { it.cutOff }}" +
        "\n  middle value: ${median(worked.map { it.inputTokens?.toDouble() }, ::whole)} in, " +
        "${median(worked.map { it.outputTokens?.toDouble() }, ::whole)} out, " +
        "first words ${median(worked.map { it.firstTextMs?.toDouble() }) { seconds(it.toLong()) }}, " +
        "total ${median(worked.map { it.totalMs.toDouble() }) { seconds(it.toLong()) }}, " +
        "${median(worked.map { it.tokensPerSecond }, ::oneDecimal)} tokens/s" +
        "\n  slowest total: ${seconds(worked.maxOf { it.totalMs })}"
}

private fun median(values: List<Double?>, format: (Double) -> String): String {
    val sorted = values.filterNotNull().sorted()
    if (sorted.isEmpty()) return "?"
    val middle = sorted.size / 2
    return format(if (sorted.size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2)
}

private fun ModelError.describe(): String =
    code + (retryAfterMs?.let { ", wait given: ${seconds(it)}" } ?: "") + (message?.let { " ($it)" } ?: "")

/** To a hundredth, because replies are short. */
internal fun exactSeconds(ms: Long): String = String.format(Locale.ROOT, "%.2f s", ms / 1000.0)

private fun seconds(ms: Long): String = "${oneDecimal(ms / 1000.0)} s"

private fun oneDecimal(value: Double): String = String.format(Locale.ROOT, "%.1f", value)

private fun whole(value: Double): String = String.format(Locale.ROOT, "%.0f", value)
