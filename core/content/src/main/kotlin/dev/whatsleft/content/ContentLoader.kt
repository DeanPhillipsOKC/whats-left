package dev.whatsleft.content

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** One mistake in a content file. [field] is a path such as `[2].loot[0].item`, empty for the whole file. */
data class ContentProblem(val file: String, val field: String, val message: String) {
    override fun toString() = if (field.isEmpty()) "$file: $message" else "$file: $field: $message"
}

class ContentException(val problems: List<ContentProblem>) :
    Exception(problems.joinToString("\n", prefix = "The game content has mistakes:\n"))

internal const val RULES_FILE = "rules.json"
internal const val ROOMS_FILE = "rooms.json"
internal const val ITEMS_FILE = "items.json"
internal const val BUILDINGS_FILE = "buildings.json"
internal const val RECIPES_FILE = "recipes.json"
internal const val SKILLS_FILE = "skills.json"
internal const val JOBS_FILE = "jobs.json"
internal const val FURNITURE_FILE = "furniture.json"
internal const val MOVES_FILE = "moves.json"
internal const val BACKGROUNDS_FILE = "backgrounds.json"
internal const val STORIES_FILE = "stories.json"
internal const val TOWN_FILE = "town.json"

/** Loads the content shipped with the game. Throws [ContentException] listing every mistake found. */
fun loadContent(): GameContent = loadContent(::readShipped)

/** Loads content from the text that [read] returns for each file name. */
fun loadContent(read: (file: String) -> String): GameContent {
    val problems = mutableListOf<ContentProblem>()
    val rules = parse<Rules>(RULES_FILE, read, problems)
    val rooms = parse<List<RoomType>>(ROOMS_FILE, read, problems)
    val items = parse<List<ItemType>>(ITEMS_FILE, read, problems)
    val buildings = parse<List<BuildingType>>(BUILDINGS_FILE, read, problems)
    val recipes = parse<List<Recipe>>(RECIPES_FILE, read, problems)
    val skills = parse<List<Skill>>(SKILLS_FILE, read, problems)
    val jobs = parse<List<Job>>(JOBS_FILE, read, problems)
    val furniture = parse<List<FurnitureType>>(FURNITURE_FILE, read, problems)
    val moves = parse<List<Move>>(MOVES_FILE, read, problems)
    val backgrounds = parse<List<Background>>(BACKGROUNDS_FILE, read, problems)
    val stories = parse<Stories>(STORIES_FILE, read, problems)
    val town = parse<Town>(TOWN_FILE, read, problems)

    if (rules != null) problems += validateRules(rules, items, recipes)
    if (items != null) problems += validateItems(items)
    if (moves != null) problems += validateMoves(moves, items)
    // Without the item list, every reference to an item would look broken.
    if (rooms != null && items != null) problems += validateRooms(rooms, items)
    if (furniture != null) problems += validateFurniture(furniture, rooms.orEmpty())
    if (recipes != null && items != null) problems += validateRecipes(recipes, items)
    if (skills != null) problems += validateSkills(skills, rules)
    if (backgrounds != null && items != null && moves != null && rules != null) problems += validateBackgrounds(backgrounds, items, moves, rules)
    if (jobs != null && items != null && rules != null) problems += validateJobs(jobs, items, skills, rules)
    if (buildings != null && rooms != null && items != null) problems += validateBuildings(buildings, rooms, items)
    if (town != null && buildings != null && items != null) problems += validateTown(town, buildings, items)
    // The texts are checked against everything else, so a mistake there would show up here again.
    if (stories != null && buildings != null && rooms != null && items != null && problems.isEmpty()) {
        problems += validateStories(stories, buildings, rooms, items)
    }

    if (rules == null || rooms == null || items == null || buildings == null || recipes == null || stories == null || skills == null || jobs == null || furniture == null || moves == null || backgrounds == null || town == null) {
        throw ContentException(problems)
    }
    if (problems.isNotEmpty()) throw ContentException(problems)
    return GameContent(
        rules,
        rooms.associateBy { it.id },
        items.associateBy { it.id },
        buildings.associateBy { it.id },
        recipes.associateBy { it.id },
        stories,
        skills.associateBy { it.id },
        jobs.associateBy { it.id },
        furniture.associateBy { it.id },
        moves.associateBy { it.id },
        backgrounds.associateBy { it.id },
        town,
    )
}

private inline fun <reified T> parse(
    file: String,
    read: (String) -> String,
    problems: MutableList<ContentProblem>,
): T? = try {
    Json.decodeFromString<T>(read(file))
} catch (e: SerializationException) {
    problems += parseProblem(file, e)
    null
}

/** The JSON library puts the field's path in its message, as `at path: $.noise.max`. */
private val pathInMessage = Regex("""path:? \$\.?([^\s,]*)""")

private fun parseProblem(file: String, error: SerializationException): ContentProblem {
    val message = error.message.orEmpty()
    val field = pathInMessage.find(message)?.groupValues?.get(1).orEmpty()
    return ContentProblem(file, field, message.lineSequence().first())
}

private fun readShipped(file: String): String {
    val stream = checkNotNull(GameContent::class.java.getResourceAsStream("/content/$file")) {
        "content/$file is missing from the app"
    }
    return stream.use { it.readBytes().decodeToString() }
}
