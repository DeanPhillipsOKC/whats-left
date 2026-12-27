package dev.whatsleft.storage

import java.io.File

/** A text file with one number, the highest score of any run on this phone. */
class BestScore(private val file: File) {
    fun read(): Int = if (file.exists()) file.readText().trim().toIntOrNull() ?: 0 else 0

    fun keep(score: Int) {
        if (score > read()) file.writeText("$score\n")
    }
}
