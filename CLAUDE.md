# What's Left

A turn-based zombie survival prototype for one phone, a Pixel 10 Pro XL. Native Kotlin, local data only, no backend. The point of the prototype is to find out whether the idea is feasible and fun.

- Design and architecture: `docs/architecture.md`. Read the sections your item touches before you plan it.
- Work items and phases: `docs/backlog/`, through the `backlog` skill
- Decisions: `docs/adr/`
- Shortcuts to revisit if it ever goes public: `docs/before-release.md`
- Measured phone results: `docs/m0-results.md` (created by W-02)

## Rules

1. Modules under `:core` never import Android.
2. Only `:core:engine` changes game state, through one function: `reduce(state, action, random)`.
3. All randomness comes from a seeded generator passed in. City, loot, combat and stories each get their own stream.
4. The AI returns text and slot letters only. A number, item or id from the model never reaches game state.
5. A story is saved once accepted and is never written again.
6. Every AI request has a template that can answer it. The full game must be playable with AI switched off.
7. The full game must be playable offline. The internet permission is allowed while this is a personal prototype. Record any shortcut like that in `docs/before-release.md`.
8. The core never reads the system clock.
9. A change to `:core:model` needs a short decision record in `docs/adr/`.

Keep movement and combat in their own packages inside `:core:engine`. A later real-time version would replace only those rules.

Game numbers (noise, health, loot, odds) live in content JSON, never in code.

## Working an item

Use the `backlog` skill (`.claude/skills/backlog/SKILL.md`) to pick, work, add or finish an item, and to close a phase. It says what to read. Do not read all the item files.

When the item is finished and the full build passes, push the branch and merge it into `main` without asking. Dean always wants finished work merged. If he asks to hold a merge, hold it.

## Stop and ask Dean

- Any item with `Needs Dean`. Prepare it, then stop for his result. Never fill in a playtest, phone result or verdict yourself.
- Closing a phase, or working on anything outside the current one. A phase closes only when Dean answers its exit question.
- Adding a game engine, a network call, or a dependency outside the stack table.

## Commands

| Task | Command |
| --- | --- |
| Full build and all tests | `./gradlew build` |
| All tests, no lint or release build | `./gradlew test` |
| Core tests only | `./gradlew coreTest` |
| Simulator | `./gradlew :tools:simulator:run` |
| Simulator, other runs per bot and first seed | `./gradlew :tools:simulator:run --args="500 1"` |
| Check the backlog | `python3 .claude/skills/backlog/scripts/backlog.py check` |
| Install on the phone | `./gradlew :app:installDebug` |

The build needs JDK 21 and an Android SDK with platform 37.1. Set `ANDROID_HOME`, or put `sdk.dir=...` in `local.properties`.
