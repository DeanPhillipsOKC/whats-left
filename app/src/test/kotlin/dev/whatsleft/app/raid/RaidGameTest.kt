package dev.whatsleft.app.raid

import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.Step
import dev.whatsleft.engine.movement.isOpen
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
    private val engine = Engine(content)

    /** Random raids in every building type. [check] sees each moment of them. */
    private fun forEveryMoment(raids: Long = 200, check: (state: GameState, view: RaidView) -> Unit) {
        for (type in content.buildings.keys) for (seed in 1L..raids) {
            val start = RaidGenerator(content).start(seed, type)
            val random = RandomStreams(start.random)
            val dice = RandomStream(seed)
            var state = start.state
            while (true) {
                check(state, raidView(state, engine, content))
                // Leaving early would hide most of the building.
                val actions = engine.legalActions(state).let { all -> all.filter { it !is GameAction.Leave }.ifEmpty { all } }
                if (actions.isEmpty() || state.turn > 150) break
                state = engine.reduce(state, actions[dice.nextInt(actions.size)], random).state
            }
        }
    }

    private fun RaidView.choices() = (subjects + ways + packItems).flatMap { it.choices }

    @Test
    fun `a whole raid can be played from the buttons alone`() {
        val endings = (1L..300L).map { seed ->
            val dice = RandomStream(seed)
            var game = RaidGame.start(content, seed, content.buildings.keys.first())
            while (game.view.status == RaidStatus.ACTIVE) {
                val choices = game.view.choices()
                game = game.after(choices[dice.nextInt(choices.size)].action)
            }
            assertTrue((game.view.subjects + game.view.ways).isEmpty())
            game.view.status
        }
        assertEquals(setOf(RaidStatus.LEFT, RaidStatus.DIED), endings.toSet())
    }

    @Test
    fun `a raid is logged once it ends, with what happened in it`() {
        val type = content.buildings.keys.first()
        var died = 0
        for (seed in 1L..200L) {
            val dice = RandomStream(seed)
            var game = RaidGame.start(content, seed, type)
            var damage = 0
            var peak = 0
            while (game.view.status == RaidStatus.ACTIVE) {
                assertEquals(null, game.record)
                val choices = game.view.choices()
                game = game.after(choices[dice.nextInt(choices.size)].action)
                peak = maxOf(peak, game.view.noise.value)
                damage += Regex("(?:for|take) (\\d+)(?:\\.| damage)").find(game.news.firstOrNull { "hits you" in it || "You take" in it }.orEmpty())
                    ?.groupValues?.get(1)?.toInt() ?: 0
            }
            val record = checkNotNull(game.record)
            val out = game.view.status == RaidStatus.LEFT
            assertContains(record, if (out) "House · got out · ${turns(game.view.turn)} · " else "House · died in the ")
            assertContains(record, " · peak noise $peak · damage $damage · found ")
            assertTrue(record.endsWith(" · seed $seed"), record)
            if (!out) died++
        }
        assertTrue(died > 0)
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
        val seen = rooms.filter { it.seen }.map { it.id }.toSet()
        assertEquals(rooms.filter { it.seen }.map { it.area }, view.plan.rooms.map { it.area })
        assertEquals(state.raid.enemies.count { it.room in seen }, view.plan.enemies.size)

        // Changing what is unseen changes nothing on the screen.
        val hidden = state.copy(
            raid = state.raid.copy(
                enemies = state.raid.enemies.filter { it.room in seen },
                building = state.raid.building.copy(
                    rooms = rooms.map {
                        val bare = it.copy(loot = emptyList())
                        if (it.seen) bare else bare.copy(type = RoomTypeId("room.kitchen"), search = SearchState.SEARCHED_FAST)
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
        assertEquals(listOf(StatView("Strength", 4, true), StatView("Aim", 3, false), StatView("Stealth", 3, false)), view.stats)
        assertEquals(listOf("Kitchen knife (in hand)", "Work gloves (worn)", "Bandage", "Pistol"), view.pack)
        assertEquals("Strikes: 85% for 2, +4 noise", view.packItems.first().detail)
        assertEquals("+1 strength while worn", view.packItems[1].detail)
        assertEquals(listOf("Hold"), view.packItems.last().choices.map { it.name })
    }

    @Test
    fun `a second tap on an old button does nothing`() {
        val start = RaidGame.start(content, 1, content.buildings.keys.first())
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

        assertEquals(emptyList(), news(GameEvent.EnemyAppeared(EnemyId(9), EnemyKind.RUNNER, unseen)))
        assertEquals(
            listOf("The runner hits you for 2.", "A runner gets in from the street."),
            news(GameEvent.EnemyAppeared(EnemyId(9), EnemyKind.RUNNER, here), GameEvent.SurvivorHurt(EnemyId(9), 2)),
        )
        assertEquals(
            listOf("2 runners get in from the street."),
            news(*listOf(8, 9).map { GameEvent.EnemyAppeared(EnemyId(it), EnemyKind.RUNNER, here) }.toTypedArray()),
        )
        val swarm = GameEvent.ArrivalExpected(Arrival(ArrivalKind.SWARM, door, 5))
        assertEquals(1, news(swarm, swarm).size)
        assertEquals(
            listOf("One of the dead has found this place."),
            news(GameEvent.ArrivalExpected(Arrival(ArrivalKind.WANDERER, door, 5))),
        )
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
    fun `the news accounts for all the health lost`() {
        val random = RandomStreams(RaidGenerator(content).start(1, content.buildings.keys.first()).random)
        val state = raidWith(dead(waits = 1), dead(waits = 1), dead(waits = 1))
        val step = engine.reduce(state, GameAction.Strike(EnemyId(1)), random)
        assertEquals(0, step.state.survivor.health)
        // The last hit takes only what was left.
        assertEquals("You take 5 damage: shambler 2, shambler 2, shambler 1.", describe(state, step, content).first())
    }

    @Test
    fun `an enemy's next hit tells a free turn from none`() {
        val view = raidView(raidWith(dead(waits = 2), dead(waits = 1)), engine, content)
        assertEquals(listOf("1 free turn, then hits you for 2 · 3 health", "Hits you for 2 this turn · 3 health"), view.subjects.map { it.detail })
        assertEquals(listOf(false, true), view.subjects.map { it.urgent })
    }

    @Test
    fun `a search says whom it wakes and a shove what it stops`() {
        fun effects(state: GameState, name: String) =
            raidView(state, engine, content).choices().filter { it.name.startsWith(name) }.map { it.effect }.distinct()
        val asleep = dead(EnemyKind.SLEEPER, awake = false)
        assertEquals(listOf(null), effects(raidWith(), "Search"))
        assertEquals(listOf("wakes the sleeper"), effects(raidWith(asleep), "Search"))
        assertEquals(listOf("wakes 2 sleepers"), effects(raidWith(asleep, asleep), "Search"))
        assertEquals(listOf("stops its next hit"), effects(raidWith(dead()), "Shove"))
    }

    @Test
    fun `the view says which of the dead a walk outruns`() {
        fun outrun(vararg dead: Enemy) = raidView(raidWith(*dead), engine, content).outrun
        assertEquals(null, outrun(dead(EnemyKind.SLEEPER, awake = false)))
        assertEquals("Walking outruns a shambler.", outrun(dead(), dead()))
        assertEquals("Walking does not outrun a runner.", outrun(dead(EnemyKind.RUNNER)))
        assertEquals("Walking outruns a shambler, but not a runner.", outrun(dead(), dead(EnemyKind.RUNNER)))
    }

    @Test
    fun `items that have to wait for the end of a fight say so`() {
        val pack = listOf("bandage", "work_gloves", "kitchen_knife", "pistol_rounds")
        fun blocked(state: GameState) = raidView(state, engine, content).packItems.filter { it.blocked != null }.map { it.title }
        assertEquals(listOf("Bandage", "Work gloves"), blocked(raidWith(dead(), pack = pack)))
        assertEquals(emptyList(), blocked(raidWith(pack = pack)))
    }

    @Test
    fun `in a fight each open way out has exactly one button`() = forEveryMoment(raids = 50) { state, view ->
        if (view.fighting) {
            val open = state.raid.building.passages.count { (it.from == state.raid.room || it.to == state.raid.room) && it.isOpen() }
            assertEquals(List(open) { 1 }, view.ways.map { it.choices.size })
        }
    }

    /** Plays random raids in every building, and leaves only when nothing else is possible. */
    private fun play(raids: Long, check: (before: RaidGame?, now: RaidGame) -> Unit) {
        for (type in content.buildings.keys) for (seed in 1L..raids) {
            val dice = RandomStream(seed)
            var game = RaidGame.start(content, seed, type)
            check(null, game)
            while (game.view.status == RaidStatus.ACTIVE && game.view.turn < 100) {
                val choices = game.view.choices().let { all -> all.filter { it.action !is GameAction.Leave }.ifEmpty { all } }
                val next = game.after(choices[dice.nextInt(choices.size)].action)
                check(game, next)
                game = next
            }
        }
    }

    @Test
    fun `a raid opens with the story of its building, and going in changes nothing else`() {
        for (type in content.buildings.keys) for (seed in 1L..50L) {
            val start = RaidGame.start(content, seed, type)
            assertContains(content.stories.buildings.filter { it.building == type }.map { it.opening }, start.opening)
            val inside = start.goIn()
            assertEquals(null, inside.opening)
            assertEquals(start.view to start.news, inside.view to inside.news)
            val search = GameAction.Search(SearchCare.CAREFUL)
            assertEquals(start.after(search).news, inside.after(search).news)
        }
    }

    @Test
    fun `a new room always has a line, and there is always something to read`() = play(raids = 50) { before, now ->
        if (now.view.status != RaidStatus.ACTIVE) return@play
        assertTrue(now.news.isNotEmpty())
        val stories = content.stories
        val lines = (stories.rooms.values + stories.buildings.flatMap { it.rooms.values }).flatten().toSet()
        if (before == null || now.view.plan.rooms.size > before.view.plan.rooms.size) assertContains(lines, now.news.last())
    }

    @Test
    fun `a clue names a door by its letter on the map, and it leads somewhere unseen`() {
        var clues = 0
        play(raids = 200) { _, now ->
            assertTrue(now.news.none { '{' in it })
            val letter = now.news.firstNotNullOfOrNull { Regex("door ([A-Z])").find(it) }?.groupValues?.get(1)
            if (letter != null) {
                clues++
                assertEquals(1, now.view.plan.ways.count { it.label == letter })
                // A fight hides the ways that are shut.
                now.view.ways.firstOrNull { it.label == letter }?.let { assertEquals("Unseen room", it.title) }
            }
        }
        assertTrue(clues > 200, "Only $clues clues")
    }

    @Test
    fun `the same seed and choices give the same words`() {
        fun words() = buildList { play(raids = 20) { _, now -> add(now.opening to now.news) } }
        assertEquals(words(), words())
    }
}
