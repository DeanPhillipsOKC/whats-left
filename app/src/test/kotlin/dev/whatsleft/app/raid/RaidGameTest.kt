package dev.whatsleft.app.raid

import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.SharedEvent
import dev.whatsleft.engine.Step
import dev.whatsleft.engine.Toll
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.engine.gear.GearEvent
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.indoors.IndoorEvent
import dev.whatsleft.engine.indoors.Interruption
import dev.whatsleft.engine.order.doneBy
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.model.*
import dev.whatsleft.testing.isDeep
import dev.whatsleft.testing.many
import dev.whatsleft.worldgen.RaidGenerator
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class RaidGameTest : RaidRuns() {
    /** Done when, W-104: the buttons say the odds, the price and the result. */
    @Test
    fun `every price is on its button before it is paid, and what health pays is told apart`() {
        var bled = 0
        // Some are tired from the start, because health only pays for what energy can't.
        for (seed in 1L..many(deep = 150, everyday = 12)) playToTheEnd(seed, energy = if (seed % 3 == 0L) 0 else null) { before, now ->
            for (deed in before.view.deeds().filter { it.choice != null }.take(4)) {
                val after = before.after(deed.choice!!.action)
                // The clock and what helps come on top, so only a moment without them can be compared. A long action can also be broken off.
                if (deed.turns >= before.view.hour.left || after.view.turn - before.view.turn >= before.view.hour.left || deed.choice.action is IndoorAction.Use || deed.turns > 1 && after.isStopped) continue
                if (deed.choice.action == IndoorAction.Wait || deed.choice.action == IndoorAction.LieLow) continue
                // Whoever is with you can be faster.
                if (deed.choice.action is FightAction.Blow && after.motion!!.beats.none { (it.event as? FightEvent.PersonStruck)?.action == deed.choice.action }) continue
                assertEquals(before.view.energy.value - deed.price.energy, after.view.energy.value, "$deed")
                if (deed.price.health > 0) {
                    bled++
                    assertEquals(0, before.view.energy.value - deed.price.energy)
                    assertTrue("costs ${deed.price.health} health" in deed.words)
                    assertTrue(after.view.health.value <= before.view.health.value - deed.price.health)
                    assertTrue(after.news.any { "Out of energy, so it takes" in it }, "${after.news}")
                }
            }
        }
        assertTrue(bled >= many(deep = 4, everyday = 1), "Only $bled")
    }

    /** Done when, W-104: it never says what to do. */
    @Test
    fun `the first of each special kind comes with one line about it, once in a run, and never with advice`() {
        val rules = content.rules.fight
        val given = mutableMapOf<EnemyKind, Int>()
        for (seed in 1L..many(deep = 4_000, everyday = 50)) {
            // A crawler is rare, because it hides until somebody hears it or searches there.
            if (seed > 400 && EnemyKind.entries.none { rules.about(it) != null && it !in given }) break
            val here = mutableSetOf<EnemyKind>()
            playToTheEnd(seed) { _, now ->
                for (kind in now.view.plan.enemies.map { it.kind }.toSet() - here) {
                    here += kind
                    val line = rules.about(kind) ?: continue
                    assertEquals(1, now.news.count { it == line }, "$kind, seed $seed")
                    given.merge(kind, 1, Int::plus)
                }
            }
        }
        // The rarest need thousands of them.
        if (isDeep) assertEquals(EnemyKind.entries.filter { rules.about(it) != null }.toSet(), given.keys, "$given") else assertTrue(given.size >= 3, "$given")
        for (kind in EnemyKind.entries) assertTrue(Regex("^(Kill|Run|Get|Keep|Stay|Don|Use|Shoot|Strike)").find(rules.about(kind).orEmpty()) == null)
    }

    /** Done when, W-104 and W-116: at most six moves at a time, and nothing that is allowed is missing. */
    @Test
    fun `the dock can do everything that is allowed, with six moves at most, and says why for the rest`() = forEveryMoment { state, view ->
        val deeds = view.deeds()
        val buttons = deeds.mapNotNull { it.choice?.action }
        // Walks are taps on the map, but for those through a door.
        val (throws, rest) = engine.legalActions(state).filter { it != HomeAction.MoveIn }.partition { it is FightAction.ThrowAt }
        val (thrown, shown) = buttons.filter { it !is FightAction.Walk && it !is FightAction.ThrowTo }.partition { it is FightAction.ThrowAt }
        // The pack asks for who it is, so there is one button for each thing.
        assertEquals(throws.map { (it as FightAction.ThrowAt).item }.toSet(), thrown.map { (it as FightAction.ThrowAt).item }.toSet())
        assertEquals(emptySet<GameAction>(), rest.toSet() - shown.toSet())
        assertTrue(deeds.mapNotNull { it.choice?.action }.all { engine.isLegal(state, it) })
        assertTrue(deeds.none { "Too far" in it.line })
        assertTrue(deeds.all { it.choice != null || it.line.isNotBlank() })
        // Guarding and waiting are there too.
        for (offer in view.offers()) assertTrue(offer.deeds.size <= 6, "${offer.deeds.map { it.name }}")
        for (deed in deeds) if (deed.aims == null) deed.choice?.let { choice ->
            assertEquals(engine.chance(state, choice.action), choice.chance)
            choice.chance?.let { assertTrue(deed.line.startsWith("$it%. "), deed.line) }
            assertEquals(engine.cost(state, choice.action).let { listOf(it.turns, it.noise) }, listOf(deed.turns, deed.noise))
        }
    }

    /** Done when, W-110: nobody has to look for a place on the floor. */
    @Test
    fun `one who only taps the dead, doors and shelves can finish a raid`() {
        val ends = (1L..many(deep = 40, everyday = 10)).map { seed ->
            var game = RaidGame.start(content, seed).goIn()
            var searched = 0
            val tried = mutableSetOf<Pick>()
            var taps = 0
            while (game.view.status == RaidStatus.ACTIVE && !game.isOut && taps++ < 300) {
                val view = game.view
                fun act(pick: Pick, isGood: (Deed) -> Boolean = { true }) = game.offerFor(pick)?.deeds?.firstOrNull { it.choice != null && isGood(it) }?.choice?.action
                val ways = game.state.raid.building.passages.map { Pick.Way(it.id) }
                val action = if (view.fighting) {
                    view.subjects.filter { it.foe != null }.firstNotNullOfOrNull { act(it.pick) }
                } else {
                    val shelf = view.plan.things.firstOrNull { it.pick !in tried }?.pick
                    val home = ways.firstNotNullOfOrNull { way -> act(way) { it.choice!!.action is IndoorAction.Leave } }
                    if (searched >= 2 && home != null) home else shelf?.let { pick -> tried += pick; act(pick) { it.choice!!.action is IndoorAction.Search } }?.also { searched++ }
                        ?: ways.filter { it !in tried }.firstNotNullOfOrNull { way -> tried += way; act(way) { it.choice!!.action !is IndoorAction.Leave } } ?: home
                } ?: view.end!!.choice!!.action
                assertTrue(engine.isLegal(game.state, action), "$action")
                game = game.after(action)
            }
            game.view.status
        }
        assertTrue(ends.count { it == RaidStatus.LEFT } * 2 >= ends.size, "${ends.groupingBy { it }.eachCount()}")
    }

    /** Done when, W-117: whoever comes along does what they do by themselves, and you are always the same one. */
    @Test
    fun `whoever is with you moves and strikes without being told`() {
        var walked = 0
        var struck = 0
        play(runs = 150) { before, now ->
            if (before == null || !before.isTogether()) return@play
            val other = before.view.people.single { !it.isYou }.id
            assertEquals(before.view.plan.you.id, now.view.plan.you.id)
            if (now.motion?.others?.get(other).orEmpty().isNotEmpty()) walked++
            struck += now.motion?.attacks.orEmpty().count { it.who == other }
        }
        assertTrue(walked > many(deep = 50, everyday = 10) && struck >= many(deep = 11, everyday = 1), "$walked walks and $struck blows")
    }

    /** Done when, W-107: nobody is a riddle. You see who it is, how they are, what they say and what the two answers do. */
    @Test
    fun `whoever waits can be taken along or left, and what they say is on the screen`() {
        val answers = mutableMapOf<String, Int>()
        play(runs = 150) { _, now ->
            val somebody = now.view.subjects.firstOrNull { it.pick == Pick.Somebody } ?: return@play
            assertTrue(now.view.plan.waiting != null)
            val offer = checkNotNull(somebody.offer)
            assertTrue(offer.head.isNotBlank() && offer.line.startsWith("“"), "$somebody")
            for (deed in offer.deeds.take(2).filter { it.choice != null }) {
                val after = now.after(deed.choice!!.action)
                if (after.isStopped || after.view.status != RaidStatus.ACTIVE) continue
                assertEquals(null, after.view.subjects.firstOrNull { it.pick == Pick.Somebody })
                val along = deed.choice!!.action is IndoorAction.BringAlong
                assertEquals(if (along) 2 else 1, after.view.people.size)
                assertTrue(after.news.any { somebody.title in it }, "${after.news}")
                answers.merge(if (along) "Take along" else "Leave", 1, Int::plus)
            }
        }
        assertTrue(answers.keys == setOf("Take along", "Leave") && answers.values.all { it > 10 }, "$answers")
    }

    /** Done when, W-107: if they fall, you go on, and outside they say goodbye. */
    @Test
    fun `you go on when they fall, and how it ended is told`() {
        val told = mutableSetOf<String>()
        // Few of them get home alive together.
        for (seed in (1L..1_000L).asSequence().takeWhile { told.size < 3 }) playToTheEnd(seed) { before, now ->
            if (before.isTogether() && before.snapshot.state.raid.crowd!!.people.size == 2 && now.view.status == RaidStatus.ACTIVE && now.snapshot.state.raid.crowd!!.people.size == 1) {
                assertEquals(now.snapshot.state.you, now.snapshot.state.raid.crowd!!.people.keys.single())
                assertTrue(now.news.any { it.endsWith(" goes down.") }, "${now.news}")
                told += "they are gone"
            }
            now.farewell?.let { line -> told += if (" is lost." in line) "they fell" else "goodbye" }
        }
        assertEquals(setOf("they are gone", "they fell", "goodbye"), told)
    }

    /** Done when, W-116: guarding and what only two can do are always there, whoever of the dead is chosen. */
    @Test
    fun `with somebody along, every move in a fight is on the screen without a tap on yourself`() {
        val moves = mutableMapOf<String, Int>()
        var alone = 0
        // Somebody comes along in few of them.
        play(runs = 150, everyday = 50) { _, now ->
            val (state, view) = now.state to now.view
            if (view.status != RaidStatus.ACTIVE) return@play
            assertEquals(view.fighting, view.guard != null)
            if (!view.fighting) return@play
            val fight = engine.legalActions(state).filterIsInstance<FightAction>().filter { it.doneBy == state.you }
            if (view.people.size < 2) alone++
            for (subject in view.subjects.filter { it.foe != null }) {
                val offer = subject.offer!!
                val shown = offer.deeds.mapNotNull { it.choice?.action }
                val target = subject.foe!!.id
                for (move in fight.filter { it.target == target && it !is FightAction.ThrowAt || it is FightAction.Call }) {
                    assertTrue(move in shown, "$move: ${offer.deeds.map { it.name }}")
                    if (view.people.size > 1) moves.merge(move::class.simpleName!!, 1, Int::plus)
                }
                assertEquals(FightAction.Guard(state.you) in fight, checkNotNull(view.guard).choice != null)
            }
        }
        assertTrue(alone > 100 && moves.keys.containsAll(setOf("Strike", "Shove", "Special", "Call")), "$alone alone, $moves")
    }

    /** Done when, W-116: a warning never takes the place of the odds, and only the end of the turn has to be held. */
    @Test
    fun `a deadly situation still shows the odds, and a tap is enough`() {
        var deadly = 0
        play(runs = 150) { _, now ->
            if (now.view.status != RaidStatus.ACTIVE || !now.view.fighting) return@play
            for (deed in now.view.deeds().filter { it.choice != null && it.aims == null && it != now.view.end && it.name != "Hold to leave" }) {
                assertTrue(!deed.hold, "$deed")
                if (!deed.isDeadly) continue
                assertTrue(deed.bites > 0 && "can kill" in deed.words && "kill you" !in deed.line, "$deed")
                val chance = deed.choice!!.chance ?: continue
                deadly++
                assertTrue("$chance%" in deed.line, deed.line)
                if (deed.choice.action is FightAction.Strike) assertTrue(Regex("Health \\d+ to \\d+|Kills it|Its armor").containsMatchIn(deed.line), deed.line)
            }
        }
        assertTrue(deadly > 50, "Only $deadly")
    }

    /** Done when, W-116 and W-117: you are you, and whoever is with you goes by name. */
    @Test
    fun `with somebody along, the news says who was bitten`() {
        var bitten = 0
        play(runs = 250) { before, now ->
            if (before == null || !before.isTogether()) return@play
            val bites = now.motion?.beats.orEmpty().mapNotNull { it.event as? FightEvent.PersonBitten }.groupBy { it.who }
            for (person in before.view.people) bites[person.id]?.let { hits ->
                bitten++
                val (whom, loses) = if (person.isYou) "you" to "You lose" else person.name to "${person.name} loses"
                assertTrue(now.news.any { if (hits.size == 1) "bites $whom for ${hits.single().damage}." in it else it.startsWith("$loses ${hits.sumOf { hit -> hit.damage }} health") }, "$hits: ${now.news}")
            }
        }
        assertTrue(bitten > many(deep = 30, everyday = 4), "Only $bitten")
    }

    /** Done when, W-116: only the noise is red when it passes a mark, and a room tells its story when there is time for it. */
    @Test
    fun `noise colors nothing but itself, and a room is silent in a fight`() {
        var loud = 0
        play(runs = 150) { _, now ->
            if (now.view.status != RaidStatus.ACTIVE) return@play
            for (deed in now.view.deeds().filter { it.isLoud && it.turns > 1 && it.choice?.action != IndoorAction.LieLow }) {
                loud++
                assertTrue(!deed.warning, "$deed")
            }
            if (now.view.fighting) assertTrue(now.news.none { it in now.stories }, "${now.news}")
        }
        assertTrue(loud > many(deep = 20, everyday = 3), "Only $loud")
    }

    @Test
    fun `whatever nobody has seen stays hidden`() = play(runs = 150) { _, now ->
        val (state, view) = now.state to now.view
        if (view.status != RaidStatus.ACTIVE) return@play
        val rooms = state.raid.building.rooms
        // From a cellar the room above is hidden, and from anywhere else the cellar is.
        val cellar = rooms.firstOrNull { it.under != null }
        val away = if (cellar?.id == state.raid.room) cellar.under else cellar?.id
        val seen = rooms.filter { it.seen && it.id != away }.map { it.id }.toSet()
        assertEquals(seen.toList(), view.plan.rooms.map { it.id })
        val inView = engine.deadInView(state).map { it.id }.toSet()
        assertEquals(inView, view.subjects.mapNotNull { it.foe?.id }.toSet())
        assertTrue(inView.containsAll(view.plan.enemies.map { it.id }))

        // Changing what is unseen changes nothing on the screen.
        val hidden = state.copy(
            raid = state.raid.copy(
                building = state.raid.building.copy(
                    rooms = rooms.map {
                        // Everybody knows where the meal is.
                        val bare = it.copy(loot = it.loot.filter { stack -> stack.item == state.raid.building.meal.item && it.id == state.raid.building.meal.room }, floor = if (it.id == state.raid.room) it.floor else emptyList())
                        if (it.seen || it.under != null || it.id == state.raid.building.meal.room) bare else bare.copy(type = RoomTypeId("room.kitchen"))
                    },
                ),
            ),
        )
        assertEquals(view, raidView(hidden, engine, content))
    }

    /** Done when, W-104: red arrows for bites, dotted lines for walks. Nothing hurts that wasn't shown. */
    @Test
    fun `the map shows what the dead do when nobody does anything, and the button what it costs`() {
        var bites = 0
        var walks = 0
        play(runs = 250) { before, now ->
            val action = now.motion?.action
            if (before == null || before.view.status != RaidStatus.ACTIVE) return@play
            val risk = before.view.risk
            assertEquals(before.view.plan.enemies.any { it.bites == before.view.plan.you.id } && risk > 0, risk > 0)
            if (action != IndoorAction.Wait || !before.view.fighting || before.view.people.size > 1) return@play
            val taken = now.motion.beats.sumOf { (it.event as? FightEvent.PersonBitten)?.takeIf { bite -> bite.who == before.view.plan.you.id }?.damage ?: 0 }
            assertEquals(risk, taken.coerceAtMost(before.view.health.value))
            assertTrue(before.view.end!!.run {
                if (risk >= before.view.health.value) line == (if (engine.fallsLeft(before.state) > 0) "The bites put you down" else "The bites kill you") && warning && hold && name == "Hold to wait"
                else if (risk > 0) line.startsWith("You lose $risk") && warning && !hold else "You lose" !in line && !hold
            }, "$risk: ${before.view.end}")
            if (risk > 0) bites++
            for (enemy in before.view.plan.enemies.filter { it.walks.isNotEmpty() }) {
                val after = now.view.plan.enemies.firstOrNull { it.id == enemy.id } ?: continue
                assertEquals(enemy.walks.last(), after.at)
                walks++
            }
        }
        assertTrue(bites > many(deep = 20, everyday = 2) && walks > many(deep = 20, everyday = 0), "$bites bites and $walks walks")
    }
}
