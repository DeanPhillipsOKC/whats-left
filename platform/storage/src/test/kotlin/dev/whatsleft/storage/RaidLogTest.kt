package dev.whatsleft.storage

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class RaidLogTest {
    @Test
    fun `lines are kept in order and survive opening the log again`() {
        val folder = createTempDirectory().toFile()
        try {
            val file = File(folder, "raids.txt")
            assertEquals(emptyList(), RaidLog(file).read())
            RaidLog(file).add("first")
            RaidLog(file).add("second")
            assertEquals(listOf("first", "second"), RaidLog(file).read())
            assertFailsWith<IllegalArgumentException> { RaidLog(file).add("two\nlines") }
        } finally {
            folder.deleteRecursively()
        }
    }
}
