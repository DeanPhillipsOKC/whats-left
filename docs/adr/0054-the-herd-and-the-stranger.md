# 0054: The herd, the next stranger, and the end of a home

Date: 2026-12-28
Status: Accepted. Replaced in part by 0057: the herd. The stranger stays.

**Context.** Step 2 of [the plan](../survival/PLAN.md), rules 19 to 26, gives the week something to get ready for, and lets a home outlive whoever lives in it.

**Decision.**
- **Model:** `Home` has the day of the next herd, how many it has seen, the herd itself during that night, who lived there before, since when the survivor does, and whether it is lost. New actions `FaceHerd`, `HoldFence`, `Flee` and `MoveIn`. New events for what happens at the fence, to the home, and when somebody moves in.
- **The night takes the place of sleep.** On that day nobody can sleep, and "Wait for dark" is under the bed. The other visitors stay away.
- **Who comes where follows from the seed and the day,** so opening the app again changes nothing. Every side gets its share, and the last ones get there one turn before dawn.
- **What the dead leave** is a machete, a combat vest and a trauma kit, in that order for whatever the home doesn't have. A test checks that no building has them.
- **Any death damages the home,** also one in a building. The pack of somebody who dies at the fence stays at home. The pack of somebody who dies outside is gone.
- **A death is not the end of the game state.** `MoveIn` is the one thing the dead allow, until there are no boards and no things left. Then nothing is legal, and the home is lost.
- **A stranger** has a new name, full health and nothing else. Skills and books go with the one who had them. The work that went into a weapon in the stash stays in it.
- **The save** is version 3. A home from before it has a whole week until its first herd. Health can be 0 in it, so closing the app never brings anybody back.
- **The number for the title screen** is the longest that one person lived, not the age of the home.

**Consequences.** The days until the herd are not on the screen in a building, where the clock is the hour. They are on the page where a place is picked.
