# 0081: A fall is not a death

Date: 2026-12-31
Status: Accepted

**Context.** Somebody at 0 health in a building was dead, and their best things were gone for good ([W-84](../backlog/items/W-84.md)). Now they are left for dead, wake up at home and can go back for the pack.

**Decision.**

- **One number says how many falls somebody gets through before their wounds heal.** It is `survives` in `rules.json`, and it is 1. With 0 every fall is a death. The three choices in the options are in the content too, and a home keeps its own number once somebody has chosen (`Home.falls`).
- **`RaidStatus.FELL` is a third way for a raid to end.** The only thing to do then is `WakeUp`, so a game that was closed on that screen opens on it again, and the journal can play it again. Whoever falls while no falls are left dies as before.
- **`Survivor` counts `falls`, `wounds` and `healsIn`.** A new fall starts the nights again. When they are over, every wound is healed.
- **A place where a pack lies is kept as what is different about it** (`Home.left`): its number, the day it was last searched, which rooms are searched, how many of the dead were still up, and the packs. The building is made again from the seed, as every building is. It is always one of the places to go to, on top of the usual ones.
- **A pack belongs to a room and a spot in it.** If a later version builds that place in another way, the pack lies as near to there as it can. Taking it is one action. What doesn't fit stays, and so does the mark.
- **A body is a pack whose owner died.** It has their name and face. It is no enemy, so nothing can ever wake it.
- **After a death `GoOnAs` comes before `MoveIn`.** A stranger is only offered when nobody is left at home. Nobody can live there with you yet, so until W-85 this is only seen in tests. It takes the first of them, and whoever builds W-85 can let the player choose.
- **The choice is an action,** `AllowFalls`, that is allowed at home but isn't in the list of things to do there.

**Consequences.** Old homes open as they are, with nobody wounded and nothing left behind. The simulator counts a fall as a lost raid, so its numbers for a single raid still mean the same.
