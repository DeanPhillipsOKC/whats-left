# 0066: Time in a building, and being interrupted

Date: 2026-12-29
Status: Accepted

**Context.** Until now an action was done first, and then all of its turns passed. So the dead could bite three times during one search. The rule is now: nobody is hurt in a turn that they didn't choose ([W-102](../backlog/items/W-102.md)).

**Decision.** The new part `IndoorPart`, in the package `indoors`, has the search, using things up, waiting and lying low. `passTurn` is the one clock for it and for the fight.

- **`reduce` still has one step for one tap.** Inside, a long action goes on turn by turn. Between two turns, `Look` compares what was in view before and after. If something stops it, `Stopped` says why, by whom, and how many turns are left.
- **What bites was in view when the turn began.** `Crowd.known` has them. Anybody else who comes close uses its turn to notice.
- **The order of a turn:** the dead, the hour, the noise of this turn, then whoever comes in. Whatever wakes or draws one of the dead comes after they had their turn, so it counts from the next one.
- **`Crowd.met`** has everybody who was ever in view, so one that lies or stands still is news only once.
- **`Room.searching`** has what each turn that is left will bring. It is drawn once, from the loot stream. The room keeps its loot until it is found, so nothing on the map gives it away.

**Decided on the way, because W-102 left it open:**

| Question | Answer |
| --- | --- |
| How do the dead who stand around notice anybody? | They see them, or hear them. Each point of noise that somebody makes in a turn carries 3 steps, also through shut doors. Sneaking is silent |
| Half a turn is left, and a search begins? | The rest of the turn passes first |
| Something is used in a fight? | Only what takes one turn, and it takes both actions. Anything longer would always be broken off |
| One that hunts steps out of view during a search in a fight? | The search asks again all the same |
| An earlier bite is enough to kill? | The later ones are shown too |

**Consequences.** Not in the game yet. In 1,000 raids with random moves, no bite landed that wasn't shown before the tap.
