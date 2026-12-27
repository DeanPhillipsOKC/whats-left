package dev.whatsleft.probe

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.helpers.MessageAccumulator
import com.anthropic.models.messages.JsonOutputFormat
import com.anthropic.models.messages.Message
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.OutputConfig
import com.anthropic.models.messages.StopReason
import com.anthropic.models.messages.ThinkingConfigDisabled
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import java.io.IOException
import java.time.Duration

/** Claude Haiku 5.5, called straight from the phone. See docs/adr/0025-haiku-for-the-proofs.md. */
class HaikuModel(key: String, address: String? = null) : AiModel, AutoCloseable {
    private val client: AnthropicClient by lazy {
        AnthropicOkHttpClient.builder()
            .apiKey(key)
            .timeout(Duration.ofSeconds(60))
            // A hidden second try would make the phone look slower and the replies look better than they are.
            .maxRetries(0)
            .apply { if (address != null) baseUrl(address) }
            .build()
    }
    private var used = false

    override suspend fun reply(request: AiRequest, onFirstText: () -> Unit): AiReply =
        try {
            runInterruptible(Dispatchers.IO) { send(request, onFirstText) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // Stopping a run can also surface as a broken connection.
            currentCoroutineContext().ensureActive()
            throw e.asAiError()
        }

    private fun send(request: AiRequest, onFirstText: () -> Unit): AiReply {
        used = true
        val whole = MessageAccumulator.create()
        var started = false
        client.messages().createStreaming(paramsOf(request)).use { stream ->
            for (event in stream) {
                whole.accumulate(event)
                val hasText = event.contentBlockDelta().flatMap { it.delta().text() }.map { it.text().isNotEmpty() }.orElse(false)
                if (hasText && !started) {
                    started = true
                    onFirstText()
                }
            }
        }
        return whole.message().asReply()
    }

    private fun paramsOf(request: AiRequest): MessageCreateParams {
        val schema = JsonOutputFormat.Schema.builder()
            .putAllAdditionalProperties(request.shape.schema().mapValues { JsonValue.from(it.value) })
            .build()
        return MessageCreateParams.builder()
            .model(MODEL)
            .maxTokens(request.maxOutputTokens.toLong())
            // On by default for this model.
            .thinking(ThinkingConfigDisabled.builder().build())
            .outputConfig(OutputConfig.builder().format(JsonOutputFormat.builder().schema(schema).build()).build())
            .system(request.system)
            .addUserMessage(request.prompt)
            .build()
    }

    override fun close() {
        if (used) client.close()
    }

    companion object {
        const val MODEL = "claude-haiku-5-5"
    }
}

private fun Message.asReply(): AiReply {
    val ending = when (val reason = stopReason().orElse(null)) {
        StopReason.END_TURN -> Ending.FINISHED
        StopReason.MAX_TOKENS -> Ending.CUT_OFF
        StopReason.REFUSAL -> Ending.REFUSED
        else -> throw AiError(AiProblem.OTHER, "ended by $reason", mayHaveCost = true, null)
    }
    val text = content().mapNotNull { it.text().orElse(null)?.text() }.lastOrNull().orEmpty()
    return AiReply(text, usage().inputTokens(), usage().outputTokens(), ending)
}

private fun Throwable.asAiError(): AiError = when (this) {
    is AiError -> this
    is AnthropicServiceException -> {
        val status = statusCode()
        // An error can also arrive halfway through a reply, after the answer began with 200.
        val turnedAway = status >= 400
        AiError(
            if (status in listOf(401, 402, 403)) AiProblem.KEY else AiProblem.SERVICE,
            if (turnedAway) "HTTP $status" else "broken off by the service",
            mayHaveCost = !turnedAway,
            apiMessage().orElse(null),
        )
    }
    is AnthropicIoException, is IOException -> AiError(AiProblem.NETWORK, "network error", mayHaveCost = true, (cause ?: this).toString())
    // A surprise is a result too: write it down.
    else -> AiError(AiProblem.OTHER, javaClass.simpleName, mayHaveCost = true, message)
}
