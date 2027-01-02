package dev.whatsleft.content

import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Plight
import dev.whatsleft.model.RoomTypeId
import dev.whatsleft.model.Stats

/** Collects the problems in one file. [at] moves into a field for the length of its block. */
private class Checker(private val file: String) {
    val problems = mutableListOf<ContentProblem>()
    private var path = ""

    fun at(field: String, block: () -> Unit) {
        val outer = path
        path = join(field)
        block()
        path = outer
    }

    fun <T> each(list: List<T>, block: (T) -> Unit) =
        list.forEachIndexed { index, value -> at("[$index]") { block(value) } }

    fun problem(field: String, message: String) {
        problems += ContentProblem(file, join(field), message)
    }

    fun range(field: String, value: Int, allowed: IntRange) {
        if (value !in allowed) {
            problem(field, "$value is out of range, expected ${allowed.first} to ${allowed.last}")
        }
    }

    /** Checks both ends. The upper end has to be at least the lower one. */
    fun span(field: String, span: Span, allowed: IntRange) = at(field) {
        range("min", span.min, allowed)
        range("max", span.max, span.min.coerceIn(allowed)..allowed.last)
    }

    fun attack(field: String, attack: AttackRules) = at(field) {
        range("noise", attack.noise, 0..100)
        range("chance", attack.chance, 1..100)
        range("hits", attack.hits, 1..100)
        range("energy", attack.energy, 0..100)
    }

    fun stats(field: String, stats: Stats) = at(field) {
        range("strength", stats.strength, 0..10)
        range("aim", stats.aim, 0..10)
        range("stealth", stats.stealth, 0..10)
    }

    /** Checks an id's form, and that no earlier entry in the file has it. */
    fun id(id: String, prefix: String, seen: MutableSet<String>) {
        if (!Regex("""$prefix\.[a-z0-9_]+""").matches(id)) {
            problem("id", "\"$id\" is not a valid id, expected $prefix. and then a-z, 0-9 or _")
        }
        if (!seen.add(id)) problem("id", "duplicate id \"$id\"")
    }

    fun name(name: String) {
        if (name.isBlank()) problem("name", "is blank")
    }

    private fun join(field: String) = if (path.isEmpty() || field.startsWith("[")) path + field else "$path.$field"
}

/** Everybody has to be able to get everywhere, and to tell the places apart. */
internal fun validateTown(town: Town, buildings: List<BuildingType>, items: List<ItemType>): List<ContentProblem> = Checker(TOWN_FILE).apply {
    val parts = town.neighborhoods.map { it.id }
    name(town.name)
    range("near", town.near, 0..4)
    if (town.home !in parts) problem("home", "no neighborhood has the id \"${town.home.value}\"")
    if (town.places.none { it.id == town.light }) problem("light", "no place has the id \"${town.light}\"")
    if (town.danger.size != MOST_DANGER) problem("danger", "has ${town.danger.size} levels, expected $MOST_DANGER")
    at("danger") {
        each(town.danger) {
            range("deadPercent", it.deadPercent, 10..300)
            range("awakePercent", it.awakePercent, 0..100)
            range("moreFinds", it.moreFinds, 0..5)
        }
    }
    val seen = mutableSetOf<String>()
    val found = mutableSetOf<String>()
    at("neighborhoods") {
        each(town.neighborhoods) { part ->
            id(part.id.value, "neighborhood", seen)
            name(part.name)
            range("danger", part.danger, 1..MOST_DANGER)
            if (items.none { it.id == part.find }) problem("find", "no item has the id \"${part.find.value}\"")
            if (!found.add(part.find.value)) problem("find", "\"${part.find.value}\" is in another neighborhood too")
            if (town.places.none { it.neighborhood == part.id && it.building != null }) problem("", "has no place to go to")
        }
    }
    at("roads") { each(town.roads) { range("hours", it.hours, 1..8) } }
    for ((index, one) in parts.withIndex()) for (other in parts.drop(index + 1)) {
        val roads = town.roads.count { setOf(it.from, it.to) == setOf(one, other) }
        if (roads != 1) problem("roads", "has $roads roads between ${one.value} and ${other.value}, expected 1")
    }
    val numbers = mutableSetOf<Int>()
    at("places") {
        each(town.places) { place ->
            id(place.id, "place", seen)
            name(place.name)
            range("number", place.number.value, 1..999)
            if (!numbers.add(place.number.value)) problem("number", "duplicate number ${place.number.value}")
            if (place.building != null && buildings.none { it.id == place.building }) problem("building", "no building has the id \"${place.building.value}\"")
            if (place.neighborhood !in parts) problem("neighborhood", "no neighborhood has the id \"${place.neighborhood.value}\"")
            place.danger?.let { range("danger", it, 1..MOST_DANGER) }
        }
    }
}.problems

private const val MOST_DANGER = 3

internal fun validateItems(items: List<ItemType>): List<ContentProblem> = Checker(ITEMS_FILE).apply {
    val seen = mutableSetOf<String>()
    each(items) { item ->
        id(item.id.value, "item", seen)
        name(item.name)
        if (item.tags.isEmpty()) problem("tags", "needs at least one tag")
        val isGun = ItemTag.GUN in item.tags
        if (item.ammo == null) {
            if (isGun) problem("ammo", "is missing, and a gun needs it")
        } else if (!isGun) {
            problem("ammo", "is only for guns")
        } else if (items.none { it.id == item.ammo && ItemTag.AMMO in it.tags }) {
            problem("ammo", "no ammo has the id \"${item.ammo.value}\"")
        }
        val isWeapon = isGun || ItemTag.MELEE in item.tags
        if (item.attack != null) {
            attack("attack", item.attack)
            if (!isWeapon) problem("attack", "is only for weapons")
        } else if (isWeapon) {
            problem("attack", "is missing, and a weapon needs it")
        }
        if (item.move == null && isWeapon) problem("move", "is missing, and a weapon needs it")
        if (item.move != null && !isWeapon) problem("move", "is only for weapons")
        item.throws?.let { throws ->
            at("throws") {
                range("noise", throws.noise, 0..100)
                range("drawsTurns", throws.drawsTurns, 0..20)
                range("drawsSteps", throws.drawsSteps, 0..100)
                if (throws.draws) {
                    if (throws.chance > 0 || throws.hits > 0) problem("chance", "is only for what hits somebody")
                } else {
                    range("chance", throws.chance, 1..100)
                    range("hits", throws.hits, 0..100)
                }
            }
        }
        val isClothing = ItemTag.CLOTHING in item.tags
        if (item.wear != null) {
            stats("wear", item.wear)
            if (!isClothing) problem("wear", "is only for clothing")
            if (item.wear == Stats(0, 0, 0)) problem("wear", "raises nothing")
        } else if (isClothing && item.armor == null) {
            problem("wear", "is missing, and clothing needs it or armor")
        }
        item.armor?.let { armor ->
            at("armor") {
                range("blocks", armor.blocks, 1..100)
            }
            if (!isClothing) problem("armor", "is only for clothing")
        }
        range("perSlot", item.perSlot, 1..100)
        if (item.scrap != null) range("scrap", item.scrap, 1..20)
        if (item.cooks != null) {
            range("cooks", item.cooks, 0..100)
            if (ItemTag.HOME !in item.tags) problem("cooks", "is only for something at home")
        }
        item.use?.let { use ->
            at("use") {
                range("turns", use.turns, 1..20)
                range("noise", use.noise, 0..100)
                range("health", use.health, 0..100)
                range("energy", use.energy, 0..100)
            }
            if (use.health == 0 && use.energy == 0) problem("use", "gives back nothing")
            if (use.health > 0 && (ItemTag.FOOD in item.tags || ItemTag.WATER in item.tags)) problem("use", "food and drink give energy only")
        }
    }
}.problems

internal fun validateMoves(moves: List<Move>, items: List<ItemType>?): List<ContentProblem> = Checker(MOVES_FILE).apply {
    val seen = mutableSetOf<String>()
    each(moves) { move ->
        id(move.id.value, "move", seen)
        name(move.name)
        if (move.line.isBlank()) problem("line", "is blank")
        range("noise", move.noise, 0..100)
        range("chance", move.chance, 1..100)
        range("hits", move.hits, 0..100)
        range("energy", move.energy, 0..100)
        move.others?.let { range("others", it, 0..100) }
        range("pushes", move.pushes, 0..40)
        range("rounds", move.rounds, 1..10)
        if (move.also == Also.AROUND) range("around", move.around, 1..40) else if (move.around != 0) problem("around", "is only for a move that hits everybody around")
        if (move.hits == 0 && !move.trips && move.pushes == 0) problem("hits", "is 0, and it does nothing else")
        if (move.flies && move.reach != Reach.SIGHT) problem("flies", "is only for what hits from far away")
        if (items == null) return@each
        val with = items.filter { it.move == move.id }
        if (with.size > 1) problem("id", "is the move of more than one weapon")
        if (move.rounds != 1 && with.any { it.ammo == null }) problem("rounds", "is only for guns")
    }
    for (item in items.orEmpty()) if (item.move != null && moves.none { it.id == item.move }) problem("", "no move has the id \"${item.move.value}\", which \"${item.id.value}\" needs")
}.problems

internal fun validateRooms(rooms: List<RoomType>, items: List<ItemType>): List<ContentProblem> =
    Checker(ROOMS_FILE).apply {
        val itemsById = items.associateBy { it.id }
        val seenRooms = mutableSetOf<String>()
        each(rooms) { room ->
            id(room.id.value, "room", seenRooms)
            name(room.name)
            at("threatWeights") {
                range("shambler", room.threatWeights.shambler, 0..100)
                range("sleeper", room.threatWeights.sleeper, 0..100)
            }
            span("finds", room.finds, 0..MOST_FINDS)
            if (room.key != null && ItemTag.KEY !in itemsById[room.key]?.tags.orEmpty()) {
                problem("key", "no key has the id \"${room.key.value}\"")
            }
            if (room.finds.max > 0 && room.loot.isEmpty()) problem("loot", "is empty, but finds.max is above 0")
            val seenLoot = mutableSetOf<String>()
            at("loot") {
                each(room.loot) { chance ->
                    val item = itemsById[chance.item]
                    if (item == null) {
                        problem("item", "no item has the id \"${chance.item.value}\"")
                    } else if (ItemTag.KEY in item.tags) {
                        problem("item", "\"${chance.item.value}\" is a key, and keys are never random loot")
                    }
                    if (!seenLoot.add(chance.item.value)) problem("item", "duplicate id \"${chance.item.value}\"")
                    range("weight", chance.weight, 1..100)
                }
            }
        }
    }.problems

/** Every thing in a room has to be one of these, and each of these stands somewhere. */
internal fun validateFurniture(furniture: List<FurnitureType>, rooms: List<RoomType>): List<ContentProblem> =
    Checker(FURNITURE_FILE).apply {
        val seen = mutableSetOf<String>()
        val used = rooms.flatMap { it.furniture.flatten() }.toSet()
        each(furniture) { type ->
            id(type.id.value, "furniture", seen)
            name(type.name)
            range("width", type.width, 2..40)
            range("depth", type.depth, 2..40)
            type.rows?.let { rows ->
                at("rows") {
                    range("count", rows.count, 2..10)
                    range("columns", rows.columns, 1..10)
                    range("gap", rows.gap, 3..20)
                }
                if (!type.center) problem("rows", "only stand in the middle of a room")
            }
            if (rooms.isNotEmpty() && type.id !in used) problem("id", "stands in no room")
            at("solid") {
                each(type.solid) { box ->
                    range("x", box.x, 0..<type.width.coerceAtLeast(1))
                    range("y", box.y, 0..<type.depth.coerceAtLeast(1))
                    range("width", box.width, 1..(type.width - box.x).coerceAtLeast(1))
                    range("height", box.height, 1..(type.depth - box.y).coerceAtLeast(1))
                }
            }
        }
    }.problems + Checker(ROOMS_FILE).apply {
        val known = furniture.map { it.id }.toSet()
        each(rooms) { room ->
            if (room.furniture.isEmpty()) problem("furniture", "is empty")
            at("furniture") { each(room.furniture) { choice -> choice.forEachIndexed { index, it -> if (it !in known) problem("[$index]", "no furniture has the id \"${it.value}\"") } } }
        }
    }.problems

/** What the dock has room for on the way in. */
private const val LONGEST_RULE = 80

private const val MOST_FINDS = 10

/** Enough of them that three can be offered for a long time, and each does something. */
internal fun validateSkills(skills: List<Skill>, rules: Rules?): List<ContentProblem> =
    Checker(SKILLS_FILE).apply {
        val seen = mutableSetOf<String>()
        if (rules != null && skills.size < rules.lessonsOffered) problem("", "has fewer than the ${rules.lessonsOffered} to offer")
        each(skills) { skill ->
            id(skill.id.value, "skill", seen)
            name(skill.name)
            range("most", skill.most, 1..10)
            stats("stats", skill.stats)
            range("health", skill.health, 0..100)
            range("energy", skill.energy, 0..100)
            range("packSlots", skill.packSlots, 0..100)
            range("sleep", skill.sleep, 0..100)
            range("slipPast", skill.slipPast, 0..1)
            range("quickerSearch", skill.quickerSearch, 0..20)
            if (skill == Skill(skill.id, skill.name, skill.most)) problem("most", "the skill does nothing")
        }
    }.problems

internal fun validateBackgrounds(backgrounds: List<Background>, items: List<ItemType>, moves: List<Move>, rules: Rules): List<ContentProblem> =
    Checker(BACKGROUNDS_FILE).apply {
        val itemsById = items.associateBy { it.id }
        val seen = mutableSetOf<String>()
        if (backgrounds.isEmpty()) problem("", "is empty")
        each(backgrounds) { background ->
            id(background.id.value, "background", seen)
            name(background.name)
            if (background.starts.isEmpty()) problem("starts", "is empty")
            at("starts") {
                each(background.starts) { part ->
                    if (part.item !in itemsById) problem("item", "unknown item ${part.item.value}")
                    range("count", part.count, 1..100)
                }
            }
            background.inHand?.let { held ->
                if (background.starts.none { it.item == held }) problem("inHand", "${held.value} is not among what they start with")
                if (itemsById[held]?.attack == null) problem("inHand", "${held.value} is no weapon")
            }
            background.knows?.let { known -> if (moves.none { it.id == known }) problem("knows", "unknown move ${known.value}") }
            range("guard", background.guard, 0..rules.fight.guardEnergy)
            range("heals", background.heals, 0..rules.survivor.health)
            range("helpTurns", background.helpTurns, 0..<rules.company.helpTurns)
            range("scrap", background.scrap, 0..20)
            range("meals", background.meals, 0..rules.survivor.energy)
            if (!background.isGoodAtSomething) problem("name", "is good at nothing")
            if (background.lines.isEmpty() || background.lines.any { it.isBlank() }) problem("lines", "is empty, or one of them is blank")
        }
    }.problems

internal fun validateRecipes(recipes: List<Recipe>, items: List<ItemType>): List<ContentProblem> =
    Checker(RECIPES_FILE).apply {
        val itemsById = items.associateBy { it.id }
        val seen = mutableSetOf<String>()
        each(recipes) { recipe ->
            id(recipe.id.value, "recipe", seen)
            name(recipe.name)
            range("turns", recipe.turns, 1..20)
            range("noise", recipe.noise, 0..100)
            if (recipe.uses.isEmpty()) problem("uses", "is empty")
            val used = mutableSetOf<String>()
            at("uses") {
                each(recipe.uses) { part ->
                    if (part.item !in itemsById) problem("item", "no item has the id \"${part.item.value}\"")
                    if (!used.add(part.item.value)) problem("item", "duplicate id \"${part.item.value}\"")
                    range("count", part.count, 1..10)
                }
            }
            at("tools") {
                recipe.tools.forEachIndexed { index, tool ->
                    if (ItemTag.TOOL !in itemsById[tool]?.tags.orEmpty()) problem("[$index]", "no tool has the id \"${tool.value}\"")
                    if (tool.value in used) problem("[$index]", "\"${tool.value}\" is used up, so it cannot be the tool too")
                }
            }
            // They go up in halves.
            if (recipe.makes is Product.Barricade && recipe.turns != 2) problem("turns", "is ${recipe.turns}, expected 2, one for each half")
            at("makes") {
                when (val made = recipe.makes) {
                    is Product.Barricade -> range("holdsBlows", made.holdsBlows, 2..100)
                    is Product.Lure -> {
                        range("goesOffAfterTurns", made.goesOffAfterTurns, 1..20)
                        range("lastsTurns", made.lastsTurns, 1..100)
                        range("noise", made.noise, 0..100)
                    }
                    is Product.Item -> {
                        val type = items.find { it.id == made.item }
                        if (type == null) {
                            problem("item", "no item has the id \"${made.item.value}\"")
                        } else if (type.heavy && recipe.uses.none { part -> items.any { it.id == part.item && it.heavy } }) {
                            problem("item", "is heavy, so one of its parts has to be too")
                        }
                    }
                }
            }
        }
    }.problems

internal fun validateJobs(jobs: List<Job>, items: List<ItemType>, skills: List<Skill>?, rules: Rules): List<ContentProblem> =
    Checker(JOBS_FILE).apply {
        val itemsById = items.associateBy { it.id }
        fun item(field: String, id: ItemTypeId, tag: ItemTag? = null) {
            val found = itemsById[id]
            if (found == null || tag != null && tag !in found.tags) problem(field, "${if (tag == null) "no item" else "nothing with the tag ${tag.name.lowercase()}"} has the id \"${id.value}\"")
        }
        fun work(hours: Int, noise: Int, least: Int = 1) {
            range("hours", hours, least..rules.day.light)
            range("noise", noise, 0..rules.home.noise.max)
        }
        val seen = mutableSetOf<String>()
        each(jobs) { job ->
            id(job.id.value, "job", seen)
            name(job.name)
            work(job.hours, job.noise, least = 0)
            at("uses") {
                each(job.uses) { part ->
                    item("item", part.item)
                    range("count", part.count, 1..20)
                }
            }
            job.at?.let { item("at", it, ItemTag.HOME) }
            if (skills != null && job.skill != null && skills.none { it.id == job.skill }) problem("skill", "no skill has the id \"${job.skill.value}\"")
            job.easier?.let { easier ->
                at("easier") {
                    item("with", easier.with, ItemTag.HOME)
                    name(easier.name)
                    work(easier.hours, easier.noise)
                }
            }
            at("result") {
                when (val result = job.result) {
                    is Outcome.Rest -> range("health", result.health, 1..100)
                    is Outcome.Study -> if (rules.home.books.none { it.id == result.book }) problem("book", "no book has the id \"${result.book.value}\"")
                    is Outcome.Grow -> range("steps", result.steps, 1..rules.home.garden.ready)
                    is Outcome.Harvest -> {
                        item("item", result.item, ItemTag.FOOD)
                        range("count", result.count, 1..20)
                    }
                    is Outcome.Meal -> {
                        range("health", result.health, 0..100)
                        range("energy", result.energy, 1..100)
                    }
                    is Outcome.Build -> item("thing", result.thing, ItemTag.HOME)
                    is Outcome.Make -> {
                        item("item", result.item)
                        range("count", result.count, 1..20)
                    }
                    is Outcome.Strengthen -> range("boards", result.boards, 1..rules.home.fence.most)
                    is Outcome.Improve, is Outcome.BreakUp -> Unit
                }
            }
        }
        // Without one of these, something at home could not be used at all.
        for (book in rules.home.books) if (jobs.none { (it.result as? Outcome.Study)?.book == book.id }) problem("", "nobody can read \"${book.id.value}\"")
        if (jobs.none { it.result is Outcome.Harvest }) problem("", "nobody can harvest the garden")
    }.problems

internal fun validateBuildings(
    buildings: List<BuildingType>,
    rooms: List<RoomType>,
    items: List<ItemType>,
): List<ContentProblem> =
    Checker(BUILDINGS_FILE).apply {
        // After each building there are two others to choose from.
        if (buildings.size < 3) problem("", "there are ${buildings.size} types, expected 3 or more")
        val roomIds = rooms.map { it.id }.toSet()
        val threatRooms = rooms.filter { it.threatWeights.shambler + it.threatWeights.sleeper > 0 }.map { it.id }.toSet()
        val seen = mutableSetOf<String>()
        fun room(field: String, id: RoomTypeId) {
            if (id !in roomIds) problem(field, "no room has the id \"${id.value}\"")
        }
        each(buildings) { building ->
            id(building.id.value, "building", seen)
            name(building.name)
            range("smallestSide", building.smallestSide, 1..5)
            span("width", building.width, FOOTPRINT)
            span("height", building.height, FOOTPRINT)
            span("rooms", building.rooms, 1..MOST_ROOMS)
            span("threats", building.threats, 0..MOST_THREATS)
            // Only these rooms are in every building of this type.
            if (building.threats.max > 0 && building.always.none { it in threatRooms }) {
                problem("threats.max", "is above 0, but no room in always lets the dead start there")
            }

            val fixed = 1 + building.always.size
            if (building.rooms.min in 1..<fixed) {
                problem("rooms.min", "${building.rooms.min} rooms cannot hold the entry and always, which need $fixed")
            }
            val toFill = building.rooms.max - fixed
            if (building.rooms.max <= MOST_ROOMS && building.sometimes.size < toFill) {
                problem("sometimes", "has ${building.sometimes.size} rooms, but rooms.max leaves $toFill to fill")
            }
            // A room can be split while one side fits two of the smallest. When none can, each covers at most
            // this square, so a footprint larger than all of them together always has a room left to split.
            val unsplittable = 2 * building.smallestSide.coerceIn(1, 5) - 1
            val smallest = building.width.min.coerceIn(FOOTPRINT) * building.height.min.coerceIn(FOOTPRINT)
            val needed = unsplittable * unsplittable * (building.rooms.max.coerceIn(1, MOST_ROOMS) - 1) + 1
            if (smallest < needed) {
                problem("rooms.max", "the smallest footprint has $smallest squares, but this many rooms needs $needed")
            }

            room("entry", building.entry)
            rooms.firstOrNull { it.id == building.entry }?.let { entry ->
                val useless = entry.loot.filter { chance -> items.any { it.id == chance.item && !it.worksOnItsOwn } }
                if (entry.finds.min < 1) problem("entry", "\"${entry.id.value}\" can be empty, and an entry never is")
                for (chance in useless) problem("entry", "\"${chance.item.value}\" does nothing yet, so it is not for an entry")
            }
            at("earlyWeapon") {
                each(building.earlyWeapon) { chance ->
                    if (items.none { it.id == chance.item && ItemTag.MELEE in it.tags }) {
                        problem("item", "no melee weapon has the id \"${chance.item.value}\"")
                    }
                    range("weight", chance.weight, 1..100)
                }
            }
            if (building.earlyWeapon.isEmpty()) problem("earlyWeapon", "is empty")
            at("prize") {
                val prize = building.prize
                name(prize.name)
                prize.rooms.forEachIndexed { index, id -> room("rooms[$index]", id) }
                val loft = (building.feature as? Loft)?.room
                if (loft != null && prize.rooms != listOf(loft)) problem("rooms", "has to be the loft, or nobody climbs up there")
                if (loft == null && prize.rooms.none { it in building.always } || building.entry in prize.rooms) problem("rooms", "needs one that every ${building.name} has, and never the entry")
                if (prize.holds.isEmpty()) problem("holds", "is empty")
                at("holds") {
                    each(prize.holds) { part ->
                        if (items.none { it.id == part.item }) problem("item", "no item has the id \"${part.item.value}\"")
                        range("count", part.count, 1..20)
                    }
                }
            }
            at("feature") { feature(building, roomIds) }
            at("always") { building.always.forEachIndexed { index, id -> room("[$index]", id) } }
            at("sometimes") {
                each(building.sometimes) {
                    room("room", it.room)
                    range("weight", it.weight, 1..100)
                }
            }
            layout(building, roomIds)
            at("chances") {
                val chances = building.chances
                range("extraDoorPercent", chances.extraDoorPercent, 0..100)
                range("bracedPercent", chances.bracedPercent, 0..100)
                range("lockedPercent", chances.lockedPercent, 0..100)
                range("windowPercent", chances.windowPercent, 0..100)
                range("backDoorPercent", chances.backDoorPercent, 0..100)
                range("recipePercent", chances.recipePercent, 0..100)
            }
        }
    }.problems

private fun Checker.manner(manner: Manner) {
    range("alarmedAt", manner.alarmedAt, 1..1000)
    range("goesAhead", manner.goesAhead, 1..1000)
}

/** Checks that what the rule is about is in every building of this type, and never somewhere it would spoil. */
private fun Checker.feature(building: BuildingType, roomIds: Set<RoomTypeId>) {
    val feature = building.feature
    name(feature.name)
    if (feature.line.isBlank()) problem("line", "is blank")
    if (feature.line.length > LONGEST_RULE) problem("line", "has ${feature.line.length} characters, and $LONGEST_RULE fit")
    fun always(field: String, id: RoomTypeId) {
        if (id !in building.always && id != building.entry) problem(field, "\"${id.value}\" is not in every ${building.name}")
    }
    fun cost(field: String, cost: ActionCost) = at(field) {
        range("turns", cost.turns, 1..20)
        range("noise", cost.noise, 0..100)
    }
    when (feature) {
        is Bell -> {
            always("room", feature.room)
            always("to", feature.to)
            cost("use", feature.use)
            range("lastsTurns", feature.lastsTurns, 1..100)
        }
        is Lever -> {
            always("room", feature.room)
            always("frees", feature.frees)
            range("cells", feature.cells, 0..10)
            cost("use", feature.use)
            cost("forced", feature.forced)
        }
        is Alarm -> {
            range("noise", feature.noise, 0..100)
            cost("use", feature.use)
        }
        is Bench -> {
            always("room", feature.room)
            range("moreDamage", feature.moreDamage, 1..10)
            cost("use", feature.use)
        }
        is Gas -> {
            always("room", feature.room)
            if (feature.room == building.entry) problem("room", "is the entry, where nobody could shoot in from outside")
            range("noise", feature.noise, 0..100)
        }
        is SleepingWard -> {
            always("room", feature.room)
            if (feature.room == building.entry) problem("room", "is the entry, which is always clear")
            range("sleepers", feature.sleepers, 0..10)
        }
        is Ladder -> {
            if (feature.room !in roomIds) problem("room", "no room has the id \"${feature.room.value}\"")
            always("under", feature.under)
            if (feature is Loft) {
                range("hurts", feature.hurts, 0..100)
                cost("use", feature.use)
            }
        }
        is Glass -> feature.rooms.forEachIndexed { index, id -> if (id !in roomIds) problem("rooms[$index]", "no room has the id \"${id.value}\"") }
        is Vault -> cost("forced", feature.forced)
        is ThickWalls -> Unit
        is Dominoes -> always("room", feature.room)
        is Crane -> {
            always("room", feature.room)
            always("over", feature.over)
            if (feature.room == feature.over) problem("over", "is where whoever lets go stands")
            range("reach", feature.reach, 1..80)
            range("damage", feature.damage, 1..100)
            range("crash", feature.crash, 0..100)
            cost("use", feature.use)
        }
    }
}

/** Checks that every room has a rule, and that following the rules always leads back to the entry. */
private fun Checker.layout(building: BuildingType, roomIds: Set<RoomTypeId>) {
    val seen = mutableSetOf<RoomTypeId>()
    at("layout") {
        each(building.layout) { rule ->
            if (rule.room !in roomIds) problem("room", "no room has the id \"${rule.room.value}\"")
            if (!seen.add(rule.room)) problem("room", "duplicate id \"${rule.room.value}\"")
            at("opensOff") {
                rule.opensOff.forEachIndexed { index, id ->
                    if (id !in roomIds) problem("[$index]", "no room has the id \"${id.value}\"")
                }
            }
            if (rule.room == building.entry && rule.opensOff.isNotEmpty()) problem("opensOff", "must be empty for the entry")
            span("sides", rule.sides, building.smallestSide.coerceIn(1, 5)..FOOTPRINT.last)
            rule.mostAcross?.let { range("mostAcross", it, rule.sides.min.coerceIn(FOOTPRINT)..FOOTPRINT.last) }
        }
    }
    val rules = building.layout.associateBy { it.room }
    val used = (building.always + building.sometimes.map { it.room } + building.entry).toSet()
    val missing = used.filter { it in roomIds && it !in rules }
    for (id in missing) problem("layout", "has no rule for \"${id.value}\"")
    if (missing.isNotEmpty() || !roomIds.containsAll(used)) return

    // Only rooms that are in every building of this type can be relied on to open off.
    val placed = mutableSetOf(building.entry)
    while (placed.addAll(building.always.filter { id -> rules.getValue(id).opensOff.any { it in placed } })) Unit
    for (id in used - building.entry) {
        if (rules.getValue(id).opensOff.none { it in placed }) {
            problem("layout", "\"${id.value}\" does not open off a room that every ${building.name} has")
        }
    }
    if (building.chances.backDoorPercent > 0 && building.always.none { rules.getValue(it).backDoor }) {
        problem("chances.backDoorPercent", "is above 0, but no room in always can have the back door")
    }
}

/** Checks that every place has words, and that none of them can turn out to be false. */
internal fun validateStories(
    stories: Stories,
    buildings: List<BuildingType>,
    rooms: List<RoomType>,
    items: List<ItemType>,
): List<ContentProblem> = Checker(STORIES_FILE).apply {
    // The last word is the thing itself: "Bottle of water" makes "water" a promise.
    // Only a prize brings something for the home, so a plate on a table promises nothing.
    val itemWords = items.filter { ItemTag.HOME !in it.tags }.map { it.name.substringAfterLast(' ').removeSuffix("s") }
    val roomNames = rooms.associate { it.id to it.name }

    fun text(field: String, text: String, longest: Int, never: List<String>, slots: Int = 0) {
        if (text.isBlank()) problem(field, "is blank")
        if (text.length > longest) problem(field, "has ${text.length} characters, and $longest fit")
        if (text.any { it.isDigit() }) problem(field, "has a digit")
        if (text.split(DOOR_SLOT).size - 1 != slots) problem(field, "needs $DOOR_SLOT exactly $slots times")
        for (word in never.distinct()) if (text.says(word)) problem(field, "says \"$word\"")
    }
    fun texts(field: String, texts: List<String>, longest: Int, never: List<String>, slots: Int = 0) {
        if (texts.isEmpty()) problem(field, "is empty")
        at(field) { texts.forEachIndexed { index, it -> text("[$index]", it, longest, never, slots) } }
    }

    /** Naming a room that may not be in the building would promise it. */
    fun roomsExcept(allowed: List<RoomTypeId>) = roomNames.filterKeys { it !in allowed }.values

    at("clues") {
        val never = itemWords + stories.neverSayInClues
        range("percent", stories.clues.percent, 0..100)
        texts("awake", stories.clues.awake, LONGEST_CLUE, never, slots = 1)
        texts("asleep", stories.clues.asleep, LONGEST_CLUE, never, slots = 1)
    }
    at("here") {
        val never = itemWords + stories.neverSayInClues
        texts("awake", stories.here.awake, LONGEST_CLUE, never)
        texts("asleep", stories.here.asleep, LONGEST_CLUE, never)
    }
    at("rooms") {
        for ((room, lines) in stories.rooms) {
            if (room !in roomNames) problem(room.value, "no room has this id")
            texts(room.value, lines, LONGEST_ROOM_LINE, itemWords + stories.neverSay + roomsExcept(listOf(room)))
        }
    }
    for (room in roomNames.keys - stories.rooms.keys) problem("rooms", "has no lines for \"${room.value}\"")

    val seen = mutableSetOf<String>()
    at("buildings") {
        each(stories.buildings) { story ->
            id(story.id, "story", seen)
            val building = buildings.firstOrNull { it.id == story.building }
            if (building == null) {
                problem("building", "no building has the id \"${story.building.value}\"")
                return@each
            }
            val certain = building.always + building.entry + listOfNotNull((building.feature as? Loft)?.room)
            val possible = certain + building.sometimes.map { it.room }
            text("opening", story.opening, LONGEST_OPENING, itemWords + stories.neverSay + roomsExcept(certain))
            if (story.rooms.isEmpty()) problem("rooms", "is empty")
            at("rooms") {
                for ((room, lines) in story.rooms) {
                    if (room !in possible) problem(room.value, "is never in a ${building.name}")
                    texts(room.value, lines, LONGEST_ROOM_LINE, itemWords + stories.neverSay + roomsExcept(certain + room))
                }
            }
        }
    }
    for (building in buildings) {
        if (stories.buildings.none { it.building == building.id }) {
            problem("buildings", "has no story for \"${building.id.value}\"")
        }
    }
}.problems

/** Whether [word] is in this text as a whole word, in any case, alone or as a plural. */
private fun String.says(word: String): Boolean =
    Regex("""\b${Regex.escape(word)}(s|es)?\b""", RegexOption.IGNORE_CASE).containsMatchIn(this)

// What fits on the raid screen.
private const val LONGEST_OPENING = 150
private const val LONGEST_ROOM_LINE = 100
private const val LONGEST_CLUE = 70

private const val MOST_ROOMS = 20
private const val MOST_THREATS = 40
private val FOOTPRINT = 2..30

/** The ranges catch typing slips and impossible values. They leave plenty of room for tuning. */
internal fun validateRules(rules: Rules, items: List<ItemType>?, recipes: List<Recipe>?): List<ContentProblem> = Checker(RULES_FILE).apply {
    val turns = 1..20
    val percent = 0..100
    val health = 1..100
    // Upper limits that depend on another field stay usable even when that field is itself wrong.
    val noiseMax = rules.noise.max.coerceIn(4, 1000)
    val energyMax = rules.survivor.energy.coerceIn(1, 100)
    val biteSteps = rules.bite.steps.coerceIn(1, 100)
    val hordeMax = rules.horde.maxLevel.coerceIn(1, 100)

    at("fight") {
        val fight = rules.fight
        range("walk", fight.walk, 1..40)
        fight.held.forEachIndexed { index, points -> range("held[$index]", points, 1..fight.walk.coerceIn(1, 40)) }
        range("hitsOpen", fight.hitsOpen, health)
        range("shoveChance", fight.shoveChance, percent)
        range("quietNoise", fight.quietNoise, 0..noiseMax)
        range("shoves", fight.shoves, 1..40)
        range("downTurns", fight.downTurns, 1..10)
        range("guardEnergy", fight.guardEnergy, 0..energyMax)
        range("hearsPoints", fight.hearsPoints, 0..100)
        at("senses") {
            range("sees", fight.senses.sees, 1..200)
            range("feels", fight.senses.feels, 1..200)
            range("hidden", fight.senses.hidden, 1..200)
            range("hunts", fight.senses.hunts, 1..200)
            range("forgets", fight.senses.forgets, 1..50)
            range("alerts", fight.senses.alerts, 1..200)
        }
        at("restless") {
            range("wakesAfter", fight.restless.wakesAfter, 1..10)
            range("looksPercent", fight.restless.looksPercent, percent)
            range("roamsPercent", fight.restless.roamsPercent, percent)
        }
        range("throwSteps", fight.throwSteps, 1..100)
        range("callNoise", fight.callNoise, 0..noiseMax)
        attack("strikeUnarmed", fight.strikeUnarmed)
        range("shutDoorHolds", fight.shutDoorHolds, 1..20)
        range("learnsAfter", fight.learnsAfter, 1..100)
        at("topple") {
            range("damage", fight.topple.damage, health)
            range("noise", fight.topple.noise, 0..noiseMax)
            range("reach", fight.topple.reach, 1..24)
        }
        at("kinds") {
            for (kind in EnemyKind.entries - fight.kinds.keys) problem("", "$kind is missing")
            for ((kind, dead) in fight.kinds) at(kind.name.lowercase()) {
                range("health", dead.health, health)
                range("points", dead.points, 1..40)
                range("bite", dead.bite, health)
                range("blocks", dead.blocks, 0..10)
                range("screams", dead.screams, 0..noiseMax)
                range("bursts", dead.bursts, 0..health.last)
            }
        }
    }
    at("hour") {
        val hour = rules.hour
        range("turns", hour.turns, 2..turns.last)
        range("energy", hour.energy, 0..energyMax)
    }
    at("day") {
        val day = rules.day
        range("light", day.light, 4..24)
        range("searchedFor", day.searchedFor, 0..30)
    }
    at("danger") {
        val danger = rules.danger
        range("moreDeadEvery", danger.moreDeadEvery, 1..20)
        range("mostMoreDead", danger.mostMoreDead, 0..20)
        at("groups") {
            range("percent", danger.groups.percent, percent)
            span("size", danger.groups.size, 1..10)
            range("firstPercent", danger.groups.firstPercent, percent)
            range("mostInFirst", danger.groups.mostInFirst, 0..10)
            range("runnerPercent", danger.groups.runnerPercent, percent)
        }
        at("strangers") {
            range("fromDay", danger.strangers.fromDay, 1..100)
            range("moreEvery", danger.strangers.moreEvery, 1..100)
        }
    }
    at("home") {
        at("stash") {
            each(rules.home.stash) { part ->
                if (items != null && items.none { it.id == part.item }) problem("item", "no item has the id \"${part.item.value}\"")
                range("count", part.count, 1..20)
            }
        }
        at("sleep") {
            range("health", rules.home.sleep.health, 1..rules.survivor.health.coerceIn(1, 100))
            range("energy", rules.home.sleep.energy, 0..energyMax)
        }
        fun homeThing(field: String, id: ItemTypeId) {
            if (items != null && items.none { it.id == id && ItemTag.HOME in it.tags }) problem(field, "nothing for the home has the id \"${id.value}\"")
        }
        at("scrap") {
            if (items != null && items.none { it.id == rules.home.scrap.item }) problem("item", "no item has the id \"${rules.home.scrap.item.value}\"")
            range("percent", rules.home.scrap.percent, 0..100)
        }
        at("bench") {
            val bench = rules.home.bench
            homeThing("item", bench.item)
            range("mostTimes", bench.mostTimes, 1..10)
        }
        at("books") {
            val seen = mutableSetOf<String>()
            each(rules.home.books) { book ->
                id(book.id.value, "book", seen)
                name(book.name)
                range("sittings", book.sittings, 1..10)
                range("sleep", book.sleep, 0..100)
                range("boards", book.boards, 0..10)
                if (book.sleep == 0 && book.boards == 0) problem("sleep", "the book teaches nothing")
            }
        }
        at("garden") {
            val garden = rules.home.garden
            range("ready", garden.ready, 1..100)
            range("start", garden.start, 0..garden.ready)
            range("perNight", garden.perNight, 0..garden.ready)
        }
        at("fence") {
            range("most", rules.home.fence.most, 1..20)
            range("boards", rules.home.fence.boards, 0..rules.home.fence.most)
        }
        at("noise") {
            val noise = rules.home.noise
            range("max", noise.max, 1..1000)
            range("fallsPerNight", noise.fallsPerNight, 0..noise.max)
            range("loudFrom", noise.loudFrom, 1..noiseMax)
            range("afterLoudRaid", noise.afterLoudRaid, 0..noise.max)
            range("afterDark", noise.afterDark, 0..noise.max)
            at("visits") {
                each(noise.visits) { visit ->
                    range("from", visit.from, 1..noise.max)
                    range("dead", visit.dead, 1..20)
                }
            }
            if (noise.visits.isEmpty() || noise.visits.zipWithNext().any { (one, next) -> next.from <= one.from || next.dead <= one.dead }) problem("visits", "has to rise")
            // One loud or late trip a day never brings anybody by itself.
            if (noise.visits.any { it.from <= noise.afterLoudRaid + noise.afterDark }) problem("visits", "starts too low for somebody who is quiet at home")
        }
        at("openSide") {
            range("growth", rules.home.openSide.growth, 0..rules.home.garden.ready)
            range("items", rules.home.openSide.items, 0..5)
        }
    }
    if (rules.home.names.isEmpty() || rules.home.names.distinctBy { it.name }.size != rules.home.names.size) problem("home.names", "needs names that are all different")
    range("lessonsOffered", rules.lessonsOffered, 1..4)
    at("falls") {
        val falls = rules.falls
        range("survives", falls.survives, 0..1000)
        range("nights", falls.nights, 1..30)
        falls.choices.forEachIndexed { index, choice -> range("choices[$index].survives", choice.survives, 0..1000) }
        if (falls.choices.none { it.survives == falls.survives }) problem("choices", "${falls.survives} is not among them")
        if (falls.choices.distinctBy { it.survives }.size != falls.choices.size) problem("choices", "two are the same")
    }
    at("company") {
        val company = rules.company
        range("hurtAt", company.hurtAt, 0..rules.survivor.health)
        range("afraidTurns", company.afraidTurns, 1..20)
        range("bringsBack", company.bringsBack, 1..100)
        range("helpTurns", company.helpTurns, 1..20)
        range("helpedHealth", company.helpedHealth, 1..rules.survivor.health)
        range("comesFrom", company.comesFrom, 0..1000)
        at("manner") { manner(company.manner) }
    }
    for ((field, names) in listOf("meetings" to rules.meetings.names, "home" to rules.home.names)) for ((index, name) in names.withIndex()) name.manner?.let { at("$field.names[$index].manner") { manner(it) } }
    at("meetings") {
        val meetings = rules.meetings
        range("percent", meetings.percent, percent)
        range("nearPercent", meetings.nearPercent, percent)
        // Two of the same name would have the same face.
        if (meetings.names.isEmpty() || meetings.names.distinctBy { it.name }.size != meetings.names.size || meetings.names.any { one -> rules.home.names.any { it.name == one.name } }) problem("names", "needs names that are all different, and none that is used at home")
        at("plights") {
            for (plight in Plight.entries - meetings.plights.keys) problem("", "$plight is missing")
            for ((plight, how) in meetings.plights) at(plight.name.lowercase()) {
                range("health", how.health, 1..rules.survivor.health)
                range("energy", how.energy, 0..energyMax)
                at("pack") {
                    each(how.pack) { part ->
                        range("count", part.count, 1..10)
                        if (items != null && items.none { it.id == part.item }) problem("item", "is no item: \"${part.item.value}\"")
                    }
                }
                if (how.pack.none { it.item == how.inHand } || items != null && items.none { it.id == how.inHand && it.attack != null }) problem("inHand", "has to be a weapon in the pack")
                if (how.lines.isEmpty() || how.lines.any { it.isBlank() || it.length > LONGEST_CLUE }) problem("lines", "needs lines of up to $LONGEST_CLUE letters")
            }
        }
    }
    at("noise") {
        val noise = rules.noise
        range("max", noise.max, 4..1000)
        range("falls", noise.falls, 1..noiseMax)
        range("fallsLyingLow", noise.fallsLyingLow, noise.falls..noiseMax)
        at("wakeSleepers") {
            range("at", noise.wakeSleepers.at, 1..noiseMax)
            range("withinRooms", noise.wakeSleepers.withinRooms, 0..20)
        }
        at("draws") {
            range("at", noise.draws.at, 2..noiseMax)
            range("dropsTo", noise.draws.dropsTo, 0..<noise.draws.at.coerceAtLeast(1))
            range("arrivesInTurns", noise.draws.arrivesInTurns, turns)
            range("size", noise.draws.size, 1..20)
            range("awaySteps", noise.draws.awaySteps, 0..100)
        }
    }
    at("actions") {
        fun cost(field: String, cost: ActionCost, inTurns: IntRange = turns) = at(field) {
            range("turns", cost.turns, inTurns)
            range("noise", cost.noise, 0..noiseMax)
        }
        fun search(field: String, cost: SearchCost) = at(field) {
            range("turns", cost.turns, turns)
            range("noise", cost.noise, 0..noiseMax)
            range("findsPercent", cost.findsPercent, 1..100)
        }
        val actions = rules.actions
        search("searchCarefully", actions.searchCarefully)
        search("searchFast", actions.searchFast)
        cost("openPrize", actions.openPrize)
        cost("unlockDoor", actions.unlockDoor, inTurns = 1..1)
        cost("pickLock", actions.pickLock)
        cost("forceDoor", actions.forceDoor)
        cost("breakWindow", actions.breakWindow)
        cost("shove", actions.shove, inTurns = 1..1)
        cost("leave", actions.leave, inTurns = 1..1)
        cost("wear", actions.wear)
        cost("takeOff", actions.takeOff)
        cost("openDoor", actions.openDoor, inTurns = 1..1)
        cost("takeDownBoards", actions.takeDownBoards)
        // They come down in halves.
        if (actions.takeDownBoards.turns != 2) problem("takeDownBoards", "takes ${actions.takeDownBoards.turns} turns, expected 2, one for each half")
    }
    at("survivor") {
        range("health", rules.survivor.health, health)
        range("energy", rules.survivor.energy, 1..100)
        range("traits", rules.survivor.traits, 0..10)
        stats("stats", rules.survivor.stats)
    }
    at("stats") {
        range("damagePerStrength", rules.stats.damagePerStrength, 0..100)
        range("chancePerAim", rules.stats.chancePerAim, percent)
        range("quieterPercentPerStealth", rules.stats.quieterPercentPerStealth, percent)
    }
    at("energyCosts") {
        range("forceDoor", rules.energyCosts.forceDoor, 0..energyMax)
    }
    at("supplies") {
        range("foodPerDawn", rules.supplies.foodPerDawn, 0..10)
        range("waterPerDawn", rules.supplies.waterPerDawn, 0..10)
        range("missingCutsMaxEnergyBy", rules.supplies.missingCutsMaxEnergyBy, 0..energyMax)
    }
    at("pack") {
        range("slots", rules.pack.slots, 1..100)
        range("heavyItemSlots", rules.pack.heavyItemSlots, 1..rules.pack.slots.coerceIn(1, 100))
    }
    at("bite") {
        range("steps", rules.bite.steps, 1..100)
        range("stepsPerDawn", rules.bite.stepsPerDawn, 1..biteSteps)
        range("medicineTurnsBack", rules.bite.medicineTurnsBack, 0..biteSteps)
    }
    at("horde") {
        range("maxLevel", rules.horde.maxLevel, 1..100)
        range("movesPercent", rules.horde.movesPercent, percent)
        range("entersPerDawn", rules.horde.entersPerDawn, 0..100)
        range("threatsPercentOfLevel", rules.horde.threatsPercentOfLevel, percent)
        range("cityLostAtAverage", rules.horde.cityLostAtAverage, 1..hordeMax)
    }
}.problems
