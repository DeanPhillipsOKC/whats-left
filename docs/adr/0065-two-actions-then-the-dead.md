# 0065: Two actions, then the dead

Date: 2026-12-29
Status: Replaced by [0075](0075-one-choice-a-turn.md)

**Context.** The new fight needs to know where everybody is, what they have left of their turn, and whom each of the dead is after.

**Decision.** The raid has a `Crowd`: a `Stand` for everybody alive in the building, and the `Dead`. It is null in a raid by the old rules, which stay as they are until W-104. The rules are a part of the engine of their own, `FightPart` in the package `fight`.

| Rule | How it works |
| --- | --- |
| A turn | Two actions for each person, in any order. Then "End turn", and each of the dead does one thing: get up, notice somebody, bite, or walk |
| Walking | Three steps an action, or one when sneaking. Whoever has one of the dead on them needs the whole turn |
| Out of reach | A strike or a shove walks there first, for one action more |
| Hit for sure | One on the floor, asleep, or hit from behind while it is after nobody or somebody else. It takes at least `hitsOpen` |
| A shove | A step back. Into a wall, furniture or another one it falls. Heavy ones can't be shoved, and nobody is shoved into a friend |
| A guard | Throws off the first one that bites, for 1 energy. It is over with the turn, or with anything else that is done |
| Noticing | One on its feet notices whoever it can see, but not somebody behind its back who was quiet in this turn |

- **A strike takes a fixed amount,** `hits` in the content. So the button can say the result, and only whether it works is a matter of chance.
- **What the dead do is never a matter of chance.** `Engine.deadMoves` plays their turn on a copy, so what is shown is what happens.
- **One that was struck or woken in your turn notices you in its own.** So it doesn't bite before you have had another turn.
- **`legalActions` leaves out the walks,** because there are hundreds of places. `Engine.reach` has them, and `Engine.isLegal` knows about both. For that, a part can answer for itself whether something is allowed.

**Consequences.** Not in the game yet. All numbers are in `rules.json` under `fight`, easy on purpose.
