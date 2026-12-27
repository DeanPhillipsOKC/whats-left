# 0014: Using items

Date: 2026-12-27
Status: Accepted

**Context.** After first playing the raid, Dean found it hard to judge while most items did nothing. The design uses food, water and medicine only at home, and says nothing about using them during a raid.

**Decision.**
- An item can have a `use` in `items.json`: the turns and noise it takes, and the health and stamina it gives back. Loading refuses one that gives back nothing.
- Using an item takes one from the pack and works at once, up to the survivor's limits. Then its turns pass, as after a search.
- An item is offered only when it would change something. Like searching, it is not possible while an enemy is in the way. A shove that staggers the only one opens a gap.
- Antibiotics and antiseptic still do nothing, because they are for bites, which come with milestone 2.
- The raid screen has a pack button in a fixed place. The open pack lists everything carried and what it is for, including what a weapon does to a strike.
- Every bot heals when none of it would be wasted, and eats or drinks when too tired to shove.

**First guesses in the content, to tune in W-11.**

| Item | Turns | Noise | Gives back |
| --- | --- | --- | --- |
| Bandage | 2 | 0 | 2 health |
| Painkillers | 1 | 0 | 1 health |
| First aid kit | 3 | 0 | 5 health |
| Canned beans, canned peaches | 2 | 1 | 4 and 3 stamina |
| Crackers | 1 | 1 | 2 stamina |
| Jerky | 1 | 0 | 3 stamina |
| Bottle of water, sports drink | 1 | 0 | 2 and 4 stamina |
| Water jug | 2 | 0 | 6 stamina |

**Changes to `:core:model`.** A new action, `UseItem`, and a new event, `SurvivorRestored`.

**Consequences.** The simulator barely moves: careful bots die in 0.6% of raids, greedy 15.2% and reckless 52.4%, against 0.6%, 15.4% and 51.9% before. Bots mostly head for the door once hurt, so this says little about how healing feels to a player. Food eaten in a raid will not be there at dawn once milestone 2 adds supplies, which is a choice worth having.
