# 0053: Scrap, and what is built from it

Date: 2026-12-28
Status: Accepted. Replaced in part by 0057: what the night does to the fence, and what a propane tank is for.

**Context.** Step 2 of [the plan](../survival/PLAN.md), rules 7, 12 and 13, needs something to look for in every room and a use for it at home.

**Decision.**
- **Model:** new actions `BreakUp`, `BuildBench`, `Improve`, `Make` and `Fortify`, the last four with a quiet and a loud way. New events `ScrapChanged`, `WeaponImproved`, `ItemMade` and `FenceBuilt`. `Survivor.honed` counts how often each weapon was worked on, in place of only whether it was.
- **Scrap is an item,** so it is found, carried and saved like all others. Items have a new number, `perSlot`, for how many share a slot. It takes room in the pack in a raid, goes to the stash on the way in, and is counted in the pack and the stash together.
- **The bench is a thing of the home,** like a grill, so the death of a survivor can take it (rule 24).
- **One limit for a weapon:** twice, whether at home or on the bench in a hardware store. A weapon in the stash can be improved too.
- **What is made goes to the stash.** Breaking something up takes no time.
- **The save** stays at version 2. A weapon stands in the list once for each time it was improved, so older homes read the same.

**Consequences.** Any later recipe for home is one line in `rules.json`.
