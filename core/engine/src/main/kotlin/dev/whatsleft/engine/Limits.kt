package dev.whatsleft.engine

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Skill
import dev.whatsleft.model.Survivor

/** The most health and energy a survivor can have, and the slots in their pack. */
data class Limits(val health: Int, val energy: Int, val packSlots: Int)

internal fun GameContent.limitsOf(survivor: Survivor) = Limits(
    rules.survivor.health + skill(survivor) { health },
    rules.survivor.energy + skill(survivor) { energy },
    rules.pack.slots + skill(survivor) { packSlots },
)

/** What everything learned adds up to. */
internal fun GameContent.skill(survivor: Survivor, amount: Skill.() -> Int): Int = survivor.skills.sumOf { skills.getValue(it).amount() }
