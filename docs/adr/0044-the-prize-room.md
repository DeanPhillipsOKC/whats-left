# 0044: Every building has a prize, and only the prize teaches

Date: 2026-12-27
Status: Accepted

**Context.** Searching two rooms and leaving was the best way to play, so there was no reason to go deeper (W-60).

**Decision.**
- `Building.prize` holds the room, what is in it, and whether it is open. It goes in the room of an allowed kind with the most doors between it and the way in. What it holds is fixed in `buildings.json`, because the player is told its name before choosing the building.
- `GameAction.OpenPrize` takes it all, in 1 turn and 2 noise. What does not fit stays on the floor, and whoever sleeps in the room wakes.
- The player is told which ninth of the building it is in: at the back, in the middle or near the front, and left or right. `Engine.roughSpot` says so, and the map draws it with a broken ring until its room is seen.
- `Engine.worth` is what leaving now adds to the score: 1 for two rooms or the prize, and 2 for the prize in a risky building. `Run.prizes` counts the prizes, and a survivor learns one thing for each.
- The end screen says "points", because a building can be worth 2.
- A risky building has 1 more of the dead, not 2. Tough gives 3 health and Light eater 3, not 2, because lessons are rarer now.

**Results,** 1,000 runs by each bot. Quick leaves after two rooms, and Prize goes for the prize. They are the same in every other way.

| Bot | Buildings entered | Score | Died in building 1 |
| --- | --- | --- | --- |
| Careful | 17.5 | 4.1 | 0.3% |
| Greedy | 11.0 | 3.3 | 7.2% |
| Reckless | 4.6 | 2.4 | 28.4% |
| Quick | 11.4 | 4.3 | 1.7% |
| Prize | 14.9 | 4.6 | 3.0% |

The simulator test plays 10,000 runs by each and fails if Prize ever scores less than Quick.

**Consequences.**
- A run saved before this update can't be opened. The raid log is not touched.
- Neither bot gains from a risky building, even though the prize counts double there. Whether it tempts a person is a question for the playtest.
- One run in 1,000 by Prize scored 151. Later buildings stop getting harder at 6 more of the dead. W-61 changes who they are.
