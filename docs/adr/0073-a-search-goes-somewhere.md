# 0073: A search goes somewhere

Date: 2026-12-30
Status: Accepted

**Context.** Whoever searched stood still until it was over ([W-112](../backlog/items/W-112.md)). They should walk to the shelves and desks, and be there when something stops them. So it can't be only a matter of the picture.

**Decision.**

- **`Searching.stops` has the places that each turn of a search goes to**, beside what each turn finds. It is worked out when the search begins, from the room and the place where they start, without dice. So the journal replays it.
- **Always the nearest thing that is left**, up to three in one turn, and in one turn no more than 8 steps after the first. A thing that was tapped comes first. With too few things in the room, it goes along the walls.
- **`IndoorEvent.SearchedAt`** says how they got there and what they work on. What is found there follows it. It makes no noise of its own, because the noise of a search has all of that in it.
- **In a fight a search goes no farther than one walk**, and nowhere for whoever has one of the dead on them. If not, a search would be the best way to run.
- **`"searched": false` in `furniture.json`** is for what nobody looks into, such as plants and toilets.

**Consequences.** What is found, the turns and the noise stay the same. Older saves open: a search without stops goes on in one place. Raids that were recorded before replay differently, because people stand somewhere else afterwards.
