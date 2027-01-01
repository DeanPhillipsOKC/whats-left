package dev.whatsleft.app.raid

import dev.whatsleft.app.people.Figure
import dev.whatsleft.app.people.Kind
import dev.whatsleft.app.people.Mood
import dev.whatsleft.app.people.Tool
import dev.whatsleft.app.people.Wear
import dev.whatsleft.app.people.of
import dev.whatsleft.app.who.canBeDrawn
import dev.whatsleft.content.GameContent
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.Features
import dev.whatsleft.model.GameState
import dev.whatsleft.model.LeftPack
import dev.whatsleft.model.Survivor

private val WEARS = mapOf(
    "leather_jacket" to Wear.LEATHER_JACKET, "police_vest" to Wear.POLICE_VEST, "combat_vest" to Wear.COMBAT_VEST, "board_armor" to Wear.BOARDS,
    "work_gloves" to Wear.GLOVES, "headlamp" to Wear.HEADLAMP, "running_shoes" to Wear.RUNNING_SHOES,
).mapKeys { "item.${it.key}" }

private val TOOLS = mapOf(
    "kitchen_knife" to Tool.KNIFE, "machete" to Tool.MACHETE, "baseball_bat" to Tool.BAT, "hammer" to Tool.HAMMER,
    "crowbar" to Tool.CROWBAR, "fire_axe" to Tool.AXE, "pistol" to Tool.PISTOL, "shotgun" to Tool.SHOTGUN,
).mapKeys { "item.${it.key}" }

/** How somebody looks right now, with what they hold and wear. */
internal fun Survivor.figure(mood: Mood, content: GameContent, stained: Int = 0) = Figure(
    looks(name, features, content), mood = mood, wears = worn.mapNotNull { WEARS[it.value] }.toSet(), holds = inHand?.let { TOOLS[it.value] }, pack = true, stained = stained,
)

/** In a building, blood stays on whoever bled. At home they wash it off. */
internal val Survivor.blood get() = if (health <= LOW) 2 else if (health <= 2 * LOW) 1 else 0

private fun looks(name: String, features: Features?, content: GameContent): Features =
    features?.takeIf { it.canBeDrawn } ?: Features.of(name, content.rules.run { home.names + meetings.names }.firstOrNull { it.name == name }?.looks)

/** Whoever lies there. What they had on is in the pack. */
internal fun LeftPack.figure(content: GameContent) = Figure(looks(name, features, content), mood = Mood.CALM)

/** The same one looks the same for as long as the raid takes. */
internal fun GameState.figure(id: EnemyId, kind: EnemyKind) = Figure(Features.of((home.seed * 7919 + home.day) * 7919 + raid.startedAt * 1009L + id.value), kind.shape, id.value)

private val EnemyKind.shape: Kind
    get() = when (this) {
        EnemyKind.SHAMBLER -> Kind.SHAMBLER
        EnemyKind.SLEEPER -> Kind.SLEEPER
        EnemyKind.RUNNER -> Kind.RUNNER
        EnemyKind.SCREAMER -> Kind.SCREAMER
        EnemyKind.RIOT_DEAD -> Kind.RIOT
        EnemyKind.BLOATER -> Kind.BLOATER
        EnemyKind.CRAWLER -> Kind.CRAWLER
    }
