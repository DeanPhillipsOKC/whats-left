# A fight with two

An example for the builder. **Not ready to build yet.** It waits for Dean to play it, and for the end of the brainstorm in [vision.md](../vision.md).

- `index.html`: three fights to play in a browser.
- `logic.js`: the rules, apart from the screen.
- `sim.js`: `node docs/fight/sim.js` plays each fight in different ways.

## The questions it answers

1. Is a small team more fun than one person?
2. Is a fight without luck more fun?

**What Dean said (2026-12-29):** a lot of fun, but he isn't sure about the squares. Luck is fine. What frustrated him in his playtest was that the game was hard and he didn't understand the strategy. The next example is [without squares](../fight-places/README.md).

## The rules in short

- Everybody has two actions a turn: walk three squares, strike, shove, hold, guard or shoot.
- **Nothing is random.** The screen shows who will be bitten and where each of the dead will walk, and that is exactly what happens. Undo works until the turn ends.
- **One idea carries the fight: an open zombie dies from one blow.** It is open when somebody it isn't after stands behind it, when somebody else holds it, or when it is on the floor.
- A zombie keeps its eyes on whoever it is after. That makes a second person worth so much.
- Whoever has a zombie on them needs both actions to walk away.
- Shove into a wall, a table or another zombie, and it falls. Guard throws off the first one that bites.
- Bat and gun are loud. Four marks of noise bring one more.
- The big one can't be shoved, and guard only blocks it.

## What the simulator says

Hearts lost per fight, out of 8 (11 with Pete).

| How it is played | The diner | The pharmacy | Pete |
| --- | --- | --- | --- |
| Always hits whoever is nearest | 3 | 1 | 6, and somebody goes down |
| Thinks ahead and uses every move | 0 | 0 | almost 0 |
| At random | loses most | loses all | loses all |

**Weaknesses:** Hold is rarely the best move. Whoever thinks long enough gets out without a scratch, so real fights need more pressure than these.

## What it would need

The game has rooms without squares today, and a raid has one person. This needs squares in rooms and many people by id ([scaling.md](../scaling.md)). It is the biggest change among the examples. The rules stay in the combat package of `:core:engine`.
