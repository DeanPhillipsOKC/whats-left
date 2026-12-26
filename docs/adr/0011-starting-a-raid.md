# 0011: Starting a raid

Date: 2026-12-26
Status: Accepted

**Context.** W-14 turns a seed and a building type into a raid ready to play. The design says a building has a base threat count, but not how big it is, where the dead start, or what the survivor carries.

**Decision.**
- `RaidGenerator.start(seed, type)` in `:core:worldgen` returns a `Snapshot`: the state before the first action, and the random positions to play on with. Every later change still goes through `reduce`.
- Each building type in `buildings.json` has a `threats` range, its base count. The horde's share is added in milestone 2.
- Each room type in `rooms.json` has `threatWeights`, one for shamblers and one for sleepers. Each enemy picks a room and a kind together from those weights. A 0 means never. Several can share a room.
- The entry is always clear, whatever its room type says, because code leaves it out. Runners have no weight, so they only ever arrive by noise.
- Loading refuses a building with threats unless a room it always has can hold one.
- The dead are placed with the combat stream, after the building is made. Changing how many there are never moves a wall or an item.
- The survivor is a stand-in named Mara, with full health and stamina and an empty pack. Names, traits and packs from home come with milestone 2.

**First guesses in the content, to tune in W-11.**

| Building | Threats |
| --- | --- |
| House | 1 to 3 |
| Pharmacy | 2 to 4 |
| Hardware store | 2 to 3 |

Most rooms favor sleepers, so about a third of the dead start awake.

**Changes to `:core:model`.** Only a comment on `GameState`, which said that `reduce` makes every state. It makes every state after the first.

**Consequences.** Shamblers are awake and always know where the survivor is, so any with an open way start walking on the first turn. One in the next room can land a hit by turn 4. If that feels unfair, lower the shambler weights first.
