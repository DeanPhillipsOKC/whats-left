package dev.whatsleft.storage

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals

class BestScoreTest {
    @Test
    fun `only a higher score is kept, and a damaged file counts as none`() {
        val folder = createTempDirectory().toFile()
        try {
            val file = File(folder, "best.txt")
            assertEquals(0, BestScore(file).read())
            for ((score, best) in listOf(2 to 2, 1 to 2, 5 to 5)) {
                BestScore(file).keep(score)
                assertEquals(best, BestScore(file).read())
            }
            file.writeText("?")
            assertEquals(0, BestScore(file).read())
        } finally {
            folder.deleteRecursively()
        }
    }
}
