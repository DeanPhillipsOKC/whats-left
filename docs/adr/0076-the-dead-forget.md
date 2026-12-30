# 0076: The dead look, forget and go along

Date: 2026-12-30
Status: Accepted

**Context.** Two of the dead were a serious problem, and one that had noticed you never lost you again. The dead of the example in `docs/orders` are slow and stupid, and dangerous because there are many ([W-118](../backlog/items/W-118.md)).

**Decision.**

- **`Dead.goes`** is where one of them goes: to whom it saw last, to what it heard, or to something that broke. It knows a place, and not who is there.
- **`Dead.lost`** counts the turns since it saw anybody. After 5 it is `IDLE` again, and `FightEvent.DeadLost` says so.
- **`Dead.drawn`** counts the turns for which it only has eyes for something that broke.
- **Noise makes nobody `HUNTING`.** Whoever hears something goes there to look, and has to see somebody first.
- **They look around at the end of their turn,** after they have walked. One that stands around sees only in front of it. One that is after somebody takes along whoever stands right beside it.
- **They stand in groups.** `danger.groups` in `rules.json` says how large and where.

The distances and the turns are `fight.senses` in `rules.json`.

**Consequences.** Someone can get away through a door, come up from behind and draw a crowd off. Older saves open: nobody in them is on the way anywhere, and whoever was after you still is. Who is in a building that was placed before stays as it was.
