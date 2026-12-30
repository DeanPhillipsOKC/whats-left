package dev.whatsleft.app.raid

import dev.whatsleft.content.Alarm
import dev.whatsleft.content.Bell
import dev.whatsleft.content.Bench
import dev.whatsleft.content.Lever
import dev.whatsleft.engine.SharedEvent
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.engine.gear.GearEvent
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.indoors.IndoorEvent
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.model.DoorState
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.Pace
import kotlin.random.Random

/** Everything that has a sound. [id] starts the names of its files, and [volume] is its place in the mix. */
enum class Moment(val id: String, val volume: Float) {
    STEP("step", 0.4f),
    SNEAK("soft", 0.35f),
    SEARCH("rustle", 0.55f),
    BREAK("slam", 1f),
    GLASS("glass", 0.9f),
    UNLOCK("key", 0.5f),
    GROAN("groan", 0.7f),
    SCREAM("scream", 0.95f),
    CLANK("clank", 0.6f),
    GURGLE("gurgle", 0.65f),
    RASP("rasp", 0.6f),
    BURST("burst", 0.9f),
    BELL("bell", 0.95f),
    ALARM("alarm", 0.6f),
    LEVER("lever", 0.8f),
    BLAST("blast", 1f),
    DRAG("scrape", 0.45f),
    HIT("thump", 0.85f),
    MISS("whoosh", 0.4f),
    SHOVE("shove", 0.65f),
    KILL("down", 0.7f),
    HURT("hurt", 0.85f),
    DANGER("drum", 0.9f),
    FIND("loot", 0.45f),
    SHOT("gun", 1f),
    WEAK("heart", 0.8f),
    ESCAPE("air", 0.7f),
    DEATH("out", 0.85f),
}

/** [moment] is heard at [at]. [far] is behind a wall. [level] is 1, 2 or 3 for noise that passes a mark, and picks the drum. */
data class Cue(val at: Int, val moment: Moment, val far: Boolean = false, val level: Int = 0)

/** One for each of the highest marks. Any mark below those shares the softest. */
private const val DRUMS = 3

/** The same sound this close together is heard once. A crowd is not louder than one of them. */
private const val TOGETHER = 100

/** What there is to hear in a motion, in order. It comes from what the player sees move, so it never tells more. */
fun soundsOf(motion: Motion, marks: List<NoiseMark>): List<Cue> {
    val cues = buildList {
        if (motion.action !is IndoorAction.AtDoor) for (dig in motion.digs) add(Cue(dig.start, Moment.SEARCH))
        for (leg in motion.survivor) {
            val sneaks = (motion.action as? FightAction.Walk)?.pace == Pace.SNEAK
            // One for each step of half a square, but not faster than anybody walks.
            for (at in leg.start until leg.end step if (sneaks) 260 else 170) add(Cue(at, if (sneaks) Moment.SNEAK else Moment.STEP))
        }
        motion.attack?.let { attack ->
            add(Cue(attack.at, if (attack.shot) Moment.SHOT else if (!attack.lands) Moment.MISS else if (attack.shove) Moment.SHOVE else Moment.HIT))
        }
        for (flight in motion.flights) if (flight.breaks) add(Cue(flight.end, Moment.GLASS))
        for (beat in motion.beats) for (moment in momentsOf(beat, motion)) {
            val passed = (beat.event as? RaidEvent.NoiseThresholdCrossed)?.let { event -> (DRUMS - marks.count { it.at > event.threshold }).coerceAtLeast(1) } ?: 0
            add(Cue(beat.at, moment, beat.far || beat.event is RaidEvent.BoardsStruck && moment == Moment.BREAK && beat.event.left > 0, passed))
        }
        motion.weakens?.let { add(Cue(it, Moment.WEAK)) }
    }
    // The nearest and the loudest one stays.
    val kept = mutableListOf<Cue>()
    for (cue in cues.sortedWith(compareBy({ it.far }, { -it.level }))) {
        if (kept.none { it.moment == cue.moment && it.at - cue.at in -TOGETHER..TOGETHER }) kept += cue
    }
    return kept.sortedBy { it.at }
}

private fun momentsOf(beat: Beat, motion: Motion): List<Moment> = when (val event = beat.event) {
    is RaidEvent.DoorChanged -> listOfNotNull(
        when {
            event.to == DoorState.BROKEN -> Moment.BREAK
            event.to == DoorState.UNLOCKED -> Moment.UNLOCK
            else -> null
        },
    )
    is RaidEvent.BoardsStruck, is RaidEvent.DoorShut -> listOf(Moment.BREAK)
    is RaidEvent.WindowBroken -> listOf(Moment.GLASS)
    is IndoorEvent.DeadCameIn -> listOf(voiceOf(event.kind))
    is IndoorEvent.DeadHeard, is FightEvent.DeadNoticed -> listOf(voiceOf(motion.kinds[event.dead()]))
    is IndoorEvent.PulledOver -> listOf(Moment.BREAK)
    is IndoorEvent.BoardsPutUp, is RaidEvent.BoardsTakenDown -> listOf(Moment.SHOVE)
    is RaidEvent.FeatureUsed -> when (motion.building) {
        is Bell -> listOf(Moment.BELL)
        is Lever -> listOf(Moment.LEVER)
        is Alarm -> listOf(Moment.BREAK)
        else -> emptyList()
    }
    is RaidEvent.AlarmRang -> listOf(Moment.ALARM)
    is RaidEvent.RoomBurned -> listOf(Moment.BLAST)
    is IndoorEvent.DeadScreamed -> listOf(Moment.SCREAM)
    is FightEvent.DeadBurst -> listOf(Moment.BURST)
    is FightEvent.DeadHurt -> listOfNotNull(if (event.dies) Moment.KILL else if (event.damage == 0) Moment.CLANK else null)
    is FightEvent.DeadFell -> listOf(Moment.KILL)
    is FightEvent.DeadWalked -> if (beat.far) listOf(Moment.DRAG) else listOf(Moment.DRAG, voiceOf(motion.kinds[event.target]))
    is FightEvent.Thrown -> listOf(Moment.MISS)
    is FightEvent.PersonBitten -> listOf(if (event.damage > 0) Moment.HURT else Moment.CLANK)
    is FightEvent.PersonHurt -> listOf(Moment.HURT)
    is FightEvent.BiteStopped -> listOf(Moment.SHOVE)
    is FightEvent.PersonFell -> listOf(Moment.DEATH)
    is IndoorEvent.PersonLeft -> listOf(Moment.ESCAPE)
    is FightEvent.DeadHeld -> emptyList()
    is FightEvent.PersonCalled -> listOf(Moment.SHOVE)
    is RaidEvent.NoiseThresholdCrossed -> listOf(Moment.DANGER)
    is RaidEvent.ItemFound, is GearEvent.ItemTaken, is SharedEvent.SurvivorRestored, is GearEvent.ItemHeld, is GearEvent.ItemWorn, is GearEvent.ItemTakenOff -> listOf(Moment.FIND)
    else -> emptyList()
}

/** Each new kind can be told by ear. A screamer groans until it sees somebody. */
private fun voiceOf(kind: EnemyKind?) = when (kind) {
    EnemyKind.RIOT_DEAD -> Moment.CLANK
    EnemyKind.BLOATER -> Moment.GURGLE
    EnemyKind.CRAWLER -> Moment.RASP
    else -> Moment.GROAN
}

/** One file to play, with a little change so that it never sounds quite the same. [rate] is speed and pitch together. */
data class Take(val file: String, val volume: Float, val rate: Float)

private const val VARY_PITCH = 0.05f
private const val VARY_VOLUME = 0.12f

/** How loud something behind a wall is. Its file is muffled already. */
private const val THROUGH_A_WALL = 0.45f

/**
 * Picks a version of a sound from [files], called moment-set-take.ogg. The game never sees [random], so a sound
 * can't change what happens.
 */
class Shuffle(files: List<String>, private val random: Random) {
    private val last = mutableMapOf<Moment, String>()
    private val versions = files.groupBy { it.substringBefore('-') }

    fun pick(cue: Cue): Take? {
        val all = versions[cue.moment.id].orEmpty()
        val muffled = all.filter { it.endsWith(FAR) }
        val near = all - muffled.toSet()
        val fitting = if (cue.far && muffled.isNotEmpty()) muffled else near
        val wanted = if (cue.moment == Moment.DANGER) fitting.filter { it.removeSuffix(OGG).endsWith("-${cue.level}") } else fitting
        val file = wanted.filter { it != last[cue.moment] }.ifEmpty { wanted }.randomOrNull(random) ?: return null
        last[cue.moment] = file
        fun vary(by: Float) = 1 + by * (random.nextFloat() * 2 - 1)
        val volume = cue.moment.volume * (if (cue.far) THROUGH_A_WALL else 1f) * vary(VARY_VOLUME)
        return Take(file, volume.coerceAtMost(1f), vary(VARY_PITCH))
    }

    private companion object {
        const val OGG = ".ogg"
        const val FAR = "-far.ogg"
    }
}

/** Where sounds come out. */
interface Speaker {
    fun play(cue: Cue)

    /** Everything that is still heard stops. */
    fun hush()
}

object Silence : Speaker {
    override fun play(cue: Cue) = Unit
    override fun hush() = Unit
}
