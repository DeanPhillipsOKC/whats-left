package dev.whatsleft.probe

import java.io.File
import java.util.Locale

/** Billionths of a dollar, so that one token is a whole number. */
typealias NanoDollars = Long

/** What Claude Haiku 5.5 costs for prompts up to 100,000 tokens. Checked on 2026-12-27. This is the only place it is written. */
object Price {
    private const val INPUT_TOKEN: NanoDollars = 100
    private const val OUTPUT_TOKEN: NanoDollars = 500

    /** What the API adds to a prompt to explain the reply format. A generous guess. */
    private const val EXTRA_INPUT_TOKENS = 2_000

    fun of(inputTokens: Long, outputTokens: Long): NanoDollars = inputTokens * INPUT_TOKEN + outputTokens * OUTPUT_TOKEN

    fun of(reply: AiReply): NanoDollars = of(reply.inputTokens, reply.outputTokens)

    /** A token is never less than one byte, so the real cost cannot be higher. */
    fun most(request: AiRequest): NanoDollars {
        val bytes = (request.system + request.prompt + request.shape.schema()).toByteArray().size
        return of(bytes.toLong() + EXTRA_INPUT_TOKENS, request.maxOutputTokens.toLong())
    }
}

/** The total for all proofs together. It is kept in [file] between runs of the app. */
class Budget(private val file: File) {
    /** A total that cannot be read counts as all of it, because guessing lower could overspend. */
    var spent: NanoDollars = if (file.exists()) file.readText().trim().toLongOrNull() ?: LIMIT else 0
        private set

    /** Counts [most] as spent before a request goes out, so a killed app cannot forget it. False if that passes the limit. */
    fun reserve(most: NanoDollars): Boolean {
        if (spent + most > LIMIT) return false
        save(spent + most)
        return true
    }

    /** Whether [most] still fits. Asked before a talk or a scene begins, so that nobody is cut off in the middle. */
    fun hasRoomFor(most: NanoDollars): Boolean = spent + most <= LIMIT

    /** Replaces what was reserved with what it really cost. */
    fun settle(reserved: NanoDollars, cost: NanoDollars) = save(spent - reserved + cost)

    private fun save(total: NanoDollars) {
        val next = File(file.path + ".new")
        next.writeText("$total")
        check(next.renameTo(file)) { "The total spent could not be saved" }
        spent = total
    }

    companion object {
        /** $5, as Dean approved in ADR 0025. */
        const val LIMIT: NanoDollars = 5_000_000_000
    }
}

fun dollars(amount: NanoDollars): String = String.format(Locale.ROOT, "$%.5f", amount / 1e9)

/** Sends nothing that could take the total past the limit, and counts everything it does send. */
class PaidModel(private val model: AiModel, private val budget: Budget) : AiModel {
    override suspend fun reply(request: AiRequest, onFirstText: () -> Unit): AiReply {
        val most = Price.most(request)
        if (!budget.reserve(most)) {
            throw AiError(AiProblem.LIMIT, "spending limit", mayHaveCost = false, "Could pass ${dollars(Budget.LIMIT)}, so it was not sent")
        }
        // Anything that throws without saying so may have cost the most it could, which is already counted.
        val reply = try {
            model.reply(request, onFirstText)
        } catch (e: AiError) {
            if (!e.mayHaveCost) budget.settle(most, 0)
            throw e
        }
        budget.settle(most, Price.of(reply))
        return reply
    }
}
