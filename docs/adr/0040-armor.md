# 0040: Armor

Date: 2026-12-27
Status: Accepted

**Context.** Dean found combat hard and asked for armor, some of it perhaps crafted (W-23). ADR 0016 lets everything be worn at once, because nothing worn had a drawback.

**Decision.**
- Clothing in `items.json` raises a stat (`wear`), or is `armor`, or both. Armor takes `blocks` off each hit, and a hit still does at least 1. It adds `moreNoise` to sneaking, walking, slipping past, sprinting past and leaving.
- Only one piece of armor is worn at a time, and putting on another takes off the first. Everything else is still worn at once, so the rest of ADR 0016 holds.
- Armor can be taken off, which takes a turn and is not possible in a fight. Other gear cannot, because it still has no drawback.
- The warning before a hit does not say what armor will do. The news after it says what armor stopped.
- One piece is crafted. Boards and rope make board armor. Rope did nothing before, and boards now have two uses to choose from.

| Armor | Off each hit | Noise when moving | Slots | From |
| --- | --- | --- | --- | --- |
| Leather jacket | 1 | +1 | 1 | Bedrooms, break rooms, cells |
| Board armor | 1 | +3 | 2 | Boards and rope |
| Police vest | 2 | +3 | 2 | Squad rooms, evidence rooms |

**Results,** 3,000 runs by each bot. The bots wear the best armor they have, and make some when they have none.

| Bot | Buildings entered, without and with | Runs that wore armor | Damage taken with it in the game | Stopped by armor |
| --- | --- | --- | --- | --- |
| Careful | 12.1 → 12.3 | 34% | 8.2 | 1.1 |
| Greedy | 8.2 → 8.8 | 34% | 12.7 | 2.0 |
| Reckless | 2.5 → 2.6 | 21% | 13.8 | 1.4 |

These are averages over all runs. A run that wore armor had about three times as much stopped.

**Consequences.** The three recipes share `recipePercent`, so boards with nails and tape with nails turn up together less often than before: 13% and 19% of careful runs, from 17% and 27%. Squad rooms got more sleepers and fewer shamblers, because a police station had become too deadly next to the others.

Armor helps those who get hit, and does not move how far a run gets by much, because more runs end in hunger than in a fight. The noise costs the bots nearly nothing. Whether players feel it is a question for W-51.
