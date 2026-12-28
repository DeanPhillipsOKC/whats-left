# 0047: Lying low brings the noise down

Date: 2026-12-28
Status: Replaced by 0050

**Context.** Dean did not reach a prize in two runs, because the noise kept climbing until the swarm came (W-51). Bots show why. About half of all noise is strikes, and a survivor with bare hands needs about three of them for one of the dead, at 10 noise each. Noise only fell by 1 every two turns, and nothing in the game let the player wait.

**Decision.**
- `GameAction.LieLow` takes 3 turns, and the noise falls by 3 more on each of them (`fallsLyingLow`). It is possible in a room that was searched, with noise above 0 and none of the dead in the way.
- It has the place of "Fast search", which can't be used any more in such a room, so no button is added.
- A strike with bare hands makes 7 noise, not 10. Weapons are as loud as before.
- The marks at 30, 45, 70 and 90 and what they do stay as they are.

**Why it can't be done forever.** One of the dead still comes in on turn 20 and then every 10 turns, and fighting it makes noise again.

**Results.** A bot made for this measurement plays like a beginner: it walks, fights with what it has, forces doors and heads for the prize. In 1,500 runs of each version:

| Beginner bot, first building | Before | After |
| --- | --- | --- |
| Opens the prize | 66% | 72% |
| Noise reaches 70 (a group) | 32% | 18% |
| Noise reaches 90 (the swarm) | 18% | 10% |
| Dies | 2% | 3% |

In buildings 2 and 3 it opens the prize in 24% before and 23% after, because there it mostly leaves hurt or with a full pack. The bots that were there before enter about as many buildings and score about the same: Careful 13.2 and 4.3, Prize 9.3 and 4.4 (before: 13.4 and 4.2, 9.1 and 4.2).

**Consequences.** The prize in the first building is well within reach, and later ones are meant to be hard. Bots know the rules better than a person does, so this says how the two versions compare, and not how often Dean will get there.
