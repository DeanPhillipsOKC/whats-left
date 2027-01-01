# What's Left

A turn-based zombie survival game for Android, tested on one phone, a Pixel 10 Pro XL. Native Kotlin, local data only, no backend, and no AI while people play. Dean wants to sell it, so build it to last.

- **What is being built, and what is not: `docs/version-1.md`.** It wins over every older plan.
- Examples that Dean has tried and liked: `docs/orders` (the fight), `docs/town` (the city), `docs/figures`, `docs/faces`, `docs/people`, `docs/talk`. `docs/version-1.md` says how to work from them.
- Design and architecture: `docs/architecture.md`. Read the sections your item touches before you plan it.
- Work items and phases: `docs/backlog/`, through the `backlog` skill
- Decisions: `docs/adr/`
- What every screen looks like: `docs/screens/`
- Shortcuts to revisit if it ever goes public: `docs/before-release.md`
- Measured phone results: `docs/m0-results.md` (created by W-02)

## Rules

1. Modules under `:core` never import Android.
2. Only `:core:engine` changes game state, through one function: `reduce(state, action, random)`.
3. All randomness comes from a seeded generator passed in. City, loot, combat and stories each get their own stream.
4. The app has no internet permission, and `ManifestTest` checks what the libraries add. Record any other shortcut in `docs/before-release.md`.
5. The core never reads the system clock.
6. A change to `:core:model` needs a short decision record in `docs/adr/`.

Keep movement and combat in their own packages inside `:core:engine`. A later real-time version would replace only those rules.

Game numbers (noise, health, loot, odds) live in content JSON, never in code.

## Working an item

Use the `backlog` skill (`.claude/skills/backlog/SKILL.md`) to pick, work, add or finish an item, and to close a phase. It says what to read. Do not read all the item files.

## Scope

New ideas go to `docs/backlog/ideas.md`, also good ones, and also Dean's. They get their place in the order from there. Nothing has to leave for them (Dean, 2027-01-01). The vision, the examples and the reviews come from another Claude chat of Dean's. Here, things get built.

## Decide yourself

Record these in an ADR or the item's outcome, and carry on:

- Design gaps, tuning, item order within a phase, splitting items, and adding items the current phase needs.
- Libraries. Test and build tools are always fine. One that ships in the app is fine if it is free, widely used, openly licensed and works offline. Add it to the stack table in `docs/architecture.md`.
- Merging. When the item is finished and the everyday check passes, push the branch and merge it into `main` without asking. Dean always wants finished work merged. If he asks to hold a merge, hold it.

## Stop only for

- Spending money, publishing the app, or sending anything off Dean's phone.
- Any call to a paid AI. Never make one. There is no AI in the game, its tools or its tests (`docs/adr/0056-no-ai.md`).
- Deleting his data, such as the raid log, or anything git can't undo.
- Switching to a game engine.

## When something needs Dean

- Only playing the game, running a test on his phone, or a matter of taste can be `Needs Dean`. Never fill in those results yourself. A phase closes when he answers its exit question.
- Don't sit idle. Move to the next unblocked item, as the `backlog` skill says.
- Keep the "Waiting on Dean" list at the top of the board short, with exact steps and how long each takes.

## Checks

The deep check has all of the big numbers, such as 80,000 buildings and 4,000 random games. The everyday check has every rule and every screen, and the first few of the same games. A test that plays many of them takes its number from `many(deep, everyday)` in `testing/`. One that only compares averages begins with `onlyWhenDeep()`.

- **Everyday:** once before merging. Not after each change. GitHub does it once more on `main`.
- **Deep:** before a build that Dean plays, and each night on GitHub if `main` changed. Dean only gets an app from there, so its tests have always passed. Run it before merging too when you change how a random building, raid or fight goes.

## Commands

| Task | Command |
| --- | --- |
| While working: only the tests of what you change | `./gradlew :core:engine:test --tests "*FightTest"` |
| Everyday check, once before merging | `./gradlew everyday` |
| Deep check on GitHub, before Dean plays. It makes the app for him | `gh workflow run deep.yml` |
| Deep check here | `./gradlew build -Pdeep` |
| Core tests only | `./gradlew coreTest` |
| Simulator | `./gradlew :tools:simulator:run` |
| Simulator, other runs per bot and first seed | `./gradlew :tools:simulator:run --args="500 1"` |
| Read a journal that Dean shared, on the commit in its first line | `./gradlew :tools:simulator:run --args="journal FILE"` |
| Redraw `docs/screens`, then look at what changed | `./gradlew :app:testDebugUnitTest --tests "*ScreensTest" -PdrawScreens` |
| Check the backlog | `python3 .claude/skills/backlog/scripts/backlog.py check` |
| Install on the phone | `./gradlew :app:installDebug` |

The build needs JDK 21 and an Android SDK with platform 37.1. Set `ANDROID_HOME`, or put `sdk.dir=...` in `local.properties`.
