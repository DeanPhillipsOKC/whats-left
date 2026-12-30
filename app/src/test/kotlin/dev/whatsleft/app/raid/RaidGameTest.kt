package dev.whatsleft.app.raid

import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.SharedEvent
import dev.whatsleft.engine.Step
import dev.whatsleft.engine.Toll
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.engine.gear.GearEvent
import dev.whatsleft.engine.goal.GoalAction
import dev.whatsleft.engine.goal.doneBy
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.indoors.IndoorEvent
import dev.whatsleft.engine.indoors.Interruption
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.model.*
import dev.whatsleft.worldgen.RaidGenerator
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class RaidGameTest {
    private val content = loadContent()
    private val engine = Engine(content, RaidGenerator(content))

    /** Random runs, which start in every building type. [check] sees each moment of them. */
    private fun forEveryMoment(runs: Long = 150, check: (state: GameState, view: RaidView) -> Unit) = play(runs) { _, now -> if (now.view.status == RaidStatus.ACTIVE) check(now.state, now.view) }

    /** Plays a run by tapping anything. [check] sees each step. */
    private fun playToTheEnd(seed: Long, check: (before: RaidGame, now: RaidGame) -> Unit = { _, _ -> }): RaidGame {
        val dice = RandomStream(seed)
        var game = RaidGame.start(content, seed)
        while (game.summary == null) {
            val next = if (game.isOut) game.onward(content, dice.nextInt(3)) else game.after(checkNotNull(game.tap(dice)))
            check(game, next)
            game = next
        }
        return game
    }

    /** Plays random runs, and leaves only when nothing else is possible. */
    private fun play(runs: Long, check: (before: RaidGame?, now: RaidGame) -> Unit) {
        for (seed in 1L..runs) {
            val dice = RandomStream(seed)
            var game = RaidGame.start(content, seed)
            check(null, game)
            while (game.summary == null && game.view.turn < 200) {
                val action = if (game.isOut) null else checkNotNull(game.tap(dice, leaves = false))
                if (action != null) game = game.playing(action)
                val next = if (action == null) game.onward(content) else game.after(action)
                check(game, next)
                game = next
            }
        }
    }

    /** Nobody but the survivor, in the middle of the first room, with these of the dead around them. Each stands so many steps to the right. */
    private fun raidWith(vararg dead: Dead, pack: List<String> = emptyList(), energy: Int = 10): GameState {
        val state = (1L..50L).asSequence().flatMap { seed -> content.buildings.keys.map { engine.withPlaces(RaidGenerator(content).start(seed, it).state, RandomStreams.fromSeed(seed)) } }
            .first { state -> state.raid.building.rooms.first { it.id == state.raid.room }.area.width >= 4 }
        val crowd = state.raid.crowd!!
        val bare = state.raid.building.copy(rooms = state.raid.building.rooms.map { it.copy(furniture = emptyList()) })
        val here = bare.rooms.first { it.id == state.raid.room }.area
        val middle = Place(here.x * 8 + 8, (here.y * 8 + here.height * 4).let { it - it % 4 })
        return state.copy(
            people = state.people.withPerson(state.survivor.copy(pack = pack.map { ItemStack(ItemTypeId("item.$it"), 1) }, health = 5, energy = energy)),
            raid = state.raid.copy(
                building = bare,
                crowd = crowd.copy(
                    people = crowd.people.mapValues { (_, stand) -> stand.copy(at = middle, facing = Facing(1, 0)) },
                    dead = dead.mapIndexed { index, one -> one.copy(id = EnemyId(index + 1), at = Place(middle.x + one.at.x, middle.y + one.at.y)) },
                    known = dead.indices.map { EnemyId(it + 1) }.toSet(),
                ),
            ),
        )
    }

    private fun dead(kind: EnemyKind = EnemyKind.SHAMBLER, right: Int = 4, down: Int = 0, mood: Mood = Mood.HUNTING, after: Boolean = true, isDown: Boolean = false): Dead {
        val template = engine.withPlaces(RaidGenerator(content).start(1, content.buildings.keys.first()).state, RandomStreams.fromSeed(1))
        return Dead(EnemyId(0), kind, Place(right, down), Facing(-1, 0), engine.healthOf(kind), mood, after = template.you.takeIf { after && mood == Mood.HUNTING }, isDown = isDown)
    }

    private fun view(state: GameState) = raidView(state, engine, content)

    private fun news(state: GameState, vararg events: GameEvent) = describe(state, Step(state, events.toList()), content, state.raid.crowd!!.dead.map { it.id }.toSet())

    /** Done when, W-104: the buttons say the odds, the price and the result. */
    @Test
    fun `every price is on its button before it is paid, and what health pays is told apart`() {
        var bled = 0
        for (seed in 1L..150L) playToTheEnd(seed) { before, now ->
            for (deed in before.view.deeds().filter { it.choice != null }.take(4)) {
                val after = before.after(deed.choice!!.action).turnTo(before.view.plan.you.id)
                // They are out, and somebody else is played.
                if (after.state.you != before.state.you) continue
                // The clock and what helps come on top, so only a moment without them can be compared. A long action can also be broken off.
                if (deed.turns >= before.view.hour.left || after.view.turn - before.view.turn >= before.view.hour.left || deed.choice.action is IndoorAction.Use || after.isStopped) continue
                if (deed.choice.action == IndoorAction.Wait || deed.choice.action == IndoorAction.LieLow) continue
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
        assertTrue(bled > 20, "Only $bled")
    }

    /** Done when, W-104: it never says what to do. */
    @Test
    fun `the first of each special kind comes with one line about it, once in a run, and never with advice`() {
        val rules = content.rules.fight
        val given = mutableMapOf<EnemyKind, Int>()
        for (seed in 1L..4_000L) {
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
        assertEquals(EnemyKind.entries.filter { rules.about(it) != null }.toSet(), given.keys, "$given")
        for (kind in EnemyKind.entries) assertTrue(Regex("^(Kill|Run|Get|Keep|Stay|Don|Use|Shoot|Strike)").find(rules.about(kind).orEmpty()) == null)
    }

    /** Done when, W-104 and W-116: at most six moves at a time, and nothing that is allowed is missing. */
    @Test
    fun `the dock can do everything that is allowed, with six moves at most, and says why for the rest`() = forEveryMoment { state, view ->
        val deeds = view.deeds()
        // Whatever is too far away has its own rules, and so does a search that begins somewhere.
        fun GameAction.isFar() = this is GoalAction || this is IndoorAction.Search && room != null
        val buttons = deeds.mapNotNull { it.choice?.action }.filter { !it.isFar() }
        // Walks are taps on the map, but for those through a door.
        val (throws, rest) = engine.legalActions(state).filter { it != HomeAction.MoveIn && it.doneBy.let { who -> who == null || who == state.you } }.partition { it is FightAction.ThrowAt }
        val (thrown, shown) = buttons.filter { it !is FightAction.Walk && it !is FightAction.ThrowTo }.partition { it is FightAction.ThrowAt }
        // The pack asks for who it is, so there is one button for each thing.
        assertEquals(throws.map { (it as FightAction.ThrowAt).item }.toSet(), thrown.map { (it as FightAction.ThrowAt).item }.toSet())
        assertEquals(rest.toSet(), shown.toSet())
        assertTrue(deeds.mapNotNull { it.choice?.action }.all { engine.isLegal(state, it) })
        assertTrue(deeds.none { "Too far" in it.line })
        assertTrue(deeds.all { it.choice != null || it.line.isNotBlank() })
        // The pace and the end of the turn are there too.
        for (offer in view.offers()) assertTrue(offer.deeds.size <= 6, "${offer.deeds.map { it.name }}")
        for (deed in deeds) if (deed.aims == null) deed.choice?.let { choice ->
            // That one is about the bites on the way, and the odds are on the button beside it.
            val isGuard = deed.name == "Go guarded"
            assertEquals(engine.chance(state, choice.action), choice.chance)
            choice.chance?.takeIf { !isGuard }?.let { assertTrue(deed.line.startsWith("$it%. ") || choice.action.isFar() && "$it%" in deed.line, deed.line) }
            assertEquals(engine.cost(state, choice.action).let { listOf(if (choice.action is GoalAction) 0 else it.turns, it.noise) }, listOf(deed.turns, deed.noise))
        }
    }

    /** Done when, W-110: what somebody is on their way to is still chosen, going on is the first button, and everything else is there beside it. */
    @Test
    fun `whoever is on their way is asked again in every turn of a fight, with every other move beside it`() {
        var asked = 0
        val names = mutableSetOf<String>()
        play(runs = 150) { _, now ->
            val goal = now.state.raid.crowd?.people?.get(now.state.you)?.goal ?: return@play
            if (now.view.status != RaidStatus.ACTIVE || !now.view.fighting || now.state.raid.crowd!!.people.getValue(now.state.you).actions == 0) return@play
            val pick = now.view.startPick(null)
            val offer = now.offerFor(pick) ?: return@play
            val first = offer.left!!.choice?.action ?: return@play
            // How they walk can change on the way.
            fun GameAction.anyPace() = if (this is FightAction.Walk) copy(pace = Pace.WALK) else this
            assertEquals(goal.anyPace(), first.wants.anyPace(), "$pick: ${offer.deeds.map { it.name }}")
            if (first is GoalAction.GoFor) assertTrue(offer.left.name == "Keep going" && Regex("\\d+ more turns?$").containsMatchIn(offer.left.line), offer.left.line)
            // The odds don't get lost on the way.
            if (first is GoalAction.GoFor) engine.chance(now.state, first)?.let { assertTrue("$it%, " in offer.left.line, offer.left.line) }
            names += offer.left.name
            if (goal is FightAction.Strike) for (other in listOf(FightAction.Shove(goal.who, goal.target), FightAction.Guard(goal.who))) {
                val far = GoalAction.GoFor(goal.who, other)
                if (other is FightAction.Shove && (engine.isLegal(now.state, other) || engine.isLegal(now.state, far))) assertTrue(offer.deeds.any { it.choice?.action?.wants == other }, "${offer.deeds.map { it.name }}")
            }
            asked++
        }
        assertTrue(asked > 100 && names.containsAll(setOf("Keep going", "Strike")), "$asked $names")
    }

    /** Done when, W-110: nobody has to look for a place on the floor. */
    @Test
    fun `one who only taps the dead, doors and shelves can finish a raid`() {
        val ends = (1L..40L).map { seed ->
            var game = RaidGame.start(content, seed).goIn()
            var searched = 0
            val tried = mutableSetOf<Pick>()
            var taps = 0
            while (game.view.status == RaidStatus.ACTIVE && !game.isOut && taps++ < 300) {
                val view = game.view
                fun act(pick: Pick, isGood: (Deed) -> Boolean = { true }) = game.offerFor(pick)?.deeds?.firstOrNull { it.choice != null && isGood(it) }?.choice?.action
                val ways = game.state.raid.building.passages.map { Pick.Way(it.id) }
                val action = if (view.fighting) {
                    view.goal?.let { act(it) } ?: view.subjects.filter { it.foe != null }.firstNotNullOfOrNull { act(it.pick) }
                } else {
                    val shelf = view.plan.things.firstOrNull { it.pick !in tried }?.pick
                    val home = ways.firstNotNullOfOrNull { way -> act(way) { it.choice!!.action.wants is IndoorAction.Leave } }
                    if (searched >= 2 && home != null) home else shelf?.let { pick -> tried += pick; act(pick) { it.choice!!.action.wants is IndoorAction.Search } }?.also { searched++ }
                        ?: ways.filter { it !in tried }.firstNotNullOfOrNull { way -> tried += way; act(way) { it.choice!!.action.wants !is IndoorAction.Leave } } ?: home
                } ?: view.end!!.choice!!.action
                assertTrue(engine.isLegal(game.state, action), "$action")
                game = game.after(action)
            }
            game.view.status
        }
        assertTrue(ends.count { it == RaidStatus.LEFT } >= 20, "${ends.groupingBy { it }.eachCount()}")
    }

    private fun RaidGame.isTogether() = view.status == RaidStatus.ACTIVE && view.people.size == 2

    /** Done when, W-107: both are played by you, each with actions, a pack and health of their own. */
    @Test
    fun `with somebody along, both can be played, and turning to the other changes nothing in the game`() {
        var both = 0
        var byItself = 0
        play(runs = 150) { before, now ->
            if (before != null && before.isTogether() && now.isTogether() && before.view.plan.you.id != now.view.plan.you.id) byItself++
            if (!now.isTogether()) return@play
            both++
            val (one, other) = now.view.people.partition { it.isPlayed }.let { it.first.single() to it.second.single() }
            val turned = now.turnTo(other.id)
            assertEquals(now.snapshot, turned.snapshot)
            assertEquals(now.mark, turned.mark)
            assertEquals(other.id, turned.view.plan.you.id)
            assertEquals(now.view.people.map { it.copy(isPlayed = !it.isPlayed) }, turned.view.people)
            assertEquals(listOf(other.health, now.snapshot.state.people.getValue(other.id).pack.size), listOf(turned.view.health, turned.view.packItems.size))
            assertEquals(now.view, turned.turnTo(one.id).view)
            // Whoever stands on the same floor is on the map of the other.
            assertEquals(now.view.plan.others.map { it.id }, listOf(other.id).filter { turned.view.plan.below == now.view.plan.below })
        }
        assertTrue(both > 200 && byItself > 10, "$both moments, and $byItself times the other had actions left")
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
            for (deed in offer.deeds.take(2).filter { it.choice != null && it.choice.action !is GoalAction }) {
                val after = now.after(deed.choice!!.action)
                if (after.isStopped || after.view.status != RaidStatus.ACTIVE) continue
                assertEquals(null, after.view.subjects.firstOrNull { it.pick == Pick.Somebody })
                val along = deed.choice!!.action is IndoorAction.BringAlong
                assertEquals(if (along) 2 else 0, after.view.people.size)
                assertTrue(after.news.any { somebody.title in it }, "${after.news}")
                answers.merge(if (along) "Take along" else "Leave", 1, Int::plus)
            }
        }
        assertTrue(answers.keys == setOf("Take along", "Leave") && answers.values.all { it > 10 }, "$answers")
    }

    /** Done when, W-107: if one falls, the other goes on, and outside they say goodbye. */
    @Test
    fun `the last one inside goes on, and how it ended is told`() {
        val told = mutableSetOf<String>()
        // Few of them get home alive together.
        for (seed in (1L..1_000L).asSequence().takeWhile { told.size < 5 }) playToTheEnd(seed) { before, now ->
            if (before.isTogether() && now.view.status == RaidStatus.ACTIVE && now.snapshot.state.raid.crowd!!.people.size == 1) {
                val left = now.snapshot.state.raid.crowd!!.people.keys.single()
                assertEquals(left, now.view.plan.you.id)
                val name = now.state.survivor.name
                assertTrue(now.news.any { "$name goes on alone" in it || it.endsWith(" goes down.") || it.endsWith(" is out.") }, "${now.news}")
                told += if (left == now.snapshot.state.you) "they are gone" else "you are gone"
            }
            now.farewell?.let { line -> told += if ("didn’t make it" in line) "they fell" else if ("leaves you" in line) "gift" else "goodbye" }
        }
        assertEquals(setOf("they are gone", "you are gone", "they fell", "gift", "goodbye"), told)
    }

    /** Done when, W-116: guarding and what only two can do are always there, whoever of the dead is chosen. */
    @Test
    fun `with somebody along, every move in a fight is on the screen without a tap on yourself`() {
        val moves = mutableMapOf<String, Int>()
        var alone = 0
        play(runs = 150) { _, now ->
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
                val guard = checkNotNull(offer.guard)
                assertTrue(guard.name == "Guard" || guard.name == "Go guarded", guard.name)
                if (guard.name == "Guard") assertEquals(FightAction.Guard(state.you) in fight, guard.choice != null)
            }
        }
        assertTrue(alone > 100 && moves.keys.containsAll(setOf("Strike", "Shove", "Special", "Hold", "Call")), "$alone alone, $moves")
    }

    /** Done when, W-116: a warning never takes the place of the odds, and only the end of the turn has to be held. */
    @Test
    fun `a deadly situation still shows the odds, and a tap is enough`() {
        var deadly = 0
        play(runs = 150) { _, now ->
            if (now.view.status != RaidStatus.ACTIVE || !now.view.fighting) return@play
            for (deed in now.view.deeds().filter { it.choice != null && it.aims == null && it != now.view.end && it.name != "Go guarded" }) {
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

    /** Done when, W-116: with more than one inside, nobody is you, so every line stays true whoever is played. */
    @Test
    fun `with somebody along, the news and the buttons use names`() {
        val you = Regex("\\b[Yy]ou(r|rs)?\\b")
        var bitten = 0
        play(runs = 250) { _, now ->
            if (!now.isTogether()) return@play
            for (game in now.forEverybody()) {
                assertTrue(game.news.none(you::containsMatchIn), "${game.news}")
                assertTrue(now.news.containsAll(game.news), "${now.news} and ${game.news}")
                for (offer in game.view.offers()) assertTrue((offer.all.flatMap { listOf(it.name, it.line, it.words) } + offer.head + offer.line).none(you::containsMatchIn), "$offer")
                for (deed in listOfNotNull(game.view.guard, game.view.end)) assertTrue(!you.containsMatchIn(deed.line + deed.words), "$deed")
                for (subject in game.view.subjects) assertTrue(!you.containsMatchIn(subject.detail), subject.detail)
            }
            // Who is named is who it happened to.
            val bites = now.motion?.beats.orEmpty().mapNotNull { it.event as? FightEvent.PersonBitten }.groupBy { it.who }
            for ((who, hits) in bites) now.view.people.firstOrNull { it.id == who }?.let { person ->
                bitten++
                assertTrue(now.news.any { if (hits.size == 1) "bites ${person.name} for ${hits.single().damage}." in it else it.startsWith("${person.name} loses ${hits.sumOf { hit -> hit.damage }} health") }, "${now.news}")
            }
        }
        assertTrue(bitten > 50, "Only $bitten")
    }

    /** Done when, W-116: only the noise is red when it passes a mark, and a room tells its story when there is time for it. */
    @Test
    fun `noise colors nothing but itself, and a room is silent in a fight`() {
        var loud = 0
        play(runs = 150) { _, now ->
            if (now.view.status != RaidStatus.ACTIVE) return@play
            for (deed in now.view.deeds().filter { it.isLoud && it.choice?.action is GoalAction }) {
                loud++
                assertTrue(!deed.warning, "$deed")
            }
            if (now.view.fighting) assertTrue(now.news.none { it in now.stories }, "${now.news}")
        }
        assertTrue(loud > 20, "Only $loud")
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
        assertEquals(view, raidView(hidden, engine, content, yours = now.snapshot.state.you))
    }

    /** Done when, W-104: red arrows for bites, dotted lines for walks. Nothing hurts that wasn't shown. */
    @Test
    fun `the map shows what the dead do when the turn ends, and the button what it costs`() {
        var bites = 0
        var walks = 0
        play(runs = 250) { before, now ->
            val action = now.motion?.action
            if (before == null || before.view.status != RaidStatus.ACTIVE) return@play
            val risk = before.view.risk
            assertEquals(before.view.plan.enemies.any { it.bites == before.view.plan.you.id } && risk > 0, risk > 0)
            if (action != FightAction.EndTurn) return@play
            val taken = now.motion.beats.sumOf { (it.event as? FightEvent.PersonBitten)?.takeIf { bite -> bite.who == before.view.plan.you.id }?.damage ?: 0 }
            assertEquals(risk, taken.coerceAtMost(before.view.health.value))
            assertTrue(before.view.end!!.run {
                val (who, loses) = if (before.view.people.isEmpty()) "you" to "You lose" else before.state.survivor.name.let { it to "$it loses" }
                if (risk >= before.view.health.value) line == "The bites kill $who" && warning && hold && name == "Hold to end turn"
                else if (before.view.people.any { it.risk >= it.health.value }) line.startsWith("The bites kill ") && warning && hold && name == "Hold to end turn"
                else if (risk > 0) line.startsWith("$loses $risk") && warning && !hold else loses !in line && !hold
            }, "$risk: ${before.view.end}")
            if (risk > 0) bites++
            for (enemy in before.view.plan.enemies.filter { it.walks.isNotEmpty() }) {
                val after = now.view.plan.enemies.firstOrNull { it.id == enemy.id } ?: continue
                assertEquals(enemy.walks.last(), after.at)
                walks++
            }
        }
        assertTrue(bites > 50 && walks > 50, "$bites bites and $walks walks")
    }

    @Test
    fun `the result of a blow is on the button, and the fight goes as it says`() {
        val offer = view(raidWith(dead())).subjects.first { it.foe != null }.offer!!
        val (strike, shove) = offer.deeds
        assertEquals("Guard", offer.guard!!.name)
        assertEquals(listOf("Strike", "Shove"), offer.deeds.map { it.name })
        assertEquals(listOf("Strike", "Shove", "Hook a leg"), armed("crowbar").map { it.name })
        assertTrue(Regex("\\d+%\\. (Health \\d to \\d|Kills it)").matches(strike.line), strike.line)
        assertTrue(Regex("\\d+%\\. (It falls|A step back)").matches(shove.line), shove.line)
        // One that is a few steps away takes a walk first, and with it the whole turn.
        val away = view(raidWith(dead(right = 12))).subjects.first { it.foe != null }.offer!!.deeds
        assertEquals("Go strike", away[0].name)
        assertTrue(away[0].line.endsWith(", 2 actions"), away[0].line)
        assertEquals("Too heavy", view(raidWith(dead(EnemyKind.RIOT_DEAD))).subjects.first { it.foe != null }.offer!!.deeds.first { it.name == "Shove" }.line)
        // What a gun does best depends on who is chosen, and that comes first.
        assertEquals(listOf("Take aim", "Shove", "Shoot", "Strike"), armed("pistol", "pistol_rounds").map { it.name })
        assertEquals(listOf("Strike", "Shove", "Take aim", "Shoot"), armed("pistol", "pistol_rounds", enemy = dead(isDown = true)).map { it.name })
        assertEquals("Not loaded", armed("pistol").first { it.name == "Shoot" }.line)
        assertEquals("Needs 2 rounds", armed("shotgun", "shotgun_shells").first { it.name == "Both barrels" }.line)
    }

    /** The buttons for one of the dead, with the first of these in hand. */
    private fun armed(vararg pack: String, enemy: Dead = dead()) = raidWith(enemy, pack = pack.toList()).let { state -> state.copy(people = state.people.withPerson(state.survivor.copy(inHand = ItemTypeId("item.${pack[0]}")))) }
        .let { view(it) }.subjects.first { it.foe != null }.offer!!.deeds

    @Test
    fun `the move of a weapon says what comes of it`() {
        fun line(weapon: String, vararg more: String, enemy: Dead = dead()) = armed(weapon, *more, enemy = enemy).let { deeds -> content.moves.getValue(content.items.getValue(ItemTypeId("item.$weapon")).move!!).let { move -> deeds.first { it.name == move.name }.line } }
        assertEquals("95%. It falls", line("crowbar"))
        assertEquals("80%. Health 3 to 2, flies back", line("baseball_bat"))
        assertEquals("75%. Health 5 to 2", line("hammer", enemy = dead(EnemyKind.RIOT_DEAD)))
        assertTrue(line("pistol", "pistol_rounds").endsWith("2 actions"))
        assertEquals("Does nothing to it", line("baseball_bat", enemy = dead(EnemyKind.RIOT_DEAD)))
        assertTrue("bursts for" in line("fire_axe", enemy = dead(EnemyKind.BLOATER)))
    }

    @Test
    fun `what can be thrown asks for a target first, and one that is caught off guard is named`() {
        fun throws(item: String, vararg enemies: Dead) = view(raidWith(*enemies, pack = listOf(item))).packItems.first().offer!!.deeds.first { it.name == "Throw" }
        assertEquals(Pick.Throw(ItemTypeId("item.brick"), EnemyId(2)), throws("brick", dead(right = 12), dead(right = 0, down = 8)).aims)
        assertEquals("Nobody in reach", throws("brick").line)
        assertEquals(Pick.Throw(ItemTypeId("item.glass_bottle")), throws("glass_bottle").aims)
        assertEquals("Throw", throws("canned_beans", dead()).name)
        assertEquals("Caught off guard, then bites for 2", view(raidWith(dead().copy(isSurprised = true))).subjects.first { it.foe != null }.foe!!.next)
    }

    @Test
    fun `what is said about one of the dead is what it does next`() {
        fun next(dead: Dead) = view(raidWith(dead)).subjects.first { it.foe != null }.foe!!.next
        assertTrue(next(dead()).startsWith("Bites you for "))
        assertEquals("After you", next(dead(right = 12)))
        assertEquals("On the floor", next(dead(isDown = true)))
        assertEquals("Asleep", next(dead(EnemyKind.SLEEPER, right = 12, mood = Mood.ASLEEP)))
    }

    /** Done when, W-104: the buttons "Finish searching", with the turns that are left, and "Wait". */
    @Test
    fun `a search that was broken off can be finished, and time can pass`() {
        var finished = 0
        val names = mutableSetOf<String>()
        play(runs = 150) { _, now ->
            if (now.view.status != RaidStatus.ACTIVE) return@play
            names += now.view.end!!.name
            assertEquals(if (!now.view.fighting) "Wait" else if (now.view.end.hold) "Hold to end turn" else "End turn", now.view.end.name)
            val finish = now.view.offerFor(Pick.Here)!!.left?.takeIf { it.name == "Finish searching" } ?: return@play
            val left = now.state.raid.let { raid -> raid.building.rooms.first { it.id == raid.room }.searching!!.finds.size }
            if (finish.choice == null) return@play
            assertTrue("raws a" in finish.line || "akes sleepers" in finish.line || finish.line.startsWith("${turns(left)} left"), finish.line)
            assertEquals(left, finish.turns)
            finished++
        }
        assertTrue(finished > 10, "Only $finished")
        assertEquals(setOf("End turn", "Hold to end turn", "Wait"), names)
    }

    @Test
    fun `an arrow shows where more of the dead come in, but not in a room nobody has seen`() {
        var arrows = 0
        var hidden = 0
        forEveryMoment { state, view ->
            val rooms = view.plan.rooms.map { it.area }
            for (alarm in view.plan.alarms) {
                assertTrue(rooms.any { alarm.at.x in it.x until it.x + it.width && alarm.at.y in it.y until it.y + it.height })
                assertTrue((alarm.turns ?: 1) in 1..CLOSE)
                arrows++
            }
            val exits = state.raid.arrivals.filter { it.turn - state.turn in 1..CLOSE }.map { arrival -> state.raid.building.passages.first { it.id == arrival.at }.spot }
            hidden += exits.count { spot -> view.plan.alarms.none { it.at == spot } }
        }
        assertTrue(arrows > 10 && hidden > 0, "$arrows arrows and $hidden without one")
    }

    /** Done when, W-74: announced before it strikes, nobody follows a promise of the button, and the button says when it won't help. */
    @Test
    fun `the button for lying low keeps its word`() {
        val lines = mutableSetOf<String>()
        for (seed in 1L..300L) playToTheEnd(seed) { before, _ ->
            val deed = before.view.offerFor(Pick.Here)?.deeds?.firstOrNull { it.name == "Lie low" } ?: return@playToTheEnd
            if (deed.choice == null) return@playToTheEnd run { lines += deed.line }
            val after = before.after(deed.choice.action)
            assertEquals(before.view.hour.left, deed.turns)
            assertEquals(1, deed.price.energy + deed.price.health)
            if (after.view.status != RaidStatus.ACTIVE) return@playToTheEnd
            val came = after.motion!!.beats.any { it.event is IndoorEvent.DeadCameIn || it.event is FightEvent.PersonBitten || it.event is FightEvent.DeadWalked }
            if (!deed.warning && !deed.isLoud) {
                assertEquals(if (before.view.people.size > 1) "Nobody finds either of them" else "Until the hour. Nobody finds you", deed.line)
                assertTrue(!came && after.view.noise.value < content.rules.hour.hidesUnder && after.motion!!.beats.none { (it.event as? IndoorEvent.Stopped)?.turnsLeft.let { left -> left != null && left > 0 } }, "Seed $seed, turn ${before.view.turn}, noise ${before.view.noise.value} to ${after.view.noise.value}, $came: ${after.news} ${after.motion?.beats?.map { it.event }}")
            }
            lines += if (deed.warning) "Too loud" else deed.line
        }
        assertTrue(lines.containsAll(setOf("One of them is up", "Until the hour. Nobody finds you", "Too loud")), "$lines")
    }

    @Test
    fun `an action that is no longer possible does nothing`() {
        val start = RaidGame.start(content, 1)
        val action = start.view.offerFor(Pick.Here)!!.left!!.choice!!.action
        val searched = start.after(action)
        assertNotEquals(start.view, searched.view)
        if (!engine.isLegal(searched.snapshot.state, action)) assertSame(searched, searched.after(action))
        assertSame(start, start.after(FightAction.Strike(start.snapshot.state.you, EnemyId(99))))
    }

    /** Done when, W-104: one line says what happened, and it never says what to do. */
    @Test
    fun `the news starts with what stopped you, and then with what it cost`() {
        val state = raidWith(dead(EnemyKind.RUNNER), dead(EnemyKind.SLEEPER), dead())
        fun stop(why: Interruption, by: Int?) = IndoorEvent.Stopped(why, by?.let(::EnemyId), 1)
        fun bite(by: Int, damage: Int, blocked: Int = 0) = FightEvent.PersonBitten(state.you, EnemyId(by), damage, blocked)
        assertEquals(listOf("You see a runner."), news(state, stop(Interruption.CAME_INTO_VIEW, 1)))
        val walks = FightEvent.DeadWalked(EnemyId(1), listOf(Place(4, 4)))
        assertEquals(listOf("A runner comes in."), news(state, walks, stop(Interruption.CAME_INTO_VIEW, 1)))
        assertEquals(listOf("The sleeper wakes."), news(state, stop(Interruption.WOKE, 2)))
        assertEquals(listOf("The shambler comes for you."), news(state, stop(Interruption.COMES, 3)))
        assertEquals(listOf("The runner bites you for 2."), news(state, bite(1, 2), stop(Interruption.HURT, 1)))
        assertEquals(listOf("The runner bites you for 1. Armor stopped 2."), news(state, bite(1, 1, 2)))
        assertEquals("You lose 4 health: runner 2, shambler 2.", news(state, bite(1, 2), bite(3, 2)).first())
        assertEquals(listOf("A runner comes in.", "The shambler bites you for 2."), news(state, walks, bite(3, 2), stop(Interruption.CAME_INTO_VIEW, 1)))
        // Nobody sees it, so nobody is told.
        assertEquals(emptyList(), news(state, IndoorEvent.DeadCameIn(EnemyId(9), EnemyKind.RUNNER, Place(4, 4), state.raid.building.frontDoor)))
        assertEquals(listOf("A runner gets in from the street."), news(state, IndoorEvent.DeadCameIn(EnemyId(1), EnemyKind.RUNNER, Place(4, 4), state.raid.building.frontDoor)))
        val swarm = RaidEvent.ArrivalExpected(Arrival(ArrivalKind.SWARM, state.raid.building.frontDoor, 5))
        assertEquals(1, news(state, swarm, swarm).size)
        // The clock has said so already.
        assertEquals(emptyList(), news(state, RaidEvent.ArrivalExpected(Arrival(ArrivalKind.WANDERER, state.raid.building.frontDoor, 5))))
        val passed = RaidEvent.ArrivalPassed(Arrival(ArrivalKind.WANDERER, state.raid.building.frontDoor, 5))
        assertEquals(listOf("Something shuffles past. It doesn’t find you."), news(state, passed, passed.copy()))
        assertContains(news(state, RaidEvent.RoomSearched(state.raid.room, SearchCare.FAST)), "You find nothing.")
        fun mark(at: Int, by: Noise) = RaidEvent.NoiseThresholdCrossed(at, by)
        fun comes(kind: ArrivalKind) = RaidEvent.ArrivalExpected(Arrival(kind, state.raid.building.frontDoor, 5))
        assertEquals(listOf("Your steps were heard. That wakes any sleepers nearby."), news(state, mark(30, Noise(Sound.STEPS, state.you))))
        assertEquals(listOf("Your swing was heard. A group is coming."), news(state, mark(70, Noise(Sound.BLOW, state.you)), comes(ArrivalKind.GROUP)))
        assertEquals(listOf("The alarm was heard. A runner is coming.", "A group is coming."), news(state, mark(45, Noise(Sound.ALARM)), comes(ArrivalKind.RUNNER), mark(70, Noise(Sound.ALARM)), comes(ArrivalKind.GROUP)))
        val pair = state.copy(people = state.people + (SurvivorId(7) to state.survivor.copy(id = SurvivorId(7), name = "Mara")))
        assertEquals(listOf("Mara’s swing was heard. A group is coming."), news(pair, mark(70, Noise(Sound.BLOW, SurvivorId(7))), comes(ArrivalKind.GROUP)))
        assertEquals(listOf("Out of energy, so it takes 2 health.", "You miss."), news(state, SharedEvent.EnergySpent(0, 2, Toll.DEED, state.you), SharedEvent.OddsRolled(FightAction.Strike(state.you, EnemyId(1)), 60, success = false)))
    }

    @Test
    fun `whatever stops a long action is told in the first line`() {
        val lines = mutableMapOf<Interruption, String>()
        play(runs = 150) { _, now ->
            if (!now.isStopped || now.view.status != RaidStatus.ACTIVE) return@play
            val stop = now.motion!!.beats.mapNotNull { it.event as? IndoorEvent.Stopped }.last()
            assertEquals(1, now.notes.size)
            if (stop.why in setOf(Interruption.CAME_INTO_VIEW, Interruption.WOKE, Interruption.COMES)) {
                assertTrue(Regex("(A [a-z ]+ comes in|([A-Z][a-z]+ sees|You see) a [a-z ]+|The [a-z ]+ wakes|It crawls out|The [a-z ]+ comes for ([A-Z][a-z]+|you))\\.").matches(now.news.first()), "$stop: ${now.news}")
            }
            lines[stop.why] = now.news.first()
        }
        assertTrue(lines.keys.containsAll(setOf(Interruption.CAME_INTO_VIEW, Interruption.COMES, Interruption.HURT)), "$lines")
    }

    @Test
    fun `a searched room offers to lie low in place of the search`() {
        fun deeds(search: SearchState, noise: Int): List<Deed> {
            val state = raidWith()
            val raid = state.raid.copy(noise = noise, building = state.raid.building.copy(rooms = state.raid.building.rooms.map { it.copy(search = search) }))
            return view(state.copy(raid = raid)).offerFor(Pick.Here)!!.deeds
        }
        assertEquals(listOf("Slow search", "Fast search"), deeds(SearchState.UNTOUCHED, noise = 40).map { it.name })
        assertEquals(listOf("Slow search", "Lie low"), deeds(SearchState.SEARCHED_FAST, noise = 40).map { it.name })
        assertEquals("Until the hour. Nobody finds you", deeds(SearchState.SEARCHED_CAREFULLY, noise = 40).single().line)
        assertContains(deeds(SearchState.SEARCHED_CAREFULLY, noise = 90).single().line, "Too loud: ")
    }

    @Test
    fun `the last health is never lost by accident`() {
        val state = raidWith(energy = 0).let { it.copy(people = it.people.withPerson(it.survivor.copy(health = 1))) }
        val end = view(state).end!!
        assertTrue(end.hold && end.warning)
        assertEquals("The hour takes your last health", end.line)
        assertTrue(!view(raidWith()).end!!.hold)
    }

    @Test
    fun `a button says how the noise will end, and which mark it passes`() {
        var warned = 0
        play(runs = 150) { before, now ->
            val action = now.motion?.action ?: return@play
            if (now.view.status != RaidStatus.ACTIVE || before == null || action is FightAction.Walk || action is FightAction.ThrowTo) return@play
            val deed = before.view.deeds().firstOrNull { it.choice?.action.let { mine -> mine == action || mine?.wants == action } } ?: error("No button for $action")
            // Others make noise too, and a long action can be broken off.
            if (deed.turns == 0) return@play
            if ((before.view.plan.enemies + now.view.plan.enemies).any { it.kind == EnemyKind.SCREAMER } || now.view.turn - before.view.turn != deed.turns) return@play
            if (now.motion.beats.any { it.event is IndoorEvent.DeadScreamed || it.event is RaidEvent.AlarmRang || it.event is IndoorEvent.Stopped }) return@play
            // A fight can begin before the turn is over, and then its noise is still to come.
            if (now.state.raid.crowd!!.people.values.any { it.noise > 0 }) return@play
            assertEquals(now.view.noise.value, deed.noiseAfter, "$deed")
            val passed = now.motion.beats.any { it.event is RaidEvent.NoiseThresholdCrossed }
            if (passed) warned++
            assertEquals(passed, deed.isLoud, "$deed")
            if (passed) assertTrue(listOf("akes sleepers", "raws a runner", "raws a group", "raws a swarm").any { it in deed.words }, deed.words)
        }
        assertTrue(warned > 2, "Only $warned")
    }

    @Test
    fun `items that have to wait for the end of a fight say so`() {
        val pack = listOf("bandage", "work_gloves", "kitchen_knife", "pistol_rounds")
        fun blocked(state: GameState) = view(state).packItems.filter { it.blocked != null }.map { it.title }
        assertContains(blocked(raidWith(dead(), pack = pack)), "Work gloves")
        assertTrue("Kitchen knife" !in blocked(raidWith(dead(), pack = pack)))
        assertEquals(emptyList(), blocked(raidWith(pack = pack)))
    }

    @Test
    fun `what can be made says what it uses, and what is missing`() {
        fun plans(vararg pack: String) = view(raidWith(pack = pack.toList())).plans
        val lure = plans("duct_tape", "nails").first { it.offer.head == "Rig a lure" }
        assertEquals(null, lure.missing)
        assertContains(lure.offer.line.lowercase(), "duct tape")
        assertTrue(lure.offer.left!!.choice!!.action is IndoorAction.Make)
        assertContains(plans("duct_tape").first { it.offer.head == "Rig a lure" }.missing.orEmpty(), "nails")
        assertTrue(plans("boards", "duct_tape").filter { "Board up" in it.offer.head }.all { it.missing != null })
    }

    /** Done when, W-104: no tap takes longer than 100 ms in the biggest building. It is timed from the tap to all that the new picture is made of. */
    @Test
    fun `no tap takes longer than 100 ms in the biggest building`() {
        fun RaidGame.size() = snapshot.state.raid.building.rooms.sumOf { it.area.width * it.area.height }
        val games = (1L..80L).flatMap { seed -> (0..2).map { place -> dev.whatsleft.app.home.HomeGame.start(content, seed).out(content, place) } }.sortedByDescending { it.size() }.take(12)
        val times = games.flatMapIndexed { index, start ->
            val dice = RandomStream(index.toLong())
            var game = start.goIn()
            buildList {
                while (game.view.status == RaidStatus.ACTIVE && size < 120) {
                    val action = game.tap(dice, leaves = false) ?: break
                    fun once() = kotlin.time.measureTimedValue {
                        val next = game.after(action)
                        val layout = PlanLayout(next.view.plan, SQUARE, 1f)
                        layout.tapAt(layout.at(next.view.plan.you.at.squares()), next.reach(Pace.WALK).keys)
                        beam(next.view.plan.you.at.squares(), Shade(next.view.plan)) { 1f }
                        next
                    }
                    // Three times, because other tests run at the same time.
                    val tries = List(3) { once() }
                    add(tries.minOf { it.duration } to action)
                    game = tries.first().value
                }
            }
        }.drop(40)
        val slowest = times.maxBy { it.first }
        println("${games.first().size()} squares, ${times.size} taps, half of them under ${times.map { it.first }.sorted()[times.size / 2]}, the slowest $slowest")
        assertTrue(times.size > 100 && slowest.first.inWholeMilliseconds < 100, "$slowest")
    }

    /** Whoever has a hand on a door sees what it leads to and what it takes. */
    @Test
    fun `a door can be walked through, shut and boarded up from its letter`() {
        val names = mutableMapOf<String, Int>()
        forEveryMoment { _, view -> for (way in view.subjects.filter { it.pick is Pick.Way }) for (deed in way.offer!!.deeds) if (deed.choice != null) names.merge(deed.name, 1, Int::plus) }
        assertTrue(names.keys.containsAll(listOf("Go through", "Shut it", "Open it", "Go home", "Force it", "Break it")), "$names")
    }

    @Test
    fun `a whole run can be played from the buttons alone`() {
        val ends = (1L..200L).map { seed ->
            val game = playToTheEnd(seed)
            assertTrue(game.view.choices().isEmpty())
            game.summary!!.title.substringBefore(" in the ")
        }
        assertEquals(setOf("You died"), ends.toSet())
    }

    @Test
    fun `a run is logged once it ends, with what happened in all of it`() {
        for (seed in 1L..200L) {
            var damage = 0
            var peak = 0
            val end = playToTheEnd(seed) { before, now ->
                assertEquals(null, before.record)
                peak = maxOf(peak, now.view.noise.value)
                damage += now.motion?.beats.orEmpty().filter { it.event.victim() == before.snapshot.state.you }.sumOf { (it.event as? FightEvent.PersonBitten)?.damage ?: (it.event as? FightEvent.PersonHurt)?.damage ?: 0 }
            }
            val record = checkNotNull(end.record)
            assertTrue(record.startsWith("${end.view.building} · died in the "), record)
            assertContains(record, ", day ${end.view.day} · ")
            assertContains(record, " · peak noise $peak · damage $damage · found ")
            assertTrue(record.endsWith(" · seed $seed"), record)
        }
    }

    @Test
    fun `the end sums up what was found on every day`() {
        val state = RaidGenerator(content).startHome(1)
        val bandages = ItemStack(ItemTypeId("item.bandage"), 3)
        val over = state.copy(
            turn = 41,
            people = state.people.withPerson(state.survivor.copy(pack = listOf(bandages))),
            raid = state.home.places.first().copy(status = RaidStatus.DIED),
            home = state.home.copy(day = 3),
        )
        fun found(item: String, count: Int) =
            Step(state, listOf(RaidEvent.ItemFound(RoomId(0), ItemStack(ItemTypeId("item.$item"), count))))
        val tally = Tally().after(state, found("bandage", 1)).after(state, found("jerky", 1)).after(state, found("bandage", 2)).copy(lastHitBy = "runner")
        val room = content.rooms.getValue(over.raid.building.rooms.first { it.id == over.raid.room }.type).name
        val summary = summaryOf(over, tally, content, isLost = false)
        val building = content.buildings.getValue(over.raid.building.type).name
        assertEquals("You died in the $room, on day 3.", summary.title)
        assertEquals(3 to "A runner got you.", summary.days to summary.killer)
        assertEquals(listOf("Bandage ×3" to 3), summary.carried.map { it.name to it.count })
        assertEquals("$building · died in the $room to a runner, day 3 · name Mara · prizes 0 · 41 turns · peak noise 0 · damage 0 · found Bandage ×3, Jerky · still had Bandage ×3", summary.record)
    }

    @Test
    fun `the journal tells the day, what did it, where and when, and keeps the rest for a tap`() {
        val lived = PastRun("2026-12-30 20:15 · Diner · died in the Kitchen to hunger, day 12 · prizes 2 · seed 6")
        assertEquals(listOf("12", "Hunger", "Kitchen, Diner", "Dec 30"), listOf(lived.number, lived.killer, lived.where, lived.day))
        assertEquals(false to listOf("Diner", "Prizes 2", "Seed 6"), lived.isScore to lived.all)
        // From before there was a home.
        val died = PastRun("2026-01-06 20:15 · Diner, Police station · died in the Break room to a riot dead, building 2 · score 1 · 26 turns · peak noise 57 · found nothing · seed 6")
        assertEquals(listOf("1", "Riot dead", "Break room, Police station", "Jan 6"), listOf(died.number, died.killer, died.where, died.day))
        assertEquals(listOf("Diner, Police station", "26 turns", "Peak noise 57", "Found nothing", "Seed 6"), died.all)
        val hungry = PastRun("2026-01-06 20:15 · Diner · died in the Break room to hunger, building 1 · score 0 · seed 6")
        assertEquals("Hunger" to "Break room, Diner", hungry.killer to hungry.where)
        val starved = PastRun("2026-12-31 20:15 · Church · starved after building 1 · score 0 · seed 6")
        assertEquals(listOf("0", "Hunger", "Church", "Dec 31"), listOf(starved.number, starved.killer, starved.where, starved.day))
        val old = "2026-01-06 20:15 · House · left through the front door"
        assertEquals(false to listOf(old), PastRun(old).let { it.isKnown to it.all })
    }

    @Test
    fun `the first time the clock takes health there is a line about it, and only then`() {
        val line = "You are running on nothing. Eat."
        val told = (1L..300L).map { seed ->
            var lines = 0
            playToTheEnd(seed) { _, now -> if (now.news.any { line in it }) lines++ }
            lines
        }
        assertEquals(setOf(0, 1), told.toSet())
    }

    @Test
    fun `each new kind can be told by ear`() {
        val heard = mutableSetOf<Moment>()
        val wanted = setOf(Moment.SCREAM, Moment.CLANK, Moment.GURGLE, Moment.RASP, Moment.BURST)
        for (seed in 1L..4_000L) if (!heard.containsAll(wanted)) playToTheEnd(seed) { _, now -> now.motion?.let { motion -> heard += soundsOf(motion, now.view.noiseMarks).map { it.moment } } }
        assertEquals(emptySet(), wanted - heard)
    }

    @Test
    fun `the pack lists everything carried and says what it is for`() = forEveryMoment { state, view ->
        assertEquals(state.survivor.pack.size, view.packItems.size)
        assertTrue(view.packItems.all { it.detail.isNotBlank() })
    }

    @Test
    fun `what lies on the floor is shown only here, and says when there is no room for it`() {
        val state = raidWith(pack = listOf("bandage"))
        fun withFloor(state: GameState, room: (Room) -> Boolean) = state.copy(
            raid = state.raid.copy(
                building = state.raid.building.copy(
                    rooms = state.raid.building.rooms.map {
                        if (room(it)) it.copy(floor = listOf(ItemStack(ItemTypeId("item.fire_axe"), 1), ItemStack(ItemTypeId("item.jerky"), 2))) else it
                    },
                ),
            ),
        )
        assertEquals(emptyList(), raidView(withFloor(state) { it.id != state.raid.room }, engine, content).floorItems)

        val here = withFloor(state) { it.id == state.raid.room }
        val view = raidView(here, engine, content)
        assertEquals(listOf("Fire axe", "Jerky ×2"), view.floorItems.map { it.title })
        assertEquals(listOf("Take", "Take"), view.floorItems.map { item -> item.offer!!.deeds.single { it.choice != null }.name })
        assertContains(view.subjects.first { it.pick == Pick.Here }.detail, "3 on the floor")

        // 11 of 12 slots are taken, and an axe needs two.
        val full = here.copy(people = here.people.withPerson(here.survivor.copy(pack = listOf(ItemStack(ItemTypeId("item.bandage"), 11)))))
        val blocked = raidView(full, engine, content).floorItems
        assertEquals(listOf("No room in the pack", null), blocked.map { it.blocked })
        assertEquals(listOf(0, 1), blocked.map { item -> item.offer!!.deeds.count { it.choice != null } })
    }

    @Test
    fun `something left behind counts as found once, even when it is taken later`() {
        val state = raidWith()
        val jerky = ItemTypeId("item.jerky")
        val room = state.raid.room
        val left = Step(state, listOf(RaidEvent.ItemLeftBehind(room, ItemStack(jerky, 2))))
        val taken = Step(state, listOf(GearEvent.ItemTaken(room, jerky)))
        assertEquals(mapOf(jerky to 2), Tally().after(state, left).after(state, taken).found)
    }

    @Test
    fun `stats and what is equipped are shown`() {
        val state = engine.withPlaces(RaidGenerator(content).start(1, content.buildings.keys.first()).state, RandomStreams.fromSeed(1))
        val knife = ItemTypeId("item.kitchen_knife")
        val gloves = ItemTypeId("item.work_gloves")
        val equipped = state.copy(
            people = state.people.withPerson(state.survivor.copy(
                pack = listOf("bandage", "kitchen_knife", "work_gloves", "pistol").map { ItemStack(ItemTypeId("item.$it"), 1) },
                inHand = knife,
                worn = setOf(gloves),
            )),
        )
        val view = raidView(equipped, engine, content)
        assertEquals(listOf(StatView("Strength", 4, true), StatView("Aim", 3, false), StatView("Stealth", 3, false), StatView("Armor", 0, false)), view.stats)
        assertEquals(listOf("Kitchen knife (in hand)", "Work gloves (worn)", "Bandage", "Pistol"), view.packItems.map { it.title })
        assertEquals("Strikes: 85% for 3, +4 noise", view.packItems.first().detail)
        assertEquals("+1 strength while worn", view.packItems[1].detail)
        assertEquals(listOf("Hold", "Drop"), view.packItems.last().offer!!.deeds.map { it.name })
    }

    @Test
    fun `a raid opens with the story of its building, and going in changes nothing else`() {
        for (seed in 1L..150L) {
            val start = RaidGame.start(content, seed)
            val type = start.snapshot.state.raid.building.type
            assertContains(content.stories.buildings.filter { it.building == type }.map { it.opening }, start.opening)
            val inside = start.goIn()
            assertEquals(null, inside.opening)
            assertEquals(start.view to start.news, inside.view to inside.news)
            val search = IndoorAction.Search(start.snapshot.state.you, SearchCare.CAREFUL)
            assertEquals(start.after(search).news, inside.after(search).news)
        }
    }

    @Test
    fun `a new room always has a line, and there is always something to read`() = play(runs = 150) { before, now ->
        if (now.view.status != RaidStatus.ACTIVE) return@play
        // In a fight nobody looks around, and what moves says enough.
        if (now.view.fighting) return@play
        assertTrue(now.news.isNotEmpty())
        val stories = content.stories
        val lines = (stories.rooms.values + stories.buildings.flatMap { it.rooms.values }).flatten().toSet()
        // A flashlight can show rooms from here too.
        val here = now.view.plan.rooms.first { it.here }.area
        if (now.opening != null || before!!.view.plan.rooms.none { it.area == here }) assertContains(lines, now.news.last())
    }

    @Test
    fun `a clue names a door by its letter on the map, and it leads somewhere unseen`() {
        var clues = 0
        play(runs = 600) { _, now ->
            assertTrue(now.news.none { '{' in it })
            val letter = now.news.firstNotNullOfOrNull { Regex("door ([A-Z])").find(it) }?.groupValues?.get(1)
            if (letter != null) {
                clues++
                assertEquals(1, now.view.plan.ways.count { it.label == letter })
                // A fight hides the ways that are shut.
                now.view.subjects.firstOrNull { it.pick is Pick.Way && it.label == letter }?.let { assertTrue(it.title in listOf("Unseen room", "Cellar"), it.title) }
            }
        }
        assertTrue(clues > 200, "Only $clues clues")
    }

    @Test
    fun `the same seed and choices give the same words`() {
        fun words() = buildList { play(runs = 60) { _, now -> add(now.opening to now.news) } }
        assertEquals(words(), words())
    }
}
