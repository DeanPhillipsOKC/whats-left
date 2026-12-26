# 0006: Moving, searching and noise

Date: 2026-12-26
Status: Accepted

**Context.** W-05 adds `reduce`. The design gives most costs and the three noise thresholds, but not the costs of unlocking and leaving, how a fast search finds half, what a full pack does, or how a drawn group is saved.

**Decision.**
- `reduce(state, action, random)` belongs to an `Engine` that is built with the content. It returns the new state and the events. `legalActions(state)` lists every possible action, and `reduce` refuses anything else.
- Changes to `:core:model`: a raid has a list of `arrivals`, each with a kind, an exit and a turn. An arrival stays in the list after it gets there. New events are `ArrivalExpected`, `ArrivalReached` and `ItemLeftBehind`.
- Noise falls while an action's turns pass, and the action's own noise lands at the end. Arrival times count from there.
- A threshold is crossed when noise is below it before an action and at or above it after. Falling below and rising again is a new crossing. A building is only swarmed once.
- Distance is counted in rooms, and shut doors do not muffle noise. The nearest entrance is any door or window to the street, measured from the survivor when the threshold is crossed. On a tie, the lowest id wins.
- Unlocking costs 1 turn and 1 noise, and the key is kept. Leaving costs 1 turn and 3 noise, the same as walking. Both are first guesses in `rules.json`.
- Forcing a door always works if the survivor has the stamina. A braced door can only be forced.
- A fast search finds each item with a 50% chance. A careful search can follow it to find the rest. No other repeat search is allowed.
- Found items go straight into the pack. What does not fit stays in the room.

**Consequences.** Arrivals are only times and places so far. W-07 turns them into enemies, decides the size of a group, and decides what a contested exit does to someone leaving. Until then leaving is always allowed. Combat actions are never legal until W-07. A full pack cannot be sorted out during a raid until W-12.
