# 0062: A journal that plays the game again

Date: 2026-12-29
Status: Accepted

**Context.** The log had one line for each life. It said that somebody died, but not why. Dean wants to send something that shows "if it's a poor strategy or if the game needs to be rebalanced".

**Decision.** Every action is a line in a journal, in words for a person and with the action itself for the tools.

| Line | What is in it |
| --- | --- |
| `begin` | The build, the seed, and the whole moment: the saved home, or the building with its chances |
| `move` | Time, day, hour, turn, what was seen, the button and its odds, what came of it, everything else there was to choose, seconds of thought, the action, and a mark |

- **`:core:journal`** has the format and `Rerun`, which plays it again. It knows which chances belong to what: each trip has its own, and nothing at home is left to chance. The app and the tools both use it.
- **The mark** is a short number made from the whole state. When it differs, the reader stops there and says so, instead of telling a story about another game.
- **A new `begin`** is written for each day, and whenever the moment isn't the one that the last line ended with: the app was opened again, or there is a new home. So each file can be played by itself, and one can be dropped.
- **The game never waits.** A move is handed to one thread behind it, with everything that is still to be worked out. A move takes about 700 letters.
- **30 files are kept,** one for each day that something was played.
- **The build** is the commit, in the version name of the app. Only the same build is sure to play a journal the same way.
- **Sharing** hands over one file through Android's `FileProvider`, from a folder with nothing else in it. The app still can't reach the internet, and the file goes only where Dean sends it.
- **The page** shows the newest 500 moves in sentences, with the lives that ended between them. `raids.txt` is as it was.

**The reader:** `./gradlew :tools:simulator:run --args="journal FILE"`. From the start of each turn, the careful bot finishes the raid 100 times, with other luck each time. It only knows what the player could know.

| What it shows | What it means |
| --- | --- |
| A good bot rarely gets home from the first turn | The raid is too hard |
| Many more misses than normal | Bad luck |
| The chance drops after a turn without a miss | That choice cost something |

**Consequences.** 200 games by the bots play again exactly in a test, and so do games through the app, also over midnight. The bot is not a perfect player: a small drop means nothing, so the reader only names a turn that costs 15 points or more.
