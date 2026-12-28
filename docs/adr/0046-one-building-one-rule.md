# 0046: One building, one rule

Date: 2026-12-28
Status: Accepted

**Context.** The kinds of buildings have different rooms and loot, but are played the same way (W-62). The table in [the architecture](../architecture.md) has the eight rules.

**Decision.** Each entry in `buildings.json` has one `feature`, with its line of text and its numbers. In the model:

- `Building.feature` says which room it is in and whether it is used up. `GameAction.UseFeature` uses it.
- `Room.under` marks a cellar. It has the same area as the room above, and an ordinary door leads down to it, so walking, noise and the dead need no rules of their own.
- `Survivor.honed` holds the weapons that were worked on. A weapon that is left behind loses it.
- New events: `FeatureUsed`, `AlarmRang`, `RoomBurned` and `EnemyFreed`.

**Details worth knowing**

- A bell is a lure without noise of its own, because ringing it already made the noise. It wakes everybody but a hidden crawler.
- The dead in the three cells of the police station are still asleep when the lever opens them. Pulling it on sight is a bad deal: bots that did died there about twice as often. So the bots pull it only when forcing the prize would get too loud, and then they die there a little less often (greedy: 13.1% against 14.1%). **Watch for this in a playtest:** it is the rule most likely to need another look.
- The clinic has 2 extra sleepers. With 3, bots that head for the prize died there in 17% of raids, against 10% before.
- The test that no building is far deadlier than the first three now allows the clinic 1.5 times as much, because its ward is meant to hurt, and the police station 1.2 times, because it has the best prize and forcing the locker is loud. In a first building, a greedy bot dies there in 11% of raids, against 6 to 7% in the first three.
- From the cellar the kitchen can't be seen, and from anywhere else the cellar can't. So the map, the news and the sounds leave out whatever happens there.
- No key and no recipe set is ever only in the cellar, which stays optional.
- Shooting in the middle of the gas takes a longer press, and the button says why.
- The icons for the bell, lever, alarm, bench and gas were drawn by code to match the painted ones. Dean can replace them.

**Results.** Whole runs, 1,000 by each bot, on the same seeds:

| Bot | Entered, not using them | Entered, using them | Score, not using them | Score, using them |
| --- | --- | --- | --- | --- |
| Careful | 13.5 | 13.4 | 4.3 | 4.2 |
| Greedy | 7.8 | 7.7 | 3.8 | 3.8 |
| Reckless | 3.5 | 3.5 | 2.3 | 2.3 |
| Quick | 8.9 | 9.0 | 4.1 | 4.1 |
| Prize | 9.2 | 9.1 | 4.2 | 4.2 |

Deaths in building 1 and building 8 changed by at most about 2 points. An alarm is always smashed, in both columns. `./gradlew :tools:simulator:run --args="1000 1 plain"` gives the numbers without.

**Consequences.** A run saved before this version starts over. The raid log is not touched.
