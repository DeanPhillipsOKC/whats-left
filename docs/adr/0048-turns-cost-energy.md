# 0048: Turns cost energy, and health pays the rest

Date: 2026-12-28
Status: Accepted, but the clock is replaced by 0050. Replaces the meal between buildings in ADR 0034, the numbers for food in ADR 0043, and "too tired" in ADR 0039.

**Context.** Since ADR 0047 the survivor can wait for the noise to fall. A turn cost nothing but the time to watch it, so "everybody would just lie low" (Dean). Stamina had little to do in a run, and its name said nothing about food. The rules come from [the survival plan](../survival/PLAN.md), step 1.

**Decision: one bar, called energy.**
- Every 10 turns in a building cost 1 energy (`clockTurns`), counted from its door, whatever the turns were spent on.
- What energy can't pay, health pays, one for one. Nothing is locked at 0. A price that the player chooses never takes the last health. The clock can, so somebody can starve in a building, but never between two.
- Food and drink give only energy. Medicine and sleep give only health. The content is refused if food gives health.
- The road costs 1 energy. Before it the survivor may eat, use medicine, and sleep once: 4 energy for 4 health. The automatic meal is gone. The skill Light eater gives 3 more health from sleep.
- `reduce` takes the price before the action is carried out, in one place (`Energy.kt`). `GameEvent.EnergySpent` says what was paid, from what, and whether it was for a deed, the clock or the road.

**Decision: a sure strike** (`Strike.sure`) costs 2 energy more, never misses, and does the most damage the weapon can. It is a switch on the Strike button. The switch goes back after each one, so that nobody pays for a second by accident.

**Decision: a shove goes through a door** (`Shove.through`). The dead one stands in the next room, and the door is shut and takes 2 hits. The survivor can open it again for 1 turn and 1 noise. It uses the hits that boards already take (`Door.boards`), and `Door.shut` tells the two apart. The door has to be open, lead to another room, and leave a known way to the street. A way out that the player has not seen does not count, because the choice would give it away. Without such a door the dead one only staggers, as before. The button names the door, and a switch goes to the next one. A door to a room that was searched already comes first.

**Decision: the food in a prize comes first.** What a prize holds goes into the pack in the order of `buildings.json`, and what does not fit stays on the floor. Food was last, so a full pack left it there. Two prizes also hold one more can.

**The dead never come back.** A Former, a survivor of an earlier run among the dead, was in the design and never built. Dean dropped it, and its rules are gone.

**The picture** for Sleep, a moon, is drawn by code. Dean can replace it like the others (ADR 0046).

**Decision: numbers that changed with it.** A risky building has 2 more of the dead and not 1, because a survivor who can pay for a sure thing made the risky one the best choice every time. The school starts with 1 to 2 of the dead and the police station with 1 to 3 (both had 2 to 3), and the church more often has a hammer. A bot that fights everything died there about twice as often as in a house.

**Results,** 1,000 runs by each bot. "Goal" is what a trial of the same rules gave in the plan. "Ran dry" is how many raids in buildings 2 to 4 reached 0 energy.

| Bot | Score before | Goal | Now | Dies in building 1 | Starved | Ran dry |
| --- | --- | --- | --- | --- | --- | --- |
| Fights whatever it meets (new) | 3.1 | 4.3 | 5.2 | 10.5% | 5.4% | 15 to 24% |
| Goes for the prize | 4.4 | 4.8 | 6.4 | 1.8% | 3.9% | 20 to 24% |
| Greedy | 4.1 | 4.9 | 5.4 | 3.5% | 3.1% | 21 to 29% |
| Careful | 4.3 | 5.6 | 6.4 | 0.4% | 0.4% | 9 to 11% |
| Leaves after two rooms | | | 6.3 | 0.1% | 3.0% | 5 to 20% |

Lying low whenever it is calm scores less than 80% of what doing it now and then does. Later buildings are deadlier than the first for every bot but the reckless one. Tests hold both, and that starving stays under 1 run in 10.

**Two goals were missed.** Every bot scores higher than in the trial, so the game may be too easy, and energy runs out a little less often than the 25 to 40% that was asked for. A clock of 8 turns fixes both, but then leaving after two rooms beats going for the prize, and the bot that fights everything dies in the first building in 15% of runs. So the clock stays at 10 until Dean has played. If it is too easy for a person, a clock of 9 comes before stronger dead.

**Consequences.** Runs saved before this can't go on, because `stamina` is called `energy` in them. The journal and the best scores stay. Bots can't tell whether paying with health is exciting or mean, so that is the playtest (W-69).
