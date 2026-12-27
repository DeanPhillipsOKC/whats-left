# 0032: Events that say when and through what

Date: 2026-12-27
Status: Accepted

**Context.** The screen will show an action as it happened (W-38, W-40). The events said what happened in order, but not on which turn. They also left out which door was used, and two rooms can share two doors.

**Decision: changes to `:core:model`.**
- `TurnPassed` marks the start of each turn. What comes before the first one, the action does at once. The noise of the action itself still lands at the end, after everything on the last turn.
- `SurvivorMoved`, `EnemyMoved` and `EnemyAppeared` have `through`, the door or window used.

**Consequences.** No rule and no random draw changed, so every run plays as before. The screen reads both from the events and never works them out for itself. No raids are saved yet, so there are no old events to read.
