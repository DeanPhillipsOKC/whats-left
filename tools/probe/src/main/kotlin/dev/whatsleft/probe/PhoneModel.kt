package dev.whatsleft.probe

/** What the probe needs from the model on the phone, so tests can stand in for it. */
interface PhoneModel {
    suspend fun status(): String

    suspend fun baseModelName(): String

    suspend fun tokenLimit(): Int

    suspend fun features(): Set<String>

    suspend fun countTokens(text: String): Int

    /** Calls [onFirstText] when the first words arrive. Throws [ModelError] when the model refuses or fails. */
    suspend fun generate(prompt: String, maxOutputTokens: Int, onFirstText: () -> Unit): Reply

    /** Reports progress as text until the download ends. */
    suspend fun download(onProgress: (String) -> Unit)
}

/** Token counts are null when the model did not report them. */
data class Reply(val text: String, val inputTokens: Int?, val outputTokens: Int?, val cutOff: Boolean)

enum class ErrorKind { BUSY, QUOTA, BACKGROUND, OTHER }

class ModelError(
    val kind: ErrorKind,
    /** Google's name for the error, such as `BUSY`. */
    val code: String,
    val retryAfterMs: Long?,
    detail: String?,
) : Exception(detail)

const val STRUCTURED_OUTPUT = "STRUCTURED_OUTPUT"
