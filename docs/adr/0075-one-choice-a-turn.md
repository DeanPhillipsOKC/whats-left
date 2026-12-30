# 0075: One choice a turn

Date: 2026-12-30
Status: Accepted. It replaces [ADR 0072](0072-what-somebody-is-after.md), [ADR 0065](0065-two-actions-then-the-dead.md), and who is played and the hold in [ADR 0071](0071-somebody-in-the-building.md).

**Context.** Dean played two actions a turn for each person ([W-115](../backlog/items/W-115.md)): slow, clunky, not fun. [The example](../orders/README.md) has one choice a turn, and he liked it.

**Decision.**

- **An action is a whole choice.** It walks to where it can be done, does it, and ends when it is done or when something stops it. Only dropping something takes no turn. So there is no `EndTurn`, no `Stand.actions`, no `Pace`, and no goal that somebody is still on their way to.
- **`engine/order`** has the way there. `Toward` says where to stand, how far that is and what it costs. `Draft.follow` walks and works, turn after turn. What stops it depends on its `Heed`: a move at one of the dead (`AIMED`) isn't stopped because others notice you, a walk (`WALKING`) is, and work (`WORKING`) stops for anybody who comes for you.
- **A turn** is: you, then whoever is with you, then all the dead at once.
- **Only one of the dead that had hold of somebody when the turn began bites in it**, and only that somebody. So what will bite is known before every choice. `Engine.bitesAfter` plays the turn of the dead for a choice, for both ways that it can go.
- **You are always you.** `who` stays in every action, because the journal and the rules need it, but only `GameState.you` can be told what to do. Whoever is with you follows fixed rules in `indoors/Companion.kt`. When you fall, the raid is over. When you leave, they come too.
- **A guard** lasts the whole turn, and the first one that would have bitten falls. `Dead.down` counts how many turns it stays there.
- **Walking makes no noise.** A blow that can't miss, by hand and at one that hasn't noticed, makes `quietNoise`.
- **Armor** stops so much damage in each building (`Stand.stopped`), where it took something off every bite and made steps louder. Every bite is 1 or 2 now, so taking something off each would have stopped them all.

**Consequences.** An older save opens. A raid in progress starts again at its door, because its actions mean something else now. Journals from before this can only be read on their own commit, as before.
