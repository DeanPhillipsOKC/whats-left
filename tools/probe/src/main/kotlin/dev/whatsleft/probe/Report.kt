package dev.whatsleft.probe

import java.io.File

/**
 * The results as plain text, saved line by line so a killed app keeps what it measured. Copying takes it from here,
 * so the [secret] is taken out of every line, wherever it came from.
 */
class Report(private val file: File, private val secret: () -> String? = { null }) {
    var text: String = if (file.exists()) file.readText() else ""
        private set

    fun add(words: String) {
        val key = secret()
        val line = if (key.isNullOrEmpty()) words else words.replace(key, "[key]")
        file.appendText(line + "\n")
        text += line + "\n"
    }

    fun clear() {
        file.delete()
        text = ""
    }
}
