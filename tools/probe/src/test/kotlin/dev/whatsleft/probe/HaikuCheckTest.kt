package dev.whatsleft.probe

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.UnknownHostException
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val KEY = "sk-ant-test-0123456789"
private const val SHORT_REPLY = """{"says":"Go away.","mood":"scared","opens_door":"no"}"""
private const val LONG_REPLY = """{"scene":"A stairwell.","choices":[
    {"label":"Give it","effect":"A","success":"Yes.","failure":"No."},
    {"label":"Leave","effect":"D","success":"Yes.","failure":"No."}],"usedFacts":["F1"]}"""

class HaikuCheckTest {
    private val folder = createTempDirectory("probe").toFile()
    private val budget = Budget(File(folder, "spent"))
    private val report = Report(File(folder, "report.txt"), secret = { KEY })
    private var now = 0L
    private var network = "Wi-Fi"
    private var waits = 0

    @AfterTest
    fun cleanUp() {
        folder.deleteRecursively()
    }

    /** Short replies take 1 second and long ones 4. [change] can swap or break the reply to a request, counted from 1. */
    private inner class FakeHaiku(val change: (Int, AiReply) -> AiReply = { _, reply -> reply }) : AiModel {
        val requests = mutableListOf<AiRequest>()

        override suspend fun reply(request: AiRequest, onFirstText: () -> Unit): AiReply {
            requests += request
            val short = request.shape == HaikuCheck.SHORT_SHAPE
            now += 400
            onFirstText()
            now += if (short) 600 else 3_600
            return change(requests.size, AiReply(if (short) SHORT_REPLY else LONG_REPLY, 1_000, 100, Ending.FINISHED))
        }
    }

    private fun check(model: AiModel) = HaikuCheck(Bench(PaidModel(model, budget), { now }, report::add, { waits++ }, { network }))

    private fun failure(problem: AiProblem, code: String = problem.name, mayHaveCost: Boolean = true) =
        AiError(problem, code, mayHaveCost, null)

    @Test
    fun `a good run passes and reports speed, format and cost`() = runBlocking {
        val model = FakeHaiku()
        assertTrue(check(model).run())
        assertEquals(20, model.requests.size)
        assertEquals(20, model.requests.map { it.prompt }.toSet().size)
        assertEquals(20, waits)
        val text = report.text
        assertContains(text, "1/20 short: valid, first words 0.40 s, total 1.00 s, $0.00015")
        assertContains(text, "First long request: first words 0.40 s, total 4.00 s")
        assertContains(text, "short: 15 of 15 valid, middle first words 0.40 s, middle total 1.00 s, slowest 1.00 s")
        assertContains(text, "Not valid: none")
        assertContains(text, "Cost: $0.00300 in all, $0.00015 for each reply")
        assertContains(text, "RESULT: PASS on Wi-Fi (20 of 20 valid, needs 19; middle short reply 1.00 s, needs under 2.00 s)")
        assertEquals(20 * Price.of(1_000, 100), budget.spent)
    }

    @Test
    fun `each way to fail is reported apart, and two are too many`() = runBlocking {
        val one = FakeHaiku { number, reply -> if (number == 2) reply.copy(ending = Ending.REFUSED) else reply }
        check(one).run()
        assertContains(report.text, "RESULT: PASS on Wi-Fi (19 of 20 valid")

        report.clear()
        val many = FakeHaiku { number, reply ->
            when (number) {
                1 -> reply.copy(ending = Ending.REFUSED)
                2 -> reply.copy(ending = Ending.CUT_OFF)
                3 -> throw failure(AiProblem.NETWORK, "network error")
                4 -> reply.copy(text = "Sure! Here it is")
                5 -> reply.copy(text = SHORT_REPLY.replace("scared", "sleepy"))
                else -> reply
            }
        }
        assertTrue(check(many).run())
        val counts = "1 refused, 1 cut off, 1 network error, 1 wrong format: not valid JSON, 1 wrong format: reply.mood is not on the list"
        assertContains(report.text, "Not valid: $counts")
        assertContains(report.text, "RESULT: MISS on Wi-Fi (15 of 20 valid")
    }

    @Test
    fun `slow or missing short replies miss`() = runBlocking {
        check(FakeHaiku { _, reply -> reply.also { now += 1_000 } }).run()
        assertContains(report.text, "RESULT: MISS on Wi-Fi (20 of 20 valid, needs 19; middle short reply 2.00 s")
        report.clear()
        check(FakeHaiku { _, _ -> throw failure(AiProblem.NETWORK) }).run()
        assertContains(report.text, "RESULT: MISS on Wi-Fi (0 of 20 valid, needs 19; middle short reply failed")
    }

    @Test
    fun `a run that changes network does not count`() = runBlocking {
        check(FakeHaiku { number, reply -> reply.also { if (number == 8) network = "mobile data" } }).run()
        assertContains(report.text, "RESULT: the network changed on the way, so it does not count")
    }

    @Test
    fun `stopping keeps the results so far`() {
        val stopped = FakeHaiku { number, reply -> if (number == 6) throw CancellationException() else reply }
        assertFailsWith<CancellationException> { runBlocking { check(stopped).run() } }
        val saved = Report(File(folder, "report.txt")).text
        assertContains(saved, "5/20 short: valid")
        assertContains(saved, "Summary (stopped early)")
        assertContains(saved, "RESULT: not complete, so it does not count")
    }

    @Test
    fun `a key that is refused ends the run at once`() = runBlocking {
        val model = FakeHaiku { _, _ -> throw failure(AiProblem.KEY, "HTTP 401", mayHaveCost = false) }
        assertFalse(check(model).run())
        assertEquals(1, model.requests.size)
        assertContains(report.text, "Summary (ended by HTTP 401)")
        assertEquals(0, budget.spent)
    }

    @Test
    fun `nothing is sent once it could take the total past 5 dollars`() = runBlocking {
        val request = AiRequest("system", "prompt", HaikuCheck.SHORT_SHAPE, 300)
        val most = Price.most(request)
        val model = FakeHaiku()
        budget.reserve(Budget.LIMIT - most)
        PaidModel(model, budget).reply(request) {}
        assertEquals(1, model.requests.size)

        budget.reserve(Budget.LIMIT - most - budget.spent + 1)
        val before = budget.spent
        val error = assertFailsWith<AiError> { PaidModel(model, budget).reply(request) {} }
        assertEquals(AiProblem.LIMIT, error.problem)
        assertEquals(1, model.requests.size)
        assertEquals(before, budget.spent)
        assertFalse(check(model).run())
        assertEquals(1, model.requests.size)
    }

    @Test
    fun `a reply that breaks off counts as the most it could cost, even if the app is killed`() = runBlocking {
        val request = AiRequest("system", "prompt", HaikuCheck.SHORT_SHAPE, 300)
        val most = Price.most(request)
        var savedDuring = 0L
        val dies = FakeHaiku { _, _ ->
            savedDuring = Budget(File(folder, "spent")).spent
            throw failure(AiProblem.NETWORK)
        }
        assertFailsWith<AiError> { PaidModel(dies, budget).reply(request) {} }
        assertEquals(most, savedDuring)
        assertEquals(most, Budget(File(folder, "spent")).spent)
    }

    @Test
    fun `a total that cannot be read stops all spending`() {
        val file = File(folder, "broken").apply { writeText("12x") }
        assertFalse(Budget(file).reserve(1))
    }

    @Test
    fun `the most a run can cost stays within what was approved`() = runBlocking {
        val model = FakeHaiku()
        check(model).run()
        // Dean approved about 1 cent for a run. Even if every reply were as long as allowed, it is close to that.
        assertTrue(model.requests.sumOf(Price::most) < 20_000_000, dollars(model.requests.sumOf(Price::most)))
    }

    @Test
    fun `a shape finds what does not fit`() {
        val shape = HaikuCheck.LONG_SHAPE
        assertEquals(null, shape.problemWith(LONG_REPLY))
        assertEquals("not valid JSON", shape.problemWith(LONG_REPLY.dropLast(1)))
        assertEquals("reply.scene is missing", shape.problemWith(LONG_REPLY.replace("\"scene\":\"A stairwell.\",", "")))
        assertEquals("reply.choices[1].effect is not on the list", shape.problemWith(LONG_REPLY.replace("\"D\"", "\"Z\"")))
        assertEquals("reply has an extra field", shape.problemWith(LONG_REPLY.replace("\"scene\"", "\"odds\":5,\"scene\"")))
        assertEquals("reply.usedFacts is not a list", shape.problemWith(LONG_REPLY.replace("[\"F1\"]", "null")))
        assertEquals("reply is not an object", shape.problemWith("[]"))
    }

    /** Stands in for Anthropic's server, so the real client is tested without a key or a cent. */
    private fun <T> withServer(status: Int, type: String, answer: (key: String) -> String, use: (address: String, seen: List<JsonObject>) -> T): T {
        val seen = mutableListOf<JsonObject>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/messages") { call ->
            seen += Json.parseToJsonElement(call.requestBody.readBytes().decodeToString()).jsonObject
            val key = call.requestHeaders.getFirst("X-Api-Key") ?: call.requestHeaders.getFirst("Authorization").removePrefix("Bearer ")
            val bytes = answer(key).toByteArray()
            call.responseHeaders.add("Content-Type", type)
            call.sendResponseHeaders(status, bytes.size.toLong())
            call.responseBody.use { it.write(bytes) }
        }
        server.start()
        return try {
            use("http://127.0.0.1:${server.address.port}", seen)
        } finally {
            server.stop(0)
        }
    }

    private fun stream(stopReason: String?) = buildString {
        fun event(name: String, data: String) = append("event: $name\ndata: $data\n\n")
        event("message_start", """{"type":"message_start","message":{"id":"m","type":"message","role":"assistant","model":"claude-haiku-5-5","content":[],"stop_reason":null,"stop_sequence":null,"usage":{"input_tokens":321,"output_tokens":1}}}""")
        event("content_block_start", """{"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}""")
        for (part in SHORT_REPLY.chunked(20)) {
            val text = Json.encodeToString(kotlinx.serialization.json.JsonPrimitive.serializer(), kotlinx.serialization.json.JsonPrimitive(part))
            event("content_block_delta", """{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":$text}}""")
        }
        if (stopReason == null) return@buildString
        event("content_block_stop", """{"type":"content_block_stop","index":0}""")
        event("message_delta", """{"type":"message_delta","delta":{"stop_reason":"$stopReason","stop_sequence":null},"usage":{"output_tokens":45}}""")
        event("message_stop", """{"type":"message_stop"}""")
    }

    private val request = AiRequest("You are Mara.", "Hello?", HaikuCheck.SHORT_SHAPE, 300)

    private fun ask(address: String, onFirstText: () -> Unit = {}) =
        HaikuModel(KEY, address).use { runBlocking { it.reply(request, onFirstText) } }

    /** See ADR 0029. */
    @Test
    fun `no test can reach the paid AI`() {
        assertFailsWith<UnknownHostException> { InetAddress.getByName("api.anthropic.com") }
    }

    @Test
    fun `the real client asks for Haiku without thinking, in the format, and reads the stream`() {
        withServer(200, "text/event-stream", { stream("end_turn") }) { address, seen ->
            var firsts = 0
            assertEquals(AiReply(SHORT_REPLY, 321, 45, Ending.FINISHED), ask(address) { firsts++ })
            assertEquals(1, firsts)
            val sent = seen.single()
            assertEquals("claude-haiku-5-5", sent.getValue("model").jsonPrimitive.content)
            assertEquals("300", sent.getValue("max_tokens").jsonPrimitive.content)
            assertEquals("true", sent.getValue("stream").jsonPrimitive.content)
            assertEquals("""{"type":"disabled"}""", sent.getValue("thinking").toString())
            val format = sent.getValue("output_config").jsonObject.getValue("format").jsonObject
            assertEquals("json_schema", format.getValue("type").jsonPrimitive.content)
            assertEquals("""["says","mood","opens_door"]""", format.getValue("schema").jsonObject.getValue("required").toString())
            assertEquals("false", format.getValue("schema").jsonObject.getValue("additionalProperties").toString())
        }
        for ((reason, ending) in listOf("max_tokens" to Ending.CUT_OFF, "refusal" to Ending.REFUSED)) {
            withServer(200, "text/event-stream", { stream(reason) }) { address, _ -> assertEquals(ending, ask(address).ending) }
        }
    }

    @Test
    fun `errors are sorted by what they mean and never tried again`() {
        fun error(status: Int, answer: String = """{"type":"error","error":{"type":"x","message":"no"}}""", type: String = "application/json") =
            withServer(status, type, { answer }) { address, seen ->
                assertFailsWith<AiError> { ask(address) }.also { assertEquals(1, seen.size, "HTTP $status was tried again") }
            }
        assertEquals(AiProblem.KEY to false, error(401).let { it.problem to it.mayHaveCost })
        assertEquals(Triple(AiProblem.SERVICE, "HTTP 529", false), error(529).let { Triple(it.problem, it.code, it.mayHaveCost) })
        assertTrue(error(200, stream(null), "text/event-stream").mayHaveCost)
        assertEquals(AiProblem.NETWORK, assertFailsWith<AiError> { ask("http://127.0.0.1:1") }.problem)
    }

    @Test
    fun `the key is in no log and no results, even when the service sends it back`() {
        val out = java.io.ByteArrayOutputStream()
        val (usualOut, usualErr) = System.out to System.err
        System.setOut(java.io.PrintStream(out))
        System.setErr(java.io.PrintStream(out))
        try {
            withServer(401, "application/json", { key ->
                assertEquals(KEY, key)
                """{"type":"error","error":{"type":"authentication_error","message":"invalid key $key"}}"""
            }) { address, _ -> HaikuModel(KEY, address).use { runBlocking { check(it).run() } } }
        } finally {
            System.setOut(usualOut)
            System.setErr(usualErr)
        }
        assertContains(report.text, "HTTP 401. ")
        assertContains(report.text, "invalid key [key]")
        assertFalse(KEY in report.text)
        for (file in folder.walk().filter { it.isFile }) assertFalse(KEY in file.readText(), file.name)
        assertFalse(KEY in out.toString())
    }
}
