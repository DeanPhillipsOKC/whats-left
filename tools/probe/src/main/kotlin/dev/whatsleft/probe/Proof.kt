package dev.whatsleft.probe

/** One proof of concept. "Run everything" runs each of them in turn. */
interface Proof {
    val name: String

    /** The most requests one run sends. */
    val calls: Int

    /** Writes each result down at once, so stopping loses nothing. Returns false if the ones after it would fail too. */
    suspend fun run(): Boolean
}

/** What every proof is given. */
class Bench(
    val model: AiModel,
    val nowMs: () -> Long,
    val log: (String) -> Unit,
    /** Returns once the app is on screen. */
    val awaitOnScreen: suspend () -> Unit,
    /** Such as "Wi-Fi" or "mobile data". */
    val network: () -> String,
)
