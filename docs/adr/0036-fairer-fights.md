# 0036: Fairer fights

Date: 2026-12-27
Status: Accepted

**Context.** Dean found the game "fun but really hard": the dead never missed and always did 2, while the survivor missed a lot and did 1 (W-48). The bots also saw less than the player does (W-15).

**Decision: fights.** The numbers are in `rules.json` and `items.json`.
- The dead miss one time in four. A miss still uses up their move, so the next try is a full pace away. The news tells it, and the survivor is seen and heard to dodge.
- Damage is a range on both sides. Shamblers and sleepers do 1 to 3, and runners 1 to 2. Bare hands do 1 to 2 and hit 65% of the time, which takes about 3.5 turns for a shambler and not 5. Every weapon has a range around its old number. Buttons show the range.
- The screen says "About to strike", because a blow is no longer certain.

**Decision: bots.** They see the dead in every room seen so far, as the map shows them. The careful one does not walk into a room to search it while it can see one of the dead in there. On its own this changed almost nothing: it still enters 8.2 buildings and scores 2.9.

**Results,** 5,000 runs by each bot, before and after.

| Bot | Buildings entered | Score | Died in the first building |
| --- | --- | --- | --- |
| Careful | 8.2 → 9.6 | 2.9 → 3.4 | 1.3% → 0.9% |
| Greedy | 4.9 → 6.5 | 1.5 → 2.1 | 12.4% → 7.6% |
| Reckless | 1.6 → 1.9 | 0.6 → 0.8 | 48.2% → 55.9% |

Reckless play dies more often in the first building. That bot only leaves at 2 health, and a single blow can now do 3.

**Rejected.** The dead hitting 60% of the time for 1 to 2. Careful play then entered 11.3 buildings, and a fight cost too little to avoid.

**Consequences.** Fights can now be won without a scratch, by luck. A single blow can also do 3, so being at 3 health or less is dangerous.
