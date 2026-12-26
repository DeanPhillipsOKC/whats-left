# 0005: Content files

Date: 2026-12-26
Status: Accepted

**Context.** W-04 moves the presets and game numbers into JSON. The design gives the numbers, but not the file layout, the list of rooms and items, or how loot is described.

**Decision.**
- Three files in `core/content/src/main/resources/content/`: `rules.json`, `rooms.json` and `items.json`. They ship inside the module, so the app, simulator and tests all read the same copy.
- Actions, thresholds and enemies are named fields, not lists. Leaving one out is a loading error.
- An item has tags such as `medicine`. Rules and later effect presets ask for a tag, not one exact item.
- A room lists how many items it starts with and a weight for each item that can turn up. Keys are never random loot, because the floor plan generator has to place them where they can be reached.
- Loading checks everything and reports all range and reference mistakes at once, each with its file and field. The game does not start with bad content.
- Every number has an allowed range in the validator, wide enough for tuning. A test breaks each number in turn, so a new one cannot be added without a range.

**Consequences.** Room names, item names and loot weights are first guesses to tune in W-11. The design has no numbers yet for some things, and none were made up here:
- W-05: the turns and noise for unlocking a door and for leaving.
- W-07: odds, damage dealt by the survivor, the cost in turns and noise of shoving and slipping past, and the size of an arriving group.

Effect presets are not part of this format yet. They belong with encounters in milestone 2.
