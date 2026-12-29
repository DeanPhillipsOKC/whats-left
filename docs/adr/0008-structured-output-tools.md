# 0008: Build tools for structured output

Date: 2026-12-26
Status: Replaced by [0056](0056-no-ai.md)

**Context.** Structured output needs `genai-schema-compiler`, which runs through KSP. Neither was in the stack table, so W-02 left the choice to Dean.

**Decision.** Dean approved both on 2026-12-26. For now only `:tools:probe` uses them, on the design's `EncounterDraft` type. `:platform:nano` can use the same version catalog entries when it gets code.

**Consequences.** Both run only while building, so neither ships in the app. The KSP version has to keep up with Kotlin upgrades. W-13 measured the speed and format of structured replies.
