package dev.whatsleft.storage

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals

class HomeFileTest {
    @Test
    fun `the newest home is there after opening the file again, and one that can't be read is never lost`() {
        val folder = createTempDirectory().toFile()
        try {
            val file = File(folder, "home.txt")
            assertEquals(null, HomeFile(file).read())
            HomeFile(file).keep("day 1")
            HomeFile(file).keep("day 2")
            assertEquals("day 2", HomeFile(file).read())
            assertEquals(listOf("home.txt"), folder.list()!!.toList())
            HomeFile(file).setAside()
            assertEquals(null, HomeFile(file).read())
            HomeFile(file).keep("day 3")
            HomeFile(file).setAside()
            assertEquals(listOf("day 2", "day 3"), listOf(1, 2).map { File(folder, "home.txt.unread-$it").readText() })
        } finally {
            folder.deleteRecursively()
        }
    }
}
