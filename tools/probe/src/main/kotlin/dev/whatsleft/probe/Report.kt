package dev.whatsleft.probe

import java.io.File

/** The results as plain text, saved line by line so a killed app keeps what it measured. */
class Report(private val file: File) {
    var text: String = if (file.exists()) file.readText() else ""
        private set

    fun add(line: String) {
        file.appendText(line + "\n")
        text += line + "\n"
    }

    fun clear() {
        file.delete()
        text = ""
    }
}
