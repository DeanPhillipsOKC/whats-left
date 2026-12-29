# 0057: No herd, and nobody gets in at night

Date: 2026-12-29
Status: Accepted. Replaces 0052, 0053 and 0054 in part.

**Context.** Dean finds the herd too close to another game, and not needed. The fence stays, so it still needs somebody to keep out.

**Decision.**
- **Model:** the actions `FaceHerd`, `HoldFence`, `Flee` and `Defend` are gone, with their events, the herd and the yard in `Home`, and `Home.isLost`. `NightVisit` now says for each side how many came and how many boards they broke, and what an open side cost.
- **The night:** who comes, and where, is decided as in 0052, by the seed, the day and the noise. Each breaks one board and walks away. Nobody is hurt and nobody gets in.
- **An open side** costs something once a night: one step of the garden, or one thing from the biggest pile in the stash when nothing grows. The biggest pile is where it is missed the least. The numbers are in `rules.json` under `home.openSide`. The garden grows before they come, so what they trample is missing in the morning.
- **A home is only lost by a death** with no boards and no things left, as in 0054. What to do about that is W-84.
- **The propane tank** cleared a side of the fence. It breaks up into 3 scrap now, so finding one is still worth something, and the loot in the rooms stays as it was.
- **The machete, the combat vest and the trauma kit** only came from herds. They stay in the content, because homes on the phone have them, and nothing gives them for now.
- **The save** is version 4. A home from the middle of a herd night opens as the evening of that day, and one that was given up opens with whoever fled from it. Somebody who had died at the fence is still dead, and a stranger can move in.
- **A raid that was left open** in the old version can't be read by the new one. Then the survivor is at home as before they went out, and the screen says so, as after every change to the state so far. W-96 deals with it.

**Consequences.** Nothing at home gets harder with time. That comes back with the winter. Old lines in the journal still name the herd, because they say what happened.
