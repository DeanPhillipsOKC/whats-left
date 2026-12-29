package dev.whatsleft.storage

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/**
 * The building the survivor is in: a first line with a whole moment, and then one short line for everything done since. A line is
 * only there once it is complete, so the app can be closed at any time.
 */
class RunFile(private val file: File) {
    /** Replaces everything. If the app is closed halfway, the old lines are still there. */
    fun begin(line: String) {
        check(line)
        val next = File(file.path + ".new")
        next.writeText(line + "\n")
        Files.move(next.toPath(), file.toPath(), REPLACE_EXISTING, ATOMIC_MOVE)
    }

    /** The survivor is out of it. */
    fun clear() {
        file.delete()
    }

    /** It can't be read, but a later version might be able to. */
    fun setAside() = file.setAside()

    fun add(line: String) {
        check(line)
        file.appendText(line + "\n")
    }

    fun read(): List<String> = if (file.exists()) file.readText().substringBeforeLast('\n', "").lines().filter { it.isNotEmpty() } else emptyList()

    private fun check(line: String) = require('\n' !in line) { "Everything here takes one line" }
}
