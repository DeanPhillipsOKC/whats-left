# 0034: A run until you die

Date: 2026-12-27
Status: Accepted

**Context.** Dean asked for a game that goes on until you die, and dropped the long playtest because the game "gets boring quick" (W-28). W-46 takes away the end of a run. This replaces the parts of 0020 on the number of buildings, stopping, and making every building at the start.

**Decision: the rules.** The numbers are under `run` in `rules.json`.
- A run ends only when the survivor dies. Stopping is gone, because a run that can be stopped has no stakes.
- After each building there are two to choose from: a usual one, and a risky one with 2 more of the dead and 1 more find in each room. Both differ in type from each other and from the one just left. The number of dead to expect is shown, and it is a range.
- Every 3 buildings, one more of the dead is inside, up to 6 more.
- Going on costs a meal, which gives back 3 health and 5 stamina. The food that is worth the least in a raid goes first. Without food it costs 3 health, and that can kill.
- Every building has at least one meal, behind no locked door. It is in the first room only if every other room is shut off.
- **The score** is the number of buildings left alive after searching at least 2 of their rooms. The button for leaving says when a building would not count yet, and when there is no food.

**Why the score needs searching.** At first every building counted. A bot that only searched the first room and left got as far as careful play (5.3 buildings against 5.9), which is a dull way to win. It scores 0 now, and a test keeps it that way.

**Decision: the seed.** Each place in a run has its own random numbers, made from the run's seed. The two buildings ahead are made on entering the one before. So the same seed and the same choices give the same run, whatever happens inside.

**Decision: the app.** The raid log line has the score. The best score is in its own small file. A story is picked when its building is entered.

**Results,** 5,000 runs by each bot.

| Bot | Buildings entered | Score | Best score | Starved |
| --- | --- | --- | --- | --- |
| Careful | 8.2 | 2.9 | 11 | 54.7% |
| Greedy | 4.9 | 1.5 | 8 | 37.4% |
| Reckless | 1.6 | 0.6 | 11 | 33.9% |

**Consequences.**
- Food is now worth more than stamina, so eating during a raid is a real choice.
- Bots get hurt early and then limp from door to door without searching much. A player may do the same. Fairer fights (W-48) and getting better (W-50) should help, and the numbers here need another look after them.
- `:core:engine` gets later buildings through `NextBuildings`, which `:core:worldgen` fills in, so neither module depends on the other.
- Seeds in the log from before this change no longer give the same buildings.
