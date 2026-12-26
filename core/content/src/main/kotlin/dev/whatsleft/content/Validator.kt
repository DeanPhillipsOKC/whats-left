package dev.whatsleft.content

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

internal fun validateItems(items: List<ItemType>): List<ContentProblem> = Checker(ITEMS_FILE).apply {
    val seen = mutableSetOf<String>()
    each(items) { item ->
        id(item.id.value, "item", seen)
        name(item.name)
        if (item.tags.isEmpty()) problem("tags", "needs at least one tag")
    }
}.problems

internal fun validateRooms(rooms: List<RoomType>, items: List<ItemType>): List<ContentProblem> =
    Checker(ROOMS_FILE).apply {
        val itemsById = items.associateBy { it.id }
        val seenRooms = mutableSetOf<String>()
        each(rooms) { room ->
            id(room.id.value, "room", seenRooms)
            name(room.name)
            at("finds") {
                range("min", room.finds.min, 0..MOST_FINDS)
                range("max", room.finds.max, room.finds.min.coerceIn(0, MOST_FINDS)..MOST_FINDS)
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

private const val MOST_FINDS = 10

/** The ranges catch typing slips and impossible values. They leave plenty of room for tuning. */
internal fun validateRules(rules: Rules): List<ContentProblem> = Checker(RULES_FILE).apply {
    val turns = 1..20
    val percent = 0..100
    val health = 1..100
    // Upper limits that depend on another field stay usable even when that field is itself wrong.
    val noiseMax = rules.noise.max.coerceIn(3, 1000)
    val staminaMax = rules.survivor.stamina.coerceIn(1, 100)
    val biteSteps = rules.bite.steps.coerceIn(1, 100)
    val hordeMax = rules.horde.maxLevel.coerceIn(1, 100)

    at("time") {
        val time = rules.time
        range("minutesPerTurn", time.minutesPerTurn, 1..60)
        range("daylightTurns", time.daylightTurns, 1..1440)
        range("crossBlockTurns", time.crossBlockTurns, 1..time.daylightTurns.coerceIn(1, 1440))
    }
    at("noise") {
        val noise = rules.noise
        range("max", noise.max, 3..1000)
        range("fallsBy", noise.fallsBy, 0..noiseMax)
        range("fallsEveryTurns", noise.fallsEveryTurns, turns)
        // Each threshold sits above the one before it, and all of them can be reached.
        val wakeAt = noise.wakeSleepers.at.coerceIn(1, noiseMax - 2)
        val groupAt = noise.drawGroup.at.coerceIn(wakeAt + 1, noiseMax - 1)
        at("wakeSleepers") {
            range("at", noise.wakeSleepers.at, 1..noiseMax - 2)
            range("withinRooms", noise.wakeSleepers.withinRooms, 0..20)
        }
        at("drawGroup") {
            range("at", noise.drawGroup.at, wakeAt + 1..noiseMax - 1)
            range("arrivesInTurns", noise.drawGroup.arrivesInTurns, turns)
        }
        at("swarm") {
            range("at", noise.swarm.at, groupAt + 1..noiseMax)
            range("arrivesInTurns", noise.swarm.arrivesInTurns, turns)
            range("lastsDays", noise.swarm.lastsDays, 0..30)
        }
    }
    at("actions") {
        fun cost(field: String, cost: ActionCost) = at(field) {
            range("turns", cost.turns, turns)
            range("noise", cost.noise, 0..noiseMax)
        }
        fun search(field: String, cost: SearchCost) = at(field) {
            range("turns", cost.turns, turns)
            range("noise", cost.noise, 0..noiseMax)
            range("findsPercent", cost.findsPercent, 1..100)
        }
        val actions = rules.actions
        cost("sneak", actions.sneak)
        cost("walk", actions.walk)
        search("searchCarefully", actions.searchCarefully)
        search("searchFast", actions.searchFast)
        cost("strike", actions.strike)
        cost("unlockDoor", actions.unlockDoor)
        cost("forceDoor", actions.forceDoor)
        cost("breakWindow", actions.breakWindow)
        cost("shoot", actions.shoot)
        cost("leave", actions.leave)
    }
    at("survivor") {
        range("health", rules.survivor.health, health)
        range("stamina", rules.survivor.stamina, 1..100)
        range("traits", rules.survivor.traits, 0..10)
    }
    at("staminaCosts") {
        range("shove", rules.staminaCosts.shove, 0..staminaMax)
        range("sprint", rules.staminaCosts.sprint, 0..staminaMax)
        range("forceDoor", rules.staminaCosts.forceDoor, 0..staminaMax)
    }
    at("supplies") {
        range("foodPerDawn", rules.supplies.foodPerDawn, 0..10)
        range("waterPerDawn", rules.supplies.waterPerDawn, 0..10)
        range("missingCutsMaxStaminaBy", rules.supplies.missingCutsMaxStaminaBy, 0..staminaMax)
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
    at("enemies") {
        fun walker(field: String, enemy: WalkerRules) = at(field) {
            range("health", enemy.health, health)
            range("hit", enemy.hit, health)
            range("turnsPerMove", enemy.turnsPerMove, turns)
        }
        walker("shambler", rules.enemies.shambler)
        walker("sleeper", rules.enemies.sleeper)
        at("runner") {
            val runner = rules.enemies.runner
            range("health", runner.health, health)
            range("hit", runner.hit, health)
            range("turnsPerMove", runner.turnsPerMove, turns)
            range("appearsAtNoise", runner.appearsAtNoise, 0..noiseMax)
        }
        at("former") {
            range("health", rules.enemies.former.health, health)
            range("hit", rules.enemies.former.hit, health)
        }
    }
    at("horde") {
        range("maxLevel", rules.horde.maxLevel, 1..100)
        range("movesPercent", rules.horde.movesPercent, percent)
        range("entersPerDawn", rules.horde.entersPerDawn, 0..100)
        range("threatsPercentOfLevel", rules.horde.threatsPercentOfLevel, percent)
        range("cityLostAtAverage", rules.horde.cityLostAtAverage, 1..hordeMax)
    }
}.problems
