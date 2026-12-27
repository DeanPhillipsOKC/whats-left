package dev.whatsleft.engine

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Skill
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.SkillId
import dev.whatsleft.model.Survivor

/** The most health and stamina a survivor can have, and the slots in their pack. */
data class Limits(val health: Int, val stamina: Int, val packSlots: Int)

internal fun GameContent.limitsOf(survivor: Survivor) = Limits(
    rules.survivor.health + skill(survivor) { health },
    rules.survivor.stamina + skill(survivor) { stamina },
    rules.pack.slots + skill(survivor) { packSlots },
)

/** What everything learned adds up to. */
internal fun GameContent.skill(survivor: Survivor, amount: Skill.() -> Int): Int = survivor.skills.sumOf { skills.getValue(it).amount() }

/**
 * What can be learned now. Every building that counted is worth one lesson, and it is taken before going on. The seed
 * puts all skills in an order for each lesson, and those already learned as often as possible are passed over.
 */
internal fun lessons(state: GameState, content: GameContent): List<SkillId> {
    val learned = state.survivor.skills
    if (learned.size >= state.run.score) return emptyList()
    val random = RandomStream(state.run.seed xor RandomStream(LESSONS + learned.size).nextLong())
    return content.skills.values.map { it to random.nextLong() }.sortedBy { it.second }.map { it.first }
        .filter { skill -> learned.count { it == skill.id } < skill.most }
        .take(content.rules.run.lessonsOffered).map { it.id }
}

/** Keeps these apart from the random numbers of the buildings, which come from the same seed. */
private const val LESSONS = 1_000_000L

/** What raises a limit fills it by as much, so it helps at once. */
internal fun Draft.learn(action: GameAction.Learn, content: GameContent) {
    val skill = content.skills.getValue(action.skill)
    changeSurvivor { it.copy(skills = it.skills + skill.id, health = it.health + skill.health, stamina = it.stamina + skill.stamina) }
    record(GameEvent.SkillLearned(skill.id))
}
