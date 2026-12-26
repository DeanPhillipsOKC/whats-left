package dev.whatsleft.probe

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ProbeTest {
    private var now = 0L
    private val lines = mutableListOf<String>()
    private val text get() = lines.joinToString("\n")

    private var pauses = 0

    private fun probe(model: PhoneModel) = Probe(model, { now }, lines::add, { pauses++ })

    /** First words after 1 second, then 100 tokens in 4 seconds. [failure] picks which requests fail. */
    private inner class FakeModel(
        val reportsTokens: Boolean = true,
        val failure: (Int) -> Throwable? = { null },
    ) : PhoneModel {
        val prompts = mutableListOf<String>()

        override suspend fun status() = "ready"
        override suspend fun baseModelName() = "nano-test"
        override suspend fun tokenLimit() = 4096
        override suspend fun features() = setOf("PREFIX_CACHING", STRUCTURED_OUTPUT)
        override suspend fun countTokens(text: String) = text.length / 4
        override suspend fun download(onProgress: (String) -> Unit) = Unit

        override suspend fun generate(prompt: String, maxOutputTokens: Int, onFirstText: () -> Unit): Reply {
            prompts += prompt
            failure(prompts.size)?.let { throw it }
            now += 1_000
            onFirstText()
            now += 2_000
            onFirstText()
            now += 2_000
            return if (reportsTokens) Reply("x", 300, 100, false) else Reply("y".repeat(800), null, null, true)
        }
    }

    private fun error(kind: ErrorKind, code: String = kind.name, wait: Long? = null) = ModelError(kind, code, wait, null)

    @Test
    fun `the model check shows name, limit, features and structured output`() = runBlocking {
        probe(FakeModel()).describe()
        assertContains(text, "Base model: nano-test")
        assertContains(text, "Token limit: 4096")
        assertContains(text, "Features: PREFIX_CACHING, STRUCTURED_OUTPUT")
        assertContains(text, "Structured output: supported")
    }

    @Test
    fun `one failed read does not hide the others`() = runBlocking {
        val broken = object : PhoneModel by FakeModel() {
            override suspend fun baseModelName() = throw error(ErrorKind.OTHER, "NOT_AVAILABLE")
            override suspend fun features() = throw error(ErrorKind.OTHER, "NOT_AVAILABLE")
        }
        probe(broken).describe()
        assertContains(text, "Base model: NOT_AVAILABLE")
        assertContains(text, "Token limit: 4096")
        assertContains(text, "Structured output: unknown")
    }

    @Test
    fun `the speed run times 20 requests at each of three sizes`() = runBlocking {
        val model = FakeModel()
        probe(model).speedRun()
        assertEquals(60, model.prompts.size)
        assertContains(text, "small 1/20: 300 in, 100 out, first words 1.0 s, total 5.0 s, 25.0 tokens/s")
        assertContains(text, "Speed summary (finished)")
        for (size in PromptSize.entries) assertContains(text, "${size.label}: 20 of 20 worked, failures: none")
    }

    @Test
    fun `tokens are counted when the model does not report them`() = runBlocking {
        probe(FakeModel(reportsTokens = false)).speedRun()
        assertContains(text, "200 out, first words 1.0 s, total 5.0 s, 50.0 tokens/s, cut off")
    }

    @Test
    fun `the speed run records failures and carries on`() = runBlocking {
        val model = FakeModel { if (it == 1) error(ErrorKind.BUSY, wait = 5) else null }
        probe(model).speedRun()
        assertEquals(60, model.prompts.size)
        assertContains(text, "small 1/20: FAILED after 0.0 s, BUSY")
        assertContains(text, "small: 19 of 20 worked, failures: 1 BUSY")
    }

    @Test
    fun `the speed run ends at the quota and still sums up`() = runBlocking {
        val model = FakeModel { if (it == 5) error(ErrorKind.QUOTA) else null }
        probe(model).speedRun()
        assertEquals(5, model.prompts.size)
        assertContains(text, "Speed summary (ended by QUOTA)")
        assertContains(text, "medium: 1 of 2 worked, failures: 1 QUOTA")
    }

    @Test
    fun `stopping a run keeps its summary`() {
        val model = FakeModel { if (it == 4) CancellationException() else null }
        assertFailsWith<CancellationException> { runBlocking { probe(model).speedRun() } }
        assertContains(text, "Speed summary (stopped early)")
        assertContains(text, "small: 1 of 1 worked")
    }

    @Test
    fun `the quota run stops at busy or quota and records count, error and wait`() = runBlocking {
        for (kind in listOf(ErrorKind.BUSY, ErrorKind.QUOTA)) {
            lines.clear()
            probe(FakeModel { if (it == 8) error(kind, wait = 90_000) else null }).quotaRun()
            assertContains(text, "Limit reached: $kind, wait given: 90.0 s")
            assertContains(text, "Requests that worked: 7, other failures: 0, time: 35.0 s")
        }
    }

    @Test
    fun `the quota run says so when no wait is given`() = runBlocking {
        probe(FakeModel { error(ErrorKind.QUOTA) }).quotaRun()
        assertContains(text, "wait given: none")
    }

    @Test
    fun `leaving the app pauses both runs and loses no request`() = runBlocking {
        fun leavesOnce() = FakeModel { if (it == 3) error(ErrorKind.BACKGROUND) else null }
        probe(leavesOnce()).speedRun()
        assertEquals(1, pauses)
        assertContains(text, "Speed summary (finished)")
        assertContains(text, "large: 20 of 20 worked, failures: none")

        probe(leavesOnce()).quotaRun()
        assertEquals(2, pauses)
        assertContains(text, "Requests that worked: 300, other failures: 0")
    }

    @Test
    fun `a run ends if the phone keeps saying the app is in the background`() = runBlocking {
        val model = FakeModel { error(ErrorKind.BACKGROUND) }
        probe(model).quotaRun()
        assertEquals(Probe.GIVE_UP_AFTER, model.prompts.size)
        assertContains(text, "Gave up before any limit: BACKGROUND")
    }

    @Test
    fun `other errors do not count as the limit`() = runBlocking {
        val once = FakeModel { if (it == 2) error(ErrorKind.OTHER) else if (it == 4) error(ErrorKind.BUSY) else null }
        probe(once).quotaRun()
        assertContains(text, "Requests that worked: 2, other failures: 1")

        lines.clear()
        val always = FakeModel { error(ErrorKind.OTHER, "UNKNOWN") }
        probe(always).quotaRun()
        assertEquals(Probe.GIVE_UP_AFTER, always.prompts.size)
        assertContains(text, "Gave up before any limit: UNKNOWN")
    }

    @Test
    fun `the quota run ends by itself if there is no limit`() = runBlocking {
        val model = FakeModel()
        probe(model).quotaRun()
        assertEquals(Probe.QUOTA_MAX_REQUESTS, model.prompts.size)
        assertContains(text, "No limit reached in 300 requests")
    }

    @Test
    fun `prompts match their size and never repeat`() {
        for (size in PromptSize.entries) {
            val prompts = (1..50).map { storyPrompt(size, it) }
            assertEquals(50, prompts.toSet().size)
            assertTrue(prompts.all { it.length in size.letters - 100..size.letters + 200 }, "${size.label} is off")
        }
    }

    @Test
    fun `the report survives the app being killed`() {
        val file = File.createTempFile("report", ".txt").apply { delete() }
        Report(file).add("small 1/20")
        val reopened = Report(file)
        assertEquals("small 1/20\n", reopened.text)
        reopened.clear()
        assertEquals("", Report(file).text)
    }
}
