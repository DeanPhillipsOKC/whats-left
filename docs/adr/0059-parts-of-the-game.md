# 0059: Each part of the game brings its own actions, prices, rules and events

Date: 2026-12-29
Status: Accepted

**Context.** 39 actions stood in one list, and 13 places sorted them out. Version 1 adds dozens.

**Decision.** `:core:engine` has a list of parts, `PARTS`. Each is a package with its own sealed actions and events, and one `Part` object that says what it offers now, what that costs, how likely it is to work, and what it does.

| Part | Package | What is in it |
| --- | --- | --- |
| Raid | `raid`, `movement` | Doors, rooms, searching, noise, hours, what only one kind of building has |
| Combat | `combat` | Everything aimed at the dead or past them, and what they do |
| Home | `home` | Work, sleep, nights, learning, who moves in |
| Town | `town` | Going out and coming home |
| Gear | `gear` | The pack, the stash, what is worn and held, crafting on the way |

- **The engine names no action.** `reduce` checks that the action is legal, lets its part take the price and carry it out, and then lets time pass. It is still the only way in, and the four random streams are the same.
- **`:core:model` has only the interfaces** `GameAction` and `GameEvent`. The actions left it, so a new one is no change to the model any more.
- **JSON** finds every action and event of a part by itself. The names in the files are what they were.
- **Events that several parts cause** (energy spent, health restored, a roll of the dice) are in `SharedEvent`.
- **The app** has one list of icons and one of button titles for each part, next to its other words. A new action in a building does not compile without both.
- **Combat** is called from its part, from the clock of the raid, from sneaking, and from a few questions in `Engine`. P13 replaces what is inside, which stays as it was.

**Consequences.** `PartsTest` adds a whole part with an action and an event of its own, and only its place in the list. The order of `PARTS` is the order in which bots see their choices, so a new action changes what a bot does, but not what an action does. The same seeds give the same 1,050 bot games and the same report as before.
