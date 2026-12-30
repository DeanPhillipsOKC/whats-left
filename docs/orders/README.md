# You and Mara: the simple fight, with orders

An example for the builder. **For P13. This is the fight of the game now.** It takes the place of [walk and fight](../fight-walk/README.md). How to work from it is in [version-1.md](../version-1.md#working-from-the-examples).

Dean has played it: "I like that a lot more", and after a fix: "Yeah much better. It was fun unleashing an aoe attack."

- `index.html`: one small raid to play in a browser, with a journal.
- `logic.js`: the rules. `node sim.js 60` plays it in different ways.

## The rules in short

**One choice a turn.** You choose, somebody who is with you does their job, then all the dead move at once.

- **A tap on one of the dead picks it,** at any distance, awake or not. All moves are there then. A second tap is a plain strike.
- A move on somebody far away walks there first, turn by turn, and then does it. It stops when one of them gets hold of you or you are hurt. You may walk three steps and strike in the same turn.
- A tap on the floor, a door or a shelf goes there, also in a fight. With one of the dead on you, you get two steps far, with two one and a half, and with three or more you don't get away.

| Move | In the example |
| --- | --- |
| Strike | 85%, 2 damage. One that is down or hasn't noticed you dies for sure, only the big one doesn't |
| Shove | 90%. It goes back and falls, and so does whoever it runs into. Not the big one |
| Home run | 90%, 1 energy. The one that is hit takes 3 and flies three steps. Everybody within 1.45 steps of it, or in its way, takes 1 and falls |
| Guard | 1 energy. No bites this turn, and the first one that tries falls |
| Throw | A bottle. Everybody within 8 steps goes there for five turns, except those who have hold of somebody |

**The dead are slow and stupid.** One is easy, two are a nuisance, five are a real problem.

- A shambler has 2 health, goes 1.25 steps a turn and bites for 1 of your 10. The big one has 5 health, goes 1 and bites for 2. A runner is rare: 1 health, 3 steps.
- Only one that had hold of somebody when you chose can bite in that turn.
- They see 5.5 steps, in front of them. They lose you when they haven't seen you for five turns. One that is after you takes along whoever stands right beside it.
- They block each other, so a doorway helps.

**Noise ends.**

- A strike makes 3, a home run 5, a shove 1, a kill from behind 1. The bar holds 24.
- It falls by 1 in each turn without noise, and by 3 when you lie low.
- When it is full, four come from outside, to where the noise was, and not to where you are now. **That is the only way that more of them come.** Time alone never brings any.

**Somebody with a job.** You play yourself and nobody else. You shout, which takes no time, and they do it by the same few rules every time.

| You shout | They do |
| --- | --- |
| Protect me | Stay within two steps. Hit what is on you first, then what is on them, then what comes close |
| Search ahead | Search what is left, open the next door, bring it back when they have four things or nothing is left |
| Stay here | Stand there and hit what comes within reach |
| Get out | Go to the way out and wait there |

- With more than one of the dead near while searching, they yell and run back to you. With 2 health or less they come back too, and don't go off again before they are patched up.
- Who falls is down, not dead. Two turns beside them and they stand again, with 2 health.
- What they find is yours once they are back with you.

**The screen.** The whole room is always in view, with the rooms next to it that matter in the fight. The map gets more than half of the screen. There are five buttons and one row of orders.

## What the simulator says

60 games each.

| How it is played | Got out with the medicine |
| --- | --- |
| Only hits, alone | 70% |
| Only hits, with Mara | 83% |
| Shoves and guards too, with Mara | 92% |
| Steps back, throws bottles, uses it all | 98% |

Dean: "Might be too easy but let's not worry about that yet. [...] Having fun should take precedence." With two more of the dead in the kitchen, and 8 health, whoever only hit lost every game and the best player won 75%. So numbers alone make it hard, without a new rule.

## What it doesn't show

- Techniques that are learned, and the Tactics button. See [version-1.md](../version-1.md#the-fight).
- Guns, armor, several weapons, alarms, and what the rooms of each building can do. They stay in the game.
