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
import dev.whatsleft.testing.many
import dev.whatsleft.worldgen.RaidGenerator
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class RaidNewsTest : RaidRuns() {
    @Test
    fun `the result of a blow is on the button, and the fight goes as it says`() {
        val offer = view(raidWith(dead())).subjects.first { it.foe != null }.offer!!
        val (strike, shove) = offer.deeds
        assertEquals(listOf("Strike", "Shove"), offer.deeds.map { it.name })
        assertEquals(listOf("Strike", "Shove", "Hook a leg"), armed("crowbar").map { it.name })
        assertTrue(Regex("\\d+%\\. (Health \\d to \\d|Kills it)").matches(strike.line), strike.line)
        assertTrue(Regex("\\d+%\\. (It falls|A step back)").matches(shove.line), shove.line)
        // Going to one that is a few steps away is part of it.
        val away = view(raidWith(dead(right = 12))).subjects.first { it.foe != null }.offer!!.left!!
        assertEquals(listOf(strike.name, strike.line, 1), listOf(away.name, away.line, away.turns))
        assertEquals("Too heavy", view(raidWith(dead(EnemyKind.RIOT_DEAD))).subjects.first { it.foe != null }.offer!!.deeds.first { it.name == "Shove" }.line)
        // The first four never change their order.
        for (enemy in listOf(dead(), dead(isDown = true))) assertEquals(listOf("Strike", "Shove", "Take aim", "Shoot"), armed("pistol", "pistol_rounds", enemy = enemy).map { it.name })
        assertEquals("Not loaded", armed("pistol").first { it.name == "Shoot" }.line)
        assertEquals("Needs 2 rounds", armed("shotgun", "shotgun_shells").first { it.name == "Both barrels" }.line)
    }

    /** Done when, W-122. */
    @Test
    fun `what is not learned yet is dark, and says how many are left`() {
        val state = raidWith(dead(), pack = listOf("baseball_bat")).let { it.copy(people = it.people.withPerson(it.survivor.copy(inHand = ItemTypeId("item.baseball_bat"), techniques = emptyList(), practice = mapOf(ItemTypeId("item.baseball_bat") to 3)))) }
        val offer = view(state).subjects.first { it.foe != null }.offer!!.deeds[2]
        assertEquals(listOf("Home run", "5 more", null), listOf(offer.name, offer.line, offer.choice))
        assertTrue(view(state).packItems.single().note!!.startsWith("Home run, after 5 more: "))
        assertTrue(armed("baseball_bat")[2].choice != null)
        assertEquals(listOf("Learned: Home run."), news(state, FightEvent.TechniqueLearned(state.you, MoveId("move.home_run"), ItemTypeId("item.baseball_bat"))))
    }

    @Test
    fun `the move of a weapon says what comes of it`() {
        fun line(weapon: String, vararg more: String, enemy: Dead = dead()) = armed(weapon, *more, enemy = enemy).let { deeds -> content.moves.getValue(content.items.getValue(ItemTypeId("item.$weapon")).move!!).let { move -> deeds.first { it.name == move.name }.line } }
        assertEquals("95%. Kills it, falls", line("crowbar"))
        assertEquals("90%. Kills it, falls", line("baseball_bat"))
        assertEquals("75%. Kills it", line("hammer", enemy = dead(EnemyKind.RIOT_DEAD)))
        assertEquals("90%. Health 3 to 1", line("baseball_bat", enemy = dead(EnemyKind.RIOT_DEAD)))
        assertTrue("bursts for" in line("fire_axe", enemy = dead(EnemyKind.BLOATER)))
    }

    @Test
    fun `what can be thrown asks for a target first, and one that is caught off guard is named`() {
        fun throws(item: String, vararg enemies: Dead) = view(raidWith(*enemies, pack = listOf(item))).packItems.first().offer!!.deeds.first { it.name == "Throw" }
        assertEquals(Pick.Throw(ItemTypeId("item.brick"), EnemyId(2)), throws("brick", dead(right = 12), dead(right = 0, down = 8)).aims)
        assertEquals("Nobody in reach", throws("brick").line)
        assertEquals(Pick.Throw(ItemTypeId("item.glass_bottle")), throws("glass_bottle").aims)
        assertEquals("Throw", throws("canned_beans", dead()).name)
        assertEquals("Caught off guard, then bites for 1", view(raidWith(dead().copy(isSurprised = true))).subjects.first { it.foe != null }.foe!!.next)
    }

    @Test
    fun `what is said about one of the dead is what it does next`() {
        fun next(dead: Dead) = view(raidWith(dead)).subjects.first { it.foe != null }.foe!!.next
        assertTrue(next(dead()).startsWith("Bites you for "))
        assertEquals("After you", next(dead(right = 12)))
        assertEquals("Looks for you", next(dead(right = 12).copy(lost = 1)))
        assertEquals("Hasn’t noticed you", next(dead(right = 12, mood = Mood.IDLE)))
        assertEquals("Turns around, and comes to look", next(dead(right = 12, mood = Mood.IDLE).let { it.copy(goes = it.at) }))
        assertEquals("Wanders, hasn’t noticed you", next(dead(right = 12, mood = Mood.IDLE).let { it.copy(goes = it.at, roams = true) }))
        assertEquals("Stirs, and wakes next time", next(dead(EnemyKind.SLEEPER, right = 12, mood = Mood.ASLEEP).copy(stirred = 1)))
        assertEquals("Drawn away for 3 turns", next(dead(right = 12, mood = Mood.IDLE).let { it.copy(goes = it.at, drawn = 3) }))
        assertEquals("On the floor", next(dead(isDown = true)))
        assertEquals("Asleep", next(dead(EnemyKind.SLEEPER, right = 12, mood = Mood.ASLEEP)))
    }

    /** Done when, W-135. */
    @Test
    fun `who stirs, who turns around and who wakes is said once`() {
        val idle = raidWith(dead(right = 12, mood = Mood.IDLE))
        val asleep = raidWith(dead(EnemyKind.SLEEPER, right = 12, mood = Mood.ASLEEP))
        val id = idle.raid.crowd!!.dead.single().id
        assertEquals(listOf("The shambler turns around."), news(idle, IndoorEvent.DeadHeard(id)))
        assertEquals(listOf("The sleeper stirs."), news(asleep, IndoorEvent.DeadStirred(id)))
        assertEquals(listOf("The sleeper wakes."), news(asleep, FightEvent.DeadNoticed(id, asleep.you)))
        assertEquals(emptyList(), news(idle, FightEvent.DeadNoticed(id, idle.you)))
    }

    /** Done when, W-104: the buttons "Finish searching", with the turns that are left, and "Wait". */
    @Test
    fun `a search that was broken off can be finished, and time can pass`() {
        var finished = 0
        val names = mutableSetOf<String>()
        play(runs = 150) { _, now ->
            if (now.view.status != RaidStatus.ACTIVE) return@play
            names += now.view.end!!.name
            assertEquals(if (now.view.fighting && now.view.end.hold) "Hold to wait" else "Wait", now.view.end.name)
            val finish = now.view.offerFor(Pick.Here)!!.left?.takeIf { it.name == "Finish searching" } ?: return@play
            val left = now.state.raid.let { raid -> raid.building.rooms.first { it.id == raid.room }.searching!!.finds.size }
            if (finish.choice == null) return@play
            assertTrue("raws a" in finish.line || "akes sleepers" in finish.line || finish.line.startsWith("${turns(left)} left"), finish.line)
            assertEquals(left, finish.turns)
            finished++
        }
        assertTrue(finished > 10, "Only $finished")
        assertEquals(setOf("Hold to wait", "Wait"), names)
    }

    @Test
    fun `an arrow shows where more of the dead come in, but not in a room nobody has seen`() {
        var arrows = 0
        var hidden = 0
        forEveryMoment(everyday = 40) { state, view ->
            val rooms = view.plan.rooms.map { it.area }
            for (alarm in view.plan.alarms) {
                assertTrue(rooms.any { alarm.at.x in it.x until it.x + it.width && alarm.at.y in it.y until it.y + it.height })
                assertTrue((alarm.turns ?: 1) in 1..CLOSE)
                arrows++
            }
            val exits = state.raid.arrivals.filter { it.turn - state.turn in 1..CLOSE }.map { arrival -> state.raid.building.passages.first { it.id == arrival.at }.spot }
            hidden += exits.count { spot -> view.plan.alarms.none { it.at == spot } }
        }
        assertTrue(arrows >= many(deep = 5, everyday = 1) && hidden >= many(deep = 1, everyday = 0), "$arrows arrows and $hidden without one")
    }

    /** Done when, W-119. */
    @Test
    fun `lying low goes on until it is quiet, or until somebody finds you`() {
        var quiet = 0
        var found = 0
        for (seed in 1L..many(deep = 300, everyday = 30)) playToTheEnd(seed) { before, _ ->
            val deed = before.view.offerFor(Pick.Here)?.deeds?.firstOrNull { it.name == "Lie low" } ?: return@playToTheEnd
            if (deed.choice == null || deed.isLoud || before.view.noise.value == 0) return@playToTheEnd
            assertEquals("Until it is quiet", deed.line)
            val after = before.after(deed.choice.action)
            if (after.view.status != RaidStatus.ACTIVE) return@playToTheEnd
            if (after.view.noise.value == 0) quiet++ else if (after.isStopped) found++ else assertTrue(after.view.plan.alarms.isNotEmpty() || after.news.any { "screams" in it }, "Seed $seed: ${before.view.noise.value} to ${after.view.noise.value}, ${after.news}")
        }
        assertTrue(quiet > many(deep = 20, everyday = 3) && found >= many(deep = 4, everyday = 1), "$quiet and $found")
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
        assertContains(news(state, RaidEvent.RoomSearched(state.raid.room, SearchCare.FAST)), "You find nothing.")
        fun mark(at: Int, by: Noise) = RaidEvent.NoiseThresholdCrossed(at, by)
        val comes = RaidEvent.ArrivalExpected(Arrival(state.raid.building.frontDoor, 5))
        val rules = content.rules.noise
        assertEquals(listOf("Your swing was heard. That wakes any sleepers nearby."), news(state, mark(rules.wakeSleepers.at, Noise(Sound.BLOW, state.you))))
        assertEquals(listOf("Your swing was heard. A group is coming."), news(state, mark(rules.draws.at, Noise(Sound.BLOW, state.you)), comes))
        assertEquals(listOf("The alarm was heard. That wakes any sleepers nearby.", "A group is coming."), news(state, mark(rules.wakeSleepers.at, Noise(Sound.ALARM)), mark(rules.draws.at, Noise(Sound.ALARM)), comes))
        val pair = state.copy(people = state.people + (SurvivorId(7) to state.survivor.copy(id = SurvivorId(7), name = "Mara")))
        assertEquals(listOf("Mara’s swing was heard. A group is coming."), news(pair, mark(rules.draws.at, Noise(Sound.BLOW, SurvivorId(7))), comes))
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
    fun `a room always offers to lie low, in place of the search once that is done`() {
        fun deeds(search: SearchState, noise: Int): List<Deed> {
            val state = raidWith()
            val raid = state.raid.copy(noise = noise, crowd = state.raid.crowd!!.copy(dead = emptyList()), building = state.raid.building.copy(rooms = state.raid.building.rooms.map { it.copy(search = search) }))
            return view(state.copy(raid = raid)).offerFor(Pick.Here)!!.deeds
        }
        assertEquals(listOf("Slow search", "Fast search", "Lie low"), deeds(SearchState.UNTOUCHED, noise = 40).map { it.name })
        assertEquals(listOf("Slow search", "Lie low"), deeds(SearchState.SEARCHED_FAST, noise = 40).map { it.name })
        for (noise in listOf(40, 90)) assertEquals("Until it is quiet", deeds(SearchState.SEARCHED_CAREFULLY, noise).single().line)
        assertEquals("It is quiet already", deeds(SearchState.SEARCHED_CAREFULLY, noise = 0).single().line)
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
            val deed = before.view.deeds().firstOrNull { it.choice?.action.let { mine -> mine == action } } ?: error("No button for $action")
            // Others make noise too, and a long action can be broken off.
            if (deed.turns == 0 || before.view.people.size > 1) return@play
            if ((before.view.plan.enemies + now.view.plan.enemies).any { it.kind == EnemyKind.SCREAMER } || now.view.turn - before.view.turn != deed.turns) return@play
            if (now.motion.beats.any { it.event is IndoorEvent.DeadScreamed || it.event is RaidEvent.AlarmRang || it.event is IndoorEvent.Stopped }) return@play
            // One that didn't know can notice on the way, or get up, and then it isn't as quiet.
            if (deed.turns > 1 && (action is FightAction.Blow && deed.choice!!.chance == null || now.motion.beats.any { it.event is FightEvent.DeadNoticed })) return@play
            // A fight can begin before the turn is over, and then its noise is still to come.
            if (now.state.raid.crowd!!.people.values.any { it.noise > 0 }) return@play
            assertEquals(now.view.noise.value, deed.noiseAfter, "$deed")
            val passed = now.motion.beats.any { it.event is RaidEvent.NoiseThresholdCrossed }
            if (passed) warned++
            assertEquals(passed, deed.isLoud, "$deed")
            if (passed) assertTrue(listOf("akes sleepers", "raws a group").any { it in deed.words }, deed.words)
        }
        assertTrue(warned >= many(deep = 3, everyday = 1), "Only $warned")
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
                        layout.tapAt(layout.at(next.view.plan.you.at.squares()), next.near)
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
        assertTrue(names.keys.containsAll(listOf("Go through", "Shut it", "Open it", "Get out", "Force it", "Break it")), "$names")
    }

    @Test
    fun `a whole run can be played from the buttons alone`() {
        val ends = (1L..many(deep = 200, everyday = 20)).map { seed ->
            val game = playToTheEnd(seed)
            assertTrue(game.view.choices().isEmpty())
            game.summary!!.title.substringBefore(" in the ")
        }
        assertEquals(setOf("You died"), ends.toSet())
    }

    @Test
    fun `a run is logged once it ends, with what happened in all of it`() {
        for (seed in 1L..many(deep = 200, everyday = 20)) {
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
            raid = RaidGenerator(content).open(state.home, BuildingId(1)).copy(status = RaidStatus.DIED),
            home = state.home.copy(day = 3),
        )
        fun found(item: String, count: Int) =
            Step(state, listOf(RaidEvent.ItemFound(RoomId(0), ItemStack(ItemTypeId("item.$item"), count))))
        val tally = Tally().after(state, found("bandage", 1)).after(state, found("jerky", 1)).after(state, found("bandage", 2)).copy(lastHitBy = "runner")
        val room = content.rooms.getValue(over.raid.building.rooms.first { it.id == over.raid.room }.type).name
        val summary = summaryOf(over, tally, content, isLost = false, light = 5)
        val building = "The Miller house"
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
        val told = (1L..many(deep = 300, everyday = 30)).map { seed ->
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
        // What is in use is shown apart, and the rest covers as many places as the pack says.
        assertEquals(view.packSlots.value, view.pack.stowed.sumOf { it.slots })
        assertEquals(state.survivor.worn.size + listOfNotNull(state.survivor.inHand).size, view.pack.used.size)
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

        // 11 of 12 slots are taken, and an axe needs two. It fits into a free hand, and not when there is something in it.
        fun full(hand: ItemTypeId?) = here.copy(people = here.people.withPerson(here.survivor.copy(pack = listOf(ItemStack(ItemTypeId("item.bandage"), 11)) + listOfNotNull(hand?.let { ItemStack(it, 1) }), inHand = hand)))
        assertEquals(listOf(null, null), raidView(full(null), engine, content).floorItems.map { it.blocked })
        val blocked = raidView(full(ItemTypeId("item.hammer")), engine, content).floorItems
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
        assertEquals("Strikes: 85% for 3, +8 noise", view.packItems.first().detail)
        assertEquals("+1 strength while worn", view.packItems[1].detail)
        assertEquals(listOf("Hold", "Drop"), view.packItems.last().offer!!.deeds.map { it.name })
    }

    @Test
    fun `a raid opens with the story of its building, and going in changes nothing else`() {
        for (seed in 1L..many(deep = 150, everyday = 30)) {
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
                now.view.subjects.firstOrNull { it.pick is Pick.Way && it.label == letter }?.let { assertTrue(it.title in listOf("Unseen room", "Cellar", "Hayloft"), it.title) }
            }
        }
        assertTrue(clues > many(deep = 200, everyday = 30), "Only $clues clues")
    }

    @Test
    fun `the same seed and choices give the same words`() {
        fun words() = buildList { play(runs = 60) { _, now -> add(now.opening to now.news) } }
        assertEquals(words(), words())
    }
}
