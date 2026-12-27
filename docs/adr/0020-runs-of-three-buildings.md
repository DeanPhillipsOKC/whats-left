# 0020: Runs of three buildings

Date: 2026-12-27
Status: Partly replaced by [0034](0034-a-run-until-you-die.md)

**Context.** W-27 links three buildings into one run. The survivor carries over, noise starts again, and between buildings the player goes on or stops. ADR 0018 left open whether the clock that brings in the dead starts again too.

**Decision: the rules.**
- All three buildings, with their loot and dead, are made from the seed before the first turn. If the next one were made on arrival, every search would move the loot stream, and the same seed would give different buildings.
- Each type of building comes at most once in a run. Going on always leads somewhere different, and no story is told twice. The number of buildings is `run.buildings` in `rules.json`, and loading refuses more than there are types.
- Each building starts its own clock for the dead drawn by time. Otherwise a careful player would walk into the third building with one already due. The game's turn keeps counting across the run.
- Going on and stopping are actions, so they go through `reduce` and replay like any other. They take no turns and make no noise. The 4 turns for crossing a block belong to W-19.
- Nothing else can be done between buildings. Healing there would be free, and the entry of the next building is always clear.
- The whole pack carries over, keys too. A key opens that kind of room in any building.

**Decision: the app.**
- The raid log gets one line for each run, and nothing until it ends. (Changed by [0035](0035-saving-a-run.md): the run is saved.) If Android closes the app halfway, the run is not logged.
- Every story of the run is picked at the start. The next one is read after choosing to go on.

**Decision: the bots.** A bot goes on unless it would turn around at the door: its health is at or below the share at which it leaves, or its pack is full. It does not count the first aid it carries, so it stops a little too often.

**Results,** 10,000 runs by each bot.

| Bot | Entered 2 | Entered 3 | Finished | Stopped | Died | Turns | Carried out |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Careful | 74.2% | 39.6% | 39.3% | 57.7% | 3.1% | 45.0 | 7.2 |
| Greedy | 46.2% | 8.9% | 8.5% | 72.3% | 19.2% | 39.6 | 5.4 |
| Reckless | 12.1% | 2.3% | 1.9% | 43.8% | 54.3% | 20.8 | 1.3 |

The first building plays as a single raid did before: 1.8%, 15.0% and 50.0% died there. Later buildings look safer in the report because only bots in good shape go on.

**Changes to `:core:model`.**
- `GameState` has a `run`: the types already behind, the raids still ahead, and whether the survivor stopped. `isBetweenBuildings` and `isOver` are worked out from it.
- `Raid` has `startedAt`, the game's turn when the survivor came in.
- New actions `GoOn` and `Stop`, and new events `BuildingEntered` and `RunStopped`.
- Rooms, passages and enemies are numbered within one building. In a run, `BuildingEntered` marks where the numbers start over.

**Consequences.** Careful play now brings home the most, because it survives to the later buildings. A pack of 12 slots has to last three buildings, so W-12, choosing what to carry, matters more than before. Seeds in the log from before this change no longer give the same buildings.
