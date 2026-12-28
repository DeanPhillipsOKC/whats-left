package dev.whatsleft.app.raid

import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.Price
import dev.whatsleft.engine.Step
import dev.whatsleft.engine.movement.isOpen
import dev.whatsleft.model.*
import dev.whatsleft.worldgen.RaidGenerator
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class RaidGameTest {
    private val content = loadContent()
    private val engine = Engine(content, RaidGenerator(content))

    /** Random runs, which start in every building type. [check] sees each moment of them. */
    private fun forEveryMoment(runs: Long = 600, check: (state: GameState, view: RaidView) -> Unit) {
        for (seed in 1L..runs) {
            val start = RaidGenerator(content).startRun(seed)
            val random = RandomStreams(start.random)
            val dice = RandomStream(seed)
            var state = start.state
            while (true) {
                check(state, raidView(state, engine, content))
                // Leaving early would hide most of the building.
                val actions = engine.legalActions(state).let { all -> all.filter { it !is GameAction.Leave }.ifEmpty { all } }
                if (actions.isEmpty() || state.turn > 300) break
                state = engine.reduce(state, actions[dice.nextInt(actions.size)], random).state
            }
        }
    }

    private fun RaidView.choices() = (subjects + ways + packItems + floorItems).flatMap { it.choices } + next?.choices.orEmpty()

    /** Plays a run by tapping any button. [check] sees each step. */
    private fun playToTheEnd(seed: Long, check: (before: RaidGame, now: RaidGame) -> Unit = { _, _ -> }): RaidGame {
        val dice = RandomStream(seed)
        var game = RaidGame.start(content, seed)
        while (game.summary == null) {
            val choices = game.view.choices()
            game = game.after(choices[dice.nextInt(choices.size)].action).also { check(game, it) }
        }
        return game
    }

    @Test
    fun `a whole run can be played from the buttons alone`() {
        val ends = (1L..1_000L).map { seed ->
            val game = playToTheEnd(seed)
            assertTrue(game.view.choices().isEmpty())
            game.summary!!.title.substringBefore(" in the ")
        }
        assertEquals(setOf("You died"), ends.toSet())
    }

    @Test
    fun `a run is logged once it ends, with what happened in all of it`() {
        for (seed in 1L..1_000L) {
            val buildings = mutableListOf(RaidGame.start(content, seed).view.building)
            var damage = 0
            var peak = 0
            val end = playToTheEnd(seed) { before, now ->
                assertEquals(null, before.record)
                if (now.opening != null) buildings += now.view.building
                peak = maxOf(peak, now.view.noise.value)
                damage += Regex("(?:for|take) (\\d+)(?:\\.| damage)").find(now.news.firstOrNull { "hits you" in it || "You take" in it }.orEmpty())
                    ?.groupValues?.get(1)?.toInt() ?: 0
            }
            val record = checkNotNull(end.record)
            assertTrue(record.startsWith("${buildings.joinToString()} · died in the "), record)
            assertContains(record, ", building ${buildings.size} · score ${end.score} · ")
            assertContains(record, " · peak noise $peak · damage $damage · found ")
            assertTrue(record.endsWith(" · seed $seed"), record)
        }
    }

    @Test
    fun `the end sums up finds from every building`() {
        val state = RaidGenerator(content).startRun(1).state
        val bandages = ItemStack(ItemTypeId("item.bandage"), 3)
        val over = state.copy(
            turn = 41,
            survivor = state.survivor.copy(pack = listOf(bandages)),
            raid = state.run.ahead.first().copy(status = RaidStatus.DIED),
            run = state.run.copy(behind = listOf(state.raid.building.type), score = 2),
        )
        fun found(item: String, count: Int) =
            Step(state, listOf(GameEvent.ItemFound(RoomId(0), ItemStack(ItemTypeId("item.$item"), count))))
        val tally = Tally().after(state, found("bandage", 1)).after(state, found("jerky", 1)).after(state, found("bandage", 2)).copy(lastHitBy = "runner")
        val room = content.rooms.getValue(over.raid.building.rooms.first { it.id == over.raid.room }.type).name
        val summary = summaryOf(over, tally, best = 1, content)
        val names = listOf(state.raid, state.run.ahead.first()).joinToString { content.buildings.getValue(it.building.type).name }
        assertEquals("You died in the $room, in building 2.", summary.title)
        assertEquals(listOf(2, "Your best yet", "A runner got you."), listOf(summary.score, summary.best, summary.killer))
        assertEquals(listOf("Bandage ×3" to 3), summary.carried.map { it.name to it.count })
        assertEquals("$names · died in the $room to a runner, building 2 · score 2 · prizes 0 · 41 turns · peak noise 0 · damage 0 · found Bandage ×3, Jerky · still had Bandage ×3", summary.record)
    }

    @Test
    fun `the end says how the score compares with the best one`() {
        val over = RaidGenerator(content).startRun(1).state.let { it.copy(raid = it.raid.copy(status = RaidStatus.DIED), run = it.run.copy(score = 1)) }
        for ((best, words) in listOf(0 to "Your best yet", 1 to "Your best is 1", 4 to "Your best is 4")) assertEquals(words, summaryOf(over, Tally(), best, content).best)
    }

    @Test
    fun `the journal tells the score, what did it, where and when, and keeps the rest for a tap`() {
        val died = PastRun("2026-01-06 20:15 · Diner, Police station · died in the Break room to a riot dead, building 2 · score 1 · 26 turns · peak noise 57 · found nothing · seed 6")
        assertEquals(listOf("1", "Riot dead", "Break room, Police station", "Jan 6"), listOf(died.score, died.killer, died.where, died.day))
        assertEquals(listOf("Diner, Police station", "26 turns", "Peak noise 57", "Found nothing", "Seed 6"), died.all)
        val hungry = PastRun("2026-01-06 20:15 · Diner · died in the Break room to hunger, building 1 · score 0 · seed 6")
        assertEquals("Hunger" to "Break room, Diner", hungry.killer to hungry.where)
        val starved = PastRun("2026-12-31 20:15 · Church · starved after building 1 · score 0 · seed 6")
        assertEquals(listOf("0", "Hunger", "Church", "Dec 31"), listOf(starved.score, starved.killer, starved.where, starved.day))
        val old = "2026-01-06 20:15 · House · left through the front door"
        assertEquals(false to listOf(old), PastRun(old).let { it.isKnown to it.all })
    }

    @Test
    fun `between buildings the player sees two places and what going on costs, and going on opens with its story`() {
        for (seed in 1L..200L) {
            var game = RaidGame.start(content, seed)
            for (place in 1..2) {
                assertEquals(null, game.view.next)
                assertEquals(place, game.view.place)
                val leave = game.view.choices().first { it.action is GameAction.Leave }
                assertEquals("won't count", leave.effect)
                val out = game.after(leave.action)
                val next = out.view.next!!
                assertEquals(false to 0, (next.worth > 0) to next.score)
                assertEquals(listOf(Price(1, 0), Price(1, 0)), next.places.map { it.go.price })
                // Nobody is hurt yet.
                assertEquals("Not hurt", next.sleep!!.line)
                assertEquals(listOf(false, true), next.places.map { it.risky })
                assertEquals(null, out.record)
                val chosen = next.places[(seed % 2).toInt()]
                game = out.after(chosen.choice.action)
                assertEquals(chosen.building, game.view.building)
                val type = content.buildings.values.first { it.name == chosen.building }
                assertContains(content.stories.buildings.filter { it.building == type.id }.map { it.opening }, game.opening)
                assertEquals(0, game.view.noise.value)
                assertEquals(10 to 10 - place, game.view.health.value to game.view.energy.value)
            }
        }
    }

    @Test
    fun `every price is on its button before it is paid, and what health pays is told apart`() {
        var bled = 0
        for (seed in 1L..400L) playToTheEnd(seed) { before, now ->
            val deeds = (before.view.chips + before.view.packItems + before.view.floorItems).mapNotNull { it.offer }.flatMap { it.deeds } +
                before.view.next?.let { next -> next.places.map { it.go } + listOfNotNull(next.sleep) }.orEmpty()
            for (deed in deeds.filter { it.choice != null }) {
                val after = before.after(deed.choice!!.action)
                // The clock, the dead and what helps come on top, so only a moment without them can be compared.
                if (deed.turns >= before.view.hour.left || deed.choice.action is GameAction.UseItem || deed.choice.action is GameAction.Sleep) continue
                if (after.view.building == before.view.building || before.view.next != null) assertEquals(before.view.energy.value - deed.price.energy, after.view.energy.value, "$deed")
                if (deed.price.health > 0) {
                    bled++
                    assertEquals(0, before.view.energy.value - deed.price.energy)
                    assertTrue("costs ${deed.price.health} health" in deed.words)
                    assertTrue(after.view.health.value <= before.view.health.value - deed.price.health)
                }
            }
        }
        assertTrue(bled > 50, "Only $bled")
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
    fun `a building that counted asks what to learn, and only then where to go`() {
        var taught = 0
        for (seed in 1L..1_800L) playToTheEnd(seed) { before, now ->
            val next = before.view.next ?: return@playToTheEnd
            assertEquals(next.lessons.isEmpty(), next.places.isNotEmpty())
            if (next.lessons.isEmpty()) return@playToTheEnd
            taught++
            assertTrue(next.lessons.all { it.detail.isNotEmpty() })
            assertTrue(now.news.single().startsWith("Learned: "), "${now.news}")
            assertContains(now.view.learned!!, now.news.single().removePrefix("Learned: ").removeSuffix("."))
        }
        assertTrue(taught > 20, "Only $taught")
    }

    @Test
    fun `the first of each new kind comes with one line of advice, once in a run`() {
        val given = mutableMapOf<EnemyKind, Int>()
        for (seed in 1L..1_500L) {
            val here = mutableSetOf<EnemyKind>()
            playToTheEnd(seed) { _, now ->
                for (kind in now.view.plan.enemies.map { it.kind }.toSet() - here) {
                    here += kind
                    val advice = content.rules.enemies.advice(kind) ?: continue
                    assertEquals(1, now.news.count { it == advice }, "$kind, seed $seed")
                    given.merge(kind, 1, Int::plus)
                }
            }
        }
        assertEquals(EnemyKind.entries.filter { content.rules.enemies.advice(it) != null }.toSet(), given.keys, "$given")
    }

    @Test
    fun `each new kind can be told by ear`() {
        val heard = mutableSetOf<Moment>()
        for (seed in 1L..1_500L) playToTheEnd(seed) { _, now -> now.motion?.let { motion -> heard += soundsOf(motion, now.view.noiseMarks).map { it.moment } } }
        assertEquals(emptySet(), setOf(Moment.SCREAM, Moment.CLANK, Moment.GURGLE, Moment.RASP, Moment.BURST) - heard)
    }

    @Test
    fun `every legal action has one button with its odds and cost`() = forEveryMoment { state, view ->
        val choices = view.choices()
        assertEquals(engine.legalActions(state).toSet(), choices.map { it.action }.toSet())
        assertEquals(choices.size, choices.map { it.action }.toSet().size)
        for (choice in choices) {
            assertEquals(engine.chance(state, choice.action), choice.chance)
            val cost = engine.cost(state, choice.action)
            assertEquals(listOf(cost.turns, cost.noise), listOf(choice.turns, choice.noise))
            assertEquals(engine.damage(state, choice.action), choice.damage)
        }
    }

    @Test
    fun `unseen rooms and the dead in them stay hidden`() = forEveryMoment { state, view ->
        val rooms = state.raid.building.rooms
        // From a cellar the room above is hidden, and from anywhere else the cellar is.
        val cellar = rooms.firstOrNull { it.under != null }
        val away = if (cellar?.id == state.raid.room) cellar.under else cellar?.id
        val seen = rooms.filter { it.seen && it.id != away }.map { it.id }.toSet()
        assertEquals(seen.toList(), view.plan.rooms.map { it.id })
        assertEquals(state.raid.enemies.count { it.room in seen && !it.isHidden }, view.plan.enemies.size)

        // Changing what is unseen changes nothing on the screen.
        val hidden = state.copy(
            raid = state.raid.copy(
                enemies = state.raid.enemies.filter { it.room in seen && !it.isHidden },
                building = state.raid.building.copy(
                    rooms = rooms.map {
                        val bare = it.copy(loot = emptyList(), floor = if (it.id == state.raid.room) it.floor else emptyList())
                        if (it.seen || it.under != null) bare else bare.copy(type = RoomTypeId("room.kitchen"))
                    },
                ),
            ),
        )
        assertEquals(view, raidView(hidden, engine, content))
    }

    @Test
    fun `every visible enemy shows what it does next`() = forEveryMoment { _, view ->
        if (view.status == RaidStatus.ACTIVE) {
            val shown = view.subjects.filter { it.label in view.plan.enemies.map { enemy -> enemy.label } }
            assertEquals(view.plan.enemies.size, shown.size)
            assertTrue(shown.all { it.detail != null })
        }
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
        assertEquals(listOf("Take", "Take"), view.floorItems.map { it.choices.single().name })
        assertContains(view.subjects.single().detail, "3 on the floor")

        // 11 of 12 slots are taken, and an axe needs two.
        val full = here.copy(survivor = here.survivor.copy(pack = listOf(ItemStack(ItemTypeId("item.bandage"), 11))))
        val blocked = raidView(full, engine, content).floorItems
        assertEquals(listOf("No room in the pack", null), blocked.map { it.blocked })
        assertEquals(listOf(0, 1), blocked.map { it.choices.size })
    }

    @Test
    fun `what can be made is offered on the door or in the room, with what it uses`() {
        fun view(vararg pack: String) = raidView(raidWith(pack = pack.toList()), engine, content)
        fun RaidView.crafts() = choices().filter { it.action is GameAction.Craft }
        assertEquals(emptyList(), view("boards", "duct_tape", "hammer").crafts())

        val lure = view("duct_tape", "nails")
        val make = lure.subjects.single().choices.single { it.action is GameAction.Craft }
        assertEquals("Rig a lure", make.name)
        assertContains(make.effect.orEmpty(), "uses duct tape, nails")
        assertEquals(emptyList(), lure.ways.flatMap { it.choices }.filter { it.action is GameAction.Craft })
        assertContains(lure.packItems.first { it.title == "Box of nails" }.detail, "Board up: boards, nails, and a hammer or crowbar or fire axe.")
    }

    @Test
    fun `something left behind counts as found once, even when it is taken later`() {
        val state = raidWith()
        val jerky = ItemTypeId("item.jerky")
        val room = state.raid.room
        val left = Step(state, listOf(GameEvent.ItemLeftBehind(room, ItemStack(jerky, 2))))
        val taken = Step(state, listOf(GameEvent.ItemTaken(room, jerky)))
        assertEquals(mapOf(jerky to 2), Tally().after(state, left).after(state, taken).found)
    }

    /** The arrow is only there when the player knows the door, and close to the time. */
    @Test
    fun `an arrow shows where more of the dead come in, but not in a room nobody has seen`() {
        var arrows = 0
        var hidden = 0
        for (seed in 1L..40L) {
            var game = RaidGame.start(content, seed).goIn()
            while (game.summary == null && game.view.turn < 60) {
                val view = game.view
                val rooms = view.plan.rooms.map { it.area }
                for (alarm in view.plan.alarms) {
                    assertTrue(rooms.any { alarm.at.x in it.x until it.x + it.width && alarm.at.y in it.y until it.y + it.height })
                    assertTrue((alarm.turns ?: 1) in 1..CLOSE)
                    arrows++
                }
                if (view.plan.alarms.isEmpty() && view.hour.isClose && view.hour.dead > 0) hidden++
                val choice = (view.subjects + view.ways).flatMap { it.choices }.firstOrNull { it.action != GameAction.LieLow } ?: view.next!!.choices.first()
                game = game.after(choice.action).goIn()
            }
        }
        assertTrue(arrows > 10 && hidden > 0, "$arrows arrows and $hidden without one")
    }

    /** Done when, W-74: announced before it strikes, nobody follows a promise of the button, and the button says when it won't help. */
    @Test
    fun `the clock tells what the hour brings, and the button for lying low keeps its word`() {
        var struck = 0
        val lines = mutableSetOf<String>()
        for (seed in 1L..400L) playToTheEnd(seed) { before, now ->
            val hour = before.view.hour
            if (before.view.status == RaidStatus.ACTIVE && now.view.status == RaidStatus.ACTIVE && now.view.turn - before.view.turn == hour.left) {
                struck++
                val passed = now.news.any { "shuffles past" in it }
                val came = now.motion!!.beats.any { it.event is GameEvent.EnemyAppeared }
                if (hour.dead == 0 && before.view.drawn == null) assertTrue(!passed && !came)
            }
            val deed = before.view.offerFor(Pick.Here)?.right?.takeIf { it.name == "Lie low" } ?: return@playToTheEnd
            if (deed.choice == null) return@playToTheEnd run { lines += deed.line }
            val after = before.after(deed.choice.action)
            if (after.view.status != RaidStatus.ACTIVE) return@playToTheEnd
            val came = after.motion!!.beats.any { it.event is GameEvent.EnemyAppeared || it.event is GameEvent.SurvivorHurt || it.event is GameEvent.EnemyMoved }
            assertEquals(hour.left, deed.turns)
            if (!deed.warning) {
                assertEquals("Until the hour. Nobody finds you", deed.line)
                assertTrue(!came && after.view.noise.value < content.rules.hour.hidesUnder)
            } else {
                assertTrue(deed.line.startsWith("Too loud: "))
            }
            lines += deed.line.substringBefore(':')
        }
        assertTrue(struck > 100)
        assertEquals(setOf("One of them is up", "Until the hour. Nobody finds you", "Too loud"), lines)
    }

    @Test
    fun `stats and what is equipped are shown`() {
        val state = RaidGenerator(content).start(1, content.buildings.keys.first()).state
        val knife = ItemTypeId("item.kitchen_knife")
        val gloves = ItemTypeId("item.work_gloves")
        val equipped = state.copy(
            survivor = state.survivor.copy(
                pack = listOf("bandage", "kitchen_knife", "work_gloves", "pistol").map { ItemStack(ItemTypeId("item.$it"), 1) },
                inHand = knife,
                worn = setOf(gloves),
            ),
        )
        val view = raidView(equipped, engine, content)
        assertEquals(listOf(StatView("Strength", 4, true), StatView("Aim", 3, false), StatView("Stealth", 3, false), StatView("Armor", 0, false)), view.stats)
        assertEquals(listOf("Kitchen knife (in hand)", "Work gloves (worn)", "Bandage", "Pistol"), view.packItems.map { it.title })
        assertEquals("Strikes: 85% for 2–3, +4 noise", view.packItems.first().detail)
        assertEquals("+1 strength while worn", view.packItems[1].detail)
        assertEquals(listOf("Hold", "Drop"), view.packItems.last().choices.map { it.name })
    }

    @Test
    fun `a second tap on an old button does nothing`() {
        val start = RaidGame.start(content, 1)
        val search = GameAction.Search(SearchCare.CAREFUL)
        val searched = start.after(search)
        assertNotEquals(start.view, searched.view)
        assertSame(searched, searched.after(search))
    }

    @Test
    fun `the news leaves out what happens in unseen rooms`() {
        val state = RaidGenerator(content).start(1, content.buildings.keys.first()).state
        val here = state.raid.room
        val unseen = state.raid.building.rooms.first { !it.seen }.id
        val door = state.raid.building.frontDoor
        fun news(vararg events: GameEvent) = describe(state, Step(state, events.toList()), content)

        assertEquals(emptyList(), news(GameEvent.EnemyAppeared(EnemyId(9), EnemyKind.RUNNER, unseen, door)))
        assertEquals(
            listOf("The runner hits you for 2.", "A runner gets in from the street."),
            news(GameEvent.EnemyAppeared(EnemyId(9), EnemyKind.RUNNER, here, door), GameEvent.SurvivorHurt(EnemyId(9), 2)),
        )
        assertEquals(
            listOf("The runner hits you for 1. Armor stopped 2.", "A runner gets in from the street."),
            news(GameEvent.EnemyAppeared(EnemyId(9), EnemyKind.RUNNER, here, door), GameEvent.SurvivorHurt(EnemyId(9), 1, blocked = 2)),
        )
        assertEquals(
            listOf("2 runners get in from the street."),
            news(*listOf(8, 9).map { GameEvent.EnemyAppeared(EnemyId(it), EnemyKind.RUNNER, here, door) }.toTypedArray()),
        )
        val swarm = GameEvent.ArrivalExpected(Arrival(ArrivalKind.SWARM, door, 5))
        assertEquals(1, news(swarm, swarm).size)
        // The clock has said so already.
        assertEquals(emptyList(), news(GameEvent.ArrivalExpected(Arrival(ArrivalKind.WANDERER, door, 5))))
        val passed = GameEvent.ArrivalPassed(Arrival(ArrivalKind.WANDERER, door, 5))
        assertEquals(listOf("Something shuffles past. It doesn’t find you."), news(passed, passed.copy()))
        assertContains(news(GameEvent.RoomSearched(here, SearchCare.FAST)), "You find nothing.")
        assertEquals(listOf("Loud enough to wake any sleepers nearby."), news(GameEvent.NoiseThresholdCrossed(30)))
    }

    /** The first room of a raid with these dead in it, numbered from 1. */
    private fun raidWith(vararg dead: Enemy, pack: List<String> = emptyList()): GameState {
        val state = RaidGenerator(content).start(1, content.buildings.keys.first()).state
        return state.copy(
            survivor = state.survivor.copy(pack = pack.map { ItemStack(ItemTypeId("item.$it"), 1) }, health = 5),
            raid = state.raid.copy(
                enemies = dead.mapIndexed { index, enemy -> enemy.copy(id = EnemyId(index + 1), room = state.raid.room) },
            ),
        )
    }

    private fun dead(kind: EnemyKind = EnemyKind.SHAMBLER, waits: Int = 2, awake: Boolean = true) =
        Enemy(EnemyId(0), kind, RoomId(0), health = 3, awake, waits, staggered = false)

    @Test
    fun `the news starts with every hit and their total`() {
        val state = raidWith(dead(), dead(), dead(EnemyKind.RUNNER))
        val hits = listOf(1, 2, 3).map { GameEvent.SurvivorHurt(EnemyId(it), 2) }
        val miss = GameEvent.OddsRolled(GameAction.Strike(EnemyId(1)), 60, success = false)
        assertEquals(
            listOf("You take 6 damage: shambler 2, shambler 2, runner 2.", "You miss."),
            describe(state, Step(state, listOf(miss) + hits), content),
        )
    }

    @Test
    fun `the news tells who missed, after every hit`() {
        val state = raidWith(dead(), dead(), dead(EnemyKind.RUNNER))
        fun news(vararg events: GameEvent) = describe(state, Step(state, events.toList()), content)
        assertEquals(listOf("The runner misses you."), news(GameEvent.EnemyMissed(EnemyId(3))))
        assertEquals(
            listOf("The runner hits you for 2.", "2 of the dead miss you."),
            news(GameEvent.EnemyMissed(EnemyId(1)), GameEvent.SurvivorHurt(EnemyId(3), 2), GameEvent.EnemyMissed(EnemyId(2))),
        )
    }

    @Test
    fun `the news accounts for all the health lost`() {
        val random = RandomStreams(RaidGenerator(content).start(1, content.buildings.keys.first()).random)
        val state = raidWith(dead(waits = 1), dead(waits = 1), dead(waits = 1))
        // The first time that all three hit, and hard enough together.
        val step = generateSequence { engine.reduce(state, GameAction.Strike(EnemyId(1)), random) }
            .first { step -> step.state.survivor.health == 0 && step.events.count { it is GameEvent.SurvivorHurt } == 3 }
        assertEquals(0, step.state.survivor.health)
        assertEquals("You take 5 damage: shambler 1, shambler 2, shambler 2.", describe(state, step, content).first())
    }

    @Test
    fun `an enemy's next hit tells a free turn from none`() {
        val view = raidView(raidWith(dead(waits = 2), dead(waits = 1)), engine, content)
        assertEquals(listOf("1 free turn, then it strikes · 3 health", "About to strike · 3 health"), view.subjects.map { it.detail })
        assertEquals(listOf(false, true), view.subjects.map { it.urgent })
        assertEquals("2", view.subjects.minBy { it.foe!!.wait }.label)
    }

    @Test
    fun `a searched room offers to lie low in place of the fast search`() {
        fun second(search: SearchState, noise: Int): Deed {
            val state = raidWith()
            val rooms = state.raid.building.rooms.map { it.copy(search = search) }
            val raid = state.raid.copy(noise = noise, building = state.raid.building.copy(rooms = rooms))
            return raidView(state.copy(raid = raid), engine, content).offerFor(Pick.Here)!!.right!!
        }
        assertEquals("Fast search", second(SearchState.UNTOUCHED, noise = 40).name)
        assertEquals("Lie low", second(SearchState.SEARCHED_FAST, noise = 40).name)
        assertEquals("Until the hour. Nobody finds you", second(SearchState.SEARCHED_CAREFULLY, noise = 40).line)
        assertEquals("Too loud: 55 noise by the hour", second(SearchState.SEARCHED_CAREFULLY, noise = 90).line)
    }

    @Test
    fun `a search says whom it wakes and a shove what it stops`() {
        fun effects(state: GameState, name: String) =
            raidView(state, engine, content).choices().filter { it.name.startsWith(name) }.map { it.effect }.distinct()
        val asleep = dead(EnemyKind.SLEEPER, awake = false)
        assertEquals(listOf(null), effects(raidWith(), "Search"))
        assertEquals(listOf("wakes the sleeper"), effects(raidWith(asleep), "Search"))
        assertEquals(listOf("wakes 2 sleepers"), effects(raidWith(asleep, asleep), "Search"))
        val state = raidWith(dead())
        assertEquals(listOf("out by door B"), effects(state, "Shove"))
        // Without an open door it only loses its balance.
        val shut = state.raid.building.let { it.copy(passages = it.passages.map { way -> (way as? dev.whatsleft.model.Door)?.takeIf { it.to != null }?.copy(state = DoorState.BROKEN) ?: way }) }
        assertEquals(listOf("stops its next hit"), effects(state.copy(raid = state.raid.copy(building = shut)), "Shove"))
        assertEquals(listOf(null), effects(raidWith(dead()), "Strike"))
        assertEquals(listOf("+2 asleep"), effects(raidWith(asleep), "Strike"))
        assertEquals(listOf("+2 off guard"), effects(raidWith(dead().copy(staggered = true, offGuard = true)), "Strike"))
    }

    @Test
    fun `sneaking shows its odds only for a room already seen`() {
        var shown = 0
        for (seed in 1L..100L) playToTheEnd(seed) { _, now ->
            val seen = now.view.plan.enemies.filter { it.awake }.map { it.room }
            val here = now.view.plan.rooms.firstOrNull { it.here } ?: return@playToTheEnd
            val offers = now.view.choices().filter { it.effect.orEmpty().endsWith("to surprise") }
            assertTrue(offers.all { it.action is GameAction.Move })
            // Somebody awake is on the map, and not in this room.
            if (offers.isNotEmpty()) assertTrue(seen.any { it != here.area })
            shown += offers.size
        }
        assertTrue(shown > 20, "Only $shown")
    }

    @Test
    fun `the news tells whether a sneak worked`() {
        val state = raidWith(dead(), dead(EnemyKind.RUNNER))
        fun news(caught: Boolean) = describe(state, Step(state, listOf(1, 2).map { GameEvent.SneakedUpOn(EnemyId(it), caught) }), content)
        assertEquals(listOf("The shambler has not noticed you."), news(true))
        assertEquals(listOf("The shambler saw you coming."), news(false))
    }

    @Test
    fun `the button says whether a walk outruns the dead`() {
        fun walk(vararg dead: Enemy) = raidView(raidWith(*dead).let { state ->
            // Seen next door, and not in the way.
            val next = state.raid.building.passages.first { it.to != null && (it.from == state.raid.room || it.to == state.raid.room) }.let { if (it.from == state.raid.room) it.to!! else it.from }
            state.copy(raid = state.raid.copy(
                building = state.raid.building.copy(
                    rooms = state.raid.building.rooms.map { it.copy(seen = true) }, passages = state.raid.building.passages.map { if (it is dev.whatsleft.model.Door) it.copy(state = DoorState.UNLOCKED) else it },
                ),
                enemies = state.raid.enemies.map { it.copy(room = next) },
            ))
        }, engine, content).ways.first { it.title != "Street" }.offer!!.right!!.line
        assertEquals("Quicker", walk(dead(EnemyKind.SLEEPER, awake = false)))
        assertEquals("Outruns them", walk(dead(), dead()))
        assertEquals("Won’t outrun it", walk(dead(EnemyKind.RUNNER)))
        assertEquals("Won’t outrun them", walk(dead(), dead(EnemyKind.RUNNER)))
    }

    @Test
    fun `the dock can do everything that is allowed, with two buttons at most, and says why for the rest`() = forEveryMoment { state, view ->
        if (view.status != RaidStatus.ACTIVE) return@forEveryMoment
        val offers = (view.chips + view.packItems + view.floorItems).map { it.offer!! } + view.plans.map { it.offer }
        val deeds = offers.flatMap { it.deeds }
        assertEquals(engine.legalActions(state).toSet(), deeds.mapNotNull { it.choice?.action }.toSet())
        assertTrue(deeds.all { it.choice != null || it.line.isNotBlank() })
        assertTrue(view.chips.map { it.pick }.let { it.distinct() == it })
    }

    @Test
    fun `a shot in the middle of the gas takes a longer press and says why, however loud it is`() {
        val diner = content.buildings.keys.first { it.value == "building.diner" }
        val raid = RaidGenerator(content).start(1, diner).state
        val gas = raid.raid.building.feature!!.room
        for (noise in listOf(0, 60)) {
            val state = raid.copy(
                survivor = raid.survivor.copy(pack = listOf("pistol", "pistol_rounds").map { ItemStack(ItemTypeId("item.$it"), 1) }, inHand = ItemTypeId("item.pistol")),
                raid = raid.raid.copy(
                    building = raid.raid.building.copy(rooms = raid.raid.building.rooms.map { it.copy(seen = true) }), room = gas, noise = noise, enemies = listOf(dead().copy(id = EnemyId(1), room = gas)),
                ),
            )
            val shot = raidView(state, engine, content).subjects.first { it.foe != null }.offer!!.lefts.first { it.kind == Swap.Kind.SHOOT }.deed
            assertTrue(shot.hold && shot.warning)
            assertEquals("Hold: burns you too", shot.line)
        }
    }

    @Test
    fun `a button says how the noise will end, and which mark it passes`() {
        var warned = 0
        play(runs = 150) { before, now ->
            val action = now.motion?.action ?: return@play
            if (now.view.status != RaidStatus.ACTIVE || before == null) return@play
            val view = before.view
            val deed = ((view.chips + view.packItems + view.floorItems).mapNotNull { it.offer } + view.plans.map { it.offer }).flatMap { it.deeds }.first { it.choice?.action == action }
            // Whoever screams may be killed first, or come in while the action takes its time.
            if (before.view.plan.enemies.any { it.kind == EnemyKind.SCREAMER } || now.view.plan.enemies.any { it.kind == EnemyKind.SCREAMER }) return@play
            // Lying low ends early when somebody comes.
            if (action == GameAction.LieLow && now.view.turn - before.view.turn < deed.turns) return@play
            assertEquals(now.view.noise.value, deed.noiseAfter)
            val passed = now.motion!!.beats.filter { it.event is GameEvent.NoiseThresholdCrossed }
            if (passed.isNotEmpty()) warned++
            val words = listOf("akes sleepers", "raws a runner", "raws a group", "raws a swarm")
            if (!deed.hold) assertEquals(passed.isNotEmpty(), words.any { it in deed.line }, "$deed")
        }
        assertTrue(warned > 5)
    }

    @Test
    fun `items that have to wait for the end of a fight say so`() {
        val pack = listOf("bandage", "work_gloves", "kitchen_knife", "pistol_rounds")
        fun blocked(state: GameState) = raidView(state, engine, content).packItems.filter { it.blocked != null }.map { it.title }
        assertEquals(listOf("Bandage", "Work gloves"), blocked(raidWith(dead(), pack = pack)))
        assertEquals(emptyList(), blocked(raidWith(pack = pack)))
    }

    @Test
    fun `in a fight each open way out has a button for slipping past and, for all who survive it, one for sprinting`() = forEveryMoment(runs = 150) { state, view ->
        if (view.fighting) {
            val open = state.raid.building.passages.count { (it.from == state.raid.room || it.to == state.raid.room) && it.isOpen() }
            assertEquals(List(open) { 1 }, view.ways.map { way -> way.choices.count { it.action is GameAction.SlipPast } })
            val sprints = if (view.energy.value + view.health.value > content.rules.energyCosts.sprintPast) 1 else 0
            assertEquals(List(open) { sprints }, view.ways.map { way -> way.choices.count { it.action is GameAction.SprintPast } })
        }
    }

    /** Plays random runs, and leaves only when nothing else is possible. */
    private fun play(runs: Long, check: (before: RaidGame?, now: RaidGame) -> Unit) {
        for (seed in 1L..runs) {
            val dice = RandomStream(seed)
            var game = RaidGame.start(content, seed)
            check(null, game)
            while (game.summary == null && game.view.turn < 200) {
                val choices = game.view.choices().let { all -> all.filter { it.action !is GameAction.Leave }.ifEmpty { all } }
                val next = game.after(choices[dice.nextInt(choices.size)].action)
                check(game, next)
                game = next
            }
        }
    }

    @Test
    fun `a raid opens with the story of its building, and going in changes nothing else`() {
        for (seed in 1L..150L) {
            val type = RaidGenerator(content).startRun(seed).state.raid.building.type
            val start = RaidGame.start(content, seed)
            assertContains(content.stories.buildings.filter { it.building == type }.map { it.opening }, start.opening)
            val inside = start.goIn()
            assertEquals(null, inside.opening)
            assertEquals(start.view to start.news, inside.view to inside.news)
            val search = GameAction.Search(SearchCare.CAREFUL)
            assertEquals(start.after(search).news, inside.after(search).news)
        }
    }

    @Test
    fun `a new room always has a line, and there is always something to read`() = play(runs = 150) { before, now ->
        if (now.view.status != RaidStatus.ACTIVE) return@play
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
                now.view.ways.firstOrNull { it.label == letter }?.let { assertTrue(it.title in listOf("Unseen room", "Cellar"), it.title) }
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
