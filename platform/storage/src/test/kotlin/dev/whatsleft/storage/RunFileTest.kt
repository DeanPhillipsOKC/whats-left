package dev.whatsleft.storage

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals

class RunFileTest {
    @Test
    fun `lines survive opening the file again, and half a line is left out`() {
        val folder = createTempDirectory().toFile()
        try {
            val file = File(folder, "run.txt")
            assertEquals(emptyList(), RunFile(file).read())
            RunFile(file).begin("start")
            RunFile(file).add("one")
            assertEquals(listOf("start", "one"), RunFile(file).read())
            file.appendText("tw")
            assertEquals(listOf("start", "one"), RunFile(file).read())
            RunFile(file).begin("again")
            assertEquals(listOf("again"), RunFile(file).read())
            RunFile(file).clear()
            assertEquals(emptyList(), RunFile(file).read())
            file.writeText("half")
            assertEquals(emptyList(), RunFile(file).read())
            RunFile(file).setAside()
            RunFile(file).setAside()
            assertEquals(listOf("run.txt.unread-1"), folder.list()!!.toList())
        } finally {
            folder.deleteRecursively()
        }
    }
}
