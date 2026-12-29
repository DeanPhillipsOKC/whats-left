package dev.whatsleft.storage

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/** The home, which outlives everything else. The app can be closed at any time, and then the old one is still there. */
class HomeFile(private val file: File) {
    fun keep(home: String) {
        val next = File(file.path + ".new")
        next.writeText(home)
        Files.move(next.toPath(), file.toPath(), REPLACE_EXISTING, ATOMIC_MOVE)
    }

    fun read(): String? = if (file.exists()) file.readText() else null

    /** Moves it out of the way under a name of its own, because a later version might be able to read it. */
    fun setAside() = file.setAside()
}

/** Gives the file another name, next to where it was. */
internal fun File.setAside() {
    if (!exists()) return
    val place = generateSequence(1) { it + 1 }.map { File("$path.unread-$it") }.first { !it.exists() }
    Files.move(toPath(), place.toPath())
}
