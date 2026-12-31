package dev.whatsleft.model

import kotlinx.serialization.Serializable

/**
 * What somebody looks like: one number for each part, and woman or man. The same numbers always give the same drawing. They count through the lists
 * of the drawings, which are in the app. A new part goes to the end of its list, because these numbers are saved.
 */
@Serializable
data class Features(
    val woman: Boolean, val head: Int, val skin: Int, val eyes: Int, val eyeColor: Int, val brows: Int, val nose: Int, val mouth: Int,
    val hair: Int, val hairColor: Int, val beard: Int, /** From 0 for young to 3 for old. */ val age: Int, val extra: Int, val coat: Int,
) {
    companion object
}
