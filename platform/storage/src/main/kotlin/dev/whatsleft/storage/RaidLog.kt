package dev.whatsleft.storage

import java.io.File

/** A text file with one line for each raid that ended, oldest first. Lines are only ever added. */
class RaidLog(private val file: File) {
    fun add(line: String) {
        require('\n' !in line) { "A raid takes one line" }
        file.appendText(line + "\n")
    }

    fun read(): List<String> = if (file.exists()) file.readLines() else emptyList()
}
