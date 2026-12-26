# 0010: Enemies and combat

Date: 2026-12-26
Status: Accepted

**Context.** W-07 adds the dead and the four fight choices. The design gives enemy health, hits and speed, and the cost of striking and shooting. It does not give odds, the survivor's damage, the cost of shoving and slipping past, how the dead find the survivor, or what an arrival at 60 or 90 noise turns into.

**Decision: how the dead act.**
- Awake enemies always know where the survivor is and take the shortest open way there. Locked doors, braced doors and unbroken windows stop them.
- A move is walking one room or landing one hit, at the enemy's own pace. Hits always land, so the shown next move can be trusted.
- `nextMoves` gives each enemy's next move and the turns until it, assuming the survivor stays put. It is worked out from the state, not saved. When the survivor enters or leaves a room, the enemies there start a new move.
- Actions of more than one turn are not interrupted. The shown moves already warn of what will arrive.

**Decision: fights.**
- `chance` gives the odds of an action, and the roll uses the same number. Null means the action always works.
- An enemy that is awake and steady in the survivor's room is in the way. Only strike, shove, shoot and slip past are legal then. Sleeping and staggered enemies are not in the way.
- A strike or shot wakes a sleeper, hit or miss. Any melee item counts as armed, and all are equal. Each gun names its ammo in `items.json`, and a shot uses one, hit or miss.
- A shove staggers. Failing to slip past costs the time and leaves the survivor where they were.

**Decision: arrivals.**
- A group comes in at its entrance, breaking it open if it is shut. While noise is 60 or more, some of them are runners. Going quiet before they arrive keeps the runners away.
- A swarm sends some of the dead in at every exit, and the rest hold it. Leaving is then a slip past with worse odds. Failing lets one more in.

**Decision: first guesses in the content, to tune in W-11.**

| Number | Value |
| --- | --- |
| Strike, unarmed | 60%, 1 damage |
| Strike, armed | 75%, 2 damage |
| Shoot | 85%, 3 damage |
| Shove | 80%, 1 turn, 5 noise, staggers for 2 turns including its own |
| Slip past | 75%, 1 turn, 3 noise, 15 points less for each further enemy, never under 10% |
| Group size | 2 |
| Swarm | 1 comes in at each exit, and each exit then counts as 2 enemies in the way |
| Runners among arrivals at 60 noise or more | 50% |

**Changes to `:core:model`.** An enemy has `waits` (turns until its next move) and `staggered`. A raid has `nextEnemy`, so an id is never used twice. New events are `ItemUsed`, `EnemyStaggered` and `EnemyRecovered`. Enemies that are put down leave the list.

**Consequences.** Starting a raid in a new building is its own item, W-14, because it needs a base threat count and placement rules that the design does not give. It blocks W-08 and W-09. `nextMoves` includes enemies in unseen rooms, so W-09 has to hide those. Sprinting has a stamina cost but still no rule. Hits do not cause bites until milestone 2.
