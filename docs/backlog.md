# Backlog

Take the unblocked `Todo` item with the highest value divided by effort. Effort and value run from 1 to 5. Status is `Todo`, `Doing`, `Needs Dean` or `Done`.

Covers milestones 0 and 1 only. Milestone 2 items get written after Dean has played the raid.

| ID | Item | Effort | Value | Blocked by | Status |
| --- | --- | --- | --- | --- | --- |
| W-01 | Project skeleton and build checks | 2 | 5 | None | Done |
| W-02 | Phone probe app | 2 | 5 | W-01 | Done |
| W-03 | Core types and seeded random streams | 2 | 5 | W-01 | Done |
| W-04 | Preset format, loader and validator | 3 | 4 | W-03 | Done |
| W-05 | Moving, searching and noise | 3 | 5 | W-03, W-04 | Done |
| W-06 | Floor plan generator | 4 | 5 | W-04 | Done |
| W-07 | Enemies and combat | 3 | 4 | W-05 | Done |
| W-08 | Simulator | 3 | 4 | W-06, W-07, W-14 | Done |
| W-09 | Rough raid screen | 4 | 5 | W-05, W-06, W-07, W-14 | Done |
| W-10 | Ink style study | 2 | 4 | W-09 | Todo |
| W-11 | Raid playtest and tuning | 2 | 5 | W-07, W-08, W-09 | Todo |
| W-12 | Choose what to carry when the pack is full | 2 | 3 | W-05 | Todo |
| W-13 | Try structured output on the phone | 2 | 3 | W-02 | Todo |
| W-14 | Start a raid in a new building | 2 | 5 | W-06, W-07 | Done |
| W-15 | Let the bots see what the player sees | 1 | 2 | W-08, W-09 | Todo |

## Done when

### W-01 Project skeleton and build checks
- All modules in the architecture diagram exist and build.
- A test fails if anything under `:core` imports Android.
- One command runs the full build and all tests, and `CLAUDE.md` lists it with the other commands.

### W-02 Phone probe app
- A separate `:tools:probe` app shows the base model name, token limit, available features and structured output support.
- It times 20 requests at three prompt sizes and records speed and failures.
- A quota run sends requests until a busy or battery-quota error, then records the count, the error and the wait given.
- Results can be copied out as text, and the app works in airplane mode.
- `Needs Dean`: he installs it, runs it and pastes the results into `docs/m0-results.md`. Then update the AI budgets in `docs/architecture.md`.

### W-03 Core types and seeded random streams
- State, actions, events and ids are immutable types in `:core:model`, and state survives a round trip through JSON.
- City, loot, combat and stories have separate random streams. Drawing from one never changes another.

### W-04 Preset format, loader and validator
- 12 room types, 30 items and the numbers in Core rules load from JSON.
- The validator names the file and field for a missing reference, duplicate id or out-of-range value.

### W-05 Moving, searching and noise
- `reduce` handles sneak, walk, both searches, doors, windows and leaving, using the noise and turn costs from content.
- The 30, 60 and 90 noise thresholds each trigger their effect once per crossing.
- Replaying a saved action list gives an identical state.

### W-06 Floor plan generator
- Across 10,000 seeds, every room can be reached and no key is locked behind its own door.
- The same seed gives the same building, and a building generates in under 200 ms.

### W-07 Enemies and combat
- Shambler, Sleeper and Runner follow the rules in Core rules. The Former waits for milestone 3.
- Every enemy exposes its next move, and every choice exposes its odds before it is taken.
- Observed hit rates over 10,000 rolls match the odds shown, within 2 points.

### W-08 Simulator
- Careful, greedy and reckless bots play 10,000 raids from one command.
- The report shows death rate, turns, peak noise and loot per raid, by bot style.
- No raid reaches a state with no legal action.

### W-09 Rough raid screen
- A full raid is playable with one thumb: floor plan, noise meter, action bar, enemy intent and odds.
- Unseen rooms stay hidden.
- Tap to result is under 100 ms on the phone (Dean confirms in W-11).

### W-10 Ink style study
- One street and one building, each drawn in three distinct ink styles, in light and dark.
- `Needs Dean`: he picks one or rejects all three.

### W-11 Raid playtest and tuning
- An installable build starts a new random raid in one tap and keeps a log of each raid.
- `Needs Dean`: he plays five raids. If he does not want a sixth, tune noise, search times and room counts, then repeat.

### W-12 Choose what to carry when the pack is full
- The survivor can drop an item, and take one that an earlier search left behind.
- An item is never lost or in two places.

### W-13 Try structured output on the phone
- The probe asks for an `EncounterDraft` 20 times and records speed, errors and how many replies are complete. The build tools and the type are already in the probe.
- The report includes the replies themselves, so Dean can judge the writing.
- `Needs Dean`: he runs it and pastes the results into `docs/m0-results.md`.

### W-14 Start a raid in a new building
- One call takes a seed and a building type, and gives a raid ready to play: the survivor behind the front door, and shamblers and sleepers in the rooms.
- The base threat count and where the dead may start live in content, with validator ranges. No enemy starts in the entry, and there are no runners.
- The same seed gives the same raid, and across 10,000 seeds every raid starts with a legal action.

### W-15 Let the bots see what the player sees
- Bots know about the dead in every room seen so far, as the raid screen shows them, and still nothing about unseen rooms.
- The first results in `docs/adr/0012-simulator-bots.md` are updated if they change.
