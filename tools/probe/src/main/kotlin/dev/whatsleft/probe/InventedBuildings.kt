package dev.whatsleft.probe

import dev.whatsleft.content.ContentException
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.loadContent
import dev.whatsleft.model.BuildingId
import dev.whatsleft.model.BuildingTypeId
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.worldgen.BuildingGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** W-70: can it invent places that the game's own generator accepts, without copying one the player has already seen? */
class InventedBuildings(private val lab: Lab) : Proof {
    override val name = "Buildings"
    override val calls = PASTS.size

    private class Outcome(val problem: String?, val copies: String?, val wordsProblem: String?)

    override suspend fun run(): Boolean {
        val done = mutableListOf<Outcome>()
        return lab.runTest({ summary(done) }) {
            val game = withContext(Dispatchers.Default) { InventedContent() }
            PASTS.forEachIndexed { index, past ->
                val answer = lab.ask(name, game.request(past, offered(index)))
                val fields = answer.fields
                val outcome = if (fields == null) {
                    Outcome(answer.wrong, null, null)
                } else {
                    withContext(Dispatchers.Default) {
                        Outcome(game.problemWith(fields), past.copiedBy(fields), game.problemWithWords(fields))
                    }
                }
                done += outcome
                lab.bench.log("${index + 1}/$calls ${fields?.word("name") ?: "no building"}: ${outcome.problem ?: "accepted"}")
                outcome.copies?.let { lab.bench.log("  COPIES a place from its past: $it") }
                if (fields != null) {
                    lab.bench.log("  Past: ${past.words}")
                    lab.bench.log("  Why: ${fields.word("why")}")
                    lab.bench.log("  ${fields.word("opening")}${outcome.wordsProblem?.let { " (the game would not show this: $it)" }.orEmpty()}")
                    game.missingRooms(fields).ifEmpty { null }?.let { lab.bench.log("  Code added a room it forgot to list: ${it.joinToString()}") }
                    lab.bench.log("  Kind: ${fields.word("kind")}, from ${offered(index).joinToString()}")
                    lab.bench.log("  Rooms: ${fields.rooms().joinToString { "${it.word("room")} (${it.word("size")}, off ${it.word("opens_off")})" }}")
                }
            }
        }
    }

    private fun summary(done: List<Outcome>): List<String> {
        val accepted = done.count { it.problem == null }
        val copies = done.count { it.copies != null }
        return listOf(
            "Accepted by the generator: $accepted of $calls, needs $ACCEPTED_NEEDED",
            "Copies of a place from the past: $copies, needs 0",
            "Opening words the game could show as they are: ${done.count { it.problem == null && it.wordsProblem == null }} (no pass mark)",
            when {
                done.size < calls -> "RESULT: not complete, so it does not count"
                accepted >= ACCEPTED_NEEDED && copies == 0 -> "RESULT: PASS"
                else -> "RESULT: MISS"
            },
        )
    }

    /** What happened in a run so far, and the kinds of places in it. */
    class Past(val words: String, vararg val seen: String) {
        /** The model says what kind its building is, and the name has to agree. "House" is in too many other names to go by. */
        fun copiedBy(reply: JsonObject): String? = seen.firstOrNull { kind ->
            reply.word("kind") == kind || KINDS.getValue(kind).any { it in reply.word("name").lowercase() }
        }
    }

    companion object {
        private const val ACCEPTED_NEEDED = 18

        /** The kinds of buildings that ship, each with the words that give one away in a name. */
        val KINDS = mapOf(
            "house" to listOf("residence", "cottage"),
            "pharmacy" to listOf("pharmacy", "drugstore", "drug store", "dispensary"),
            "hardware store" to listOf("hardware"),
            "diner" to listOf("diner"),
            "clinic" to listOf("clinic", "medical", "health"),
            "school" to listOf("school"),
            "police station" to listOf("police", "sheriff"),
            "church" to listOf("church", "chapel", "parish"),
        )

        /** What the model can choose from. None of these is a kind of building that ships. */
        val NEW_KINDS = listOf(
            "library", "motel", "bank", "bakery", "fire station", "theater", "garage", "town hall", "laundry", "radio station",
            "bar", "post office", "supermarket", "funeral home", "train station", "farm", "museum", "bowling alley", "factory", "nursing home",
        )
        private const val OFFERED = 4

        /** Left to itself, the model chose a clinic for 11 of 20 pasts. So code offers a few kinds, and the model takes the one that fits best. */
        fun offered(past: Int): List<String> = List(OFFERED) { NEW_KINDS[(past + it * NEW_KINDS.size / OFFERED) % NEW_KINDS.size] }

        val PASTS = listOf(
            Past("Searched a pharmacy that was already emptied, with its back door taped shut from the inside. Left with one bandage.", "pharmacy"),
            Past("Found a police radio under a bed in a house. It still gave a name every hour, and then it stopped.", "house"),
            Past("Got away from a runner in a school gym through a broken window. Left behind a backpack with a child's name on it.", "school"),
            Past("Ate cold beans in a diner. Somebody had set every table for a party that never came.", "diner"),
            Past("Rang a church bell to draw the dead away, and saw lights go on in the hills.", "church"),
            Past("Let a man out of a cell at the police station. He said thank you, and took the car.", "police station"),
            Past("Found a clinic with all the beds pushed against one wall, and a list of names with most of them crossed out.", "clinic"),
            Past("Took a hammer from a hardware store. The owner's dog was still guarding the counter, and it followed for a while.", "hardware store"),
            Past("Slept badly in a house where the piano was open. Found a bus ticket for the day after everything ended.", "house"),
            Past("Heard a woman behind the storeroom of a pharmacy. She wanted insulin, and got it. She gave an office key in return.", "pharmacy"),
            Past("Hid in a school classroom until dark. The blackboard had a map of the town, with one street rubbed out.", "school"),
            Past("Crossed a clinic without waking anybody. Took a doctor's coat, and found a love letter in its pocket.", "clinic"),
            Past("Lost a friend in a diner kitchen. The gas had been left on by somebody who wanted it that way.", "diner"),
            Past("Found the evidence room of the police station wide open. Only one box was missing, and its label said flood.", "police station"),
            Past("Broke a leg of the ladder in a hardware store and came down on two of them. Got out with rope and a bad arm.", "hardware store"),
            Past("Shared a can of peaches with a nun in a church. She asked about the river, and would not say why.", "church"),
            Past("Searched a house and then a pharmacy. The same red scarf was tied to both back doors.", "house", "pharmacy"),
            Past("Set off an alarm in a pharmacy and ran to a school. Somebody had painted arrows on the road between them.", "pharmacy", "school"),
            Past("Went from a diner to a church, and found the same handwriting on the menu and in the book of prayers.", "diner", "church"),
            Past("Found a work roster in a clinic. Four people had the night shift, and three of their coats still hung there.", "clinic"),
        )
    }
}

private fun JsonObject.rooms(): List<JsonObject> = getValue("rooms").jsonArray.map { it.jsonObject }

/** Turns a reply into content. The model picks rooms and words, and every number comes from here. */
class InventedContent {
    private val files = FILES.associateWith { file ->
        checkNotNull(GameContent::class.java.getResourceAsStream("/content/$file")) { "$file is missing" }.use { it.readBytes().decodeToString() }
    }
    private val shipped = loadContent(::read)

    /** Rooms that only work with a rule of their own are left out. */
    private val rooms = shipped.rooms.values.filter { it.id.value !in listOf("room.cellar", "room.stairwell") }
    private val idOf = rooms.associate { it.name.lowercase() to it.id.value }

    /** An entry is never empty, and everything in it is of use by itself. */
    private val entries = rooms.filter { room -> room.finds.min >= 1 && room.loot.all { shipped.items.getValue(it.item).worksOnItsOwn } }

    private val shape = Fields(
        "kind" to OneOf(InventedBuildings.NEW_KINDS),
        "name" to Text("The name of the building, at most four words"),
        "why" to Text("One sentence: how it follows from what happened"),
        "opening" to Text("One or two short sentences, at most 20 words: what the survivor sees on coming in"),
        "entry" to OneOf(entries.map { it.name.lowercase() }),
        "rooms" to ListOf(
            Fields("room" to OneOf(idOf.keys.toList()), "opens_off" to OneOf(idOf.keys.toList()), "size" to OneOf(Size.entries.map { it.id })),
            3..7,
        ),
        "prize_room" to OneOf(idOf.keys.toList()),
        "prize_name" to Text("What is worth going in for, at most three words, such as Relief crate"),
    )

    fun request(past: InventedBuildings.Past, kinds: List<String>) = AiRequest(
        RULES,
        "What happened so far:\n${past.words}\n\nThe kind is one of these: ${kinds.joinToString()}.\n" +
            "The survivor has already been in a ${past.seen.joinToString(" and a ")}, so it is not one, and it is not part of one.",
        shape,
        maxOutputTokens = 900,
    )

    private val RULES: String
        get() = "You invent one building for a zombie survival game, set in one ordinary town. It follows from what happened to the survivor so " +
            "far, and it is somewhere they have not been yet: never the same kind of place as one they were in.\n" +
            "- kind: the one of the kinds you are given that follows best from what happened.\n" +
            "- name: what people in town called it. Not after a street, a road or a saint.\n" +
            "- entry: the room behind the front door.\n" +
            "- rooms: 3 to 7 other rooms, each kind at most once, and never the entry again. The building must make sense: pick rooms such a place has.\n" +
            "- opens_off: the room you come from. It is the entry or another room in your list, so that every room can be reached from the entry. " +
            "If rooms open off a hallway, the hallway is in the list too, with the room it opens off itself. " +
            "At most three rooms open off the same one.\n" +
            "- prize_room: one of your rooms, not the entry, as deep inside as you can.\n" +
            "- opening: what was left behind, never explained. No digits. Say nothing about the dead, sounds, smells, doors, windows or anything " +
            "that can be taken, because the game decides those. Name no room. Use none of these words: ${unwanted.joinToString()}."

    private val unwanted = shipped.stories.neverSay + shipped.items.values.map { it.name.substringAfterLast(' ').lowercase() }.distinct()

    /**
     * Rooms that others open off, but that are not in the list. In the first run this was the only reason a building was turned
     * away, always for a hallway. What is meant is clear, so code puts them next to the entry.
     */
    fun missingRooms(reply: JsonObject): List<String> {
        val listed = reply.rooms().map { it.word("room") } + reply.word("entry")
        return reply.rooms().map { it.word("opens_off") }.distinct() - listed.toSet()
    }

    private fun allRooms(reply: JsonObject): List<JsonObject> = reply.rooms() + missingRooms(reply).map { room ->
        buildJsonObject {
            put("room", room)
            put("opens_off", reply.word("entry"))
            put("size", Size.MEDIUM.id)
        }
    }

    /** What the game would do with a reply that fits the format. Null when the generator accepts it. */
    fun problemWith(reply: JsonObject): String? {
        val content = try {
            contentWith(reply, opening = null)
        } catch (e: ContentException) {
            return e.problems.joinToString("; ") { "${it.field.substringAfter("].")} ${it.message}" }
        }
        // Several plans, because the same building is laid out in another way each time.
        for (seed in 1L..PLANS) {
            try {
                BuildingGenerator(content).generate(BuildingId(0), BuildingTypeId(ID), RandomStreams.fromSeed(seed))
            } catch (e: IllegalStateException) {
                return "the rooms never fit"
            }
        }
        return null
    }

    /** Why the game would not show the opening, or null when it would. Only for a building that is itself accepted. */
    fun problemWithWords(reply: JsonObject): String? = try {
        contentWith(reply, reply.word("opening"))
        null
    } catch (e: ContentException) {
        e.problems.filter { it.file == STORIES }.joinToString("; ") { it.message }.ifEmpty { null }
    }

    private fun contentWith(reply: JsonObject, opening: String?): GameContent = loadContent { file ->
        when (file) {
            BUILDINGS -> JsonArray(Json.parseToJsonElement(read(file)).jsonArray + buildingFrom(reply)).toString()
            STORIES -> {
                val stories = Json.parseToJsonElement(read(file)).jsonObject
                JsonObject(stories + ("buildings" to JsonArray(stories.getValue("buildings").jsonArray + storyFrom(reply, opening)))).toString()
            }
            else -> read(file)
        }
    }

    private fun storyFrom(reply: JsonObject, opening: String?) = buildJsonObject {
        put("id", "story.invented")
        put("building", ID)
        put("opening", opening ?: "Dust lies on everything.")
        putJsonObject("rooms") { putJsonArray(idOf.getValue(reply.word("entry"))) { add("Dust lies on everything.") } }
    }

    private fun buildingFrom(reply: JsonObject) = buildJsonObject {
        val entry = idOf.getValue(reply.word("entry"))
        val others = allRooms(reply)
        val count = others.size + 1
        put("id", ID)
        put("name", reply.word("name"))
        // Eight or nine squares for each room, like the buildings that ship.
        span("width", if (count <= 6) 8..8 else 9..10)
        span("height", if (count <= 5) 8..8 else 9..9)
        span("rooms", count..count)
        span("threats", 2..3)
        put("smallestSide", 2)
        put("entry", entry)
        put("entryFillsFront", false)
        putJsonArray("always") { others.forEach { add(idOf.getValue(it.word("room"))) } }
        putJsonArray("sometimes") {}
        putJsonArray("layout") {
            add(buildJsonObject {
                put("room", entry)
                putJsonArray("opensOff") {}
                span("sides", 2..10)
            })
            others.forEachIndexed { index, room ->
                add(buildJsonObject {
                    put("room", idOf.getValue(room.word("room")))
                    putJsonArray("opensOff") { add(idOf.getValue(room.word("opens_off"))) }
                    span("sides", Size.entries.first { it.id == room.word("size") }.sides)
                    put("backDoor", index == others.lastIndex)
                })
            }
        }
        // The rest is the same as in the pharmacy that ships.
        val pharmacy = Json.parseToJsonElement(read(BUILDINGS)).jsonArray.map { it.jsonObject }.first { it.word("id") == "building.pharmacy" }
        for (same in listOf("chances", "earlyWeapon", "feature")) put(same, pharmacy.getValue(same))
        putJsonObject("prize") {
            put("name", reply.word("prize_name"))
            putJsonArray("rooms") { add(idOf.getValue(reply.word("prize_room"))) }
            put("holds", pharmacy.getValue("prize").jsonObject.getValue("holds"))
        }
    }

    private fun read(file: String) = files.getValue(file)

    private enum class Size(val sides: IntRange) {
        SMALL(2..4), MEDIUM(2..6), LARGE(3..10);

        val id = name.lowercase()
    }

    private companion object {
        const val ID = "building.invented"
        const val BUILDINGS = "buildings.json"
        const val STORIES = "stories.json"
        const val PLANS = 5L
        val FILES = listOf("rules.json", "rooms.json", "items.json", BUILDINGS, "recipes.json", "skills.json", STORIES)

        fun kotlinx.serialization.json.JsonObjectBuilder.span(name: String, span: IntRange) = putJsonObject(name) {
            put("min", span.first)
            put("max", span.last)
        }
    }
}
