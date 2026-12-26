package dev.whatsleft.probe

import com.google.mlkit.genai.schema.annotations.Generable
import com.google.mlkit.genai.schema.annotations.Guide

/** The reply shape from docs/architecture.md. W-13 asks the phone to fill it in. */
@Generable
data class EncounterDraft(
    @Guide(description = "What the survivor sees. Two or three sentences, present tense.")
    val scene: String,
    @Guide(description = "The choices offered", minItems = 2, maxItems = 4)
    val choices: List<ChoiceDraft>,
    @Guide(description = "Facts this scene relies on", enumValues = ["F1", "F2", "F3", "F4", "F5", "F6"])
    val usedFacts: List<String>,
)

@Generable
data class ChoiceDraft(
    @Guide(description = "Button text, at most six words") val label: String,
    @Guide(description = "Slot of the effect", enumValues = ["A", "B", "C", "D", "E", "F"])
    val effect: String,
    @Guide(description = "One sentence if it works") val success: String,
    @Guide(description = "One sentence if it fails") val failure: String,
)
