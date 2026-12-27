# 0030: Crafting during a raid

Date: 2026-12-27
Status: Accepted

**Context.** W-24 gives boards, nails and tape a use, with two recipes to start with: a boarded door and a noise lure.

**Decision: recipes.**
- `recipes.json` says what each one uses up, the tools of which any one will do, its turns and noise, and what it makes. What it makes is one of a fixed set of kinds, and each kind has its rules in the engine. Loading refuses a recipe that names something missing.
- Making something is done at once, before its turns pass, like using an item. It is not possible with one of the dead in the way.
- The lure is a box of nails hung up with tape, which lets go after a few turns. Both recipes use nails, so having one box is a choice.

**Decision: boards.**
- They go on any open door between two rooms, even a broken one. Not on a way to the street: those who come in from there break through anything, and the game does not follow them outside.
- The dead take an open way around if there is one. Otherwise each strikes the boards at its own pace. A shambler alone needs 8 turns, and a runner 4. The last hit breaks the door too.
- Boards can always be taken down, without stamina, so nobody can shut themselves in for good. The boards and nails are lost.

**Decision: lures.**
- While one is loud, the dead who can walk to it go there and stay, and then come back. One in the survivor's room attacks as usual. Those who cannot reach it head for the survivor.
- Its noise adds to the building's once, when it goes off, and counts from its own room: sleepers near it wake, and a group comes in at the exit nearest to it.
- The next move on the screen already counts in a lure that starts or stops before then, so what is shown stays true.

**Decision: finding the parts.** As ordinary finds they almost never met: 0.3% of careful runs could board up, and 0.6% could rig a lure. Scattering a full set through a building helped little, because the bots rarely search all of it. So 60% of buildings now hold everything for one recipe, tool included, in one room that can be reached without opening a shut door. This comes on top of the usual finds.

**Decision: the screen.** Boarding up is a third button on the door, and the lure is a third button on the room. A lure has its own line with its countdown. The pack says what each part is for, including what else is needed.

**Results,** 10,000 runs by each bot. The bots do not craft. The last two columns are the runs in which they could have.

| Bot | Died, before and after | Got through all three, before and after | Could board up | Could rig a lure |
| --- | --- | --- | --- | --- |
| Careful | 2.7%, 2.5% | 42.8%, 36.7% | 12.6% | 16.8% |
| Greedy | 19.7%, 15.9% | 9.1%, 6.5% | 15.9% | 20.1% |
| Reckless | 52.5%, 51.3% | 2.1%, 1.7% | 3.3% | 6.2% |

**Changes to `:core:model`.** `Door` has `boards`, and `Raid` has `lures`. New actions are `Craft` and `TakeDownBoards`. New events are `Crafted`, `BoardsTakenDown`, `BoardsStruck` and `LureWentOff`.

**Consequences.**
- The same seed gives a different run than before.
- The bots get through fewer runs because the extra parts fill their packs, and they stop when the pack is full.
- Whether either recipe is worth its turns and noise is not measured. Only a player, or bots that see the dead in other rooms (W-15), can tell.
