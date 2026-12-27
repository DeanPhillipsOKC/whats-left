package dev.whatsleft.app.raid

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemType
import dev.whatsleft.content.Product
import dev.whatsleft.content.Recipe
import dev.whatsleft.content.Skill
import dev.whatsleft.engine.Step
import dev.whatsleft.model.ArrivalKind
import dev.whatsleft.model.DoorState
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.Stats
import dev.whatsleft.model.Survivor

internal fun turns(count: Int) = if (count == 1) "1 turn" else "$count turns"

internal fun givesBack(health: Int, stamina: Int): String = listOfNotNull(
    if (health > 0) "+$health health" else null,
    if (stamina > 0) "+$stamina stamina" else null,
).joinToString()

/** Every skill learned, with how often, or null without any. */
internal fun GameContent.learned(survivor: Survivor): String? = survivor.skills.groupingBy { it }.eachCount()
    .map { (skill, times) -> skills.getValue(skill).name + if (times > 1) " ×$times" else "" }
    .joinToString().ifEmpty { null }

/** What learning it once more changes. */
internal fun GameContent.doesWhat(skill: Skill): String = with(skill) {
    listOfNotNull(
        if (stats.strength > 0) "+${stats.strength} strength: strikes do ${stats.strength * rules.stats.damagePerStrength} more damage" else null,
        if (stats.aim > 0) "+${stats.aim} aim: ${stats.aim * rules.stats.chancePerAim}% more likely to hit" else null,
        if (stats.stealth > 0) "+${stats.stealth} stealth: ${stats.stealth * rules.stats.quieterPercentPerStealth}% less noise, better at surprises" else null,
        if (health > 0) "$health more health, now and at most" else null,
        if (stamina > 0) "$stamina more stamina, now and at most" else null,
        if (packSlots > 0) "Room for $packSlots more in the pack" else null,
        if (meal > 0) "A meal on the way gives back $meal more health" else null,
        if (slipPast > 0) "$slipPast% more likely to slip past the dead" else null,
        if (quickerSearch > 0) "Searching carefully takes ${turns(quickerSearch)} less" else null,
    ).joinToString()
}

internal fun raises(wear: Stats): String = listOf("strength" to wear.strength, "aim" to wear.aim, "stealth" to wear.stealth)
    .filter { (_, points) -> points > 0 }
    .joinToString(postfix = " while worn") { (name, points) -> "+$points $name" }

internal fun GameContent.nameOf(stack: ItemStack): String =
    items.getValue(stack.item).name + if (stack.count > 1) " ×${stack.count}" else ""

/** Short enough for a button: "Box of nails" is "nails". */
internal fun GameContent.partsOf(recipe: Recipe): String = recipe.uses.joinToString { part ->
    val name = items.getValue(part.item).name.substringAfterLast(" of ").lowercase()
    if (part.count > 1) "$name ×${part.count}" else name
}

/** Every recipe that uses up [item], with what else it needs. Empty when there is none. */
internal fun GameContent.recipesWith(item: ItemType): String =
    recipes.values.filter { it.uses.any { part -> part.item == item.id } }.joinToString(" ") { recipe ->
        val tools = recipe.tools.map { items.getValue(it).name.lowercase() }
        "${recipe.name}: ${partsOf(recipe)}${if (tools.isEmpty()) "" else ", and a ${tools.joinToString(" or ")}"}."
    }

internal val EnemyKind.title: String
    get() = when (this) {
        EnemyKind.SHAMBLER -> "Shambler"
        EnemyKind.SLEEPER -> "Sleeper"
        EnemyKind.RUNNER -> "Runner"
    }

/** What the player notices of one action: first the damage taken, then the rest in order. Anything in an unseen room goes unmentioned. */
fun describe(before: GameState, step: Step, content: GameContent): List<String> {
    val after = step.state.raid
    val seen = after.building.rooms.filter { it.seen }.map { it.id }.toSet()
    val kinds = before.raid.enemies.associate { it.id to it.kind } +
        step.events.filterIsInstance<GameEvent.EnemyAppeared>().associate { it.enemy to it.kind }
    val rooms = (before.raid.enemies + after.enemies).associate { it.id to it.room }
    fun name(enemy: EnemyId) = kinds.getValue(enemy).title.lowercase()

    /** Two of the same kind doing the same thing share a line that counts them. */
    fun counted(enemies: List<EnemyId>, one: (String) -> String, more: (String) -> String): String =
        enemies.groupBy(::name).map { (name, same) -> if (same.size == 1) one(name) else more("${same.size} ${name}s") }
            .joinToString(" ")

    val cameIn = step.events.filterIsInstance<GameEvent.EnemyMoved>().filter { it.to == after.room }.map { it.enemy }
    val gotIn = step.events.filterIsInstance<GameEvent.EnemyAppeared>().filter { it.room in seen }.map { it.enemy }
    val woke = step.events.filterIsInstance<GameEvent.EnemyWoke>().map { it.enemy }.filter { rooms[it] in seen }
    val swarmNews = "Every one of them heard that."

    val found = step.events.filterIsInstance<GameEvent.ItemFound>().map { content.nameOf(it.found) }
    val left = step.events.filterIsInstance<GameEvent.ItemLeftBehind>().map { content.nameOf(it.left) }
    val hurt = step.events.filterIsInstance<GameEvent.EnemyHurt>().firstOrNull()

    val lines = step.events.mapNotNull { event ->
        when (event) {
            is GameEvent.RoomSearched -> listOfNotNull(
                if (found.isEmpty() && left.isEmpty()) "You find nothing." else null,
                if (found.isEmpty()) null else "You find ${found.joinToString()}.",
                if (left.isEmpty()) null else "No room in the pack for ${left.joinToString()}.",
            ).joinToString(" ")
            is GameEvent.DoorChanged -> when {
                (step.events.any { it is GameEvent.ArrivalReached }) -> null
                event.to == DoorState.UNLOCKED -> "The key turns."
                else -> "The door gives way."
            }
            is GameEvent.WindowBroken ->
                if (step.events.any { it is GameEvent.ArrivalReached }) null else "The glass comes down."
            is GameEvent.OddsRolled -> when (val action = event.action) {
                is GameAction.Strike, is GameAction.Shoot ->
                    if (event.success) "You hit it for ${hurt?.damage ?: 0}." else "You miss."
                is GameAction.Shove -> if (event.success) "You shove the ${name(action.enemy)} back." else "It does not budge."
                is GameAction.SlipPast -> if (event.success) "You slip past." else "You cannot get past."
                else -> null
            }
            is GameEvent.SurvivorRestored -> "${if (step.events.any { it is GameEvent.BuildingEntered }) "You ate on the way" else "That helps"}: ${givesBack(event.health, event.stamina)}."
            is GameEvent.ItemHeld -> "In hand: ${content.items.getValue(event.item).name}."
            is GameEvent.ItemWorn -> "Now worn: ${content.items.getValue(event.item).name}."
            is GameEvent.ItemTakenOff -> "No longer worn: ${content.items.getValue(event.item).name}."
            is GameEvent.ItemDropped -> "You put down: ${content.items.getValue(event.item).name}."
            is GameEvent.ItemTaken -> "You pick up: ${content.items.getValue(event.item).name}."
            is GameEvent.Crafted -> when (val made = content.recipes.getValue(event.recipe).makes) {
                is Product.Barricade -> "The boards are up."
                is Product.Lure -> "It hangs by the tape, for now."
                is Product.Item -> "You made ${content.items.getValue(made.item).name.lowercase()}."
            }
            is GameEvent.BoardsTakenDown -> "The boards come down."
            // Several blows during one action are one piece of news.
            is GameEvent.BoardsStruck -> when {
                event.left == 0 -> "The boards give way."
                step.events.any { it is GameEvent.BoardsStruck && it.door == event.door && it.left < event.left } -> null
                else -> "Something pounds on the boards."
            }
            is GameEvent.LureWentOff -> {
                val room = after.building.rooms.first { it.id == event.room }.type
                "Nails crash down in the ${content.rooms.getValue(room).name.lowercase()}."
            }
            is GameEvent.SurvivorWentHungry -> if (after.status == RaidStatus.STARVED) "Hunger was stronger than you." else "You came here hungry, and it cost you ${event.damage} health."
            // The first of them speaks for all.
            is GameEvent.SneakedUpOn -> when {
                event != step.events.first { it is GameEvent.SneakedUpOn } -> null
                event.caught -> "The ${name(event.enemy)} has not noticed you."
                else -> "The ${name(event.enemy)} saw you coming."
            }
            is GameEvent.SkillLearned -> "Learned: ${content.skills.getValue(event.skill).name}."
            is GameEvent.EnemyDied -> "The ${name(event.enemy)} goes down."
            // The first of a group speaks for all of it.
            is GameEvent.EnemyWoke ->
                if (event.enemy == woke.firstOrNull()) counted(woke, { "The $it wakes." }, { "$it wake." }) else null
            is GameEvent.EnemyMoved ->
                if (event.enemy == cameIn.firstOrNull() && event.to == after.room) {
                    counted(cameIn, { "A $it comes in." }, { "$it come in." })
                } else {
                    null
                }
            is GameEvent.EnemyAppeared ->
                if (event.enemy == gotIn.firstOrNull()) {
                    counted(gotIn, { "A $it gets in from the street." }, { "$it get in from the street." })
                } else {
                    null
                }
            is GameEvent.NoiseThresholdCrossed ->
                if (event.threshold == content.rules.noise.wakeSleepers.at) "Loud enough to wake any sleepers nearby." else null
            is GameEvent.ArrivalExpected -> when (event.arrival.kind) {
                ArrivalKind.GROUP -> "Something outside heard that."
                ArrivalKind.WANDERER -> "One of the dead has found this place."
                ArrivalKind.SWARM -> swarmNews
            }
            is GameEvent.TurnPassed, is GameEvent.SurvivorMoved, is GameEvent.RoomSeen, is GameEvent.ItemFound, is GameEvent.ItemLeftBehind,
            is GameEvent.NoiseChanged, is GameEvent.ArrivalReached, is GameEvent.SurvivorHurt, is GameEvent.EnemyMissed,
            is GameEvent.ItemUsed, is GameEvent.EnemyStaggered, is GameEvent.EnemyRecovered, is GameEvent.EnemyHurt,
            is GameEvent.SurvivorDied, is GameEvent.SurvivorLeft,
            is GameEvent.BuildingEntered,
            -> null
        }
    }
    return listOfNotNull(
        damageTaken(step.events.filterIsInstance<GameEvent.SurvivorHurt>(), ::name),
        misses(step.events.filterIsInstance<GameEvent.EnemyMissed>(), ::name),
    ) +
        // A swarm is expected at every exit, which is still one piece of news.
        lines.filterIndexed { index, line -> line != swarmNews || index == lines.indexOf(swarmNews) }
}

private fun misses(misses: List<GameEvent.EnemyMissed>, name: (EnemyId) -> String): String? = when (misses.size) {
    0 -> null
    1 -> "The ${name(misses.single().by)} misses you."
    else -> "${misses.size} of the dead miss you."
}

/** Every hit, and what they add up to. */
private fun damageTaken(hits: List<GameEvent.SurvivorHurt>, name: (EnemyId) -> String): String? {
    val blocked = hits.sumOf { it.blocked }.let { if (it == 0) "" else " Armor stopped $it." }
    return when (hits.size) {
        0 -> null
        1 -> "The ${name(hits.single().by)} hits you for ${hits.single().damage}.$blocked"
        else -> "You take ${hits.sumOf { it.damage }} damage: ${hits.joinToString { "${name(it.by)} ${it.damage}" }}.$blocked"
    }
}
