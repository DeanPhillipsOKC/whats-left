# 0035: Saving a run

Date: 2026-12-27
Status: Accepted

**Context.** A run goes on until the survivor dies (0034), so it has to survive Android closing the app (W-47).

**Decision.** `run.txt` holds the whole moment at the door of the current building, and then one line for each action since. Opening the app plays those actions again. Everything in the game is repeatable, so this gives back the same moment, with its map stains, news and random numbers, and without a format for each of them. Each building starts the file over, so it stays small and quick to open.

**After an update.** Each line also has a short mark of how the game stood. If an action is no longer possible, or leads somewhere else, the building starts over at its door, and the game says so. If even the door cannot be read, or it holds something that is gone from the content, a new run starts and the game says so. The raid log and the best score are in other files.

**Rejected.** Writing the whole moment after every tap. It is more to write each time, and what the screen remembers would need a format of its own.

**Consequences.** Changing the rules costs a player at most the building they are in. Going back to the door by closing the app is only possible after an update. The database in the architecture waits for the city.
