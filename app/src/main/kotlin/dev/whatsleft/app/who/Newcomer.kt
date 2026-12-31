package dev.whatsleft.app.who

import dev.whatsleft.app.people.EYES
import dev.whatsleft.app.people.BROWS
import dev.whatsleft.app.people.Beard
import dev.whatsleft.app.people.COATS
import dev.whatsleft.app.people.EYE_COLORS
import dev.whatsleft.app.people.Extra
import dev.whatsleft.app.people.HAIR_COLORS
import dev.whatsleft.app.people.HEADS
import dev.whatsleft.app.people.Hair
import dev.whatsleft.app.people.MOUTHS
import dev.whatsleft.app.people.NOSES
import dev.whatsleft.app.people.SKINS
import dev.whatsleft.app.people.of
import dev.whatsleft.app.raid.Art
import dev.whatsleft.app.raid.nameOf
import dev.whatsleft.content.Background
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Looks
import dev.whatsleft.model.BackgroundId
import dev.whatsleft.model.Features
import dev.whatsleft.model.ItemStack

/** Somebody who begins a new home, as the player made them. */
data class Newcomer(val name: String, val features: Features, val background: BackgroundId)

/** A part of a face that can be changed on its own, and how many of it there are. */
internal enum class Part(val title: String, val count: Int, val of: Features.() -> Int, private val put: Features.(Int) -> Features) {
    HEAD("Head", HEADS.size, { head }, { copy(head = it) }),
    SKIN("Skin", SKINS.size, { skin }, { copy(skin = it) }),
    HAIR("Hair", Hair.entries.size, { hair }, { copy(hair = it) }),
    HAIR_COLOR("Hair color", HAIR_COLORS.size, { hairColor }, { copy(hairColor = it) }),
    EYES_SHAPE("Eyes", EYES.size, { eyes }, { copy(eyes = it) }),
    EYE_COLOR("Eye color", EYE_COLORS.size, { eyeColor }, { copy(eyeColor = it) }),
    BROWS_SHAPE("Brows", BROWS.size, { brows }, { copy(brows = it) }),
    NOSE("Nose", NOSES.size, { nose }, { copy(nose = it) }),
    MOUTH("Mouth", MOUTHS.size, { mouth }, { copy(mouth = it) }),
    AGE("Age", AGES, { age }, { copy(age = it) }),
    DETAIL("Details", Extra.entries.size, { extra }, { copy(extra = it) }),
    COAT("Coat", COATS.size, { coat }, { copy(coat = it) }),

    /** The last, so that the others stay where they are for a woman, who has none. */
    BEARD("Beard", Beard.entries.size, { beard }, { copy(beard = it) });

    /** The next one, or the one before, and around at the end. */
    fun turned(features: Features, by: Int): Features = features.put((features.of() + by).mod(count))
}

/** From young to old. */
internal const val AGES = 4

/** Every part is one that can be drawn. What a later game saved may not be. */
internal val Features.canBeDrawn: Boolean get() = Part.entries.all { it.of(this) in 0..<it.count }

/** Somebody else with the same colors and age, as a woman or a man. */
internal fun Features.withSex(woman: Boolean, seed: Long): Features =
    if (woman == this.woman) this else Features.of(seed, if (woman) Looks.WOMAN else Looks.MAN).copy(skin = skin, eyeColor = eyeColor, hairColor = hairColor, age = age, coat = coat)

internal val Features.looks: Looks get() = if (woman) Looks.WOMAN else Looks.MAN

/** One of the names that go with it, and not the [last] one. */
internal fun GameContent.nameFor(looks: Looks, seed: Long, last: String? = null): String =
    rules.home.names.filter { it.looks == looks && it.name != last }.let { it[seed.mod(it.size)].name }

/** What somebody can have been, in plain words. */
data class Past(val id: BackgroundId, val name: String, val starts: String, val goodAt: String, val picture: Int)

internal fun GameContent.pastOf(background: Background) = Past(
    background.id, background.name, starts = (background.starts.map { nameOf(ItemStack(it.item, it.count)) }.joined() + (background.knows?.let { ". You know ${moves.getValue(it).name}" } ?: "")),
    goodAt = goodAt(background), picture = checkNotNull(Art.of(background.starts.first().item)),
)

internal fun GameContent.goodAt(background: Background): String = with(background) {
    listOfNotNull(
        if (guard == 0) null else if (guard >= rules.fight.guardEnergy) "Guard costs no energy" else "Guard costs $guard less energy",
        if (heals == 0) null else "Patching up heals $heals more",
        if (helpTurns == 0) null else (rules.company.helpTurns - helpTurns).let { "Whoever is down stands after $it ${if (it == 1) "turn" else "turns"}" },
        if (scrap == 0) null else "Building at home takes $scrap less scrap",
        if (meals == 0) null else "Every meal gives $meals more energy",
    ).joinToString(". ")
}

private fun List<String>.joined() = mapIndexed { index, name -> if (index == 0) name else name.lowercase() }.joinToString()
