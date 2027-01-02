# 0084: The dead notice you

Date: 2027-01-01
Status: Accepted

**Context.** A strike at somebody who sleeps or looks the other way never misses, always kills, and can't be heard. Nobody else in the room did anything about it, so a room full of the dead was a row of free kills. In seven raids no bite took any of Dean's health (W-135).

**Decision.**

- **A body that falls is heard in its room,** apart from the noise of the building. So is a door, a window or a safe that gives way, furniture that comes down, and somebody who is knocked over. The place goes in `Crowd.thuds`, and the room hears it once, at the end of the turn.
- **Whoever is awake** turns around to it and goes to look, and is after you in its next turn if it sees you. **Whoever sleeps** stirs (`Dead.stirred`), and the second time it is up and after you (`wakesAfter`).
- **All of it happens after the dead had their turn.** So it can be seen for a whole turn before anybody is bitten, and what is shown about the next bites stays exact.
- **Nobody stands still forever.** In a quiet turn 20% of those who stand around look to one side, and 4% go to a room next door (`Dead.roams`). Chance decides that after the turn of the dead as well.
- **From behind** they notice you from 6 points, which is right next to them, and no longer from 3.
- **The danger of a place** decides how many are on their feet: 30%, 60% and 90% (`awakePercent`). It took the place of the weights of the room, which only still say where somebody never sleeps or never stands.
- **Bites and health of the dead stay as they were.**

**Consequences.**

- One or two are free, and the rest of the room is a fight. Somebody alone in a room still dies in silence.
- A saved raid goes on. The new fields start out empty.
- The bots lose less health at danger 2 and 3 than W-135 aimed for. More of that would take harder bites, which is for P10.
