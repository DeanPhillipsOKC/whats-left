package dev.whatsleft.app.raid

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import dev.whatsleft.content.loadContent
import kotlin.random.Random

/** Keeps the raid while the screen turns or the app is in the background. Saving it for good comes with milestone 2. */
class RaidViewModel : ViewModel() {
    private val content = loadContent()

    var game by mutableStateOf(newGame())
        private set

    fun choose(choice: Choice) {
        game = game.after(choice.action)
    }

    fun newRaid() {
        game = newGame()
    }

    // Only the seed comes from outside. Everything after it is repeatable.
    private fun newGame() = RaidGame.start(content, seed = Random.nextLong(), content.buildings.keys.random())
}
