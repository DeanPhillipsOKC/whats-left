package dev.whatsleft.probe

/** The only way to any AI that costs money. The real one, the fake one and the one that counts the cost all fit it. */
interface AiModel {
    /** Sends one request, once. Calls [onFirstText] when the first words arrive. Throws [AiError] when there is no reply. */
    suspend fun reply(request: AiRequest, onFirstText: () -> Unit): AiReply
}

data class AiRequest(val system: String, val prompt: String, val shape: Shape, val maxOutputTokens: Int)

data class AiReply(val text: String, val inputTokens: Long, val outputTokens: Long, val ending: Ending)

enum class Ending { FINISHED, CUT_OFF, REFUSED }

enum class AiProblem {
    /** The key is wrong, has no credit or is not allowed. Every later request would fail too. */
    KEY,

    /** The limit on spending would have been passed, so nothing was sent. */
    LIMIT,
    NETWORK,

    /** The service answered with an error. */
    SERVICE,
    OTHER,
}

class AiError(
    val problem: AiProblem,
    /** Short enough to count by, such as `HTTP 529`. */
    val code: String,
    /** False only when it is certain that nothing was charged. */
    val mayHaveCost: Boolean,
    detail: String?,
) : Exception(detail)
