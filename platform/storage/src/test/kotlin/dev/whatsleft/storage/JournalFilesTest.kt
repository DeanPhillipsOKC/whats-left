package dev.whatsleft.storage

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class JournalFilesTest {
    @Test
    fun `it keeps the newest days that were played, and gives them all in one file`() {
        val folder = createTempDirectory().toFile()
        try {
            File(folder, "raids.txt").writeText("not part of it")
            val journal = JournalFiles(folder, most = 3)
            for (day in 1..5) journal.add("2026-01-0$day", listOf("a$day", "b$day"))
            assertEquals(listOf("a5", "b5", "a4", "b4", "a3", "b3"), journal.days().flatten().toList())
            val target = File(folder, "shared/journal.txt")
            journal.writeTo(target, listOf("first"))
            assertEquals(listOf("first", "a3", "b3", "a4", "b4", "a5", "b5"), target.readLines())
            assertTrue(File(folder, "raids.txt").exists())
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun `a line that was cut off does not take the next one with it`() {
        val folder = createTempDirectory().toFile()
        try {
            File(folder, "2026-01-01.txt").writeText("whole\nhal")
            val journal = JournalFiles(folder)
            assertFalse(journal.isOpen("2026-01-01"))
            journal.add("2026-01-01", listOf("next"))
            assertTrue(journal.isOpen("2026-01-01"))
            assertEquals(listOf("whole", "hal", "next"), journal.days().single())
        } finally {
            folder.deleteRecursively()
        }
    }
}
