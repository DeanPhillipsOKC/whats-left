package dev.whatsleft.probe

import kotlin.random.Random

/** What somebody tries to do, in the words of [TypedActions]. A written choice and a typed action both end up as this. */
data class Deed(val effect: String, val target: String, val difficulty: String, val noise: String)

/** A choice of the written version, with its two outcomes. */
data class WrittenChoice(val label: String, val attempt: Deed, val success: String, val failure: String)

/**
 * W-73: the scene "Try anything". One room, one of the dead on the way, one way out. The rules, odds and results are all
 * here, and are the same for the written version and the one with AI.
 */
class Kitchen(private val random: Random) {
    var health = MOST_HEALTH
        private set
    var steps = 2
        private set
    private var enemyHealth = 2
    private var blocked = false
    private var unhooked = false
    private var joined = false
    var turns = 0
        private set

    enum class End(val words: String) {
        OUT("You are out. Cold air, an alley, and nobody in it."),
        DEAD("It has you, and it does not let go."),
    }

    var end: End? = null
        private set

    private val enemyIsUp get() = enemyHealth > 0

    /** What the player can see now, in both versions. The model is told the same. */
    fun situation(): String = buildList {
        add(if (!enemyIsUp) "The dead one is down." else if (steps == 0) "The dead one is on you, and it won't let you near the door." else "The dead one is $steps ${if (steps == 1) "step" else "steps"} away.")
        add(if (blocked) "The fridge blocks the dining room door." else "Two more shuffle about in the dining room.")
        add(if (unhooked) "The back door is unhooked and stuck. One good push." else "The back door is held by a hook on a chain.")
    }.joinToString(" ")

    /** Three that fit the room as it is now. */
    fun choices(): List<WrittenChoice> = listOf(
        if (unhooked) PUSH else UNHOOK,
        if (enemyIsUp) STAB else CATCH_BREATH,
        if (blocked || !enemyIsUp) BANG else FRIDGE,
    )

    /** Does it, and lets the dead one move. Returns whether it worked, and what happened besides. */
    fun attempt(attempt: Deed): Result {
        check(end == null) { "The scene is over" }
        turns++
        val worked = random.nextInt(100) < oddsOf(attempt)
        val then = mutableListOf<String>()
        if (worked) succeed(attempt, then)
        val comesIn = attempt.noise == "loud" || random.nextInt(100) < WANDERS_IN_PERCENT
        if (end == null && comesIn && !blocked && !joined) {
            joined = true
            if (!enemyIsUp) steps = 2
            enemyHealth = enemyHealth.coerceAtLeast(0) + 2
            then += "One of the others comes in from the dining room."
        } else if (end == null && enemyIsUp) {
            approach(hiding = worked && attempt.effect == "hide", then)
        }
        return Result(worked, then)
    }

    class Result(val worked: Boolean, val then: List<String>)

    /** The door is what the scene is about, so its odds do not depend on what the model thinks of it. */
    private fun oddsOf(attempt: Deed) = when {
        attempt.effect == "open_way" && attempt.target == "back_door" && enemyIsUp && steps == 0 -> DOOR_WHILE_HELD
        attempt.effect == "open_way" && attempt.target == "back_door" && unhooked -> STUCK_DOOR
        attempt.difficulty == "easy" -> 80
        attempt.difficulty == "hard" -> 40
        else -> 65
    }

    private fun succeed(attempt: Deed, then: MutableList<String>) {
        when (attempt.effect) {
            "hurt_enemy" -> if (enemyIsUp) {
                enemyHealth -= if (attempt.difficulty == "hard") 2 else 1
                then += if (enemyIsUp) "It staggers, and keeps coming." else "It goes down and stays down."
            }
            "block_way" -> if (attempt.target == "dining_door") blocked = true
            "open_way" -> if (attempt.target == "back_door") {
                if (unhooked) end = End.OUT else unhooked = true
            }
            // It turns to the noise.
            "make_noise" -> if (enemyIsUp) {
                steps += 2
                then += "It turns toward the noise."
            }
        }
    }

    private fun approach(hiding: Boolean, then: MutableList<String>) {
        if (hiding) {
            steps++
            then += "It loses sight of you."
        } else if (steps > 0) {
            steps--
        } else if (random.nextInt(100) < HIT_PERCENT) {
            health--
            then += "It gets hold of you, and it hurts."
            if (health == 0) end = End.DEAD
        } else {
            then += "It grabs at you and misses."
        }
    }

    companion object {
        const val MOST_HEALTH = 3
        private const val HIT_PERCENT = 70
        private const val STUCK_DOOR = 40
        private const val DOOR_WHILE_HELD = 10
        private const val WANDERS_IN_PERCENT = 25

        private val UNHOOK = WrittenChoice(
            "Unhook the back door", Deed("open_way", "back_door", "medium", "quiet"),
            "The hook comes loose, and the chain drops into your hand.", "Your fingers slip off the hook.",
        )
        private val PUSH = WrittenChoice(
            "Shoulder the back door", Deed("open_way", "back_door", "medium", "normal"),
            "It gives all at once.", "It gives a little, and sticks again.",
        )
        private val STAB = WrittenChoice(
            "Go for its eye with the knife", Deed("hurt_enemy", "shambler", "medium", "normal"),
            "The knife goes in to the handle.", "It turns its head, and you cut only its cheek.",
        )
        private val FRIDGE = WrittenChoice(
            "Roll the fridge against the dining room door", Deed("block_way", "dining_door", "medium", "normal"),
            "It rolls over and stops square against the door.", "One wheel catches on a tile.",
        )
        private val BANG = WrittenChoice(
            "Bang a pan on the stove", Deed("make_noise", "stove", "easy", "loud"),
            "It rings through the whole building.", "The pan slides out of your hand.",
        )
        private val CATCH_BREATH = WrittenChoice(
            "Stand still and listen", Deed("hide", "none", "easy", "quiet"),
            "You breathe, and count to five.", "Your own heart is all you hear.",
        )
    }
}
