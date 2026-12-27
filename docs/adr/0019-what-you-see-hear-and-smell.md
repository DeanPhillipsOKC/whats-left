# 0019: What you see, hear and smell

Date: 2026-12-27
Status: Accepted

**Context.** W-20 gives each building a story and each room a line or two, all hand-written. Dean decided that sounds and smells are real clues: they can point to one of the dead behind a door, never with a number, and they are always true.

**Decision: the texts.**
- `stories.json` holds four stories for each building type. A story has an opening, which says who was here and what happened, and the traces it left in some rooms. Other rooms draw from four usual lines for their type.
- `StoryTeller` in `:core:director` picks the story and every room's line before the raid starts, from the stories stream. They never change after that, and no line repeats within a building.
- Loading refuses a text that could turn out to be false. A room line or an opening cannot name an item, a door, a window, the dead, a smell, a sound, or a room the building may not have. No text has a digit. The words to refuse are listed in `stories.json`, and item names are added by themselves. The check only knows words, so new lines still need a careful reader.

**Decision: the clues.**
- On entering any room, new or not, the survivor may notice one of the dead behind a door there, if the map does not show that room yet. This happens 75% of the time, so noticing nothing never proves that a room is clear.
- Movement and groans mean it is awake. Smells, flies and a slow rattle mean it lies still.
- The clue names the door by its letter on the map. It is worked out from the state after the action, so it is true at the moment it is shown. It goes away with the next action, because the dead move.
- With no clue to give, the text may mention the dead in the room itself.

**Decision: the screen.**
- A raid opens with the story and a "Go in" button. In the largest entry rooms there was no space for it next to the buttons.
- Clues and room lines are part of the news. The room's line comes last, and it returns whenever there is no other news.

**Changes to `:core:model`.** None. The words are not part of the game state, so the engine and the bots never see them.

**Consequences.** The clues help the player but not the bots, so the simulator's results stay the same and now understate a careful player a little. The story lives in memory with the raid. When raids are saved, the story has to be saved with them, because the stories stream has moved on by then. W-21 can fill the same `BuildingStory` and reuse the word lists.
