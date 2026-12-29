package dev.whatsleft.app.raid

import dev.whatsleft.content.Alarm
import dev.whatsleft.content.Bell
import dev.whatsleft.content.Bench
import dev.whatsleft.content.Cellar
import dev.whatsleft.content.EnemyRules
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Gas
import dev.whatsleft.content.ItemType
import dev.whatsleft.content.Lever
import dev.whatsleft.content.Product
import dev.whatsleft.content.Recipe
import dev.whatsleft.content.Skill
import dev.whatsleft.content.SleepingWard
import dev.whatsleft.engine.SharedEvent
import dev.whatsleft.engine.Step
import dev.whatsleft.engine.combat.CombatAction
import dev.whatsleft.engine.combat.CombatEvent
import dev.whatsleft.engine.gear.GearEvent
import dev.whatsleft.engine.home.HomeEvent
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.raid.inSight
import dev.whatsleft.model.ArrivalKind
import dev.whatsleft.model.Door
import dev.whatsleft.model.DoorState
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.Stats
import dev.whatsleft.model.Survivor

internal fun turns(count: Int) = if (count == 1) "1 turn" else "$count turns"

internal fun givesBack(health: Int, energy: Int): String = listOfNotNull(
    if (health > 0) "+$health health" else null,
    if (energy > 0) "+$energy energy" else null,
).joinToString()

/** Every skill learned, with how often, or null without any. */
internal fun GameContent.learned(survivor: Survivor): String? = survivor.skills.groupingBy { it }.eachCount()
    .map { (skill, times) -> skills.getValue(skill).name + if (times > 1) " ×$times" else "" }
    .joinToString().ifEmpty { null }

/** What learning it once more changes. */
internal fun GameContent.doesWhat(skill: Skill): String = with(skill) {
    listOfNotNull(
        if (stats.strength > 0) "Strikes do ${stats.strength * rules.stats.damagePerStrength} more damage" else null,
        if (stats.aim > 0) "${stats.aim * rules.stats.chancePerAim}% more likely to hit" else null,
        if (stats.stealth > 0) "${stats.stealth * rules.stats.quieterPercentPerStealth}% less noise, better surprises" else null,
        if (health > 0) "$health more health" else null,
        if (energy > 0) "$energy more energy" else null,
        if (packSlots > 0) "Room for $packSlots more" else null,
        if (sleep > 0) "$sleep more health from sleep" else null,
        if (slipPast > 0) "$slipPast% better at slipping past" else null,
        if (quickerSearch > 0) "Slow searches take ${turns(quickerSearch)} less" else null,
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
        EnemyKind.SCREAMER -> "Screamer"
        EnemyKind.RIOT_DEAD -> "Riot dead"
        EnemyKind.BLOATER -> "Bloater"
        EnemyKind.CRAWLER -> "Crawler"
    }

/** What to do about a kind that the player meets for the first time in a run. Null for the usual ones. */
internal fun EnemyRules.advice(kind: EnemyKind): String? = when (kind) {
    EnemyKind.SCREAMER -> "A screamer adds ${screamer.screams} noise every turn it sees you. Kill it first."
    EnemyKind.RIOT_DEAD -> "Riot armor stops ${riotDead.blocks} of every hit. Use something heavy, or shove it and go."
    EnemyKind.BLOATER -> "A bloater bursts for ${bloater.bursts} if you kill it up close. Shoot it, or leave it."
    EnemyKind.CRAWLER -> "A crawler was hiding there. It is slow, so you can get away."
    EnemyKind.SHAMBLER, EnemyKind.SLEEPER, EnemyKind.RUNNER -> null
}

/** What the player notices of one action: first the damage taken, then the rest in order. Anything in an unseen room goes unmentioned. */
fun describe(before: GameState, step: Step, content: GameContent): List<String> {
    val after = step.state.raid
    val seen = after.inSight()
    val kinds = before.raid.enemies.associate { it.id to it.kind } +
        step.events.filterIsInstance<CombatEvent.EnemyAppeared>().associate { it.enemy to it.kind } +
        step.events.filterIsInstance<CombatEvent.EnemyFreed>().associate { it.enemy to it.kind }
    val rooms = (before.raid.enemies + after.enemies).associate { it.id to it.room }
    fun name(enemy: EnemyId) = kinds.getValue(enemy).title.lowercase()

    /** Two of the same kind doing the same thing share a line that counts them. */
    fun counted(enemies: List<EnemyId>, one: (String) -> String, more: (String) -> String): String =
        enemies.groupBy(::name).map { (name, same) -> if (same.size == 1) one(name) else more("${same.size} $name${if (name == EnemyKind.RIOT_DEAD.title.lowercase()) "" else "s"}") }
            .joinToString(" ")

    val cameIn = step.events.filterIsInstance<CombatEvent.EnemyMoved>().filter { it.to == after.room }.map { it.enemy }
    val gotIn = step.events.filterIsInstance<CombatEvent.EnemyAppeared>().filter { it.room in seen }.map { it.enemy }
    val woke = step.events.filterIsInstance<CombatEvent.EnemyWoke>().map { it.enemy }.filter { rooms[it] in seen }
    val swarmNews = "Every one of them heard that."

    val found = step.events.filterIsInstance<RaidEvent.ItemFound>().map { content.nameOf(it.found) }
    val left = step.events.filterIsInstance<RaidEvent.ItemLeftBehind>().map { content.nameOf(it.left) }
    val hurt = step.events.filterIsInstance<CombatEvent.EnemyHurt>().firstOrNull()

    val burned = step.events.any { it is RaidEvent.RoomBurned }
    fun roomName(id: RoomId) = content.rooms.getValue(after.building.rooms.first { it.id == id }.type).name.lowercase()

    fun wasShut(door: PassageId) = listOf(before.raid, after).any { raid -> (raid.building.passages.first { it.id == door } as Door).shut }

    val lines = step.events.mapNotNull { event ->
        when (event) {
            is RaidEvent.RoomSearched, is RaidEvent.PrizeOpened -> listOfNotNull(
                if (event is RaidEvent.PrizeOpened) "${content.prizeName(before.raid.building)}: open." else if (found.isEmpty() && left.isEmpty()) "You find nothing." else null,
                if (found.isEmpty()) null else "You find ${found.joinToString()}.",
                if (left.isEmpty()) null else "No room in the pack for ${left.joinToString()}.",
            ).joinToString(" ")
            is RaidEvent.DoorChanged -> when {
                (step.events.any { it is RaidEvent.ArrivalReached }) -> null
                event.to == DoorState.UNLOCKED -> "The key turns."
                else -> "The door gives way."
            }
            is RaidEvent.WindowBroken ->
                if (step.events.any { it is RaidEvent.ArrivalReached }) null else "The glass comes down."
            is SharedEvent.OddsRolled -> when (val action = event.action) {
                is CombatAction.Strike, is CombatAction.Shoot ->
                    if (event.success) (if (hurt?.damage == 0) "Its armor stops all of it." else "You hit it for ${hurt?.damage ?: 0}.") else "You miss."
                is CombatAction.Shove -> if (event.success) (if (action.through == null) "You shove the ${name(action.enemy)} back." else "You shove the ${name(action.enemy)} out and shut the door.") else "It does not budge."
                is CombatAction.SlipPast -> if (event.success) "You slip past." else "You cannot get past."
                else -> null
            }
            is SharedEvent.SurvivorRestored -> "That helps: ${givesBack(event.health, event.energy)}."
            is GearEvent.ItemHeld -> "In hand: ${content.items.getValue(event.item).name}."
            is GearEvent.ItemWorn -> "Now worn: ${content.items.getValue(event.item).name}."
            is GearEvent.ItemTakenOff -> "No longer worn: ${content.items.getValue(event.item).name}."
            is GearEvent.ItemDropped -> "You put down: ${content.items.getValue(event.item).name}."
            is GearEvent.ItemTaken -> "You pick up: ${content.items.getValue(event.item).name}."
            is GearEvent.Crafted -> when (val made = content.recipes.getValue(event.recipe).makes) {
                is Product.Barricade -> "The boards are up."
                is Product.Lure -> "It hangs by the tape, for now."
                is Product.Item -> "You made ${content.items.getValue(made.item).name.lowercase()}."
            }
            is RaidEvent.BoardsTakenDown -> if (wasShut(event.door)) "You open the door again." else "The boards come down."
            // Several blows during one action are one piece of news.
            is RaidEvent.BoardsStruck -> when {
                event.left == 0 -> if (wasShut(event.door)) "The door gives way." else "The boards give way."
                step.events.any { it is RaidEvent.BoardsStruck && it.door == event.door && it.left < event.left } -> null
                else -> if (wasShut(event.door)) "Something pounds on the door." else "Something pounds on the boards."
            }
            is RaidEvent.LureWentOff -> "Nails crash down in the ${roomName(event.room)}."
            // The first of them speaks for all.
            is CombatEvent.SneakedUpOn -> when {
                event != step.events.first { it is CombatEvent.SneakedUpOn } -> null
                event.caught -> "The ${name(event.enemy)} has not noticed you."
                else -> "The ${name(event.enemy)} saw you coming."
            }
            is HomeEvent.SkillLearned -> "Learned: ${content.skills.getValue(event.skill).name}."
            // A second scream says nothing new.
            is CombatEvent.EnemyScreamed -> if (event == step.events.first { it is CombatEvent.EnemyScreamed }) "The ${name(event.enemy)} screams." else null
            is CombatEvent.EnemyBurst -> "It bursts all over you."
            is CombatEvent.EnemyDied -> if (burned) null else "The ${name(event.enemy)} goes down."
            is RaidEvent.FeatureUsed -> when (val feature = content.buildings.getValue(after.building.type).feature) {
                is Bell -> "It rings through the whole building."
                is Lever -> "Somewhere a lock clicks. ${feature.cells} cells slide open."
                is Alarm -> "The alarm dies."
                is Bench -> "The ${content.items.getValue(checkNotNull(step.state.survivor.inHand)).name.lowercase()} hits harder now."
                is Gas, is SleepingWard, is Cellar -> null
            }
            is RaidEvent.RoomBurned -> "The ${roomName(event.room)} goes up in flames." + step.events.count { it is CombatEvent.EnemyDied }.let { if (it == 0) "" else " It takes $it of the dead with it." }
            // A second time says nothing new.
            is RaidEvent.AlarmRang -> if (event == step.events.first { it is RaidEvent.AlarmRang }) (if (step.events.any { it is RaidEvent.PrizeOpened }) "An alarm goes off." else "The alarm is ringing.") else null
            // The first of a group speaks for all of it.
            is CombatEvent.EnemyWoke ->
                if (event.enemy == woke.firstOrNull()) counted(woke, { if (it == EnemyKind.CRAWLER.title.lowercase()) "It crawls out." else "The $it wakes." }, { "$it wake." }) else null
            is CombatEvent.EnemyMoved ->
                if (event.enemy == cameIn.firstOrNull() && event.to == after.room) {
                    counted(cameIn, { "A $it comes in." }, { "$it come in." })
                } else {
                    null
                }
            is CombatEvent.EnemyAppeared ->
                if (event.enemy == gotIn.firstOrNull()) {
                    counted(gotIn, { "A $it gets in from the street." }, { "$it get in from the street." })
                } else {
                    null
                }
            is RaidEvent.NoiseThresholdCrossed ->
                if (event.threshold == content.rules.noise.wakeSleepers.at) "Loud enough to wake any sleepers nearby." else null
            is RaidEvent.ArrivalExpected -> when (event.arrival.kind) {
                ArrivalKind.GROUP -> "Something outside heard that."
                ArrivalKind.RUNNER -> "A runner outside heard that."
                ArrivalKind.WANDERER -> null
                ArrivalKind.SWARM -> swarmNews
            }
            is RaidEvent.ArrivalPassed -> if (event === step.events.first { it is RaidEvent.ArrivalPassed }) "Something shuffles past. It doesn’t find you." else null
            // Everything else can be seen, or happens at home.
            else -> null
        }
    }
    return listOfNotNull(
        damageTaken(step.events.filterIsInstance<CombatEvent.SurvivorHurt>(), ::name),
        misses(step.events.filterIsInstance<CombatEvent.EnemyMissed>(), ::name),
    ) +
        // A swarm is expected at every exit, which is still one piece of news.
        lines.filterIndexed { index, line -> line != swarmNews || index == lines.indexOf(swarmNews) }
}

private fun misses(misses: List<CombatEvent.EnemyMissed>, name: (EnemyId) -> String): String? = when (misses.size) {
    0 -> null
    1 -> "The ${name(misses.single().by)} misses you."
    else -> "${misses.size} of the dead miss you."
}

/** Every hit, and what they add up to. */
private fun damageTaken(hits: List<CombatEvent.SurvivorHurt>, name: (EnemyId) -> String): String? {
    val blocked = hits.sumOf { it.blocked }.let { if (it == 0) "" else " Armor stopped $it." }
    return when (hits.size) {
        0 -> null
        1 -> "The ${name(hits.single().by)} hits you for ${hits.single().damage}.$blocked"
        else -> "You take ${hits.sumOf { it.damage }} damage: ${hits.joinToString { "${name(it.by)} ${it.damage}" }}.$blocked"
    }
}
