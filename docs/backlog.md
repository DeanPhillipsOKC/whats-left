# Backlog

Take the unblocked `Todo` item with the highest value divided by effort. Effort and value run from 1 to 5. Status is `Todo`, `Doing`, `Needs Dean` or `Done`.

Covers milestones 0 and 1, and the first step outdoors. The rest of milestone 2 gets written once the raid is fun.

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
| W-11 | Raid playtest and tuning | 2 | 5 | W-07, W-08, W-09, W-16, W-17, W-18, W-22, W-23, W-24 | Todo |
| W-12 | Choose what to carry when the pack is full | 2 | 3 | W-05 | Todo |
| W-13 | Try structured output on the phone | 2 | 3 | W-02 | Todo |
| W-14 | Start a raid in a new building | 2 | 5 | W-06, W-07 | Done |
| W-15 | Let the bots see what the player sees | 1 | 2 | W-08, W-09 | Todo |
| W-16 | Use items during a raid | 2 | 5 | W-09 | Done |
| W-17 | Floor plans that make sense | 2 | 5 | W-06 | Done |
| W-18 | Stats and equipment | 3 | 5 | W-16 | Done |
| W-19 | Streets between buildings | 5 | 4 | W-11 | Todo |
| W-20 | What you see, hear and smell | 2 | 4 | W-09, W-17 | Todo |
| W-21 | AI stories for buildings | 4 | 4 | W-13, W-20 | Todo |
| W-22 | Stamina that matters | 2 | 5 | W-18 | Todo |
| W-23 | Armor | 2 | 4 | W-18, W-22 | Todo |
| W-24 | Crafting during a raid | 4 | 5 | W-18, W-22 | Todo |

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

Dean's result after playing the W-18 build, 2026-12-27: he found it fun and addictive, and wanted a sixth raid despite its shortcomings. The raid log is still to be built.

His notes:
- It needs prose (W-20, W-21) and visuals (W-10). The concept is fun.
- Combat seems hard, though maybe because he does not run enough before he has better weapons and armor.
- Too many things restore stamina, and there is not enough to spend it on. Part of that may be how incomplete the game is.
- He pictures a turn-based Project Zomboid: lots of advanced crafting and uses for things, without needing good hand-eye coordination.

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

### W-16 Use items during a raid
- Bandages, painkillers and first aid kits heal, and food and drink restore stamina, using numbers from content.
- The open pack says what every item is for, and each use is one tap.

### W-17 Floor plans that make sense
- Room positions follow how real buildings work. In a house, the entry opens into the living room, and bedrooms and the bathroom are farther in. Stores get rules of their own.
- The rules live in content, and hold across 10,000 seeds for each building type.
- The checks from W-06 still pass: every room can be reached, and no key is locked behind its own door.

Notes for whoever starts it:
- Dean asked for this after playing: the living room and the entry were on opposite sides of a house.
- The cause is in `BuildingGenerator.kt`. `roomTypes` shuffles the room types over the areas, and `insideDoors` joins neighbors at random. Neither looks at what a room is. `docs/adr/0009-floor-plans.md` has the current rules.
- The plan comes from the city stream only. Loot and the dead must not change it (rule 3), and `RaidGeneratorTest` checks that.
- Run the simulator before and after, since a new layout changes how far the dead walk. The latest numbers are in `docs/adr/0014-using-items.md`.
- Draw some finished plans and look at them. The rules can pass while a plan still looks odd. There is no emulator in the cloud session. Robolectric 4.16 can render `RaidScreen`, but keep it out of the repo, because it is not in the stack table. If Maven Central answers 429, use Google's mirror, `https://maven-central.storage-download.googleapis.com/maven2`.

### W-18 Stats and equipment
- The survivor has Strength (hit damage), Aim (hit chance) and Stealth (less noise), shown on the raid screen.
- Weapons differ in damage, odds and noise, and the player chooses which one is in hand. Some gear can be worn to raise a stat.
- The odds, damage and noise shown on each button include stats and equipment.
- `docs/architecture.md` describes stats next to traits.

### W-19 Streets between buildings
- One street with a few buildings to enter, keeping the same pack, health and stamina throughout.
- Waits until Dean says the raid is fun. Forests and other outdoor places come later.

### W-20 What you see, hear and smell
- Each building has a short story: who was here and what happened. Entering a new room gives one or two sentences that fit the room, its state and that story.
- All of it is hand-written templates in content, picked with the stories stream, so it works offline with AI off and the same seed gives the same words.
- The text never promises an item, an enemy or an exit that is not there.
- Dean decided that sounds and smells are real clues. When one of the dead is behind a door, the text can hint at it and at which door, but never gives a number. A hint is always true.

### W-21 AI stories for buildings
- Gemini Nano writes the building's story and the room lines that W-20 writes from templates. This brings a small part of milestone 4 forward.
- The player never waits: a template is used when the AI is late, fails or is off. A story is saved with the raid once accepted, and never changes.
- Drafts pass the checks in `docs/architecture.md` that apply: no digits, length, blocked words, and nothing that contradicts the room.
- `Needs Dean`: he reads ten stories on the phone and says whether they beat the templates.

### W-22 Stamina that matters
- Sprinting works: faster than walking, louder, and it costs stamina. `staminaCosts.sprint` is already in the content, but no rule uses it.
- Striking with a heavy weapon costs stamina. Bare hands or a light weapon can always be used, so a tired survivor is never without a choice.
- Fewer finds restore stamina, or they restore less. The simulator reports stamina spent and restored per raid, before and after.
- The screen makes it plain that the survivor can outrun a Shambler. Walking takes 1 turn a room, and a Shambler takes 2.

### W-23 Armor
- Some clothing takes damage off a hit, using numbers from content. The hit shown for each enemy includes it.
- Armor has a price, such as more noise or stamina, so wearing all of it is not always right. Taking it off becomes possible.
- `docs/adr/0016-stats-and-equipment.md` lets everything be worn at once. Decide whether that still holds.

### W-24 Crafting during a raid
- Recipes live in content: what they use up, which tool they need, the turns and noise they take, and what they make. Loading refuses a recipe that names something missing.
- The first recipes use items that do nothing today, such as boards, nails, duct tape, rope and tools. Three to start with: board up a door, make a nailed bat, and rig something that makes noise in another room.
- The dead can be held up by a boarded door, and they go to a noise lure instead of the survivor for a while.
- The screen shows only recipes that can be made right now, each with its cost, and making one is one tap.
- Bots or random players use every recipe, and no raid gets stuck.
- Workbenches, a stash, weapon wear and repair wait for the home in milestone 2.
