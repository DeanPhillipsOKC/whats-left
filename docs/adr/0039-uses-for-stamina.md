# 0039: Uses for stamina

Date: 2026-12-27
Status: Accepted

**Context.** After the first playtest there was too much stamina and not enough to spend it on. W-26 cut what gives it back, and this is the other half (W-22).

**Decision: heavy weapons.** `stamina` on a weapon in `items.json` is what each strike takes, hit or miss: 1 for the baseball bat and the crowbar, 2 for the fire axe. The knife, the hammer and bare hands take none. One who is too tired for the weapon in hand strikes with bare hands, and the button says so. The fire axe does 3 to 5 and not 2 to 4, because it was worse than the crowbar before it had a price.

**Decision: sprinting.** It is a second way past the dead. It always works, costs 5 stamina and makes 8 noise, and is offered with at least 5 stamina. Each way out has a small button for it in a fight, and one line above them says what it does. Sprinting through empty rooms was left out, because walking already takes the shortest time there is.

**Results,** 5,000 runs by each bot, before and after. The bots sprint when slipping past has less than 65%.

| Bot | Buildings entered | Stamina spent in the first building | Given back |
| --- | --- | --- | --- |
| Careful | 10.7 → 12.2 | 2.4 → 3.9 | 1.4 → 2.0 |
| Greedy | 7.4 → 8.3 | 5.8 → 6.8 | 2.5 → 2.8 |
| Reckless | 2.0 → 2.4 | 0.6 → 4.7 | 0.2 → 1.3 |

**Consequences.** Everybody lives longer, because half of a full bar buys a way out of any fight. It can be used twice at most before resting. It helps reckless play the most, so a test now asks for greedy play to score 1.5 times as much as reckless play, and not twice as much. The simulator now reports stamina spent and given back.
