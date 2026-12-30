package dev.whatsleft.app.people

import androidx.compose.ui.graphics.Color
import dev.whatsleft.content.Looks
import dev.whatsleft.model.RandomStream

/**
 * What somebody looks like: one number for each part, and woman or man. The same numbers always give the same drawing.
 * The numbers count through the lists below. A new part goes to the end of its list, because these numbers will be saved.
 */
data class Features(
    val woman: Boolean, val head: Int, val skin: Int, val eyes: Int, val eyeColor: Int, val brows: Int, val nose: Int, val mouth: Int,
    val hair: Int, val hairColor: Int, val beard: Int, /** From 0 for young to 3 for old. */ val age: Int, val extra: Int, val coat: Int,
) {
    companion object {
        /** Somebody whose parts go together. [looks] says whether it is a woman, or a coin does. Hair turns gray with age, and dark skin and dark hair go together more often than not. */
        fun of(seed: Long, looks: Looks? = null): Features {
            val dice = RandomStream(seed)
            fun pick(vararg from: Int) = from[dice.nextInt(from.size)]
            fun part(of: List<*>) = dice.nextInt(of.size)
            // Thrown in any case, so that a face that was right before stays as it is.
            val coin = dice.nextInt(2) == 0
            val woman = if (looks == null) coin else looks == Looks.WOMAN
            val age = pick(0, 1, 1, 1, 2, 2, 3)
            val skin = part(SKINS)
            val dark = skin > 3
            // One in ten has hair that most people would not expect.
            val odd = dice.nextInt(10) == 0
            val hair = when {
                woman && odd -> pick(2, 4, 5, 6)
                woman -> pick(7, 7, 8, 8, 8, 9, 9, 9, 10, 10, 11, 11, 13, if (dark) 12 else 7, 15)
                odd -> pick(8, 11, 12, 9)
                else -> pick(0, 0, 1, 1, 2, 2, 2, 3, 3, 3, 6, 6, 4, if (dark) 5 else 2, 14)
            }
            return Features(
                woman, if (woman) pick(0, 0, 1, 3, 4, 4) else pick(0, 2, 2, 3, 5, 5), skin, part(EYES), if (dark) pick(1, 2, 2, 5) else part(EYE_COLORS),
                if (woman) pick(0, 2, 3, 3, 4) else pick(0, 1, 1, 4, 4), part(NOSES), part(MOUTHS), hair,
                hairColor = when {
                    age == 3 -> pick(6, 7)
                    age == 2 && dice.nextInt(2) == 0 -> 6
                    dark -> pick(0, 0, 0, 1)
                    else -> pick(0, 1, 1, 2, 3, 4, 5)
                },
                beard = if (woman || age == 0) 0 else pick(0, 1, 1, 2, 3, 4, 4, 5), age,
                extra = if (woman) pick(0, 0, 0, 1, 1, 3, 3, 4, 6, 6, 6) else pick(0, 0, 0, 1, 2, 2, 3, 3, 4, 4, 5), coat = part(COATS),
            )
        }

        /** Until people choose their own face, it comes from their name, which says in the content whether it is a woman. */
        fun of(name: String, looks: Looks?) = of(name.fold(7L) { sum, letter -> sum * 31 + letter.code }, looks)
    }
}

internal data class Head(val cheek: Float, val jaw: Float, val chin: Float, val low: Float)
internal data class Skin(val light: Color, val dark: Color, val lips: Color)
internal data class Eyes(val open: Float, val wide: Float, val tilt: Float = 0f, val hooded: Boolean = false)
internal data class Brows(val thick: Float, val arch: Float)
internal data class Mouth(val wide: Float, val full: Float)
internal data class Shades(val base: Color, val second: Color)

internal enum class Hair { BALD, SHAVED, SHORT, SIDE_PART, CURLS, AFRO, UNDERCUT, BOB, LONG, WAVES, BUN, PONYTAIL, LOCS, BRAIDS, BEANIE, HEADSCARF }
internal enum class Beard { NONE, STUBBLE, MUSTACHE, GOATEE, SHORT, FULL }
internal enum class Extra { NOTHING, FRECKLES, SCAR, GLASSES, DIRT, PLASTER, EARRING }

/** Oval, round, square, long, heart and broad. */
internal val HEADS = listOf(Head(52f, 42f, 15f, 244f), Head(56f, 52f, 20f, 236f), Head(54f, 56f, 27f, 243f), Head(48f, 41f, 16f, 256f), Head(55f, 36f, 11f, 245f), Head(59f, 56f, 24f, 248f))

internal val SKINS = listOf(
    Triple(0xEDC3A6, 0xC07F62, 0xB4644E), Triple(0xDDA683, 0xA9684C, 0x9E5442), Triple(0xC99A6B, 0x8F6040, 0x8E4F3C), Triple(0xB9804F, 0x80502F, 0x7E4030),
    Triple(0x96613D, 0x633B24, 0x6B2F26), Triple(0x74472D, 0x48291A, 0x5A2620), Triple(0x5E3A29, 0x39221A, 0x43201C),
).map { (light, dark, lips) -> Skin(rgb(light), rgb(dark), rgb(lips)) }

/** Almond, round, narrow, upturned, tired and hooded. */
internal val EYES = listOf(Eyes(8f, 16f), Eyes(11f, 14f), Eyes(5.5f, 17f), Eyes(7.5f, 16f, -3f), Eyes(6.5f, 15.5f, 3f), Eyes(6.5f, 16f, hooded = true))
internal val EYE_COLORS = listOf(0x5C6B4E, 0x5B3A22, 0x33221A, 0x5F7F95, 0x7B8286, 0x86652F).map(::rgb)

/** Soft, thick, thin, arched and straight. */
internal val BROWS = listOf(Brows(4.5f, 0f), Brows(8f, 0f), Brows(2.8f, -2f), Brows(4.5f, -6f), Brows(6f, 4f))

/** Straight, wide, hooked, button, long and broken. */
internal val NOSES = listOf(
    "M176 168Q170 190 172 196Q178 202 187 198", "M174 170Q170 188 163 195Q166 203 174 200Q181 205 188 200Q197 203 198 194", "M176 164Q164 180 168 196Q176 206 187 200",
    "M170 192Q172 201 180 201Q189 201 191 192", "M175 160Q168 192 169 203Q177 210 189 204", "M178 162Q172 172 179 180Q170 190 171 198Q179 205 189 199",
)

/** Even, full, wide, small and thin. */
internal val MOUTHS = listOf(Mouth(17f, 0f), Mouth(16f, 5f), Mouth(23f, 1f), Mouth(12f, 3f), Mouth(19f, -1f))

/** Black, dark brown, auburn, light brown, blond, red, gray and white. */
internal val HAIR_COLORS = listOf(
    0x2B2523 to 0x4A403C, 0x4A2C22 to 0x7A4B38, 0x6E3420 to 0xA05A38, 0x7B5636 to 0xA67E54, 0xB08A4A to 0xDDBB78, 0x994220 to 0xCC6C38, 0x84817B to 0xB4B0A8, 0xC9C5BB to 0xEFECE3,
).map { (base, second) -> Shades(rgb(base), rgb(second)) }

/** Army green, denim, rust, mustard, charcoal, plum and sand, each with the color of its scarf. */
internal val COATS = listOf(
    0x5E6950 to 0x9C4A34, 0x46607A to 0xC9A24B, 0x8A4A36 to 0xD9D2BF, 0xA67C33 to 0x3F5550, 0x43464D to 0xA5553F, 0x624A62 to 0xC9B38A, 0xA8946E to 0x5B6E72,
).map { (base, second) -> Shades(rgb(base), rgb(second)) }
