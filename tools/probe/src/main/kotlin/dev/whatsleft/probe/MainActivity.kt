package dev.whatsleft.probe

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    private val probe: ProbeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { ProbeScreen(probe, copy = ::copy) }
    }

    override fun onResume() {
        super.onResume()
        probe.setOnScreen(true)
    }

    override fun onPause() {
        probe.setOnScreen(false)
        super.onPause()
    }

    /** Android shows its own notice that the text was copied. */
    private fun copy(text: String) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Phone probe results", text))
    }
}

@Composable
private fun ProbeScreen(probe: ProbeViewModel, copy: (String) -> Unit) {
    val running = probe.running
    var confirmClear by remember { mutableStateOf(false) }
    if (running != null) KeepScreenOn()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colorResource(R.color.paper))
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        probe.scene?.let {
            ScenePlay(probe, it)
            return@Column
        }
        Words("Spent: ${probe.spent} of ${dollars(Budget.LIMIT)}")
        if (running == null) {
            KeyField(probe)
            if (probe.hasKey) {
                val calls = ProbeViewModel.tests.sumOf { it.second }
                Choice("The second run: talks and buildings, 80 calls, about 2 cents, 4 minutes") { probe.runSecond() }
                Choice("Run everything, $calls calls, a few cents, 5 to 10 minutes") { probe.runEverything() }
            }
            Words("Play: Try anything")
            Choice("Written") { probe.play(ai = false) }
            if (probe.hasKey) {
                Choice("With AI: type what you want to do") { probe.play(ai = true) }
                Choice("With AI, and maybe something is broken") { probe.play(ai = true, mayBreak = true) }
            }
            if (probe.text.isNotEmpty()) {
                Choice("Copy all results") { copy(probe.text) }
                Choice(if (confirmClear) "Tap again to erase the results" else "Clear results") {
                    if (confirmClear) probe.clear()
                    confirmClear = !confirmClear
                }
            }
            if (probe.hasKey) {
                Words("One test again, if something went wrong")
                for ((name, calls) in ProbeViewModel.tests) Choice("$name, $calls calls") { probe.runOne(name) }
                Choice("Haiku speed from W-13, ${HaikuCheck.SHORT + HaikuCheck.LONG} calls") { probe.haikuCheck() }
            }
            Words("Not needed any more: the model on the phone itself")
            Choice("1. Check the model") { probe.describe() }
            Choice("2. Speed test, ${Probe.SPEED_ROUNDS * PromptSize.entries.size} requests") { probe.speedRun() }
            Choice("3. Quota test, runs until the phone says no") { probe.quotaRun() }
            Choice("Download the model, only if it is missing") { probe.download() }
        } else {
            Words("$running is running. Keep this app open. If you leave, it pauses until you come back.")
            probe.progress?.let { Words(it) }
            Choice("Stop") { probe.stop() }
            Choice("Copy results so far") { copy(probe.text) }
        }
        Words(probe.text.ifEmpty { "No results yet." }, small = true)
    }
}

@Composable
private fun ScenePlay(probe: ProbeViewModel, scene: TryAnything) {
    val typed = remember(scene) { TextFieldState() }
    // Read here, so that the whole scene is drawn again after each turn.
    key(probe.turn, probe.thinking) {
        Words(scene.story.joinToString("\n\n"))
        val kitchen = scene.kitchen
        if (kitchen.end != null) {
            Words("Over, after ${kitchen.turns} turns. In this one, ${probe.wasBroken()}.")
        } else {
            Words("${kitchen.situation()} Health ${kitchen.health} of ${Kitchen.MOST_HEALTH}.")
            if (scene.written) {
                for (choice in kitchen.choices()) Choice(choice.label) { probe.choose(choice) }
            } else {
                Words("What do you do?")
                BasicTextField(
                    state = typed,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).border(1.dp, colorResource(R.color.ink)).padding(12.dp)
                        .semantics { contentDescription = "What do you do?" },
                    textStyle = TextStyle(color = colorResource(R.color.ink), fontSize = 16.sp),
                )
                Choice(if (probe.thinking) "..." else "Do it") {
                    if (!probe.thinking) {
                        probe.type(typed.text.toString())
                        typed.clearText()
                    }
                }
            }
        }
        Choice("Leave") { probe.leaveScene() }
    }
}

/** The key goes from here into the encrypted file, and is never shown again. */
@Composable
private fun KeyField(probe: ProbeViewModel) {
    if (probe.hasKey) {
        Choice("The API key is saved on this phone. Tap to forget it") { probe.forgetKey() }
        return
    }
    // Not saved with the screen, so the key is never written down unencrypted.
    val typed = remember { TextFieldState() }
    Words("Anthropic API key")
    BasicSecureTextField(
        state = typed,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).border(1.dp, colorResource(R.color.ink)).padding(12.dp)
            .semantics { contentDescription = "Anthropic API key" },
        textStyle = TextStyle(color = colorResource(R.color.ink), fontSize = 16.sp),
    )
    Choice("Save the key") { probe.saveKey(typed.text.toString()) }
}

/** The phone blocks the model for apps that are not on screen. */
@Composable
private fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}

@Composable
private fun Choice(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .border(1.dp, colorResource(R.color.ink))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Words(label)
    }
}

@Composable
private fun Words(text: String, small: Boolean = false) {
    BasicText(
        text = text,
        style = TextStyle(
            color = colorResource(R.color.ink),
            fontSize = if (small) 12.sp else 16.sp,
            fontFamily = if (small) FontFamily.Monospace else FontFamily.Default,
        ),
    )
}
