package dev.whatsleft.probe

import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.common.GenAiException.ErrorCode
import com.google.mlkit.genai.prompt.Candidate
import com.google.mlkit.genai.prompt.Feature
import com.google.mlkit.genai.prompt.GenerateContentRequest
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import kotlinx.coroutines.CancellationException

/** Gemini Nano through ML Kit. */
class NanoModel : PhoneModel, AutoCloseable {
    private val client = Generation.getClient()

    override suspend fun status(): String = translatingErrors {
        when (val status = client.checkStatus()) {
            FeatureStatus.AVAILABLE -> "ready"
            FeatureStatus.DOWNLOADABLE -> "not downloaded yet"
            FeatureStatus.DOWNLOADING -> "downloading"
            FeatureStatus.UNAVAILABLE -> "not available on this phone"
            else -> "unknown ($status)"
        }
    }

    override suspend fun baseModelName(): String = translatingErrors { client.getBaseModelName() }

    override suspend fun tokenLimit(): Int = translatingErrors { client.getTokenLimit() }

    override suspend fun features(): Set<String> = translatingErrors {
        client.getAvailableFeatures().map { featureNames[it] ?: "UNKNOWN_$it" }.toSet()
    }

    override suspend fun countTokens(text: String): Int = translatingErrors {
        client.countTokens(GenerateContentRequest.Builder(TextPart(text)).build()).totalTokens
    }

    override suspend fun generate(prompt: String, maxOutputTokens: Int, onFirstText: () -> Unit): Reply =
        translatingErrors {
            val request = generateContentRequest(TextPart(prompt)) { this.maxOutputTokens = maxOutputTokens }
            val response = client.generateContent(request) { onFirstText() }
            val candidate = response.candidates.firstOrNull()
            Reply(
                text = candidate?.text.orEmpty(),
                inputTokens = response.usageMetadata?.promptTokenCount?.takeIf { it > 0 },
                outputTokens = response.usageMetadata?.candidatesTokenCount?.takeIf { it > 0 },
                cutOff = candidate?.finishReason == Candidate.FinishReason.MAX_TOKENS,
            )
        }

    override suspend fun download(onProgress: (String) -> Unit) = translatingErrors {
        client.download().collect { status ->
            when (status) {
                is DownloadStatus.DownloadStarted -> onProgress("Download started: ${megabytes(status.bytesToDownload)}")
                is DownloadStatus.DownloadProgress -> onProgress("Downloaded ${megabytes(status.totalBytesDownloaded)}")
                is DownloadStatus.DownloadFailed -> throw status.e
                DownloadStatus.DownloadCompleted -> onProgress("Download finished")
            }
        }
    }

    override fun close() = client.close()
}

private fun megabytes(bytes: Long) = "${bytes / 1_000_000} MB"

private inline fun <T> translatingErrors(block: () -> T): T =
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: GenAiException) {
        val kind = when (e.errorCode) {
            ErrorCode.BUSY -> ErrorKind.BUSY
            ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED -> ErrorKind.QUOTA
            ErrorCode.BACKGROUND_USE_BLOCKED -> ErrorKind.BACKGROUND
            else -> ErrorKind.OTHER
        }
        // ML Kit gives a zero wait, not a missing one, when it has nothing to suggest.
        val wait = e.retryDelay.toMillis().takeIf { it > 0 }
        throw ModelError(kind, errorNames[e.errorCode] ?: "ERROR_${e.errorCode}", wait, e.message)
    } catch (e: Exception) {
        // A surprise is a result too: write it down and keep the run going.
        throw ModelError(ErrorKind.OTHER, e.javaClass.simpleName, null, e.message)
    }

private val featureNames = mapOf(
    Feature.SYSTEM_PROMPT to "SYSTEM_PROMPT",
    Feature.THINKING_MODE to "THINKING_MODE",
    Feature.PREFIX_CACHING to "PREFIX_CACHING",
    Feature.STRUCTURED_OUTPUT to STRUCTURED_OUTPUT,
    Feature.FUNCTION_CALLING to "FUNCTION_CALLING",
)

private val errorNames = mapOf(
    ErrorCode.UNKNOWN to "UNKNOWN",
    ErrorCode.REQUEST_PROCESSING_ERROR to "REQUEST_PROCESSING_ERROR",
    ErrorCode.CANCELLED to "CANCELLED",
    ErrorCode.NOT_AVAILABLE to "NOT_AVAILABLE",
    ErrorCode.BUSY to "BUSY",
    ErrorCode.RESPONSE_PROCESSING_ERROR to "RESPONSE_PROCESSING_ERROR",
    ErrorCode.REQUEST_TOO_LARGE to "REQUEST_TOO_LARGE",
    ErrorCode.REQUEST_TOO_SMALL to "REQUEST_TOO_SMALL",
    ErrorCode.RESPONSE_GENERATION_ERROR to "RESPONSE_GENERATION_ERROR",
    ErrorCode.NOT_SUPPORTED to "NOT_SUPPORTED",
    ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED to "PER_APP_BATTERY_USE_QUOTA_EXCEEDED",
    ErrorCode.BACKGROUND_USE_BLOCKED to "BACKGROUND_USE_BLOCKED",
    ErrorCode.NOT_ENOUGH_DISK_SPACE to "NOT_ENOUGH_DISK_SPACE",
    ErrorCode.NEEDS_SYSTEM_UPDATE to "NEEDS_SYSTEM_UPDATE",
    ErrorCode.FEATURE_NOT_FOUND to "FEATURE_NOT_FOUND",
    ErrorCode.AICORE_INCOMPATIBLE to "AICORE_INCOMPATIBLE",
)
