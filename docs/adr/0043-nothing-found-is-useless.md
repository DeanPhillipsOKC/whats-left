# 0043: Everything found does something, and hunger never kills

Date: 2026-12-27
Status: Accepted

**Context.** Three things to find did nothing (flashlight, screwdriver, antiseptic) and antibiotics waited for a rule that is not built. Hunger could end a run between buildings, in a menu. Between noise 30 and 70 nothing new happened (W-59).

**Decision.**
- `items.json` has a new field, `help`, for what works just by being in the pack.
  - **Flashlight, `light`:** every room behind an open door or window of the one you are in is seen, with the dead in it. It takes no turn and has no button. A button would have been a third one for each door, and nobody would ever choose not to look.
  - **Screwdriver, `pick_lock`:** the Unlock button works without the key, in 3 turns and 2 noise. It is the same action as with the key, so nothing in the saved game changes. The key is used when both are there.
- Antiseptic gives back 1 health. Antibiotics stay in `items.json`, but no room holds them until survivors want them.
- Going hungry costs up to 3 health and stops at 1. `RaidStatus.STARVED` is gone from the model. The journal still reads old lines about starving.
- At noise 45 one runner heads for the nearest entrance and is there in 5 turns. It is a new `ArrivalKind.RUNNER` in the model, so the screen can say what is coming.

**Results,** 1,000 runs by each bot.

| Bot | Buildings entered, before and after | Score, before and after | Damage taken, before and after |
| --- | --- | --- | --- |
| Careful | 12.3 → 18.9 | 3.7 → 4.4 | 8.2 → 11.3 |
| Greedy | 8.8 → 11.2 | 2.6 → 2.9 | 12.7 → 15.5 |
| Reckless | 2.6 → 3.1 | 1.4 → 1.5 | 13.8 → 15.2 |

A bot at 1 health now walks in and out of buildings while it looks for food, which is why it enters many more than it scores. Bots also drop a spare of something they already wear or hold. Before, a pack full of headlamps sent them in circles.

**Consequences.**
- A run saved before this update may start again at the door of its building.
- Walking in and out of front doors never ends a run, but it scores nothing either.
- A church now has 2 or 3 of the dead instead of 1 to 3, because it was getting much safer than the other buildings.
