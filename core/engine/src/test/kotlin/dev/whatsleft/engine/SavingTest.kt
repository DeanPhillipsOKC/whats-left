package dev.whatsleft.engine

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.model.*
import kotlin.test.*
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.descriptors.elementDescriptors
import kotlinx.serialization.descriptors.elementNames
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.modules.EmptySerializersModule

@OptIn(ExperimentalSerializationApi::class)
class SavingTest : RaidTest() {
    private val beginning = home()

    /** Nothing in here is as it is on the first day. */
    private val full: GameState = home().let { first ->
        val you = Survivor(
            SurvivorId(4), "Lin", health = 3, energy = 5, first.survivor.stats, listOf(ItemStack(bat.single().item, 1), ItemStack(jug, 2)), inHand = bat.single().item, worn = emptySet(),
            skills = listOf(SkillId("skill.tough"), SkillId("skill.tough")), honed = mapOf(bat.single().item to 2), prizes = 3,
            read = mapOf(BookId("book.carpentry") to 1), movedIn = 6, task = Task(JobId("job.cook"), beans),
            practice = mapOf(ItemTypeId("item.hammer") to 3), techniques = listOf(MoveId("move.home_run"), MoveId("move.wide_cut")), untried = setOf(MoveId("move.wide_cut")),
            features = Features(true, 1, 2, 3, 4, 1, 2, 3, 9, 5, 0, 2, 3, 6), background = BackgroundId("background.nurse"),
            falls = 4, wounds = 2, healsIn = 3,
        )
        val vest = content.items.values.first { it.armor != null }.id
        val other = you.copy(id = SurvivorId(2), name = "Jonas", pack = listOf(ItemStack(vest, 1)), inHand = null, worn = setOf(vest), task = Task(JobId("job.tend")))
        first.copy(
            turn = 99, people = listOf(you, other).associateBy { it.id }, you = other.id,
            home = first.home.copy(
                day = 8, hour = 3, danger = 7, stash = listOf(ItemStack(beans, 4)), searched = mapOf(BuildingId(3) to 2), noise = 41, garden = 3,
                things = listOf(ItemTypeId("item.workbench")), boards = FenceSide.entries.associateWith { it.ordinal }, former = listOf(Life("Mara", 5)), loudRaids = 1,
                left = listOf(LeftPlace(BuildingId(6), since = 5, setOf(RoomId(2)), prizeOpened = true, featureUsed = true, dead = 3, listOf(LeftPack("Mara", died = true, RoomId(1), Place(30, 9, below = true), listOf(ItemStack(beans, 2)), mapOf(beans to 1), Features(true, 1, 2, 3, 4, 1, 2, 3, 9, 5, 0, 2, 3, 6))))),
                falls = 0,
            ),
            at = BuildingId(4),
        )
    }

    private fun json(state: GameState) = GameJson.encodeToJsonElement(GameState.serializer(), state).jsonObject

    /**
     * Done when, W-96. A new field of the state fails here in one of two ways: it has no value of its own in [full], so nobody would notice
     * that it is lost, or it has one, and comes back without it.
     */
    @Test
    fun `everything in the state is saved`() {
        assertEquals(full, openGame(saveGame(full), beginning, content))

        // From the content, from the seed, or only about the building.
        val notSaved = setOf("GameState.raid", "Home.seed", "Survivor.stats")
        val seen = mutableSetOf<String>()
        fun look(form: SerialDescriptor, value: JsonElement) {
            when (form.kind) {
                StructureKind.LIST -> (value as JsonArray).forEach { look(form.getElementDescriptor(0), it) }
                StructureKind.MAP -> (value as JsonObject).values.forEach { look(form.getElementDescriptor(1), it) }
                StructureKind.CLASS -> if (value is JsonObject) form.elementNames.zip(form.elementDescriptors).forEach { (name, inner) ->
                    val path = form.serialName.removeSuffix("?").substringAfterLast('.') + "." + name
                    // What is as it would be without a word is not written, so it isn't seen.
                    if (path !in notSaved) value[name]?.let { seen += path; look(inner, it) }
                }
                else -> Unit
            }
        }
        look(GameState.serializer().descriptor, json(full))
        fun names(form: SerialDescriptor) = form.elementNames.map { form.serialName.substringAfterLast('.') + "." + it }
        val all = listOf(GameState.serializer(), Home.serializer(), Survivor.serializer(), Features.serializer(), Task.serializer(), Life.serializer(), ItemStack.serializer(), LeftPlace.serializer(), LeftPack.serializer(), Place.serializer()).flatMap { names(it.descriptor) }
        assertEquals(emptySet(), all.toSet() - seen - notSaved, "Give these a value of their own in the full state")
        assertEquals(emptySet(), seen - all.toSet(), "Something new is kept in the state, so it belongs in the list above")

        // What always has a value has to have another one than on the first day.
        val same = { a: JsonObject, b: JsonObject, name: String -> a.keys.filter { a[it] == b[it] }.map { "$name.$it" } }
        val (now, first) = json(full) to json(beginning)
        assertEquals(emptySet(), (same(now, first, "GameState") + same(now.getValue("home").jsonObject, first.getValue("home").jsonObject, "Home")).toSet() - notSaved)
    }

    @Test
    fun `a piece that is missing gets its beginning, and the others keep what they had`() {
        val saved = saveGame(full)
        assertEquals(listOf("people", "home", "town"), saved.keys.toList())
        assertEquals(beginning, openGame(JsonObject(emptyMap()), beginning, content))
        assertEquals(beginning.home.copy(danger = 7, searched = full.home.searched, left = full.home.left), openGame(JsonObject(saved - "home"), beginning, content).home)
        assertEquals(beginning.people to full.home, openGame(JsonObject(saved - "people"), beginning, content).let { it.people to it.home })
        // Without a word about the town, the dead are as close as the day says.
        assertEquals(full.home.copy(danger = 8, searched = emptyMap(), left = emptyList()), openGame(JsonObject(saved - "town"), beginning, content).home)
        // The same inside a piece.
        val empty = JsonObject(saved + ("home" to JsonObject(emptyMap())))
        assertEquals(rules.home.garden.start to rules.home.fence.boards, openGame(empty, beginning, content).home.let { it.garden to it.boards.getValue(FenceSide.FRONT) })
    }

    @Test
    fun `a piece from a later game is not guessed at`() {
        val later = JsonObject(saveGame(full).mapValues { (name, piece) -> if (name == "town") JsonObject(piece.jsonObject + ("version" to JsonPrimitive(3))) else piece })
        assertFailsWith<IllegalArgumentException> { openGame(later, beginning, content) }
    }

    /** Done when, W-86. The numbers of places stood for other buildings, so nobody can go back for a pack. It is at home instead. */
    @Test
    fun `a home from before there was a town keeps its packs, and has been nowhere yet`() {
        val saved = saveGame(full)
        val old = JsonObject(saved + ("town" to JsonObject(saved.getValue("town").jsonObject - setOf("at", "brought") + ("version" to JsonPrimitive(1)))))
        val opened = openGame(old, beginning, content)
        assertEquals(Triple(emptyMap(), emptyList(), null), Triple(opened.home.searched, opened.home.left, opened.at))
        assertEquals(listOf(ItemStack(beans, 6)) to full.survivor.honed + (beans to 1), opened.home.stash to opened.survivor.honed)
        assertEquals(full.home.copy(searched = emptyMap(), left = emptyList(), stash = opened.home.stash), opened.home)
    }

    @Test
    fun `a part brings its own piece, and turns an older one into its own`() {
        val saved = saveGame(full, PARTS + DiaryPart)
        assertEquals(saveGame(full), JsonObject(saved - "diary"))
        assertEquals(full, openGame(saved, beginning, content, PARTS + DiaryPart))
        val old = JsonObject(saved + ("diary" to JsonObject(mapOf("version" to JsonPrimitive(1), "hours" to JsonPrimitive(9)))))
        assertEquals(99, saved.getValue("diary").jsonObject.getValue("turns").jsonPrimitive.int)
        assertEquals(900, openGame(old, beginning, content, PARTS + DiaryPart).turn)
        assertFailsWith<IllegalArgumentException> { saveGame(full, PARTS + DiaryPart + DiaryPart) }
    }

    /** Done when, W-122. */
    @Test
    fun `whoever has a weapon in hand in an old save knows its technique`() {
        fun old(state: GameState) = saveGame(state).let { saved ->
            val people = saved.getValue("people").jsonObject
            JsonObject(saved + ("people" to JsonObject(people + ("everybody" to JsonArray((people.getValue("everybody") as JsonArray).map { JsonObject(it.jsonObject - setOf("practice", "techniques", "untried")) })))))
        }
        val opened = openGame(old(full), beginning, content)
        assertEquals(listOf(MoveId("move.home_run")), opened.people.getValue(SurvivorId(4)).techniques)
        assertEquals(emptyList(), opened.people.getValue(SurvivorId(2)).techniques)
        assertEquals(emptySet(), opened.people.values.flatMap { it.untried }.toSet())
    }
}

/** Counted in hours, until version 2. */
@Serializable
private data class Diary(val turns: Int)

private object DiaryPiece : Piece<Diary>("diary", version = 2, Diary.serializer()) {
    override fun write(state: GameState) = Diary(state.turn)
    override fun read(saved: Diary, state: GameState, content: GameContent) = state.copy(turn = saved.turns)
    override fun renewed(old: JsonObject, version: Int) = JsonObject(mapOf("turns" to JsonPrimitive(old.getValue("hours").jsonPrimitive.int * 100)))
}

private object DiaryPart : Part<HomeAction.Sleep>(HomeAction.Sleep::class) {
    override val written = EmptySerializersModule()
    override val saved = listOf(DiaryPiece)
    override fun offers(moment: Moment, state: GameState, content: GameContent) = emptyList<HomeAction.Sleep>()
    override fun Draft.perform(action: HomeAction.Sleep, turn: Turn) = Unit
}
