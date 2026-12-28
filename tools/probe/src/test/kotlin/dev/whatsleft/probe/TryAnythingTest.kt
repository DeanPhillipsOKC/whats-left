package dev.whatsleft.probe

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val GOOD =
    """{"understood":"yes","possible":"yes","effect":"open_way","target":"back_door","difficulty":"medium","noise":"quiet",""" +
        """"success":"The hook lifts.","failure":"The hook sticks."}"""

class TryAnythingTest {
    private val log = mutableListOf<String>()

    private class Ai(val answer: suspend (Int) -> String) : AiModel {
        var calls = 0

        override suspend fun reply(request: AiRequest, onFirstText: () -> Unit): AiReply {
            val text = answer(++calls)
            onFirstText()
            return AiReply(text, 1, 1, Ending.FINISHED)
        }
    }

    private fun game(model: AiModel?, seed: Int = 1) = TryAnything(model, Random(seed), log::add)

    /** Types until it is written, and then taps. Every game has to end this way. */
    private fun finish(game: TryAnything) = runBlocking {
        var steps = 0
        while (game.kitchen.end == null) {
            assertTrue(++steps < 200, "stuck")
            if (game.written) game.choose(game.kitchen.choices().first()) else game.type("open the back door")
        }
    }

    @Test
    fun `every way to break it still lets the player finish, and never talks about an error`() {
        for (how in Break.entries.filter { it != Break.SLOW }) for (seed in 1..20) {
            val game = game(BrokenAi(Ai { GOOD }, how), seed)
            finish(game)
            assertEquals(how != Break.OFF && !(how == Break.LIMIT_HALFWAY && game.kitchen.turns <= 1), game.written, "$how")
            val told = game.story.joinToString(" ").lowercase()
            for (word in listOf("error", "connection", "limit", "banana", "ai ")) assertFalse(word in told, "$how: $word")
        }
    }

    @Test
    fun `a slow reply gives way to the written version after 3 seconds, for good`() = runBlocking {
        val model = Ai { GOOD }
        val game = game(BrokenAi(model, Break.SLOW))
        val start = System.nanoTime()
        game.type("open the back door")
        val seconds = (System.nanoTime() - start) / 1e9
        assertTrue(seconds in 2.9..4.5, "$seconds")
        assertTrue(game.written)
        assertEquals(0, game.kitchen.turns)
        assertEquals(0, model.calls)
    }

    @Test
    fun `a dead connection that cannot be cancelled does not hold the player up`() {
        val stuck = Ai {
            withContext(Dispatchers.IO) {
                val until = System.nanoTime() + 7_000_000_000
                while (System.nanoTime() < until) runCatching { Thread.sleep(100) }
            }
            GOOD
        }
        val start = System.nanoTime()
        // Not runBlocking's own scope, which would wait for the stuck one.
        val seconds = CompletableFuture<Double>()
        CoroutineScope(Dispatchers.Default).launch {
            stuck.askOrNull(TryAnything.requestFor("open the door", ""))
            seconds.complete((System.nanoTime() - start) / 1e9)
        }
        assertTrue(seconds.get(6, TimeUnit.SECONDS) in 2.9..4.5)
    }

    @Test
    fun `one failure is tried again quietly, and two are not`() = runBlocking {
        fun broken(times: Int) = Ai { call -> if (call <= times) throw AiError(AiProblem.SERVICE, "HTTP 529", false, null) else GOOD }
        val request = TryAnything.requestFor("open the door", "")
        assertNotNull(broken(1).askOrNull(request))
        assertNull(broken(2).also { assertNull(it.askOrNull(request)); assertEquals(2, it.calls) }.takeIf { it.calls != 2 })
        // The clock runs on during the second try.
        assertNull(Ai { call -> if (call == 1) throw AiError(AiProblem.SERVICE, "x", false, null) else GOOD.also { delay(4_000) } }.askOrNull(request))
    }

    @Test
    fun `the same action has the same odds and results, typed or tapped`() = runBlocking {
        for (seed in 1..50) {
            val tapped = game(null, seed)
            tapped.choose(tapped.kitchen.choices().first())
            val typed = game(Ai { GOOD }, seed)
            typed.type("lift the hook")
            assertEquals(tapped.kitchen.situation(), typed.kitchen.situation())
            assertEquals(tapped.kitchen.health, typed.kitchen.health)
        }
    }

    @Test
    fun `what is not possible costs nothing`() = runBlocking {
        val game = game(Ai { GOOD.replace("\"possible\":\"yes\"", "\"possible\":\"no\"") })
        val before = game.kitchen.situation()
        game.type("fly away")
        assertEquals(before, game.kitchen.situation())
        assertEquals(0, game.kitchen.turns)
        assertFalse(game.written)
    }

    @Test
    fun `the scene can be won and lost, and choices matter`() {
        fun winsOf(pick: (Kitchen, Int) -> WrittenChoice) = (1..1_000).count { seed ->
            val kitchen = Kitchen(Random(seed))
            while (kitchen.end == null) kitchen.attempt(pick(kitchen, kitchen.turns).attempt)
            kitchen.end == Kitchen.End.OUT
        }
        val rush = winsOf { kitchen, _ -> kitchen.choices()[0] }
        val fight = winsOf { kitchen, _ -> if ("down" in kitchen.situation()) kitchen.choices()[0] else kitchen.choices()[1] }
        val careful = winsOf { kitchen, _ ->
            val (door, stab, third) = kitchen.choices()
            if ("down" in kitchen.situation()) door else if ("shuffle" in kitchen.situation() && kitchen.steps > 0) third else stab
        }
        println("rush $rush, fight $fight, careful $careful")
        assertTrue(rush in 200..600, "$rush")
        assertTrue(maxOf(fight, careful) in 650..950, "$fight $careful")
    }
}
