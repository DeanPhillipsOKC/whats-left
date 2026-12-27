# 0033: A timeline for each action

Date: 2026-12-27
Status: Accepted

**Context.** The engine does an action first and then lets its turns pass, so its events come in that order. On the screen a search has to take three turns, with its loot at the end. W-38, W-40, W-41, W-42 and W-44 all need to know what shows when.

**Decision.** `MotionMaker` puts every event the player can notice at a moment, once, and the pictures, sounds and buzzes all read that list (`Motion.beats`).
- Each turn is one stroke. What happened on that turn comes after its stroke and before the next, as in the mockup. Hits come one after another, and then everybody walks at once.
- What the action itself did comes after the last stroke if it takes time in one place (searching, making, using). A blow, a door that gives way and a walk show it at once.
- What the noise did comes next, and loot comes last.
- Events in unseen rooms never get on the list.
- `busy` is the part that a tap finishes. What fades after it, such as footprints, never holds up a tap.

**Consequences.** The order on the screen can differ from the order in the events, but never the outcome. The marks of the turns come from `TurnPassed` (0032). A new kind of event needs a place on the timeline, and one that nobody sees needs to be left out in `isNoticed`.
