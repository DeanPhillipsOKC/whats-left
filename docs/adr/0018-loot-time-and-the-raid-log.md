# 0018: Loot, the price of time, and the raid log

Date: 2026-12-27
Status: Accepted

**Context.** W-26 asks for something worth finding early, fewer finds that restore stamina or do nothing, and a price for playing slowly. Until now, careful bots almost never died and brought home the most. It also asks for a log of each raid.

**Decision: loot.**
- An entry always holds at least one item, and only items that do something in a raid today. Loading refuses content that breaks this.
- Each building type has an `earlyWeapon` list. One of them is placed in the entry or in a room with an open door to it, on top of the usual finds. It is drawn from the loot stream, after the other finds.
- Items with no use yet are rarer everywhere, and so are food and drink. Food and drink also restore 1 or 2 less. Gloves, headlamps, shoes, ammo and first aid fill the gap.

**Decision: time.**
- However quiet the survivor is, one of the dead comes in at the nearest entrance on turn 20, and then every 10 turns. It is noticed 5 turns ahead, like a group, and the screen always shows the turn of the next one.
- Sneaking takes 3 turns instead of 2.
- A group now comes at 70 noise instead of 60, and runners appear from 70. Without this, the wanderers would have made loud play deadlier than before, and Dean already finds fights hard.

**Decision: the raid log.**
- `RaidLog` in `:platform:storage` adds one line of text to a file in the app's private storage when a raid ends. The Room database waits for milestone 2, because nothing has to look anything up yet.
- A line has the time, building, ending, turns, peak noise, damage, finds, pack and seed. The time comes from the app, never from the core.
- "Log" on the raid screen opens it, newest first. Nothing leaves the phone until Dean taps Share and picks an app. Sharing sends the last 500 raids.
- A raid that Android closes halfway is not logged.

**Results,** 10,000 raids by each bot, before and after.

| Bot | Died | Turns | Carried out | Found for stamina | Found with no use yet |
| --- | --- | --- | --- | --- | --- |
| Careful | 0.7% → 1.6% | 19.1 → 22.2 | 3.4 → 3.8 | 1.86 → 1.25 | 0.69 → 0.27 |
| Greedy | 14.6% → 15.2% | 22.7 → 27.6 | 3.2 → 4.2 | 1.97 → 1.53 | 0.88 → 0.52 |
| Reckless | 50.0% → 49.9% | 15.5 → 18.3 | 1.0 → 1.2 | 1.11 → 0.82 | 0.56 → 0.32 |

**Changes to `:core:model`.** `ArrivalKind` has a new value, `WANDERER`.

**Consequences.** Careful play is still the safest, but it no longer brings home the most. A seed in the log only gives the same raid on the same build, because changing content changes what a seed makes. The wanderers count from turn 0, so W-27 has to decide whether each building in a run starts that clock again. W-24 will have to make crafting parts common enough again. An update keeps the log only if it is signed with the same key as the installed app. GitHub builds share one through the `DEBUG_KEYSTORE_BASE64` secret. A build from any other machine means uninstalling first, which deletes the log.
