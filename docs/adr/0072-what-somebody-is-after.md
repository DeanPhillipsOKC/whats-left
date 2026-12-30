# 0072: What somebody is after

Date: 2026-12-30
Status: Replaced by [0075](0075-one-choice-a-turn.md)

**Context.** Whatever was more than a turn away couldn't be chosen, so Dean had to look for a spot on the floor that happened to be near enough ([W-110](../backlog/items/W-110.md)). The journal has to replay what is done on the way, so the core has to know about it.

**Decision.**

- **`Stand.goal` is what somebody is on their way to do.** It is the action itself, such as "strike this one", or null. Everybody inside has at most one.
- **`GoFor` is one more leg of the way, `GiveUp` lets go of it.** In a fight `GoFor` walks as far as this turn goes and then stops. Out of a fight it walks all the way and does it. The same rules check, price and do the action as from close by: they are asked about a state in which the person stands there already.
- **`GoFor(guarded)`** keeps an action to guard with if somebody would bite them where they get to. If not, it is only a walk, and free.
- **The place to stand is worked out again every turn,** so it follows one of the dead that moves. If the living or the dead are in the way, they come as close as they can.
- **A turn of a fight is over once nobody has an action left.** Nobody has to tap "End turn" for that. Since bites can then come right after any button, each button shows what they will take. `Engine.bitesAfter` plays the action through without dice, for both ways that it can end.
- **A walk stops if the way got longer by more than 6 steps** (`Interruption.DETOUR`).

**Consequences.** The goal has a default, so older saves open. Raids that were recorded before replay differently, because turns end by themselves, so a raid in progress starts again at its door.
