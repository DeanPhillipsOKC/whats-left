package dev.whatsleft.engine.fight

import dev.whatsleft.engine.Price
import dev.whatsleft.engine.SharedEvent
import dev.whatsleft.engine.Step
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.indoors.TwoRooms
import dev.whatsleft.engine.indoors.YOU
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.model.*
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val BRICK = ItemTypeId("item.brick")
private val BOTTLE = ItemTypeId("item.glass_bottle")

/** The move of each weapon, what can be thrown, and whoever waits beside a door. */
class MovesTest : TwoRooms() {
    private fun GameState.holding(weapon: String, vararg more: Pair<String, Int>, energy: Int = 10): GameState {
        val item = ItemTypeId("item.$weapon")
        val pack = listOf(ItemStack(item, 1)) + more.map { (id, count) -> ItemStack(ItemTypeId("item.$id"), count) }
        return copy(people = people + (YOU to people.getValue(YOU).copy(pack = pack, inHand = item, energy = energy, techniques = content.moves.keys.toList())))
    }

    private fun GameState.move(target: Int = 1) = FightAction.Special(YOU, content.items.getValue(survivor.inHand!!).move!!, EnemyId(target))

    private fun GameState.does(action: FightAction, works: Boolean): Step = (1L..300L).map { does(action, it) }.first { step -> step.events.none { it is SharedEvent.OddsRolled && it.success != works } }

    private fun GameState.many(action: FightAction) = assertIs<Blow.Many>(engine.blow(this, action))

    @Test
    fun `each weapon has one move of its own, and says what it does`() {
        val weapons = content.items.values.filter { it.attack != null }
        assertEquals(weapons.size, weapons.map { it.move }.distinct().size)
        for (weapon in weapons) {
            val move = content.moves.getValue(weapon.move!!)
            assertTrue(move.line.endsWith(".") && move.line.length <= 50, move.line)
            val state = rooms(Place(16, 12), dead(1, 20, 12)).holding(weapon.id.value.removePrefix("item."), "pistol_rounds" to 3, "shotgun_shells" to 3)
            val action = state.move()
            assertEquals(1, engine.legalActions(state).count { it is FightAction.Special })
            assertEquals(move.energy, engine.price(state, action).energy)
            val step = state.does(action, works = true)
            // What was shown is what happens.
            val shown = state.many(action)
            for (done in shown.done) {
                val now = step.state.crowd().dead.firstOrNull { it.id == done.target }
                assertEquals(done.healthLeft, now?.health ?: 0, move.name)
                if (now != null) {
                    assertEquals(done.falls, now.isDown, move.name)
                    if (done.falls) assertEquals(done.to ?: state.dead(done.target.value).at, now.at, move.name)
                }
            }
            assertEquals(10 - move.energy, step.state.survivor.energy)
            assertEquals(1, step.turns())
            // Nobody has more than one of them, and nobody can do that of another weapon.
            assertFalse(engine.isLegal(state.holding(if (weapon.id.value == "item.hammer") "machete" else "hammer"), action))
        }
    }

    private fun GameState.practiced(weapon: String, times: Int) = holding(weapon).let { it.copy(people = it.people + (YOU to it.survivor.copy(techniques = emptyList(), practice = if (times == 0) emptyMap() else mapOf(it.survivor.inHand!! to times)))) }

    /** Done when, W-122. */
    @Test
    fun `whoever puts enough of them down with one kind of weapon knows its technique, and the first time is free`() {
        val needs = content.rules.fight.learnsAfter
        val move = MoveId("move.home_run")
        val new = rooms(Place(16, 12), dead(1, 20, 12).copy(down = 1), dead(2, 16, 16)).practiced("baseball_bat", needs - 2)
        val strike = FightAction.Strike(YOU, EnemyId(1))
        assertFalse(engine.isLegal(new, new.move(2)))
        assertEquals(2, engine.technique(new.survivor, new.survivor.inHand!!)!!.second)
        val once = new.does(strike)
        assertEquals(needs - 1, once.state.survivor.practice.values.single())
        assertTrue(once.events.none { it is FightEvent.TechniqueLearned })
        // What isn't done with the weapon doesn't count.
        assertEquals(needs - 2, new.does(FightAction.Shove(YOU, EnemyId(2))).state.survivor.practice.values.single())

        val last = rooms(Place(16, 12), dead(1, 20, 12).copy(down = 1), dead(2, 16, 16)).practiced("baseball_bat", needs - 1).does(strike)
        assertEquals(FightEvent.TechniqueLearned(YOU, move, ItemTypeId("item.baseball_bat")), last.events.single { it is FightEvent.TechniqueLearned })
        val knows = last.state
        assertEquals(listOf(move), knows.survivor.techniques)
        assertEquals(emptyMap(), knows.survivor.practice)
        assertEquals(0, engine.technique(knows.survivor, knows.survivor.inHand!!)!!.second)
        val use = knows.move(2)
        assertTrue(engine.isLegal(knows, use))
        assertEquals(Price(0, 0), engine.price(knows, use))
        val used = knows.does(use).state
        assertEquals(knows.survivor.energy, used.survivor.energy)
        assertEquals(content.moves.getValue(move).energy, engine.price(used, use).energy)
        // Another weapon has another one.
        assertEquals(emptyList(), engine.legalActions(knows.copy(people = knows.people + (YOU to knows.survivor.copy(pack = listOf(ItemStack(ItemTypeId("item.hammer"), 1)), inHand = ItemTypeId("item.hammer"))))).filterIsInstance<FightAction.Special>())
    }

    @Test
    fun `a gun teaches by its shots, and not by a blow with it`() {
        val state = rooms(Place(16, 12), dead(1, 20, 12).copy(down = 1)).holding("pistol", "pistol_rounds" to 3).let { it.copy(people = it.people + (YOU to it.survivor.copy(techniques = emptyList()))) }
        assertEquals(1, state.does(FightAction.Shoot(YOU, EnemyId(1))).state.survivor.practice.values.single())
        assertEquals(emptyMap(), state.does(FightAction.Strike(YOU, EnemyId(1))).state.survivor.practice)
    }

    /** None does the same as another, and each is worth its price against a crowd or against one that is hard. */
    @Test
    fun `every technique beats a plain strike against many or against a hard one`() {
        val done = content.items.values.filter { it.attack != null }.associate { weapon ->
            val name = weapon.id.value.removePrefix("item.")
            fun GameState.armed() = holding(name, "pistol_rounds" to 3, "shotgun_shells" to 3)
            val many = rooms(Place(16, 16), dead(1, 20, 16), dead(2, 20, 20), dead(3, 16, 20), dead(4, 26, 16)).armed()
            val hard = rooms(Place(16, 16), dead(1, 20, 16, EnemyKind.RIOT_DEAD)).armed()
            fun GameState.worth() = many(move()).let { blow -> blow.chance * blow.done.sumOf { it.damage + if (it.falls && it.healthLeft > 0) 1 else 0 } }
            fun GameState.plain() = (engine.blow(this, if (weapon.ammo == null) FightAction.Strike(YOU, EnemyId(1)) else FightAction.Shoot(YOU, EnemyId(1))) as Blow.Hit).let { it.chance * it.damage }
            assertTrue(many.worth() >= 1.5 * many.plain() || hard.worth() >= 1.2 * hard.plain(), "$name: ${many.worth()} and ${many.plain()}, ${hard.worth()} and ${hard.plain()}")
            name to content.moves.getValue(weapon.move!!).run { listOf(reach, also, trips, pushes > 0, pierces, flies) }
        }
        assertEquals(done.size, done.values.distinct().size)
    }

    @Test
    fun `a bullet that was aimed goes on into whoever is behind, and never at one of the living`() {
        val row = rooms(Place(8, 16), dead(1, 14, 16), dead(2, 20, 17), dead(3, 26, 16), dead(4, 20, 26)).holding("pistol", "pistol_rounds" to 1)
        assertEquals(setOf(1, 2, 3), row.many(row.move()).done.map { it.target.value }.toSet())
        val behind = rooms(Place(8, 16), dead(1, 14, 16), mara = Place(24, 16)).holding("pistol", "pistol_rounds" to 1)
        assertNull(engine.blow(behind, behind.move()).takeIf { engine.placeFor(behind, behind.move()) == Place(8, 16) })
    }

    @Test
    fun `a wide cut gets everybody within reach, and an axe only one more`() {
        val state = rooms(Place(16, 16), dead(1, 20, 16), dead(2, 16, 20), dead(3, 12, 16), dead(4, 28, 28))
        assertEquals(setOf(1, 2, 3), state.holding("machete").let { it.many(it.move()) }.done.map { it.target.value }.toSet())
        assertEquals(listOf(1, 2), state.holding("fire_axe").let { it.many(it.move()) }.done.map { it.target.value })
        // Whoever is tired pays with health.
        assertEquals(content.moves.getValue(MoveId("move.cut_through")).energy, state.holding("fire_axe", energy = 0).let { engine.price(it, it.move()) }.health)
    }

    @Test
    fun `a bat sends it flying into others, a crowbar gets the heavy ones, and a hammer goes through armor`() {
        val row = rooms(Place(8, 16), dead(1, 12, 16), dead(2, 20, 16)).holding("baseball_bat")
        assertEquals(listOf(1, 2), row.many(row.move()).done.filter { it.falls }.map { it.target.value })
        val far = rooms(Place(8, 16), dead(1, 12, 16)).holding("baseball_bat")
        assertEquals(Place(12 + content.moves.getValue(MoveId("move.home_run")).pushes, 16), far.many(far.move()).done.single().to)
        val riot = rooms(Place(8, 16), dead(1, 12, 16, EnemyKind.RIOT_DEAD))
        assertTrue(riot.holding("crowbar").let { it.many(it.move()) }.done.single().falls)
        // It is too heavy to fly.
        assertTrue(riot.holding("baseball_bat").let { it.many(it.move()) }.done.single().run { !falls && to == null })
        assertEquals(content.moves.getValue(MoveId("move.crack")).hits, riot.holding("hammer").let { it.many(it.move()) }.done.single().damage)
    }

    @Test
    fun `aiming never misses, and both barrels take two shells`() {
        val state = rooms(Place(8, 16), dead(1, 24, 16), dead(2, 24, 20))
        val pistol = state.holding("pistol", "pistol_rounds" to 1)
        assertNull(engine.chance(pistol, pistol.move()))
        assertEquals(0, pistol.does(pistol.move()).state.survivor.pack.count { it.item.value == "item.pistol_rounds" })
        val shotgun = state.holding("shotgun", "shotgun_shells" to 2)
        assertEquals(2, shotgun.many(shotgun.move()).done.size)
        assertEquals(listOf(ItemTypeId("item.shotgun")), shotgun.does(shotgun.move()).state.survivor.pack.map { it.item })
        assertFalse(state.holding("shotgun", "shotgun_shells" to 1).let { engine.isLegal(it, it.move()) })
        // Not with Mara next to them.
        val near = rooms(Place(8, 16), dead(1, 24, 16), mara = Place(28, 16)).holding("shotgun", "shotgun_shells" to 2)
        assertFalse(engine.isLegal(near, near.move()))
    }

    @Test
    fun `a knife that was thrown lies there, and the next weapon is in hand`() {
        val state = rooms(Place(8, 16), dead(1, 24, 16)).holding("kitchen_knife", "hammer" to 1)
        val after = state.does(state.move(), works = false).state
        assertEquals(ItemTypeId("item.hammer"), after.survivor.inHand)
        assertEquals(listOf(ItemStack(ItemTypeId("item.kitchen_knife"), 1)), after.room().floor)
    }

    @Test
    fun `a brick makes one fall from far away, and can be thrown again later`() {
        val state = rooms(Place(4, 16), dead(1, 28, 16, EnemyKind.RIOT_DEAD)).holding("hammer", "brick" to 1)
        val throws = FightAction.ThrowAt(YOU, BRICK, EnemyId(1))
        val hit = state.does(throws, works = true).state
        assertTrue(hit.dead(1).isDown)
        assertEquals(listOf(ItemStack(BRICK, 1)), hit.room().floor)
        assertFalse(engine.isLegal(hit, throws))
        assertFalse(state.does(throws, works = false).state.dead(1).isDown)
        // Not through somebody else, and not with something that only breaks.
        assertTrue(rooms(Place(4, 16), dead(1, 28, 16), dead(2, 16, 16)).holding("hammer", "brick" to 1).let { engine.placeFor(it, throws) != Place(4, 16) })
        assertFalse(engine.isLegal(state.holding("hammer", "glass_bottle" to 1), FightAction.ThrowAt(YOU, BOTTLE, EnemyId(1))))
    }

    /** Done when, W-118. */
    @Test
    fun `a bottle draws everybody near it for five turns, except those who have hold of somebody`() {
        val bottle = content.items.getValue(BOTTLE).throws!!
        val state = rooms(Place(4, 16), dead(1, 20, 16), dead(2, 7, 16), dead(3, 24, 12)).holding("hammer", "glass_bottle" to 1)
        val to = FightAction.ThrowTo(YOU, BOTTLE, Place(29, 29))
        assertTrue(engine.isLegal(state, to))
        assertTrue(engine.placeFor(state, FightAction.ThrowTo(YOU, BOTTLE, Place(45, 29))) != Place(4, 16), "Nobody throws through a wall")
        val thrown = state.does(to)
        assertEquals(listOf(EnemyId(2)), thrown.bites().map { it.by })
        assertEquals(Mood.HUNTING, thrown.state.dead(2).mood)
        assertTrue(thrown.events.none { it is RaidEvent.LureWentOff })
        assertEquals(bottle.noise, thrown.state.raid.noise)
        assertEquals(5, bottle.drawsTurns)
        // They only have eyes for the glass, and stand close together there.
        val there = (2..bottle.drawsTurns).fold(thrown.state) { now, _ ->
            for (id in listOf(1, 3)) assertEquals(Mood.IDLE, now.dead(id).mood)
            now.with { crowd -> crowd.copy(dead = crowd.dead.filter { it.id != EnemyId(2) }) }.passes().state
        }
        for (id in listOf(1, 3)) assertTrue(there.dead(id).at.run { abs(x - 29) <= 6 && abs(y - 29) <= 6 }, "${there.dead(id)}")
        assertTrue(listOf(1, 3).all { there.dead(it).goes == null && there.dead(it).drawn == 0 })
    }

    @Test
    fun `whoever stands around goes to the glass, and shows their back`() {
        val state = rooms(Place(4, 4), dead(1, 16, 16, mood = Mood.IDLE, facing = Facing(1, 1))).holding("hammer", "glass_bottle" to 1)
        val after = state.does(FightAction.ThrowTo(YOU, BOTTLE, Place(29, 29))).state
        assertEquals(Mood.IDLE, after.dead(1).mood)
        assertTrue(after.dead(1).at.x > 16)
    }

    /** Dean's idea. The door is at 32, 12, and the first of them is on its way. */
    private fun ambush(you: Place, noise: Int = 0, vararg dead: Dead) =
        rooms(you, *dead).with { crowd -> crowd.copy(people = crowd.people.mapValues { (_, stand) -> stand.copy(noise = noise) }) }

    @Test
    fun `the first one through a door hasn't seen whoever waits beside it, and the next one has`() {
        val state = ambush(Place(30, 17), 0, dead(1, 36, 12), dead(2, 44, 12))
        assertFalse(engine.isFight(state), "Nobody can see anybody yet")
        val step = state.does(IndoorAction.Wait)
        val after = step.state
        assertTrue(after.dead(1).isSurprised && !after.dead(2).isSurprised)
        val blow = assertIs<Blow.Hit>(engine.blow(after, FightAction.Strike(YOU, EnemyId(1))))
        assertEquals(Opening.SURPRISED, blow.opening)
        assertEquals(100 to 0, blow.chance to blow.healthLeft)
        // It is only for a moment.
        assertFalse(after.does(IndoorAction.Wait).state.dead(1).isSurprised)
        val second = after.does(FightAction.Strike(YOU, EnemyId(1))).state.does(IndoorAction.Wait).state
        assertNull(second.crowd().dead.firstOrNull { it.isSurprised })
    }

    @Test
    fun `there is no ambush for whoever is loud, or stands where they can be seen`() {
        assertFalse(ambush(Place(30, 17), noise = 4, dead(1, 36, 12)).passes().state.dead(1).isSurprised)
        assertFalse(ambush(Place(27, 12), 0, dead(1, 36, 12)).passes().state.dead(1).isSurprised)
        assertFalse(ambush(Place(4, 28), 0, dead(1, 36, 12)).passes().state.dead(1).isSurprised)
    }
}
