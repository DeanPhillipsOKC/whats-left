# 0058: People by id, and you are one of them

Date: 2026-12-29
Status: Accepted

**Context.** Fights with a team, jobs, trust and going on as somebody else all need more than one person. The state had one `survivor`.

**Decision.**
- **Model:** `GameState` has `people` by `SurvivorId`, and `you` says who the player is. `state.survivor` is short for that one, so rules about you read as before. The day somebody moved in belongs to them, and not to the home.
- **A raid has a `team`** of up to three ids. It is empty before a raid begins and once everybody is home. Today it is always you alone.
- **At home** is whoever is not in the team of a raid that goes on. While somebody is out, nobody else can go.
- **A stranger** gets an id that nobody had before. Whoever else lives there stays.
- **The save** has everybody else in `others`, next to `survivor`, who is you. That is still version 4: a file without `others`, or without a day for the survivor, opens as before.

**Consequences.** The same seeds give the same results: 1,050 whole bot games and the report of the simulator were compared step by step before and after. Events about the survivor don't say who yet. They get an id with the first item in which two people can be hurt (P13).
