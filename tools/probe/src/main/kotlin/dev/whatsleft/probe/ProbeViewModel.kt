package dev.whatsleft.probe

import android.app.Application
import android.net.ConnectivityManager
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

class ProbeViewModel(private val app: Application) : AndroidViewModel(app) {
    private val model = NanoModel()
    private val report = Report(File(app.filesDir, "report.txt"))
    private val probe = Probe(model, SystemClock::elapsedRealtime, ::add, ::awaitOnScreen)
    private val onScreen = MutableStateFlow(false)
    private var job: Job? = null

    var text by mutableStateOf(report.text)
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

    override fun onCleared() = model.close()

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
    }

    private fun phone(): String {
        val airplane = Settings.Global.getInt(app.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
        val connected = app.getSystemService(ConnectivityManager::class.java).activeNetwork != null
        // The model comes from this system app, so its version matters as much as Android's.
        val aiCore = runCatching { app.packageManager.getPackageInfo("com.google.android.aicore", 0).versionName }
        return "${Build.MODEL}, Android ${Build.VERSION.RELEASE} (${Build.ID}), AICore ${aiCore.getOrNull() ?: "not found"}\n" +
            "Airplane mode: ${if (airplane) "on" else "off"}, network: ${if (connected) "connected" else "none"}"
    }
}
