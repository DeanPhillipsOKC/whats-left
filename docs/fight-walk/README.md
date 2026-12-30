# Walk and fight

**Out since 2026-12-30.** In the game it was slow and clunky (W-115). [You and Mara](../orders/README.md) takes its place. What is said about tapping and about bites that are shown before still counts.

An example for the builder. **For P13.** How to work from it is in [version-1.md](../version-1.md#working-from-the-examples). Dean has played it: "This is much better. Would be nice to have more options but as a POC it's really fun." Where the options come from is in [version-1.md](../version-1.md).

It is the third try. [With squares](../fight/README.md) was "a lot of fun", but Dean wasn't sure about the squares. [With places and turns](../fight-places/README.md) failed: "There's no way to move to the zombie and attack it."

- `index.html`: two fights to play in a browser, with a journal.
- `logic.js`: the rules. `sim.js` plays both fights in different ways.
- `bot.js` and `readlog.js`: a good player, and the reader for journals. [How the journal works](../fight-places/README.md#the-journal-for-support). The game itself gives no advice.

## The rules in short

- **Tap the floor to walk, tap a zombie to choose it.** If it is out of reach, the button says "Go and strike", and that takes both actions.
- Nobody sees squares. Positions sit on a lattice of a quarter of a step, so the same moves always give the same fight.
- Two actions a turn. One walk is three steps. Whoever has a zombie on them needs both actions to get away.
- A plain swing hits 75%, a shove or a shot 85%. One on the floor, one that is held, or one that is after somebody else and attacked from behind is hit for sure. The buttons show the odds, and the game doesn't explain why.
- Shove into a wall, furniture or another zombie, and it falls. Shelves can be pulled over, once each.
- Red arrows show who gets bitten at the end of the turn, dotted lines where they walk. Both are exact. One that hasn't noticed anybody never bites on that turn.

## What the simulator says

| How it is played | The diner | The pharmacy |
| --- | --- | --- |
| At random | always lost | always lost |
| Only swings | 57% won, 29% with nobody down | 92% won, 53% with nobody down |
| Good | 100% won, 0.3 hearts lost | 100% won, 0.4 hearts lost |

285 journals from random play were played again, and all ended the same way.

## What it would need

About as much as squares: real positions in a room, walking around furniture, and several people in a raid. The example with places would be cheaper, but it didn't work for Dean.
