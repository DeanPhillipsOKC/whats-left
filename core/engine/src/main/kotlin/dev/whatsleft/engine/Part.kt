package dev.whatsleft.engine

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemCount
import dev.whatsleft.content.Span
import dev.whatsleft.engine.combat.CombatPart
import dev.whatsleft.engine.gear.GearPart
import dev.whatsleft.engine.home.HomePart
import dev.whatsleft.engine.raid.RaidPart
import dev.whatsleft.engine.town.TownPart
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Neighborhood
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.RandomStreams
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.modules.subclassesOfSealed
import kotlin.reflect.KClass

/** Where you are, which decides what each part has to offer. */
internal enum class Moment { HOME, RAID, FIGHT, OVER }

/** What the rules can use while an action is carried out. [before] is the state from before anything was paid for it. */
internal class Turn(val content: GameContent, val neighborhood: Neighborhood, val random: RandomStreams, val before: GameState)

/** The [hours] and the [noise] of something done at home, and what is gone after it. */
internal data class Effort(val hours: Int, val noise: Int = 0, val uses: List<ItemCount> = emptyList())

/**
 * One part of the game, with its own actions of the type [A], what they cost, and what they do. The engine asks the part that an
 * action belongs to, and knows none of them by name. A new action needs nothing outside its part, and a new part only its place in [PARTS].
 */
internal abstract class Part<A : GameAction>(private val type: KClass<A>) {
    /** How its actions and events are written down. */
    abstract val written: SerializersModule

    /** What it keeps when the app is closed at home. */
    open val saved: List<Piece<*>> = emptyList()

    fun has(action: GameAction): Boolean = type.isInstance(action)

    /** Everything of this part that can be done now. The bots choose by the order, so a new action changes what they do. */
    abstract fun offers(moment: Moment, state: GameState, content: GameContent): List<A>

    /** Whether [action] can be done now. Only a part with too many actions to list them all in [offers] has its own answer. */
    open fun allows(action: A, moment: Moment, state: GameState, content: GameContent): Boolean = action in offers(moment, state, content)

    /** The turns it takes in a building, and the noise it makes there. */
    open fun cost(action: A, state: GameState, content: GameContent): ActionCost = ActionCost(turns = 0, noise = 0)

    /** What it takes at home. */
    open fun effort(action: A, state: GameState, content: GameContent): Effort = Effort(hours = 0)

    /** The energy it takes, and the health that pays for what is missing. */
    open fun price(action: A, state: GameState, content: GameContent): Price = Price(energy = 0, health = 0)

    /** What it is paid for, or null when the price is taken by its own rules. */
    open fun toll(action: A): Toll? = Toll.DEED

    /** The chance that it works, as a percentage, or null when it always does. */
    open fun chance(action: A, state: GameState, content: GameContent): Int? = null

    /** What it does to one of the dead if it hits, or null when it isn't meant to. */
    open fun damage(action: A, state: GameState, content: GameContent): Span? = null

    /** The door or window it leads through, or null when you stay where you are. */
    open fun through(action: A): PassageId? = null

    /** What it does, once it is paid for and before any time has passed. */
    abstract fun Draft.perform(action: A, turn: Turn)
}

/** All parts of the game, in the order in which they offer their actions. */
internal val PARTS: List<Part<*>> = listOf(RaidPart, CombatPart, HomePart, TownPart, GearPart)

/** The one JSON format for a game that goes on, its actions and its events. An unknown or missing field is an error, not a guess. */
val GameJson: Json = jsonOf(PARTS)

internal fun jsonOf(parts: List<Part<*>>) = Json {
    serializersModule = SerializersModule {
        include(jsonForEvents<SharedEvent>())
        parts.forEach { include(it.written) }
    }
}

/** Every action of type [A] and every event of type [E], also those that are added later. */
internal inline fun <reified A : GameAction, reified E : GameEvent> jsonFor(): SerializersModule = SerializersModule {
    @OptIn(ExperimentalSerializationApi::class)
    polymorphic(GameAction::class) { subclassesOfSealed<A>() }
    include(jsonForEvents<E>())
}

internal inline fun <reified E : GameEvent> jsonForEvents(): SerializersModule = SerializersModule {
    @OptIn(ExperimentalSerializationApi::class)
    polymorphic(GameEvent::class) { subclassesOfSealed<E>() }
}
