# 0060: Jobs at home are content, and a day ends with a turn for everybody

Date: 2026-12-29
Status: Accepted

**Context.** Everything to do at home was an action of its own, with its numbers somewhere in `rules.json` and its rules in Kotlin. Only you used time. In version 1 six people work, eat and heal while you are out.

**Decision.** A job is an entry in `jobs.json`, and there is one action for all of them, `HomeAction.Work(job, on)`.

| Field | What it says |
| --- | --- |
| `hours`, `noise`, `uses` | What it takes. `uses` can name any item, and so far it is always scrap |
| `at`, `skill` | What has to be at home, and what somebody has to have learned |
| `easier` | Something at home that makes it quicker, like the hand drill |
| `result` | One of ten kinds: rest, study, grow, harvest, meal, build, improve, make, strengthen, break up |

- **A new job of a known kind is only content.** A new kind of result is a class in `Jobs.kt`, and the compiler asks for its rules. A job without an icon of its own gets the general one for building.
- **Whether there is any use for a job** follows from its result: nobody naps in full health, and nobody tends a garden that is ready.
- **The order in the file** is the order in which bots see the jobs, and the first two of a kind are the two buttons of a spot.
- **Everybody else has a `task`** (a job, and what it is done on), and does it once at the end of each day until they get another one. If it can't be done that day, it costs nothing. You still choose hour by hour.
- **The end of a day** has one place, `endDay`, and a fixed order: work, food, the garden, noise, health. Whoever is out with the team has no part in it. Rules about "you" work for anybody, because each person has their turn as you.

**Consequences.** `:core:model` has `JobId`, `Task` and `Survivor.task`, and lost `Way`. The saved home has the task too. Health and energy events say whose they are. Nobody but you lives at home yet, so the game is the same: 1,050 bot games and the report match the version before.
