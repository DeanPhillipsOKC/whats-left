package dev.whatsleft.probe

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.random.Random

/** What "Break it" does to the AI. The player is told which one it was when the scene is over. */
enum class Break(val words: String) {
    OFF("nothing was broken"),
    SLOW("every reply was slow"),
    NO_CONNECTION("there was no connection"),
    NONSENSE("the replies were nonsense"),
    LIMIT_HALFWAY("the limit was reached halfway"),
}

class BrokenAi(private val model: AiModel, private val how: Break) : AiModel {
    private var sent = 0

    override suspend fun reply(request: AiRequest, onFirstText: () -> Unit): AiReply {
        sent++
        when (how) {
            Break.OFF -> Unit
            Break.SLOW -> delay(20_000)
            Break.NO_CONNECTION -> throw AiError(AiProblem.NETWORK, "no connection", mayHaveCost = false, null)
            Break.NONSENSE -> {
                onFirstText()
                return AiReply("banana", 0, 0, Ending.FINISHED)
            }
            Break.LIMIT_HALFWAY -> if (sent > 1) throw AiError(AiProblem.LIMIT, "limit", mayHaveCost = false, null)
        }
        return model.reply(request, onFirstText)
    }
}

/**
 * Asks, with the rules for falling back from docs/ai-lab/PLAN.md. The first word has 3 seconds. A request that fails before
 * that is tried once more within them. Null means: go on with the written version, and say nothing about it.
 */
suspend fun AiModel.askOrNull(request: AiRequest): JsonObject? {
    val started = CompletableDeferred<Unit>()
    // On its own, because a read from a dead connection cannot be cancelled, and the player must not wait for it. What a late
    // reply cost is still counted.
    val reply = CoroutineScope(currentCoroutineContext().minusKey(Job)).async {
        once(request) { started.complete(Unit) } ?: if (started.isCompleted) null else once(request) { started.complete(Unit) }
    }
    reply.invokeOnCompletion { started.complete(Unit) }
    return try {
        withTimeoutOrNull(FIRST_WORD_MS) { started.await() } ?: return null
        withTimeoutOrNull(REST_MS) { reply.await() }
    } finally {
        reply.cancel()
    }
}

private suspend fun AiModel.once(request: AiRequest, onFirstText: () -> Unit): JsonObject? = try {
    val reply = reply(request, onFirstText)
    if (reply.ending == Ending.FINISHED && request.shape.problemWith(reply.text) == null) Json.parseToJsonElement(reply.text).jsonObject else null
} catch (_: AiError) {
    null
}

private const val FIRST_WORD_MS = 3_000L
private const val REST_MS = 5_000L

/** One game of the scene. [model] is null in the written version. [log] keeps every answer. */
class TryAnything(private val model: AiModel?, random: Random, private val log: (String) -> Unit) {
    val kitchen = Kitchen(random)

    /** Once it is written it stays written to the end. */
    var written = model == null
        private set

    val story = mutableListOf(OPENING)

    init {
        log(OPENING)
    }

    fun choose(choice: WrittenChoice) = act(choice.label, choice.attempt, choice.success, choice.failure)

    suspend fun type(words: String) {
        val model = checkNotNull(model)
        val reply = model.askOrNull(requestFor(words, kitchen.situation()))
        when {
            reply == null -> {
                written = true
                log("(falls back to written)")
                tell("> $words\n$COVER")
            }
            // It takes no turn, because no written choice is ever impossible.
            reply.word("understood") == "no" || reply.word("possible") == "no" -> tell("> $words\nThat won't work here. Try something else.")
            else -> {
                val attempt = Deed(reply.word("effect"), reply.word("target"), reply.word("difficulty"), reply.word("noise"))
                log("($attempt)")
                act(words, attempt, reply.word("success"), reply.word("failure"))
            }
        }
    }

    private fun act(words: String, attempt: Deed, success: String, failure: String) {
        val result = kitchen.attempt(attempt)
        tell((listOf("> $words", if (result.worked) success else failure) + result.then + listOfNotNull(kitchen.end?.words)).joinToString("\n"))
    }

    private fun tell(words: String) {
        story += words
        log(words)
    }

    companion object {
        /** About as many as the longest game has. There has to be enough left for all of them, or it starts as written. */
        const val MOST_CALLS = 25

        const val OPENING =
            "The kitchen of a diner. Fridge on wheels, steel stove. One of the dead is coming for you, slowly. You have a knife, " +
                "a bottle of cooking oil and matches. The back door is the way out."
        private const val COVER = "No time to think. It's coming. Do one of these, now."

        fun requestFor(words: String, situation: String): AiRequest {
            val scene = TypedActions.SCENES.first { it.name == "kitchen" }
            val judged = scene.request(TypedActions.Line(words, effect = null))
            return judged.copy(
                system = judged.system + " How it is now, which wins if it differs: $situation\n\n" +
                    "- success and failure: what the player sees if exactly this works, and if it does not. One sentence each, at most " +
                    "15 words, to \"you\". Only about this action. Never say that anybody dies, falls or gets out, because the game decides that.",
                shape = Fields((judged.shape as Fields).fields + mapOf("success" to Text("If it works"), "failure" to Text("If it does not"))),
                maxOutputTokens = 300,
            )
        }
    }
}
