# 0045: Four new kinds of the dead

Date: 2026-12-27
Status: Accepted

**Context.** Shamblers and sleepers have the same numbers, and a survivor who learns a few things outgrows them (W-61).

**Decision.** `EnemyKind` gets four new kinds. Each follows the same rules as the others, and has one thing of its own in `rules.json`:

| Kind | Its own thing | What the game advises |
| --- | --- | --- |
| Screamer | `screams`: 20 noise on each turn that it is awake, steady and in the survivor's room | Kill it first |
| Riot dead | `blocks`: 1 off every hit it gets, down to nothing | Something heavy, or shove it and go |
| Bloater | `bursts`: 2 damage to whoever kills it with a strike | Shoot it, or leave it |
| Crawler | `Enemy.isHidden` until its room is searched or its prize is opened. It then takes 4 turns to do anything | Get away from it |

- They come from the third building on, and take the place of one of the usual dead. From the seventh on it is two, and so on (`run.strangers`). Each building has one new kind only. The first four show all of them, in another order for each run.
- Nothing may tell the player about a hidden crawler: no button, no hint, no warning on the search button. Noise does not bring it out.
- The advice is one line of news, the first time a kind is seen in a run. The app remembers which kinds were seen, not the core.
- New events: `EnemyScreamed` and `EnemyBurst`.

**Results.** One of the dead against one fresh survivor, as the average health lost and noise made:

| Kind | Bare hands | Knife | Fire axe | Pistol | Shove and leave |
| --- | --- | --- | --- | --- | --- |
| Shambler, sleeper | 1.5 + 33 | **0.7 + 9** | 0.3 + 22 | 0.2 + 65 | 0.1 + 8 |
| Runner | 1.4 + 22 | **0.8 + 6** | 0.6 + 21 | 0.2 + 52 | 0.3 + 8 |
| Screamer | 0.2 + 45 | **0.1 + 22** | 0.1 + 31 | 0.0 + 53 | 0.0 + 14 |
| Riot dead | 8.9 + 93 | 6.9 + 36 | **1.5 + 44** | 1.4 + 97 | 0.1 + 8 |
| Bloater | 2.7 + 33 | 2.4 + 9 | 2.2 + 22 | **0.1 + 65** | 0.1 + 8 |
| Crawler | 0.6 + 22 | **0.3 + 6** | 0.2 + 22 | 0.0 + 52 | 0.1 + 8 |

The best way to fight is bold, counting 30 noise as one health. Noise 70 draws two shamblers, who cost about that much. Leaving is always the cheapest, but whatever was in the room stays there. The simulator prints this table, and a test checks it.

Whole runs, 1,000 by each bot:

| Bot | Buildings entered | Score | Died in building 1 | Died in building 8 |
| --- | --- | --- | --- | --- |
| Careful | 13.4 | 4.2 | 0.3% | 5.5% |
| Greedy | 8.1 | 3.9 | 7.2% | 15.8% |
| Quick | 8.8 | 4.0 | 1.7% | 13.7% |
| Prize | 9.5 | 4.3 | 3.0% | 10.6% |

These can't be compared with ADR 0044, because the bots changed too. They used to walk out of a building with a full pack before it counted.

**Consequences.**
- Later buildings are now deadlier than the first for every bot but Reckless, who mostly dies early.
- The longest run is 24 buildings, not 151.
- Nobody has listened to the new sounds. They were chosen by name and length from the same free library as the others.
