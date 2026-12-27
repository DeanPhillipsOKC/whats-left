# 0016: Stats and equipment

Date: 2026-12-27
Status: Accepted

**Context.** Every melee weapon was the same, and carrying one was enough to use it. W-18 asks for Strength, Aim and Stealth, for weapons that differ, and for gear that raises a stat. The design gives no numbers for any of it.

**Decision: stats.**
- Every survivor starts with 3 in each stat. The other numbers in the content are for exactly those stats, and a point above or below changes them. So the tables in the design still say what a new survivor gets.
- Strength changes strike damage, never a bullet's, and a hit always does at least 1. Aim changes the chance of strikes and shots. Stealth changes the noise of every action by a percentage, so that it matters for a gunshot and does not make walking silent.
- Shoving and slipping past keep their odds, because the item names only damage, hit chance and noise.

**Decision: equipment.**
- One weapon is in hand. A gun has to be in hand to fire, and striking with it is the same as with bare hands.
- Taking another weapon in hand takes a turn and is possible in a fight. Putting on gear also takes a turn, but not with an enemy in the way.
- The first weapon found goes in hand by itself when the hands are empty. A test checks that no melee weapon in the content is worse than bare hands.
- (Changed for armor by [0040](0040-armor.md).) Everything worn counts at once, one of each item. There is no taking off, because nothing worn has a drawback yet.
- What is in hand or worn stays in the pack and keeps using its slots, so an item is still only in one place.
- Bots wear everything. The careful and greedy ones hold the melee weapon with the best average damage, and the reckless one prefers a loaded gun.

**First guesses in the content, to tune in W-11.**

| Weapon | Hits | Damage | Noise |
| --- | --- | --- | --- |
| Bare hands | 60% | 1 | 10 |
| Kitchen knife | 85% | 1 | 4 |
| Hammer | 70% | 2 | 7 |
| Baseball bat | 75% | 2 | 10 |
| Crowbar | 80% | 2 | 12 |
| Fire axe, heavy | 65% | 3 | 14 |
| Pistol | 85% | 3 | 45 |
| Shotgun, heavy | 95% | 5 | 60 |

| Gear | Raises | Found in |
| --- | --- | --- |
| Work gloves | Strength by 1 | Workshop, storeroom |
| Headlamp | Aim by 1 | Workshop, storeroom, office |
| Running shoes | Stealth by 1 | Bedroom, entry hall, break room |

**Changes to `:core:model`.** `Survivor` has `stats`, `inHand` and `worn`, and refuses something in hand or worn that is not in the pack. New actions are `HoldItem` and `WearItem`, and new events are `ItemHeld` and `ItemWorn`. `Engine.cost` now needs the state.

**Consequences.** The simulator barely moves:

| Bot | Died | Before |
| --- | --- | --- |
| Careful | 0.7% | 0.7% |
| Greedy | 14.6% | 14.4% |
| Reckless | 50.0% | 51.2% |

A shotgun blast reaches 60 noise by itself, which draws a group. Every survivor is still the same person until traits arrive in milestone 2. Traits can then change the starting stats.
