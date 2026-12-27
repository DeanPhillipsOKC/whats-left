package dev.whatsleft.app.raid

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Step
import dev.whatsleft.model.ArrivalKind
import dev.whatsleft.model.DoorState
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.Stats

internal fun turns(count: Int) = if (count == 1) "1 turn" else "$count turns"

internal fun givesBack(health: Int, stamina: Int): String = listOfNotNull(
    if (health > 0) "+$health health" else null,
    if (stamina > 0) "+$stamina stamina" else null,
).joinToString()

internal fun raises(wear: Stats): String = listOf("strength" to wear.strength, "aim" to wear.aim, "stealth" to wear.stealth)
    .filter { (_, points) -> points > 0 }
    .joinToString(postfix = " while worn") { (name, points) -> "+$points $name" }

internal fun GameContent.nameOf(stack: ItemStack): String =
    items.getValue(stack.item).name + if (stack.count > 1) " ×${stack.count}" else ""

internal val EnemyKind.title: String
    get() = when (this) {
        EnemyKind.SHAMBLER -> "Shambler"
        EnemyKind.SLEEPER -> "Sleeper"
        EnemyKind.RUNNER -> "Runner"
    }

/** What the player notices of one action, in order. Anything in an unseen room goes unmentioned. */
fun describe(before: GameState, step: Step, content: GameContent): List<String> {
    val after = step.state.raid
    val seen = after.building.rooms.filter { it.seen }.map { it.id }.toSet()
    val kinds = before.raid.enemies.associate { it.id to it.kind } +
        step.events.filterIsInstance<GameEvent.EnemyAppeared>().associate { it.enemy to it.kind }
    val rooms = (before.raid.enemies + after.enemies).associate { it.id to it.room }
    fun name(enemy: EnemyId) = kinds.getValue(enemy).title.lowercase()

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
            is GameEvent.SurvivorRestored -> "That helps: ${givesBack(event.health, event.stamina)}."
            is GameEvent.ItemHeld -> "In hand: ${content.items.getValue(event.item).name}."
            is GameEvent.ItemWorn -> "Now worn: ${content.items.getValue(event.item).name}."
            is GameEvent.EnemyDied -> "The ${name(event.enemy)} goes down."
            is GameEvent.EnemyWoke -> if (rooms[event.enemy] in seen) "The ${name(event.enemy)} wakes." else null
            is GameEvent.EnemyMoved -> if (event.to == after.room) "A ${name(event.enemy)} comes in." else null
            is GameEvent.EnemyAppeared -> if (event.room in seen) "A ${name(event.enemy)} gets in from the street." else null
            is GameEvent.SurvivorHurt -> "The ${name(event.by)} hits you for ${event.damage}."
            is GameEvent.ArrivalExpected ->
                if (event.arrival.kind == ArrivalKind.SWARM) "Every one of them heard that." else "Something outside heard that."
            is GameEvent.SurvivorMoved, is GameEvent.RoomSeen, is GameEvent.ItemFound, is GameEvent.ItemLeftBehind,
            is GameEvent.NoiseChanged, is GameEvent.NoiseThresholdCrossed, is GameEvent.ArrivalReached,
            is GameEvent.ItemUsed, is GameEvent.EnemyStaggered, is GameEvent.EnemyRecovered, is GameEvent.EnemyHurt,
            is GameEvent.SurvivorDied, is GameEvent.SurvivorLeft,
            -> null
        }
    }
    // A swarm is expected at every exit, which is still one piece of news.
    return lines.distinct()
}
