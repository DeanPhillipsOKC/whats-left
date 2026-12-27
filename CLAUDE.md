# What's Left

A turn-based zombie survival prototype for one phone, a Pixel 10 Pro XL. Native Kotlin, local data only, no backend. The point of the prototype is to find out whether the idea is feasible and fun.

- Design and architecture: `docs/architecture.md`. Read the sections your item touches before you plan it.
- Work items: `docs/backlog.md`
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

1. Take the item named in the request. If none is named, follow the agreed order at the top of the backlog. After that, take the unblocked `Todo` item with the highest value divided by effort. On a tie, take the lowest ID.
2. Work on one item per session and one branch per item, named like `w-05-reduce`.
3. Write tests for the item's "Done when" checks. Run the full build and tests before calling it done.
4. Set the item's status in `docs/backlog.md` in the same change. Add follow-up work as new items instead of growing this one.
5. If the design doc is wrong or silent, choose the simplest option that keeps the rules above, record it in `docs/adr/`, and mention it in your summary.
6. When the item is finished and the full build passes, push the branch and merge it into `main` without asking. Dean always wants finished work merged. If he asks to hold a merge, hold it.

## Stop and ask Dean

- Any item with `Needs Dean` in the backlog. Prepare it, then stop for his result. Never fill in a playtest or phone result yourself.
- Starting milestone 2. It waits until Dean has played the raid and wants to continue.
- Adding a game engine, a network call, or a dependency outside the stack table.

## Commands

| Task | Command |
| --- | --- |
| Full build and all tests | `./gradlew build` |
| All tests, no lint or release build | `./gradlew test` |
| Core tests only | `./gradlew coreTest` |
| Simulator | `./gradlew :tools:simulator:run` |
| Simulator, other runs per bot and first seed | `./gradlew :tools:simulator:run --args="500 1"` |
| Install on the phone | `./gradlew :app:installDebug` |

The build needs JDK 21 and an Android SDK with platform 37.1. Set `ANDROID_HOME`, or put `sdk.dir=...` in `local.properties`.
