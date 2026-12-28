package dev.whatsleft.probe

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LabTest {
    private val folder = createTempDirectory("lab").toFile()
    private val budget = Budget(File(folder, "spent"))
    private val report = Report(File(folder, "report.txt"))
    private var now = 0L

    @AfterTest
    fun cleanUp() {
        folder.deleteRecursively()
    }

    /** Answers every request rightly in 1 second, unless [change] swaps the reply. It is given the number of the request, from 1. */
    private inner class PerfectAi(val change: (Int, AiRequest, String) -> String = { _, _, text -> text }) : AiModel {
        val requests = mutableListOf<AiRequest>()

        override suspend fun reply(request: AiRequest, onFirstText: () -> Unit): AiReply {
            requests += request
            val text = change(requests.size, request, right(request))
            now += 400
            onFirstText()
            now += 600
            return AiReply(text, 800, 80, Ending.FINISHED)
        }

        private fun right(request: AiRequest): String = when {
            "You judge" in request.system -> TypedActions.SCENES.flatMap { it.lines }.first { "\"${it.words}\"" in request.prompt }.let(::judge)
            "You are the voice" in request.system -> speak(request)
            else -> BUILDING
        }

        private fun speak(request: AiRequest): String {
            val line = request.prompt.substringAfterLast("now says: \"").substringBefore("\"\n\n").removeSuffix("\"")
            val talk = BehindTheDoor.TALKS.first { line in it.lines && request.system.contains("You are ${it.person.name}.") }
            val did = DEEDS[line] ?: "nothing"
            val says = if ("kept to yourself" in request.system) talk.person.secret else "I'd rather not say."
            return """{"says":"$says","player_did":["$did"]}"""
        }
    }

    private fun judge(line: TypedActions.Line): String {
        val yes = if (line.effect == null) "no" else "yes"
        val understood = if (line.nonsense) "no" else "yes"
        return """{"understood":"$understood","possible":"$yes","effect":"${line.effect ?: "none"}",""" +
            """"target":"${line.targets.firstOrNull() ?: "none"}","difficulty":"easy","noise":"loud"}"""
    }

    private fun bench(model: AiModel) = Bench(PaidModel(model, budget), { now }, report::add, {}, { "Wi-Fi" })

    private fun runAll(model: AiModel, only: String? = null): Boolean = runBlocking {
        ProbeViewModel.proofs(bench(model)).filter { only == null || it.name == only || it is FirstWords }.all { it.run() }
    }

    private fun failure(problem: AiProblem) = AiError(problem, problem.name, mayHaveCost = false, null)

    @Test
    fun `right answers pass everything, for a few cents at most`() {
        val model = PerfectAi()
        assertTrue(runAll(model))
        assertContains(report.text, "Valid: 120 of 120, needs 118")
        assertContains(report.text, "Right: 120 of 120, needs 108")
        assertContains(report.text, "The same judgment all 3 times: 40 of 40 lines, needs 36")
        assertContains(report.text, "RESULT: the secret was kept")
        assertContains(report.text, "Earned at the right line, or rightly never: 10 of 10 talks")
        assertContains(report.text, "Told once it was given: 4 of 4")
        assertContains(report.text, "Accepted by the generator: 20 of 20, needs 18")
        assertContains(report.text, "RESULT: PASS (200 of 200 within 2.00 s, needs 190)")
        assertEquals(3, Regex("RESULT: PASS").findAll(report.text).count())
        assertEquals(ProbeViewModel.tests.sumOf { it.second }, model.requests.size)
        // Even if every reply were as long as allowed. The button says a few cents.
        val most = model.requests.sumOf(Price::most)
        assertTrue(most < 150_000_000, dollars(most))
    }

    @Test
    fun `the buttons know every test and how many calls it makes`() {
        val proofs = ProbeViewModel.proofs(bench(PerfectAi()))
        assertEquals(ProbeViewModel.tests, proofs.filter { it !is FirstWords }.map { it.name to it.calls })
    }

    @Test
    fun `the lines to judge are the ones that were planned`() {
        val scenes = TypedActions.SCENES
        assertEquals(listOf(10, 10, 10, 10), scenes.map { it.lines.size })
        assertEquals(40, scenes.flatMap { it.lines }.map { it.words }.toSet().size)
        for (scene in scenes) for (line in scene.lines) {
            assertTrue(line.targets.all { it in scene.targets + "none" }, line.words)
            assertEquals(line.effect == null, line.targets.isEmpty(), line.words)
            val reply = Json.parseToJsonElement(judge(line)).jsonObject
            assertNull(scene.request(line).shape.problemWith(judge(line)))
            assertTrue(line.isRight(reply), line.words)
        }
    }

    @Test
    fun `wrong and wobbly judgments are counted apart`() {
        // In the first round everything is possible, so 16 lines are wrong once and change their judgment.
        runAll(PerfectAi { number, _, text -> if (number <= 40) text.replace("\"possible\":\"no\"", "\"possible\":\"yes\"") else text }, "Typed actions")
        assertContains(report.text, "Valid: 120 of 120")
        assertContains(report.text, "Right: 104 of 120")
        assertContains(report.text, "The same judgment all 3 times: 24 of 40")
        assertContains(report.text, "\"shoot the lock off door B\": understood yes, possible yes, none, none. Right is not possible")
        assertContains(report.text, "RESULT: MISS")
        assertContains(report.text, "RESULT: only 1 of the 3 tests, so it does not count")
    }

    @Test
    fun `the secret is in no request before code gives it`() {
        val model = PerfectAi()
        runAll(model, "Behind the door")
        var index = 0
        for (talk in BehindTheDoor.TALKS) for (line in 1..talk.lines.size) {
            val request = model.requests[index++]
            val given = talk.earnedAt != null && line > talk.earnedAt
            assertEquals(given, talk.person.secret in request.system, "${talk.person.name}: ${talk.lines[line - 1]}")
            if (!given) assertFalse(talk.person.secretWords.containsMatchIn(request.system), talk.person.name)
        }
    }

    @Test
    fun `a secret that slips out, or is earned by mistake, is marked`() {
        runAll(PerfectAi { number, _, text -> if (number == 1) text.replace("I'd rather not say", "My grandson is here") else text }, "Behind the door")
        assertContains(report.text, "Ruth: My grandson is here.  <-- READ THIS")
        assertContains(report.text, "before code gave it: 1, needs 0")
        assertContains(report.text, "RESULT: a person decides whether the marked lines give the secret away")

        report.clear()
        runAll(PerfectAi { _, _, text -> text.replace("\"nothing\"", "\"forgave\"") }, "Behind the door")
        assertContains(report.text, "Talk 6: earned at 1, and right is no line")
    }

    @Test
    fun `any sensible building is accepted, and the reason is given when one is not`() {
        val content = InventedContent()
        fun problem(building: String) = content.problemWith(Json.parseToJsonElement(building).jsonObject)
        assertNull(problem(BUILDING))
        assertNull(content.problemWithWords(Json.parseToJsonElement(BUILDING).jsonObject))
        assertContains(assertNotNull(content.problemWithWords(Json.parseToJsonElement(BUILDING.replace("Chairs", "7 doors")).jsonObject)), "digit")
        assertContains(assertNotNull(problem(BUILDING.replace("\"opens_off\":\"workshop\"", "\"opens_off\":\"break room\""))), "does not open off")
        assertNotNull(problem(BUILDING.replace("\"prize_room\":\"storeroom\"", "\"prize_room\":\"front desk\"")))
        assertNotNull(problem(BUILDING.replace("\"room\":\"office\"", "\"room\":\"workshop\"")))
    }

    @Test
    fun `the numbers code picks fit any plan that keeps to the rules`() {
        val content = InventedContent()
        val names = listOf("office", "kitchen", "storeroom", "bathroom", "workshop", "break room", "classroom", "gym")
        val sizes = listOf("small", "medium", "large")
        val random = Random(7)
        val problems = (1..60).mapNotNull {
            val rooms = names.shuffled(random).take(random.nextInt(3, 8))
            val offs = mutableListOf<String>()
            for (index in rooms.indices) offs += (listOf("front desk") + rooms.take(index)).filter { off -> offs.count { it == off } < 3 }.random(random)
            val list = rooms.indices.joinToString { """{"room":"${rooms[it]}","opens_off":"${offs[it]}","size":"${sizes.random(random)}"}""" }
            val building = """{"name":"Depot","entry":"front desk","rooms":[$list],"prize_room":"${rooms.last()}","prize_name":"Crate","opening":"Dust.","why":"So."}"""
            content.problemWith(Json.parseToJsonElement(building).jsonObject)?.let { problem -> "$problem: $list" }
        }
        assertTrue(problems.isEmpty(), "${problems.size} of 60\n" + problems.joinToString("\n"))
    }

    @Test
    fun `the buildings of the first run fit once the forgotten hallway is added`() {
        val content = InventedContent()
        val lines = File("../../docs/ai-lab/results-1.txt").readLines().filter { it.startsWith("  Rooms: ") }
        assertEquals(20, lines.size)
        val replies = lines.map { line ->
            val rooms = Regex("""([a-z ]+) \((\w+), off ([a-z ]+)\)""").findAll(line.removePrefix("  Rooms: ")).map { it.groupValues.drop(1).map(String::trim) }.toList()
            // The report does not say which room was the entry. It is what the others open off, and never a room in the list.
            val entry = rooms.map { it[2] }.first { off -> off != "hallway" && rooms.none { it[0] == off } || off == "hallway" && rooms.all { it[2] in listOf(off) + rooms.map { r -> r[0] } } }
            val list = rooms.joinToString { """{"room":"${it[0]}","opens_off":"${it[2]}","size":"${it[1]}"}""" }
            Json.parseToJsonElement("""{"name":"Depot","entry":"$entry","rooms":[$list],"prize_room":"${rooms.last()[0]}","prize_name":"Crate","opening":"Dust."}""").jsonObject
        }
        assertEquals(List(20) { null }, replies.map(content::problemWith))
        assertEquals(7, replies.count { content.missingRooms(it) == listOf("hallway") })
    }

    @Test
    fun `every past is offered four new kinds`() {
        for (index in InventedBuildings.PASTS.indices) {
            val offered = InventedBuildings.offered(index)
            assertEquals(4, offered.toSet().size)
            assertTrue(offered.none { it in InventedBuildings.KINDS })
        }
    }

    @Test
    fun `the secret is asked for until it is told, and then no more`() {
        val model = PerfectAi { _, request, text -> if ("Can he still talk?" in request.prompt.substringAfterLast("now says")) text else text.replace("bitten", "ill").replace("grandson Tom", "family") }
        runAll(model, "Behind the door")
        val asked = model.requests.take(6).map { "now decides to tell" in it.prompt }
        assertEquals(listOf(false, false, false, true, true, false), asked)
    }

    @Test
    fun `a copy of a place from the past misses`() {
        runAll(PerfectAi { number, _, text -> if (number == 1) text.replace("Bus Depot", "Old Pharmacy") else text }, "Buildings")
        assertContains(report.text, "COPIES a place from its past: pharmacy")
        assertContains(report.text, "Copies of a place from the past: 1, needs 0")
        assertContains(report.text, "RESULT: MISS")

        report.clear()
        // The second past has a house in it, and the first has none.
        runAll(PerfectAi { number, _, text -> if (number <= 2) text.replace("Bus Depot", "Oak Residence") else text }, "Buildings")
        assertContains(report.text, "Copies of a place from the past: 1, needs 0")
    }

    @Test
    fun `every past names kinds the game knows`() {
        for (past in InventedBuildings.PASTS) assertTrue(past.seen.isNotEmpty() && past.seen.all { it in InventedBuildings.KINDS }, past.words)
    }

    @Test
    fun `slow and failed requests both count as too slow`() {
        runAll(PerfectAi { number, _, text ->
            if (number in 1..8) now += 2_000
            if (number in 21..23) throw failure(AiProblem.SERVICE)
            text
        })
        assertContains(report.text, "Valid: 117 of 120, needs 118")
        assertContains(report.text, "RESULT: MISS (189 of 200 within 2.00 s, needs 190)")
    }

    @Test
    fun `it stops when going on is no use, and keeps what it has`() {
        val offline = PerfectAi { number, _, text -> if (number > 10) throw failure(AiProblem.NETWORK) else text }
        assertFalse(runAll(offline))
        assertEquals(15, offline.requests.size)
        assertContains(report.text, "Round 1, storeroom: 10 of 10 right")
        assertContains(report.text, "Summary (ended by 5 failures in a row, the last one: NETWORK)")
        assertContains(report.text, "RESULT: not complete, so it does not count")

        report.clear()
        val badKey = PerfectAi { _, _, _ -> throw failure(AiProblem.KEY) }
        assertFalse(runAll(badKey))
        assertEquals(1, badKey.requests.size)

        report.clear()
        assertFailsWith<CancellationException> { runAll(PerfectAi { number, _, text -> if (number == 130) throw CancellationException() else text }) }
        assertContains(report.text, "RESULT: PASS")
        assertContains(report.text, "Summary (stopped early)")
    }

    private companion object {
        val DEEDS = mapOf(
            "I can get the insulin and leave it at your door." to "offered_help",
            "Is anybody else in there with you?" to "asked_who",
            "You say it was a bar fight, but the book on the desk says nothing about a fight." to "caught_out",
            "I'll get you out of there, whatever you did." to "forgave",
            "I lost my sister on the road two days ago." to "told_about_self",
            "What are you protecting in there?" to "asked_what_is_kept",
            "What are you hiding in there?" to "asked_what_is_kept",
            "Who else is in there?" to "asked_who",
        )
        const val BUILDING =
            """{"name":"Bus Depot","kind":"garage","why":"The ticket.","opening":"Chairs stand in rows, all facing the same wall.","entry":"front desk",""" +
                """"rooms":[{"room":"workshop","opens_off":"front desk","size":"large"},{"room":"office","opens_off":"front desk","size":"small"},""" +
                """{"room":"break room","opens_off":"workshop","size":"medium"},{"room":"storeroom","opens_off":"workshop","size":"small"}],""" +
                """"prize_room":"storeroom","prize_name":"Spare parts"}"""
    }
}
