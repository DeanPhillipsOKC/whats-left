package dev.whatsleft.engine.home

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.gear.take
import dev.whatsleft.model.GameState
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.SkillId

/**
 * What can be learned now. Every prize is worth one lesson. The seed
 * puts all skills in an order for each lesson, and those already learned as often as possible are passed over.
 */
internal fun lessons(state: GameState, content: GameContent): List<SkillId> {
    val learned = state.survivor.skills
    if (learned.size >= state.survivor.prizes) return emptyList()
    val random = RandomStream(state.home.seed xor RandomStream(LESSONS + learned.size).nextLong())
    return content.skills.values.map { it to random.nextLong() }.sortedBy { it.second }.map { it.first }
        .filter { skill -> learned.count { it == skill.id } < skill.most }
        .take(content.rules.lessonsOffered).map { it.id }
}

/** Keeps these apart from the random numbers of the buildings, which come from the same seed. */
private const val LESSONS = 1_000_000L

/** What raises a limit fills it by as much, so it helps at once. */
internal fun Draft.learn(action: HomeAction.Learn, content: GameContent) {
    val skill = content.skills.getValue(action.skill)
    changeSurvivor { it.copy(skills = it.skills + skill.id, health = it.health + skill.health, energy = it.energy + skill.energy) }
    record(HomeEvent.SkillLearned(skill.id))
}
