package dev.whatsleft.model

import kotlinx.serialization.Serializable

// Things in the world, numbered by the code that creates them.

@Serializable
@JvmInline
value class SurvivorId(val value: Int)

@Serializable
@JvmInline
value class BuildingId(val value: Int)

@Serializable
@JvmInline
value class RoomId(val value: Int)

@Serializable
@JvmInline
value class PassageId(val value: Int)

@Serializable
@JvmInline
value class EnemyId(val value: Int)

// Presets, named in the content files.

@Serializable
@JvmInline
value class BuildingTypeId(val value: String)

@Serializable
@JvmInline
value class RoomTypeId(val value: String)

@Serializable
@JvmInline
value class FurnitureId(val value: String)

@Serializable
@JvmInline
value class ItemTypeId(val value: String)

@Serializable
@JvmInline
value class RecipeId(val value: String)

@Serializable
@JvmInline
value class SkillId(val value: String)

/** A blow that not everybody can do. */
@Serializable
@JvmInline
value class MoveId(val value: String)

/** Something to do at home. */
@Serializable
@JvmInline
value class JobId(val value: String)

/** Something to read at home. */
@Serializable
@JvmInline
value class BookId(val value: String)

/** What somebody was before all this. */
@Serializable
@JvmInline
value class BackgroundId(val value: String)

/** A part of the town. */
@Serializable
@JvmInline
value class NeighborhoodId(val value: String)
