# 0068: The fight on the screen

Date: 2026-12-30
Status: Accepted

**Context.** Everybody has a place now, and time stops when something happens. The screen still showed rooms with a list of buttons for each ([W-104](../backlog/items/W-104.md)).

**Decision.**

- **The map is the way to choose.** A tap on the floor walks. A tap on one of the dead, a door, shelves or a thing chooses it, and the buttons are about that one. The row of chips above the buttons is gone.
- **At most six buttons:** up to four for what is chosen, the pace, and the end of the turn. They keep their place.
- **"End turn" in a fight and "Wait" outside of one are the same button.** In a fight it says what the bites take, and has to be held when they kill.
- **The camera shows 6.3 squares across,** so that a step is large enough for a finger. One button shows the whole building.
- **What stopped somebody comes first in the news.** "Comes in" is only said of one that walked. One that was there already is seen: "You see a sleeper."
- **After a stop, taps count again after half a second.**
- **On guard only in a fight.** Outside of one it did nothing and took energy.
- **An open raid without places starts at its door.** The pack, the health and the day are those from the door, and the old file is kept beside it.
- **The rules for rooms are deleted,** and `Enemy` is only what the generator puts in a room: its kind, and whether it is awake.

**Consequences.** Two tests of the balance went with the old rules: that no way of fighting is best, and that no kind of building is far deadlier. W-106 brings the first one back. The second waits for W-108 and P10.
