package dev.whatsleft.storage

import java.io.File
import java.io.RandomAccessFile

/** One text file for each day that was played, named after it. Lines are only added, and only the newest [most] days are kept. */
class JournalFiles(private val folder: File, private val most: Int = 30) {
    /** The file that was added to last, which ends with a whole line. */
    private var current: File? = null

    /** Whether something was written on this [day], such as `2026-01-31`, since the app was opened. */
    fun isOpen(day: String): Boolean = current == file(day)

    fun add(day: String, lines: List<String>) {
        require(lines.none { '\n' in it }) { "Everything here takes one line" }
        val file = file(day)
        if (file != current) {
            folder.mkdirs()
            file.endLine()
            current = file
        }
        file.appendText(lines.joinToString("") { it + "\n" })
        files().drop(most).forEach { it.delete() }
    }

    /** All of its lines for each day, the newest day first. Nothing is read before it is asked for. */
    fun days(): Sequence<List<String>> = files().asSequence().map { it.readLines() }

    /** Everything in one file, oldest first, with these lines [first]. */
    fun writeTo(target: File, first: List<String>) {
        target.parentFile?.mkdirs()
        target.bufferedWriter().use { out ->
            first.forEach { out.appendLine(it) }
            files().asReversed().forEach { file -> file.forEachLine { out.appendLine(it) } }
        }
    }

    private fun files(): List<File> = folder.listFiles().orEmpty().filter { NAME.matches(it.name) }.sortedByDescending { it.name }

    private fun file(day: String) = File(folder, "$day.txt").also { require(NAME.matches(it.name)) { "Not a day: $day" } }

    /** The app can be closed in the middle of a line. */
    private fun File.endLine() {
        if (length() == 0L) return
        val last = RandomAccessFile(this, "r").use { it.seek(it.length() - 1); it.read() }
        if (last != '\n'.code) appendText("\n")
    }

    private companion object {
        val NAME = Regex("""\d{4}-\d{2}-\d{2}\.txt""")
    }
}
