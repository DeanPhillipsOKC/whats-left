package dev.whatsleft.app

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** Rule 4 in CLAUDE.md: the app can't reach the internet, also not through a library that asks for it. */
class ManifestTest {
    @Test
    fun `the app asks for nothing but to vibrate`() {
        val manifests = System.getProperty("manifests").split(File.pathSeparator).map(::File)
        assertEquals(2, manifests.size, "One for the debug build and one for the release build")
        for (manifest in manifests) {
            val asked = Regex("""<uses-permission[^>]*android:name="([^"]+)"""").findAll(manifest.readText())
                .map { it.groupValues[1] }
                // Androidx declares this one for the app itself. It opens nothing.
                .filterNot { it.endsWith(".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION") }
            assertEquals(listOf("android.permission.VIBRATE"), asked.toList(), manifest.path)
        }
    }
}
