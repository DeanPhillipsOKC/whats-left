# 0012: Simulator bots

Date: 2026-12-26
Status: Accepted

**Context.** W-08 needs careful, greedy and reckless bots. The design names the styles but does not say how they play, what they know, or what counts as loot.

**Decision: what a bot knows.**
- A bot is given a `View`, not the game state: the rooms seen so far with their doors and windows, the dead in them, and the noise. (Until [0036](0036-fairer-fights.md) it only knew the dead in its own room.) It learns nothing about unseen rooms or loot it has not found.
- Bots never roll dice, so a style, seed and building type always give the same raid.
- `isOpen` and `distancesFrom` in `:core:engine` are now public, so the bots do not copy those rules.

**Decision: how each one plays.** All search every room they can reach, use keys they find, and leave when the pack is full. Once a bot decides to leave, it walks to the nearest open exit and does not turn back.

| | Careful | Greedy | Reckless |
| --- | --- | --- | --- |
| Moves | Sneaks | Walks | Walks |
| Searches | Carefully | Carefully | Fast |
| Sleeper in the room | Does not search there | Attacks it first | Searches anyway |
| Forces doors | No | Yes | Yes |
| Breaks windows | No | No | To get out |
| In a fight | Strikes, and shoves just before a hit lands | The same, and shoots if it cannot shove | Shoots, or else strikes |
| Leaves at noise | 30 (sleepers wake) | 90 (swarm) | Never |
| Leaves at health | 60% | 40% | 20% |
| Leaves when awake in the room | 2 | 3 | Never |

The noise limits are read from the thresholds in `rules.json`, so they follow any tuning. The rest describes players, not the game, so it stays in the simulator and out of the content.

**Decision: the report.**
- Each bot plays the same 10,000 seeds, going through the building types in turn.
- Loot is a count of items, without keys. Someone who dies carries out 0.
- The command fails if any raid has no legal action or passes 2,000 actions.
- A test also plays 10,000 raids with random legal actions, to reach states no sensible bot would.

**First results, for W-11.**

| Bot | Died | Turns | Peak noise | Found | Carried out |
| --- | --- | --- | --- | --- | --- |
| Careful | 0.6% | 18.8 | 22.0 | 3.4 | 3.4 |
| Greedy | 15.4% | 22.7 | 82.2 | 3.8 | 3.2 |
| Reckless | 51.9% | 15.1 | 88.3 | 2.3 | 0.9 |

**Consequences.** Playing carefully is close to free: it brings home the most and almost never dies. The design wants every extra room to be a real question, so W-11 should look at this first. A greedy bot that left at 60 noise died in 3.1% of raids but found only 3.2 items, so the result depends on how the bots are drawn, not only on the rules. The bots play single raids, so they say nothing yet about how many days a survivor lasts.
