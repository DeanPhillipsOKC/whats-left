# 0071: Somebody in the building

Date: 2026-12-30
Status: Accepted

**Context.** The fight was made for more than one person, and until now there was only you ([W-107](../backlog/items/W-107.md)). `:core:model` had no place for somebody who waits, or for whoever came along.

**Decision.**

- **Somebody waits.** `Raid.meeting` holds the person, their plight and their one line. `Crowd.waiting` says where they stand. They are in the way like anybody else, but the dead don't look for them, so nobody loses them before the choice. The content (`meetings` in `rules.json`) sets how often, the names and the lines. It is 65% of all buildings, and in 80% of those they are close to the way in when there is a room for it ([W-108](../backlog/items/W-108.md)).
- **One choice.** `BringAlong` or `LeaveBehind`, for one action. Whoever is left behind is gone.
- **Whoever comes along is a person like you.** They get an id, and stand in `people` and in the team of the raid. `Raid.companion` remembers what they came with. Every rule that names a person already works for them.
- **Two moves that need two.** `Hold`: one of the dead can't act in its next turn, and is open for the other. Not on a heavy one, one that is down, asleep or held already. `Dead.heldBy` lasts until the holder does anything else. `Call`: all that hunt somebody else and are in view come for the caller (`Dead.isCalled`), and it is loud.
- **Everybody leaves on their own.** The raid ends when nobody is inside. If you live, you go home. If not, it is a death, after the other one is out. Whoever falls drops their pack. Outside, the other one says goodbye, and leaves you whatever they have beyond what they came with.
- **`GameState.isOver` is false** while anybody still stands inside.
- **Who is played is only on the screen.** The rules don't know it, it isn't saved, and it isn't in the journal, because each action says who does it. After a restart it is you. In a fight the screen turns to the other one when the first has no action left, but not when they have just come into a new room.
- **Six buttons still.** With two people "Hold it" takes the place of "Guard" for one of the dead. Guarding is there with the room chosen, next to "Call them".

**Consequences.** All new fields have a default, so older saves open. P15 can use the same rules for people from home, and more than two at once needs only more room on the screen.
