# 0064: Places, and the ways between them

Date: 2026-12-29
Status: Accepted

**Context.** In P13 everybody is somewhere in a room, and not only in it. The example works with fractions and square roots, which can differ in the last digit from one phone to another. Then a saved raid or a journal could end differently.

**Decision.** `:core:model` has `Place`: whole points, and whether it is in the cellar, which lies under the room above at the same points. The package `walking` in `:core:engine` has two things, and neither knows the rules of a fight.

| | What it answers |
| --- | --- |
| `Ground` | Where a body fits, who can touch whom, who can see whom, whether somebody spoils a shot, and which room a place is in |
| `Ways` | Everywhere somebody can walk to, the shortest way there, and how far they come with so many steps |

- **It is told which passages are open.** So the same code works for a person, one of the dead, and "what if this door were open".
- **The sizes are the example's:** three steps are 12 points, two bodies stay 3 points apart, and a touch reaches less than 5.
- **Lengths are in tenths of a point.** A slanted point is 14, a straight one 10.
- **Lines are always worked out from the same end,** so a look or a touch goes both ways or not at all.
- **Whoever stands too close to somebody can still walk away,** but not come closer.
- **A door in the floor** is one place on each level, and going through takes as long as one step.

**Consequences.** Nothing uses it yet. All ways through the biggest building take about a quarter of a millisecond here, so the game can ask as often as it likes.
