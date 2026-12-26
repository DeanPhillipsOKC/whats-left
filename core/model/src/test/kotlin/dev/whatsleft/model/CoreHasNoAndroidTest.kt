package dev.whatsleft.model

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Rule 1: nothing under :core uses Android, by import, by full name or as a build dependency. */
class CoreHasNoAndroidTest {
    private val androidReference =
        Regex("""(?<![\w.$])(android|androidx|dalvik|com\.android|com\.google\.android|com\.google\.mlkit)\.\w""")
    private val androidBuild = Regex("""android|libs\.(compose|activity|genai)|projects\.(app|platform)""")

    private fun offence(fileName: String, line: String): Boolean =
        (if (fileName.endsWith(".kts")) androidBuild else androidReference).containsMatchIn(line)

    @Test
    fun `no core file uses Android`() {
        val core = File(System.getProperty("whatsleft.coreDir"))
        val files = core.walk()
            .onEnter { it.name != "build" }
            .filter { it.isFile && it.extension in setOf("kt", "java", "kts") }
            .toList()
        assertTrue(files.count { it.name == "build.gradle.kts" } >= 5, "Did not find the core modules in $core")

        val offences = files.flatMap { file ->
            file.readLines().withIndex()
                .filter { (_, line) -> offence(file.name, line) }
                .map { (index, line) -> "${file.relativeTo(core)}:${index + 1}: ${line.trim()}" }
        }
        assertEquals(emptyList(), offences, "Android is not allowed under :core (rule 1 in CLAUDE.md)")
    }

    @Test
    fun `the check recognises each way in`() {
        // Built from parts so this file does not trip its own check.
        val android = "android"
        assertTrue(offence("A.kt", "import $android.os.Bundle"))
        assertTrue(offence("A.kt", "import ${android}x.room.Entity"))
        assertTrue(offence("A.kt", "    $android.util.Log.d(tag, text)"))
        assertTrue(offence("build.gradle.kts", """    id("whatsleft.$android-library")"""))
        assertTrue(offence("build.gradle.kts", "    implementation(projects.platform.nano)"))
        assertEquals(false, offence("A.kt", "import dev.whatsleft.model.Room"))
    }
}
