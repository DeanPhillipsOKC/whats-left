package dev.whatsleft.probe

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlin.random.Random

class ProbeViewModel(private val app: Application) : AndroidViewModel(app) {
    private val model = NanoModel()
    private val keyBox = KeyBox(File(app.filesDir, "key"))
    private var key: String? = keyBox.read()
    private val report = Report(File(app.filesDir, "report.txt"), secret = { key })
    private val budget = Budget(File(app.filesDir, "spent"))
    private val probe = Probe(model, SystemClock::elapsedRealtime, ::add, ::awaitOnScreen)
    private val onScreen = MutableStateFlow(false)
    private var job: Job? = null

    var text by mutableStateOf(report.text)
        private set

    var hasKey by mutableStateOf(key != null)
        private set

    /** The total for all proofs together, as words. */
    var spent by mutableStateOf(dollars(budget.spent))
        private set

    /** The name of the test in progress, or null. */
    var running by mutableStateOf<String?>(null)
        private set

    /** Download progress, which is not worth keeping in the report. */
    var progress by mutableStateOf<String?>(null)
        private set

    fun setOnScreen(value: Boolean) {
        onScreen.value = value
    }

    fun saveKey(typed: String) {
        val clean = typed.trim()
        if (clean.isEmpty()) return
        keyBox.write(clean)
        key = clean
        hasKey = true
    }

    fun forgetKey() {
        keyBox.forget()
        key = null
        hasKey = false
    }

    /** Every proof of concept, in order. What runs by itself comes first. */
    fun runEverything() = runProofs("Run everything") { proofs(it) }

    /** One test of the lab again, such as after the connection was lost. Its speed is written down too. */
    fun runOne(name: String) = runProofs(name) { bench -> proofs(bench).filter { it.name == name || it is FirstWords } }

    /** What missed in the first run of the lab gets one more. See ADR 0049. */
    fun runSecond() = runProofs("The second run") { bench -> proofs(bench).filter { it.name in secondRun || it is FirstWords } }

    /** The scene that is being played, or null. [turn] changes whenever the scene did. */
    var scene by mutableStateOf<TryAnything?>(null)
        private set
    var turn by mutableStateOf(0)
        private set
    var thinking by mutableStateOf(false)
        private set
    private var how = Break.OFF
    private var paid: HaikuModel? = null

    /** With [mayBreak], one of the settings of "Break it" is on, and only the end says which. */
    fun play(ai: Boolean, mayBreak: Boolean = false) {
        if (running != null || scene != null) return
        val key = key
        how = if (mayBreak) Break.entries.random() else Break.OFF
        add("== Try anything, ${if (!ai) "written" else if (mayBreak) "with AI, break it" else "with AI"} ==")
        val model = if (ai && key != null && budget.hasRoomFor(TryAnything.MOST_CALLS * Price.most(TryAnything.requestFor("x".repeat(MOST_LETTERS), "")))) {
            BrokenAi(PaidModel(HaikuModel(key).also { paid = it }, budget), how)
        } else {
            null
        }
        scene = TryAnything(model, Random.Default, ::add)
        turn = 0
    }

    fun choose(choice: WrittenChoice) {
        scene?.choose(choice)
        turn++
    }

    fun type(words: String) {
        val scene = scene ?: return
        val clean = words.trim().replace('\n', ' ').take(MOST_LETTERS)
        if (thinking || clean.isEmpty()) return
        thinking = true
        job = viewModelScope.launch {
            try {
                scene.type(clean)
            } finally {
                thinking = false
                turn++
            }
        }
    }

    /** What was broken, once the scene is over. */
    fun wasBroken(): String = how.words

    fun leaveScene() {
        job?.cancel()
        scene?.let { add("End: ${it.kitchen.end ?: "left"}, ${it.kitchen.turns} turns, ${how.words}") }
        add("")
        scene = null
        paid?.close()
        paid = null
    }

    fun haikuCheck() = runProofs("Haiku speed and format") { listOf(HaikuCheck(it)) }

    private fun runProofs(name: String, choose: (Bench) -> List<Proof>) {
        val key = key ?: return
        run(name) {
            HaikuModel(key).use { haiku ->
                val bench = Bench(
                    PaidModel(haiku, budget), SystemClock::elapsedRealtime, ::add, { onScreen.first { it } }, ::network,
                )
                try {
                    for (proof in choose(bench)) {
                        add("-- ${proof.name}, ${proof.calls} calls --")
                        if (!proof.run()) break
                    }
                } finally {
                    spent = dollars(budget.spent)
                    add("Spent so far, all proofs together: $spent of ${dollars(Budget.LIMIT)}")
                }
            }
        }
    }

    fun describe() = run("Model check") { probe.describe() }

    fun speedRun() = run("Speed test") { probe.speedRun() }

    fun quotaRun() = run("Quota test") { probe.quotaRun() }

    fun download() = run("Model download") {
        try {
            model.download { progress = it }
            add("Download finished")
        } catch (e: ModelError) {
            add("Download failed: ${e.code} (${e.message})")
        }
    }

    fun stop() {
        job?.cancel()
    }

    fun clear() {
        report.clear()
        text = report.text
    }

    override fun onCleared() {
        paid?.close()
        model.close()
    }

    private fun run(name: String, test: suspend () -> Unit) {
        if (running != null) return
        running = name
        add("== $name, ${LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES)} ==")
        add(phone())
        job = viewModelScope.launch {
            try {
                test()
            } finally {
                add("")
                progress = null
                running = null
            }
        }
    }

    private suspend fun awaitOnScreen() {
        // The phone can take a moment to notice that the app is back.
        delay(2_000)
        onScreen.first { it }
        delay(2_000)
    }

    private fun add(line: String) {
        report.add(line)
        text = report.text
        spent = dollars(budget.spent)
    }

    private fun phone(): String {
        val airplane = Settings.Global.getInt(app.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
        // The model comes from this system app, so its version matters as much as Android's.
        val aiCore = runCatching { app.packageManager.getPackageInfo("com.google.android.aicore", 0).versionName }
        return "${Build.MODEL}, Android ${Build.VERSION.RELEASE} (${Build.ID}), AICore ${aiCore.getOrNull() ?: "not found"}\n" +
            "Airplane mode: ${if (airplane) "on" else "off"}, network: ${network()}"
    }

    private fun network(): String {
        val networks = app.getSystemService(ConnectivityManager::class.java)
        val now = networks.getNetworkCapabilities(networks.activeNetwork) ?: return "none"
        val kind = when {
            now.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            now.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobile data"
            else -> "another kind"
        }
        return if (now.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) "$kind with a VPN" else kind
    }

    companion object {
        /** Add the next proof here. The speed test of W-13 has its answer, so it only runs from its own button. */
        fun proofs(bench: Bench): List<Proof> = Lab.proofs(bench)

        /** An action is one line. */
        const val MOST_LETTERS = 140

        private val secondRun = listOf("Behind the door", "Buildings")

        /** The tests of the lab with the most calls each sends, for the buttons. */
        val tests: List<Pair<String, Int>> =
            listOf("Typed actions" to 120, "Behind the door" to 60, "Buildings" to 20)
    }
}
