# 0013: Raid screen

Date: 2026-12-26
Status: Accepted

**Context.** W-09 makes a raid playable. The design asks for a floor plan, a noise meter, an action bar, enemy intent and odds, all with one thumb. It does not give a layout, or say which of the dead the player can see.

**Decision: what is shown.**
- `raidView` turns the game state into a `RaidView`, and the screen draws only that. It is plain Kotlin, so tests check what is hidden without a phone.
- Rooms stay hidden until the survivor has been in them. The outline of the building is always shown, because it can be seen from the street.
- The dead are shown in every room seen so far, not only the survivor's. A long search is not interrupted, so the player needs to see what is walking over. The dead in unseen rooms are left out of the plan, the list and the news.
- A warning names the room where the dead will come in only if that room has been seen.

**Decision: how it plays.**
- Every legal action is one button at the bottom, and one tap does it. There is no confirmation. Letters and numbers match each button to the plan.
- Each button shows its odds, turns, noise and stamina. `Engine` has new functions, `cost` and `staminaCost`, and `reduce` spends the same cost, so the two cannot differ.
- During a fight the list holds only what can be done. If it is still too long, it scrolls.
- The plan and the list have fixed places, so nothing moves between taps.
- A tap on a button that is already out of date does nothing. "New raid" waits 0.7 seconds, so a double tap on Leave does not skip the result.
- The screen is upright only, and light only. The colors and drawing are rough until W-10.
- A new raid is a random building type with a random seed.

**Consequences.** If Android closes the app, the raid is lost. Saving comes with milestone 2. The simulator's bots know less than the player, because they only see the dead in their own room. W-15 fixes that.
