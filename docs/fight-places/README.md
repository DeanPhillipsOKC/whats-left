# The same fight, without squares

**Out.** Dean, 2026-12-29: "There's only preset areas where you can move, and if you have a melee weapon, there's never any zombies next to it. There's no way to move to the zombie and attack it." [The next try](../fight-walk/README.md) fixes that. The part about the journal below still counts.

Dean on [the fight with squares](../fight/README.md): "It's a lot of fun but I don't know how I feel about the square tiles. I kind of like combat the way it was but with more options."

- `index.html`: two fights to play in a browser, with a journal.
- `logic.js`: the rules. `sim.js` plays both fights in different ways.
- `bot.js`: a good player. Only for the simulator and for reading journals. **The game gives no advice.**
- `readlog.js`: `node docs/fight-places/readlog.js journal.txt` reads a journal that Dean sends.

## The rules in short

- Everybody has two actions a turn. The dead are so many turns away, like in the game today.
- **A room has a few places,** and each is good for something: a table to shove one into, a counter to shove one over, a shelf to pull down, a doorway where only one can reach you.
- **A plain swing can miss** (75%, shove and shot 85%). A blow against one on the floor, one that is held, or one that is busy with somebody else never does. Nobody tells the player that. The button shows 100%, and the rest is theirs to find out.
- Shout, and they come for you instead of your partner.
- Undo works until something was up to chance.

## What it would need

Much less than squares. The game already counts turns until the dead arrive. New are places in a room, more moves, and several people in a raid.

## What the simulator says

| How it is played | The diner, won | The pharmacy, won |
| --- | --- | --- |
| At random | 0% | 3% |
| Only swings | 33% | 98%, but somebody goes down |
| Good | 100%, about 1 heart lost | 100%, almost nothing lost |

# The journal for support

Dean, 2026-12-29: if he has a hard time and can't say why, he sends the journal, and Claude finds out "if it's a poor strategy or if the game needs to be rebalanced".

The game has one line for each raid today (`RaidLog`, ADR 0018). That says that somebody died, but not why. This one keeps, for each move:

1. what the player saw at the start of the turn,
2. the move, its odds and what came of it,
3. **what else was possible,** and how long the player thought about it,
4. moves that were taken back.

At the end stands one line with the start number and every move. The core has no other randomness, so that line plays the whole game again, exactly. 265 journals from random play were played again, and all of them ended the same way.

`readlog.js` then lets a good player finish the fight from the start of each turn, 200 times. That tells three things apart:

| What it shows | What it means |
| --- | --- |
| A good player rarely wins from the first turn | The fight is too hard. Rebalance it |
| Many more misses than normal | Bad luck |
| The chance drops after a turn without many misses | That choice cost something |

Rules for the game: it stays on the phone until Dean shares it, it has no names of real people, and it carries the build number, because a start number only gives the same game on the same build.
