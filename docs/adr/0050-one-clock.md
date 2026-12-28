# 0050: One clock, and lying low hides you

Date: 2026-12-28
Status: Accepted. Replaces 0047, and the clock of 0048.

**Context.** Dean "wasn't aware of the clock", and "when you try to lie low they keep coming in from the street" (W-69). There were two clocks in one line, and lying low did nothing about either. [The plan](../survival/PLAN.md), rules 1 to 3, puts one hour in their place.

**Decision.**
- An hour is 10 turns, counted from the door. When it strikes it costs 1 energy, and from the second one on, one of the dead walks in. All of it is in `hour` in `rules.json`. The unused `time` block is gone.
- **Lying low lasts until the hour strikes.** Whether it hides the survivor is worked out before it starts: if the noise will be under 30 by the hour, then for all of that time the dead inside stay where they are and those outside go past, also a runner or a group that noise had drawn. So the button can promise it, and the promise holds.
- If it will be too loud, the button says so. Lying low is still possible, and stops as soon as one of the dead stands in the room.
- It is not possible while one of the dead that can be seen is awake. One that is awake where nobody has looked doesn't take the button away, because that would tell the player about it.
- It no longer needs noise. The hour is reason enough.
- What noise has drawn is shown at the noise bar, with its turns. It is not a clock, because it only runs when the player was loud.
- **New event** in `:core:model`: `ArrivalPassed`, for the dead who were here and found nobody. The state does not change.

**Consequences.** Hiding from hour to hour is safe and costs 1 energy each time. Daylight becomes the real price in W-76.
