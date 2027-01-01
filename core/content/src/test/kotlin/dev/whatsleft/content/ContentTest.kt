package dev.whatsleft.content

import dev.whatsleft.model.ItemTypeId
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

class ContentTest {
    private val files = listOf("rules.json", "rooms.json", "items.json", "buildings.json", "recipes.json", "stories.json", "skills.json", "jobs.json", "furniture.json", "moves.json", "backgrounds.json", "town.json").associateWith { file ->
        checkNotNull(javaClass.getResourceAsStream("/content/$file")).use { it.readBytes().decodeToString() }
    }

    private fun problemsIn(changed: Map<String, String>): List<ContentProblem> =
        assertFailsWith<ContentException> { loadContent { (files + changed).getValue(it) } }.problems

    /** Loads the shipped content with one piece of text swapped, and returns the problems. */
    private fun problemsAfter(file: String, old: String, new: String): List<ContentProblem> {
        val text = files.getValue(file)
        assertContains(text, old)
        return problemsIn(mapOf(file to text.replaceFirst(old, new)))
    }

    private fun assertOnly(problems: List<ContentProblem>, file: String, field: String, message: String) {
        assertEquals(listOf(file to field), problems.map { it.file to it.field }, problems.toString())
        assertContains(problems.single().message, message)
    }

    @Test
    fun `a skill has to do something, and there are enough to choose from`() {
        assertOnly(problemsAfter("skills.json", "\"most\": 3, \"health\": 3", "\"most\": 3"), "skills.json", "[3].most", "does nothing")
        assertOnly(problemsAfter("skills.json", "skill.tough", "skill.strong_arms"), "skills.json", "[3].id", "duplicate id")
        assertOnly(problemsIn(mapOf("skills.json" to "[]")), "skills.json", "", "fewer than the 3 to offer")
        assertOnly(problemsAfter("backgrounds.json", "move.take_aim", "move.take_a_nap"), "backgrounds.json", "[0].knows", "unknown move")
        assertOnly(problemsAfter("backgrounds.json", "\"guard\": 1,", ""), "backgrounds.json", "[0].name", "good at nothing")
        assertOnly(problemsAfter("backgrounds.json", "\"helpTurns\": 1", "\"helpTurns\": 2"), "backgrounds.json", "[1].helpTurns", "0")
        assertOnly(problemsAfter("backgrounds.json", "\"inHand\": \"item.hammer\"", "\"inHand\": \"item.machete\""), "backgrounds.json", "[2].inHand", "not among what they start with")
    }

    @Test
    fun `how many falls somebody gets through is one of the choices`() {
        assertOnly(problemsAfter("rules.json", "\"survives\": 1, \"nights\"", "\"survives\": 2, \"nights\""), "rules.json", "falls.choices", "not among them")
        assertOnly(problemsAfter("rules.json", "\"survives\": 0", "\"survives\": 1000"), "rules.json", "falls.choices", "the same")
    }

    @Test
    fun `the shipped content loads`() {
        val content = loadContent()
        assertEquals(44, content.rooms.size)
        assertEquals(49, content.items.size)
        assertEquals(8, content.moves.size)
        assertEquals(14, content.buildings.size)
        assertEquals(3, content.recipes.size)
    }

    @Test
    fun `every item is random loot, a key, made, grown or for the home, and two wait for their time`() {
        val content = loadContent()
        // Antibiotics are for survivors who want them. The vest came with the herd, and homes from then still have it.
        val waiting = listOf("antibiotics", "combat_vest").map { ItemTypeId("item.$it") }.toSet()
        val loot = content.rooms.values.flatMap { room -> room.loot.map { it.item } }.toSet()
        val keys = content.items.values.filter { ItemTag.KEY in it.tags }.map { it.id }.toSet()
        val made = content.recipes.values.mapNotNull { (it.makes as? Product.Item)?.item }.toSet()
        val home = (content.town.neighborhoods.map { it.find } + content.rules.home.scrap.item + content.jobs.values.flatMap { job -> listOfNotNull(job.at, job.easier?.with, (job.result as? Outcome.Harvest)?.item, (job.result as? Outcome.Build)?.thing) }).toSet()
        assertEquals(content.items.keys - waiting, loot + keys + made + home)
    }

    @Test
    fun `a missing reference is named`() = assertOnly(
        problemsAfter("rooms.json", "item.baseball_bat", "item.basebal_bat"),
        "rooms.json", "[0].loot[0].item", "no item has the id \"item.basebal_bat\"",
    )

    @Test
    fun `duplicate ids are named`() {
        assertOnly(
            problemsAfter("items.json", "\"item.canned_peaches\"", "\"item.water_bottle\"")
                .filter { it.file == "items.json" },
            "items.json", "[4].id", "duplicate id \"item.water_bottle\"",
        )
        assertOnly(
            problemsAfter("rooms.json", "\"room.living_room\"", "\"room.entry_hall\"")
                .filter { it.file == "rooms.json" },
            "rooms.json", "[1].id", "duplicate id \"room.entry_hall\"",
        )
        assertOnly(
            problemsAfter("rooms.json", "item.running_shoes", "item.baseball_bat"),
            "rooms.json", "[0].loot[1].item", "duplicate id \"item.baseball_bat\"",
        )
    }

    @Test
    fun `text that could turn out to be false is named`() {
        fun swapped(old: String, new: String, field: String, message: String) =
            assertOnly(problemsAfter("stories.json", old, new), "stories.json", field, message)
        val dishes = "Dishes are stacked in the sink, furred with gray."
        val kitchen = "rooms.room.kitchen[0]"
        swapped(dishes, "Water runs down the sink.", kitchen, "says \"water\"")
        swapped(dishes, "Clean Knives and a KNIFE lie here.", kitchen, "says \"knife\"")
        swapped(dishes, "Both windows are painted over.", kitchen, "says \"window\"")
        swapped(dishes, "It leads to the office.", kitchen, "says \"Office\"")
        swapped(dishes, "There are 4 dishes.", kitchen, "has a digit")
        swapped(dishes, "Dishes. ".repeat(20), kitchen, "characters")
        swapped("Something drags its feet behind {door}.", "Something drags its feet.", "clues.awake[0]", "exactly 1 times")
        swapped("Something drags its feet behind {door}.", "Two of them wait behind {door}.", "clues.awake[0]", "says \"two\"")
    }

    @Test
    fun `stories have to fit their building`() {
        assertOnly(
            problemsAfter("stories.json", "\"room.entry_hall\": [\"A suitcase", "\"room.workshop\": [\"A suitcase"),
            "stories.json", "buildings[0].rooms.room.workshop", "never in a House",
        )
        assertOnly(
            problemsAfter("stories.json", "The Okafors packed", "In the office, the Okafors packed"),
            "stories.json", "buildings[0].opening", "says \"Office\"",
        )
        assertOnly(
            problemsAfter("stories.json", "\"room.workshop\": [\n      \"The bench", "\"room.shed\": [\n      \"The bench")
                .filter { it.field != "rooms" },
            "stories.json", "rooms.room.shed", "no room",
        )
    }

    /** Breaks each number in turn, so a number added without a range check fails here. */
    @Test
    fun `every number has a range`() {
        var checked = 0
        for (file in files.keys) {
            val root = Json.parseToJsonElement(files.getValue(file))
            for (path in numberPaths(root)) {
                val field = path.joinToString("") { if (it is Int) "[$it]" else ".$it" }.removePrefix(".")
                for (bad in listOf(-1, 1_000_000)) {
                    val problems = problemsIn(mapOf(file to root.with(path, bad).toString()))
                    assertTrue(
                        problems.any { it.file == file && it.field == field && "$bad is out of range" in it.message },
                        "$file $field = $bad gave $problems",
                    )
                }
                checked++
            }
        }
        assertTrue(checked > 100, "Only found $checked numbers")
    }

    /** Done when, W-86. */
    @Test
    fun `Harrow Falls has five neighborhoods, a road between any two, and something different to find in each`() {
        val town = loadContent().town
        assertEquals(listOf("Willow Bend", "Copper Square", "Mercy Hill", "Ironside", "Orchard Hollow"), town.neighborhoods.map { it.name })
        assertEquals(25, town.places.size)
        // The hospital and the last house are worse than what is around them.
        assertEquals(listOf("Mercy Hospital", "The last house"), town.places.filter { it.danger != null }.map { it.name })
        assertOnly(problemsAfter("town.json", "item.machete", "item.hot_plate"), "town.json", "neighborhoods[4].find", "is in another neighborhood too")
        assertOnly(problemsAfter("town.json", "\"from\": \"neighborhood.mercy_hill\", \"to\": \"neighborhood.ironside\"", "\"from\": \"neighborhood.ironside\", \"to\": \"neighborhood.ironside\""), "town.json", "roads", "has 0 roads between neighborhood.mercy_hill and neighborhood.ironside")
        assertOnly(problemsAfter("town.json", "\"number\": 2,", "\"number\": 1,"), "town.json", "places[1].number", "duplicate number 1")
        assertOnly(problemsAfter("town.json", "building.school", "building.college"), "town.json", "places[13].building", "no building has the id")
    }

    @Test
    fun `what only one kind of building has must be in a room that is always there`() {
        val problems = problemsAfter("buildings.json", "\"room\": \"room.workshop\", \"moreDamage\"", "\"room\": \"room.gym\", \"moreDamage\"")
        assertTrue(problems.any { it.field.endsWith("feature.room") && "is not in every" in it.message }, "$problems")
    }

    @Test
    fun `a group that is drawn leaves less noise behind than it takes to draw one`() = assertOnly(
        problemsAfter("rules.json", "\"dropsTo\": 35", "\"dropsTo\": 100"),
        "rules.json", "noise.draws.dropsTo", "100 is out of range, expected 0 to 99",
    )

    @Test
    fun `mistakes in the JSON itself are named`() {
        assertOnly(problemsAfter("rules.json", "\"max\": 100,\n    \"falls\"", "\"falls\""), "rules.json", "noise", "'max'")
        assertOnly(problemsAfter("rules.json", "\"max\": 100,\n    \"falls\"", "\"max\": \"loud\", \"falls\""), "rules.json", "noise.max", "numeric literal")
        assertOnly(problemsAfter("rules.json", "\"max\": 100,\n    \"falls\"", "\"most\": 100, \"falls\""), "rules.json", "noise", "'most'")
        assertOnly(problemsAfter("items.json", "\"food\"", "\"fodo\""), "items.json", "[0].tags[0]", "fodo")
    }

    @Test
    fun `other bad presets are named`() {
        assertOnly(problemsAfter("items.json", "\"Crackers\"", "\" \""), "items.json", "[2].name", "blank")
        assertOnly(problemsAfter("items.json", "[\"food\"]", "[]"), "items.json", "[0].tags", "at least one tag")
        assertOnly(
            problemsAfter("rooms.json", "item.baseball_bat", "item.office_key"),
            "rooms.json", "[0].loot[0].item", "never random loot",
        )
        assertOnly(
            problemsAfter("items.json", "\"item.office_key\"", "\"Office Key\"").filter { it.file == "items.json" },
            "items.json", "[27].id", "not a valid id",
        )
    }

    @Test
    fun `a recipe cannot name something missing`() {
        assertOnly(problemsAfter("recipes.json", "item.boards", "item.planks"), "recipes.json", "[0].uses[0].item", "no item has the id \"item.planks\"")
        assertOnly(problemsAfter("recipes.json", "item.crowbar", "item.saw"), "recipes.json", "[0].tools[1]", "no tool has the id \"item.saw\"")
        assertOnly(problemsAfter("recipes.json", "barricade", "trap"), "recipes.json", "[0].makes", "trap")
    }

    @Test
    fun `guns and ammo must match`() {
        val pistol = "\"tags\": [\"gun\"], \"heavy\": false, \"ammo\": \"item.pistol_rounds\""
        fun withPistol(new: String) = problemsAfter("items.json", pistol, new)
        assertOnly(withPistol("\"tags\": [\"gun\"], \"heavy\": false"), "items.json", "[17].ammo", "is missing")
        assertOnly(withPistol(pistol.replace("gun", "melee")), "items.json", "[17].ammo", "only for guns")
        assertOnly(withPistol(pistol.replace("pistol_rounds", "rope")), "items.json", "[17].ammo", "no ammo has the id \"item.rope\"")
    }

    @Test
    fun `weapons need an attack and clothing needs a stat`() {
        fun withKnife(tag: String) = problemsAfter("items.json", "\"name\": \"Kitchen knife\", \"tags\": [\"melee\"]", "\"name\": \"Kitchen knife\", \"tags\": [\"$tag\"]")
        assertOnly(withKnife("tool").filter { it.file == "items.json" && it.field.endsWith("attack") }, "items.json", "[12].attack", "only for weapons")
        assertOnly(problemsAfter("items.json", "[\"tool\"]", "[\"melee\"]").filter { it.field.endsWith("attack") }, "items.json", "[21].attack", "is missing")
        assertOnly(problemsAfter("items.json", "[\"clothing\"]", "[\"tool\"]"), "items.json", "[31].wear", "only for clothing")
        assertOnly(problemsAfter("items.json", "[\"tool\"]", "[\"clothing\"]"), "items.json", "[21].wear", "is missing")
        assertOnly(problemsAfter("items.json", "\"strength\": 1", "\"strength\": 0"), "items.json", "[31].wear", "raises nothing")
        assertOnly(problemsAfter("items.json", "\"blocks\": 2", "\"blocks\": 0"), "items.json", "[34].armor.blocks", "out of range")
        assertOnly(problemsAfter("recipes.json", "\"item\": \"item.board_armor\"", "\"item\": \"item.boardarmor\""), "recipes.json", "[2].makes.item", "no item has the id")
    }

    @Test
    fun `every weapon needs a move, and a move has to do something`() {
        assertOnly(problemsAfter("items.json", ", \"move\": \"move.throw_knife\"", ""), "items.json", "[12].move", "is missing")
        assertOnly(problemsAfter("items.json", "\"move\": \"move.throw_knife\"", "\"move\": \"move.none\""), "moves.json", "", "no move has the id")
        assertOnly(problemsAfter("moves.json", "\"hits\": 2, \"energy\": 1, \"trips\": true", "\"hits\": 0, \"energy\": 1"), "moves.json", "[4].hits", "does nothing else")
        assertOnly(problemsAfter("moves.json", "\"line\": \"Goes through armor.\"", "\"line\": \"\""), "moves.json", "[3].line", "blank")
        assertOnly(problemsAfter("items.json", "\"noise\": 8, \"drawsTurns\": 5", "\"noise\": 8, \"chance\": 5, \"drawsTurns\": 5"), "items.json", "[48].throws.chance", "only for what hits")
    }

    /** The engine takes the first weapon found in hand without asking. */
    @Test
    fun `no weapon is worse than bare hands`() {
        val content = loadContent()
        val fists = content.rules.fight.strikeUnarmed
        for (item in content.items.values.filter { ItemTag.MELEE in it.tags }) {
            val attack = checkNotNull(item.attack)
            assertTrue(attack.chance >= fists.chance && attack.hits > fists.hits, item.name)
        }
    }

    @Test
    fun `a room has only furniture that exists, and each piece is solid only where it stands`() {
        assertOnly(problemsAfter("rooms.json", "[\"furniture.drawers\"], [\"furniture.bench\"]", "[\"furniture.drawer\"], [\"furniture.bench\"]"), "rooms.json", "[0].furniture[0][0]", "no furniture has the id")
        assertOnly(problemsAfter("furniture.json", "\"x\": 13, \"y\": 0, \"width\": 9", "\"x\": 14, \"y\": 0, \"width\": 9"), "furniture.json", "[54].solid[1].width", "out of range")
    }

    @Test
    fun `using an item must do something`() = assertOnly(
        problemsAfter("items.json", "\"energy\": 3", "\"energy\": 0"),
        "items.json", "[0].use", "gives back nothing",
    )

    @Test
    fun `every key opens a kind of room`() {
        val content = loadContent()
        val keys = content.items.values.filter { ItemTag.KEY in it.tags }.map { it.id }
        assertEquals(keys.toSet(), content.rooms.values.mapNotNull { it.key }.toSet())
    }

    @Test
    fun `an entry has something useful and a weapon close by`() {
        fun onlyBuildings(problems: List<ContentProblem>) = problems.filter { it.file == "buildings.json" }
        assertOnly(
            onlyBuildings(problemsAfter("rooms.json", "\"finds\": { \"min\": 1, \"max\": 1 }", "\"finds\": { \"min\": 0, \"max\": 1 }")),
            "buildings.json", "[0].entry", "can be empty",
        )
        assertOnly(
            onlyBuildings(problemsAfter("rooms.json", "item.running_shoes", "item.rope")),
            "buildings.json", "[0].entry", "\"item.rope\" does nothing yet",
        )
        assertOnly(
            problemsAfter("buildings.json", "item.kitchen_knife", "item.pistol"),
            "buildings.json", "[0].earlyWeapon[0].item", "no melee weapon has the id \"item.pistol\"",
        )
    }

    @Test
    fun `sleep always helps`() = assertOnly(
        problemsAfter("rules.json", "\"health\": 5, \"energy\": 2 }", "\"health\": 0, \"energy\": 2 }"),
        "rules.json", "home.sleep.health", "0 is out of range, expected 1 to 10",
    )

    @Test
    fun `what is said about the home has to be true`() {
        assertOnly(problemsAfter("rules.json", "\"afterLoudRaid\": 15", "\"afterLoudRaid\": 25"), "rules.json", "home.noise.visits", "too low for somebody who is quiet")
        assertOnly(problemsAfter("rules.json", "\"sittings\": 2, \"sleep\": 2", "\"sittings\": 2"), "rules.json", "home.books[1].sleep", "teaches nothing")
    }

    @Test
    fun `a job that can't work is named`() {
        assertOnly(problemsAfter("jobs.json", "\"id\": \"job.pump\"", "\"id\": \"job.tend\""), "jobs.json", "[5].id", "duplicate id")
        assertOnly(problemsAfter("jobs.json", "\"with\": \"item.hand_drill\"", "\"with\": \"item.hammer\""), "jobs.json", "[13].easier.with", "nothing with the tag home")
        assertOnly(problemsAfter("jobs.json", "\"item\": \"item.scrap\"", "\"item\": \"item.screws\""), "jobs.json", "[7].uses[0].item", "no item has the id")
        assertOnly(problemsAfter("jobs.json", "\"id\": \"job.nap\",", "\"id\": \"job.nap\", \"skill\": \"skill.sleepy\","), "jobs.json", "[0].skill", "no skill has the id")
        assertOnly(problemsAfter("jobs.json", "\"type\": \"rest\"", "\"type\": \"dance\""), "jobs.json", "[0].result", "dance")
        assertEquals(listOf("[1].result.book", ""), problemsAfter("jobs.json", "\"book\": \"book.carpentry\"", "\"book\": \"book.cooking\"").map { it.field })
    }

    @Test
    fun `food never heals`() = assertOnly(
        problemsAfter("items.json", "\"health\": 0, \"energy\": 3", "\"health\": 1, \"energy\": 3"),
        "items.json", "[0].use", "food and drink give energy only",
    )

    @Test
    fun `bad buildings are named`() {
        assertOnly(
            problemsAfter("rooms.json", "item.office_key", "item.crackers"),
            "rooms.json", "[5].key", "no key has the id \"item.crackers\"",
        )
        assertOnly(
            problemsAfter("buildings.json", "\"entry\": \"room.entry_hall\"", "\"entry\": \"room.hall\""),
            "buildings.json", "[0].entry", "no room has the id \"room.hall\"",
        )
        assertOnly(
            problemsAfter("buildings.json", "\"min\": 5, \"max\": 7", "\"min\": 4, \"max\": 7"),
            "buildings.json", "[0].rooms.min", "need 5",
        )
        assertOnly(
            problemsIn(
                mapOf(
                    "buildings.json" to files.getValue("buildings.json")
                        .replaceFirst(Regex("""\{ "room": "room.bedroom".*\s+.*\s+\{ "room": "room.storeroom".*"""), ""),
                ),
            ),
            "buildings.json", "[0].sometimes", "has 1 rooms, but rooms.max leaves 2 to fill",
        )
        assertOnly(
            problemsAfter("buildings.json", "\"min\": 5, \"max\": 7", "\"min\": 5, \"max\": 8"),
            "buildings.json", "[0].rooms.max", "56 squares, but this many rooms needs 64",
        )
    }

    @Test
    fun `bad layouts are named`() {
        fun afterHouse(old: String, new: String) = problemsAfter("buildings.json", old, new)
        val kitchen = "{ \"room\": \"room.kitchen\", \"opensOff\""
        assertOnly(afterHouse(kitchen, kitchen.replace("kitchen", "scullery")).filter { "layout[" in it.field },
            "buildings.json", "[0].layout[2].room", "no room has the id \"room.scullery\"")
        assertOnly(afterHouse(kitchen, kitchen.replace("kitchen", "living_room")).filter { "layout[" in it.field },
            "buildings.json", "[0].layout[2].room", "duplicate id \"room.living_room\"")
        assertOnly(afterHouse(kitchen, kitchen.replace("kitchen", "workshop")),
            "buildings.json", "[0].layout", "has no rule for \"room.kitchen\"")
        assertOnly(afterHouse("\"opensOff\": [\"room.kitchen\"]", "\"opensOff\": [\"room.scullery\", \"room.kitchen\"]"),
            "buildings.json", "[0].layout[6].opensOff[0]", "no room has the id \"room.scullery\"")
        // Not every house has an office.
        assertOnly(afterHouse("\"opensOff\": [\"room.kitchen\"]", "\"opensOff\": [\"room.office\"]"),
            "buildings.json", "[0].layout", "\"room.storeroom\" does not open off a room that every House has")
        assertOnly(afterHouse("\"opensOff\": []", "\"opensOff\": [\"room.kitchen\"]"),
            "buildings.json", "[0].layout[0].opensOff", "must be empty for the entry")
        val noBackDoors = files.getValue("buildings.json").replace(", \"backDoor\": true", "")
        assertEquals(
            // The bank and the barn have one way in.
            (0..<14).filter { it != 9 && it != 13 }.map { "[$it].chances.backDoorPercent" },
            problemsIn(mapOf("buildings.json" to noBackDoors)).map { it.field },
        )
    }

    @Test
    fun `the dead need a room to start in`() {
        val noThreats = files.getValue("rooms.json").replace(Regex(""""threatWeights": \{[^}]*}"""), NO_THREATS)
        val problems = problemsIn(mapOf("rooms.json" to noThreats))
        assertEquals(List(14) { "buildings.json" to "[$it].threats.max" }, problems.map { it.file to it.field })

        // An empty building needs nowhere for them.
        val empty = files.getValue("buildings.json").replace(Regex(""""threats": \{[^}]*}"""), """"threats": { "min": 0, "max": 0 }""")
        loadContent { (files + mapOf("rooms.json" to noThreats, "buildings.json" to empty)).getValue(it) }
    }

    @Test
    fun `mistakes in several files are reported together`() {
        val problems = problemsIn(
            mapOf(
                "rules.json" to files.getValue("rules.json").replace("\"slots\": 12", "\"slots\": 0"),
                "items.json" to files.getValue("items.json").replace("item.rope", "item.string"),
            ),
        )
        assertEquals(setOf("rules.json", "rooms.json", "recipes.json"), problems.map { it.file }.toSet())
        assertEquals("rules.json: pack.slots: 0 is out of range, expected 1 to 100", problems.first().toString())
    }

    @Test
    fun `everything there is to find does something`() {
        val content = loadContent()
        val found = (content.rooms.values.flatMap { room -> room.loot.map { it.item } } + content.buildings.values.flatMap { type -> type.prize.holds.map { it.item } }).toSet()
        assertEquals(emptyList(), found.filter { !content.worksInARaid(it) && content.items.getValue(it).scrap == null })
    }

    @Test
    fun `presets are found by id`() {
        val antibiotics = loadContent().items.getValue(ItemTypeId("item.antibiotics"))
        assertEquals(setOf(ItemTag.MEDICINE), antibiotics.tags)
    }

    private fun numberPaths(element: JsonElement, path: List<Any> = emptyList()): List<List<Any>> = when (element) {
        is JsonObject -> element.flatMap { (key, value) -> numberPaths(value, path + key) }
        is JsonArray -> element.flatMapIndexed { index, value -> numberPaths(value, path + index) }
        is JsonPrimitive -> if (!element.isString && element.intOrNull != null) listOf(path) else emptyList()
    }

    private fun JsonElement.with(path: List<Any>, value: Int): JsonElement {
        val step = path.firstOrNull() ?: return JsonPrimitive(value)
        return when (this) {
            is JsonObject -> JsonObject(mapValues { (k, v) -> if (k == step) v.with(path.drop(1), value) else v })
            is JsonArray -> JsonArray(mapIndexed { i, v -> if (i == step) v.with(path.drop(1), value) else v })
            is JsonPrimitive -> error("No $step in $this")
        }
    }

    private companion object {
        const val NO_THREATS = """"threatWeights": { "shambler": 0, "sleeper": 0 }"""
    }
}
