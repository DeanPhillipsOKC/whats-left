# 0051: A home and days, in a save of its own

Date: 2026-12-28
Status: Accepted. Replaces the score and the road of [0048](0048-turns-cost-energy.md), and the choice of two buildings.

**Context.** Step 2 of [the plan](../survival/PLAN.md) gives the survivor a place to come back to. It has to last through every update, also when the rules of a raid change. W-75 (the save) and W-76 (the home) were built as one change, because without a home there was nothing to save.

**Decision.**
- **Model:** `GameState.run` is now `home`: the seed, the day, the hours used today, the stash, the day on which each place was searched, and the places to go today. The prizes of a life moved to the survivor, whose skills they pay for. New actions: `Sleep`, `GoOut`, `PutAway`, `TakeAlong`. New events: `HoursPassed`, `DayBegan`, `ItemPutAway`, `ItemTakenAlong`. A building knows its `meal`: what it is, and the room. There is no score.
- **The day** has 10 hours. The road takes 1 each way, and an hour inside that has begun counts as a whole one. It is counted once, on the way out, so nothing inside has to know about the day. After dark two walk in each hour.
- **Danger** has a number of its own, apart from the day, so that a new survivor can start with less of it (rule 25).
- **Places:** there are 3 of each type in town, 24 in all. A place is always the same building, made from the seed, its number and the day it was last searched. One of each three is risky. Three are offered each morning, never one that was searched less than 5 days ago.
- **The night is safe**, and hunger in it never takes the last health.
- **The save:** `home.txt` holds the home as plain names and numbers with a version, not as the game state itself. A missing field gets its default, an item the game no longer has is left out, and a value that is too high is lowered. A field never changes its meaning. If that can't be avoided, the version goes up and the old one is translated. A file for every version that was ever installed is kept in `app/src/test/resources/homes/`, and a test opens them all.
- **The raid** stays in `run.txt`, as a door and the actions after it. If the actions no longer fit after an update, the survivor is back at the door. If the door doesn't either, they are back home, as they were before they left. The home is only written once a raid is over, so a raid can never damage it.
- A home that can't be read at all is moved aside and never deleted.
- **Records:** the longest life is in `days.txt`. The old best score stays on the phone and is no longer shown. Old lines of the raid log can still be read.

**Consequences.** Leaving early always works out, because nothing has to "count" any more. Until W-80, a death starts a new home. The survivor loses health for good only in a raid.
