# What’s Left: game design and architecture

Dec 26, 2026 · Dean

## Decisions for Dean

This is a turn-based prototype of a game Dean would like to see in real time, with an engine and full art. The prototype tests whether the idea is feasible and fun at the lowest cost.

**Settled for the prototype**

- **Turn-based**, playable with one thumb.
- **Drawn in code** as a building at night, seen from above and lit by the survivor’s lamp (`docs/new-look`, ADR 0042). Buildings open as floor plans. Rooms you have seen are dim, and rooms you have not seen are dark and show nothing.

**Still open, with the default this doc assumes**

1. **What happens when you die?** Default: that survivor is gone for good, and the city stays exactly as they left it.
2. **What tone?** Default: grounded and sad, with dry humor in the margins.
3. **Your phone only, or Google Play later?** Default: only your Pixel 10 Pro XL. A store release would add phones without on-device AI and a review of Google’s rules for AI-generated content.

## The game

You scavenge one ruined city, one survivor at a time. When a survivor dies, the city keeps everything they did: the rooms they emptied, the people they cheated, and their body. The next survivor walks into that.

Here is the moment the whole game is built to produce. On day 9, Mara braces a pharmacy stairwell from the inside and dies there with two antibiotics in her pack. On day 14, your new survivor, Theo, finds the door braced. Inez is sitting against it, still waiting for the water Mara took from her. Behind the door, something is knocking.

That something is one of the ordinary dead. A dead survivor never comes back as an enemy (Dean, 2026-12-28), but their body and pack lie where they fell.

**In one line, by Dean:** "Keep one home alive. Raid by day, hold the door at night, build it up." The steps to get there are in `docs/survival/PLAN.md` and the roadmap.

The feel to aim for is a turn-based Project Zomboid: many things to find, many uses for each, and deep crafting, with no need for quick hands.

Five rules settle design arguments:

- **The city remembers.** Every raid, death and broken promise can come back.
- **Noise is the real enemy.** Staying longer finds more and wakes more.
- **Code decides, AI tells.** The AI writes stories and picks from presets. It never sets a number.
- **Everything found is good for something.** Crafting is a main reason to search one more room.
- **Ten minutes is a full day.** A player can stop at any tap and lose nothing.

The goal is to repair three relay sites (power, antenna and codes), then hold out through one broadcast night. Any survivor can finish what an earlier one started. The city is lost if the horde gets thick enough everywhere first.

## Game loop

The raid is the fun, the day gives it stakes, and the city gives it memory. Each loop has to be enjoyable alone before the next one is built on top.

```mermaid
flowchart TD
  Plan["Plan: pick a building"] --> Travel["Travel: an encounter may find you"] --> Move
  subgraph Raid["One raid, 5 to 8 minutes"]
    Move["Move a room: sneak or walk"] --> Act["Act: search, slip by, fight"] --> Noise["Noise rises, the dead wake"] --> Choice{"Stay or leave?"}
    Choice -- stay --> Move
  end
  Choice -- get out alive --> Night["Night: eat, mend, build, hold the door"]
  Night --> Dawn["Dawn: horde moves, news arrives"] -- next day --> Plan
  Raid -- killed or turned --> Death["Survivor dies: body, pack and home stay put"]
  Death --> New["New survivor, same city"] --> Plan
```

- **Raid:** the question on every tap is whether one more room is worth the noise.
- **Day:** the question is what you need most, and which street is still safe enough to reach it.
- **City:** the question is what you leave behind for whoever comes next.

## Core rules

Every number here is a starting value. They live in content files, and the simulator tunes them.

### Noise and time

An hour is 10 turns, counted from the door of the building, and it is the only clock. Building noise runs from 0 to 100 and falls by 1 every two turns.

| Action | Turns | Noise |
| --- | --- | --- |
| Sneak to the next room | 3 | 1 |
| Walk to the next room | 1 | 3 |
| Search carefully | 3 | 2 |
| Search fast (finds half) | 1 | 8 |
| Lie low in a searched room | Until the hour | Falls by 3 more each turn |
| Open the prize | 1 | 2 |
| Unlock a door with its key | 1 | 1 |
| Pick a lock with a screwdriver | 3 | 2 |
| Leave the building | 1 | 3 |
| Melee strike | 1 | 7 unarmed, 4 to 14 by weapon |
| Force a door | 1 | 20 |
| Break a window | 1 | 25 |
| Fire a gun | 1 | 45 for a pistol, 60 for a shotgun |
| Shove | 1 | 5 |
| Open a door that was shut on the dead | 1 | 1 |
| Slip past | 1 | 3 |
| Take a weapon in hand | 1 | 0 |
| Put on gear, or take off armor | 1 | 0 |
| Drop an item | 0 | 0 |
| Pick up an item | 1 | 0 |
| Board up a door | 2 | 12 |
| Take boards down | 2 | 8 |
| Rig a noise lure | 2 | 2, and 15 when it goes off |

- **At 30:** sleepers within two rooms wake.
- **At 45:** one runner comes in at the nearest entrance in 5 turns.
- **At 70:** a group of 2 comes in at the nearest entrance in 5 turns. Runners join only if it is still this loud.
- **When the hour strikes:** it costs 1 energy, and from the second one on, one of the dead walks in at the nearest entrance, however quiet it is. After dark it is two, from the first hour on. It is noticed 5 turns ahead.
- **Lying low** hides the survivor if the noise will be under 30 when the hour strikes. Then nobody comes in and nobody inside finds them. It is not possible while one of the dead that can be seen is awake.
- **At 90:** every exit is contested in 5 turns: one enemy comes in at each, and leaving means slipping past the rest. The building stays swarmed for 3 days.

### Home and the day

Until there is a city, there is one home with raids around it ([ADR 0051](adr/0051-a-home-and-days.md)). [The survival plan](survival/PLAN.md) has every rule, and what comes next.

- **The day** has 10 hours of light, for the raid and home together. The road takes 1 hour each way, and an hour in a building that has begun counts as a whole one. Nobody goes out in the dark.
- **Places:** three to choose from each morning. One that was searched less than 5 days ago is never among them. One of the three may be risky, with more of the dead and more to find.
- **Known from outside:** how many dead, what the prize is, and what there is to eat. The map marks the room with the meal, and roughly where the prize is.
- **At home:** the stash holds any number of items. Eating takes from it first. Sleep gives 5 health, costs 2 energy and lasts until the morning. Only the herd hurts anybody at night.
- **Quiet and loud:** the button on the left is slow and silent, and the one on the right is fast and heard. Work takes hours of light. There is a garden, two books, and a stove that gets quieter in three stages ([ADR 0052](adr/0052-quiet-and-loud-at-home.md)).
- **Noise at home** goes from 0 to 100 and falls by 30 a night. The first raid of a day that gets as loud as 45 adds 15 ([ADR 0055](adr/0055-a-days-raids-are-heard-once.md)), and so does coming home in the dark. Under 40 nobody comes. From 40 two come at night, and from 75 four. They stand at the fence from the moment they are drawn. Each takes a board, and gets in where there is none.
- **Things for the home** are the prize of some buildings: a propane grill, a hand drill, and a hot plate in risky ones.
- **Scrap** is what everything at home is built from. It lies in three of four rooms behind the entry, 5 to a slot, and boards and nails break up into 2 each. What was carried home goes to the stash.
- **The workbench** costs 3 scrap. It makes any blade or club hit 1 harder, twice at most, and board armor. **The fence** gets one more board on every side for 1 scrap, up to 6 ([ADR 0053](adr/0053-scrap-and-the-bench.md)).
- **The herd** comes every seventh night, 6 strong, with 1 more for each 20 noise and 2 more for each herd before it. The number is on the screen all day. The night has 10 turns and four sides, and the screen shows where the next ones will be. Each breaks one board a turn, or hurts the survivor where there is none. A turn is one thing at one side: strike, nail, breathe, or use up boards, a propane tank or a lure. At dawn they leave something that no building has.
- **The back door** always works. The survivor lives, and the home is damaged as if they had died.
- **After a death** a stranger moves in the next morning. The home loses its boards and its newest thing, and keeps the stash. The next herd is at least 4 days away. A home with nothing left to lose is lost, and that ends the game ([ADR 0054](adr/0054-the-herd-and-the-stranger.md)).
- **What carries over:** the pack, what is equipped, health, energy and skills. Noise starts again at 0, and the clock is counted from the door of each building.
- **Harder:** every 2 days, one more of the dead is inside, up to 6 more.
- **The prize:** every building has one named prize, such as a safe or a gun locker, in the room of its kind with the most doors between it and the way in. Opening it gives everything in it, and teaches one skill at home.
- **One rule for each building:** every kind has one thing that no other has, told in one line on the way in. See the table below.
- **One seed:** the same seed and the same choices give the same places, whatever happens inside them.

| Building | Its own rule |
| --- | --- |
| House | A cellar under the kitchen, with one way in. The map shows it in place of the kitchen while the survivor is down there |
| Pharmacy | Opening the prize sets off an alarm of 5 noise a turn, until it is smashed (1 turn, 8 noise) |
| Hardware store | A bench makes one weapon hit 1 harder (4 turns, 15 noise) |
| Diner | Gas in the kitchen. A shot in from the next room burns all of the dead there (60 noise), and a shot inside kills the survivor too |
| Clinic | The way to the prize is through a ward with 2 sleepers more than usual |
| School | A fire bell sends all of the dead to the gym for 8 turns (25 noise) |
| Police station | A lever unlocks the prize and opens 3 cells with a sleeper in each. Without it, the prize takes 3 turns and 20 noise |
| Church | A bell sends all of the dead to the nave for 8 turns (40 noise) |

### The survivor

- **Body:** 10 health and 10 energy. Shoving and forcing doors cost 2 energy, sprinting past the dead costs 5, a sure strike 2 more than usual, and each strike with a heavy weapon 1 or 2.
- **Running on nothing:** what energy can't pay, health pays, one for one. Nothing is locked at 0 energy. A price that the player chooses never takes the last health, but the clock can. A weapon too heavy for somebody with 1 health left is swung as bare hands.
- **Supplies:** 1 food and 1 water each dawn. Missing either cuts maximum energy by 2 until fixed.
- **Pack:** 12 slots. Heavy items take 2. What does not fit lies on the floor of the room. Anything can be dropped or picked up, except while an enemy is in the way.
- **Using items:** first aid and sleep give health, and food and drink give energy. Nothing gives both. Each takes turns, and none can be used while an enemy is in the way. A flashlight in the pack shows every room behind an open door.
- **Stats:** Strength, Aim and Stealth, each 3 at the start. A point of Strength adds 1 damage to strikes, a point of Aim adds 10% to hit with any weapon, and a point of Stealth takes 25% off the noise of every action. Points below 3 do the opposite. All other numbers here are for a survivor with 3 in each.
- **Equipment:** one weapon is in hand, and only that one counts. Changing it takes a turn, even in a fight. Gear such as work gloves, a headlamp or running shoes raises a stat by 1 once it is worn. Armor takes 1 or 2 off each hit, which still does at least 1, and makes every way of moving louder by 1 or 3. Only one piece of armor is worn at a time. All of it still takes pack slots.
- **Traits:** two per survivor, drawn from a preset list. There is no experience grind; progress lives in the home and the city.
- **Bites:** a bite starts a six-step clock that advances each dawn. Medicine turns it back 2 steps. At step 6 the survivor turns, so a bitten player gets to choose how to spend the days left.

### Crafting

The first layer is built. Crafting comes in two layers, because deep crafting only pays off once things are kept between raids.

| Layer | What it is | When |
| --- | --- | --- |
| In a raid | Quick, rough things from what is in the pack, paid for in turns and noise: a boarded door and a noise lure first | W-24, in P4 |
| At home | A stash, a workbench, longer recipes, weapon wear and repair | Milestone 2, in P5 |

Recipes are content (`recipes.json`), like every other number. On the phone, only what can be made right now is shown, so that depth does not turn into menus. See `docs/adr/0030-crafting-during-a-raid.md`.

| Recipe | Uses | Needs | What it does |
| --- | --- | --- | --- |
| Board up | Boards, box of nails | A hammer, crowbar or fire axe | Shuts an open door between two rooms until it has taken 4 hits |
| Rig a lure | Duct tape, box of nails | Nothing | Goes off 4 turns later in the room it was made in, and draws the dead there for 8 turns |

Six buildings in ten hold everything one recipe needs, together in one room.

### Fights

Each enemy shows its next move, and each choice shows its odds before you commit. The options are strike, sure strike, shove, shoot and slip past. The dead always head for the survivor by the shortest open way, or through boards or a shut door if there is none. Something loud draws them away unless the survivor is in the same room. Their hits always land unless they are stopped first.

| Choice | Chance | If it works |
| --- | --- | --- |
| Strike, unarmed | 60% | 1 damage |
| Strike, kitchen knife | 85% | 1 damage |
| Strike, baseball bat | 75% | 2 damage |
| Strike, hammer | 70% | 2 damage |
| Strike, crowbar | 80% | 2 damage |
| Strike, fire axe | 65% | 3 damage |
| Shoot, pistol | 85% | 3 damage; uses a round either way |
| Shoot, shotgun | 95% | 5 damage; uses a shell either way |
| Sure strike | Always | The most damage the weapon can do, for 2 energy more |
| Shove through an open door | 80% | It stands in the next room, and the door is shut and takes 2 hits. Never through the only way out that the survivor knows |
| Shove, with no such door | 80% | Staggers it for 2 turns, counting the shove |
| Slip past | 75%, less 15 for each further enemy | Through the door, or out |

| Enemy | Health | Hit | Behavior |
| --- | --- | --- | --- |
| Shambler | 3 | 2 | Moves one room every 2 turns |
| Sleeper | 3 | 2 | A shambler that lies still until noise reaches 30 or its room is searched |
| Runner | 2 | 2 | Moves every turn; one comes at noise 45, and others join a group at 70 or more |
| Screamer | 2 | 1 | Makes 20 noise on every turn it sees the survivor |
| Riot dead | 5 | 2 | Its armor takes 1 off every hit |
| Bloater | 3 | 1.5 | Bursts for 2 damage if it is killed up close; moves every 3 turns |
| Crawler | 2 | 2 | Not shown until its room is searched; moves every 4 turns |

### Words and clues

Each building has a short story, read before going in, and each room has a line that fits it. On entering a room, the survivor notices one of the dead behind one of its doors 75% of the time, if that room is still unseen. Sounds of movement mean it is awake, and smells mean it lies still. A clue is always true and never says how many. Noticing nothing proves nothing.

### The horde

Each city block has a horde level from 0 to 10. At dawn, a quarter of each block’s level (rounded down) moves to whichever neighbor was loudest the day before, and one new point enters at the map edge. If every neighbor was silent, the block keeps its level. A building’s threat count is its base (1 to 4, by building type) plus half the block’s level. The city is lost when the average level reaches 8.

### What survives a death

| Stays in the city | Lost with the survivor |
| --- | --- |
| Emptied rooms, opened and braced doors | Their traits and condition |
| Their body and pack, where they fell | Map notes made since their last night at home |
| Home upgrades and the home stash |  |
| Relay repairs |  |
| What other people think of your group |  |
| Horde levels |  |

## What the AI does

The AI writes the story of each place and chooses from presets. Ordinary code builds the city, sets every number and enforces every rule. A small on-device model writes good short scenes, but it will contradict itself if it is trusted with maps, loot or arithmetic.

| Part of the game | Code decides | AI writes or picks |
| --- | --- | --- |
| City | Streets, blocks, building types, positions | District names, a short history, 2 to 4 tags from a list |
| Building | Floor plan, exits, loot amounts, threats | Who was here, what happened, clues for 2 to 4 rooms |
| Encounter | Which presets are fair right now, all costs and odds | The scene, 2 to 4 choices tied to presets, how each one turns out |
| History | Which facts are true and relevant | Which of those facts to bring back, and how |
| Journal and epitaph | The list of events | The words |

### From history to story

The Director is plain Kotlin code that runs this pipeline. The model is one step inside it.

```mermaid
flowchart LR
  Ledger["City ledger: saved facts"] --> Pick["Pick up to six facts, scored by code"] --> Request["Build request: facts and presets as slots"] --> Nano["Gemini Nano writes words, picks slots"] --> Checks{"Checks pass?"}
  Checks -- yes --> Save["Save for good"] --> Player["Player arrives, story is there"]
  Checks -- first failure --> Nano
  Checks -- failed twice --> Template["Hand-written template fills the same slots"] --> Save
```

Facts are scored with simple points, and the top six go into the request:

| The fact | Points |
| --- | --- |
| Happened in this building | 5 |
| Involves someone in this scene | 4 |
| Is unresolved (a promise, a grudge, a missing body) | 3 |
| Happened in the last 3 days | 2 |
| Was used in either of the last two stories | -3 |

Every fact is already tagged with a place, a person and a day, so a vector database would add weight without finding anything better.

### Staying ahead of the player

The player never waits on the model. The Director fills a queue while the app is open, in this order: encounters on the planned route, the three buildings nearest home, then the next dawn’s news. If a story is not ready on arrival, a template takes its place and is saved for good.

### The model

The proofs of concept in P2 use Claude Haiku 5.5 instead. They run in the lab of the probe app when Dean starts it, and never in a build or a test ([ADR 0025](adr/0025-haiku-for-the-proofs.md), [ADR 0029](adr/0029-ai-checks-by-hand.md) and [ADR 0049](adr/0049-the-ai-lab.md)). Which model the game itself gets is decided after them. Until then, what follows is the older plan.

Use Gemini Nano through Google’s ML Kit Prompt API. What that means as of December 2026:

- **Supported:** Google [lists the Pixel 10 Pro XL](https://developers.google.com/ml-kit/genai) under Gemini Nano 4, though the version can vary with system updates.
- **Stable:** the Prompt API [reached 1.0.0 on December 8, 2026](https://developers.google.com/ml-kit/release-notes). Structured output, which returns typed Kotlin objects, is still marked experimental.
- **Rationed:** the system limits each app’s use. The app must handle [busy and battery-quota errors](https://developers.google.com/ml-kit/genai).
- **Open app only:** plan for no background generation, because Google blocks it for its related APIs.

The backup is Gemma 4 E2B through LiteRT-LM. It has no usage ration, but it needs a model file of roughly 2.6 GB. One [early Pixel 10 Pro report](https://github.com/google-ai-edge/LiteRT-LM/issues/2227) measured only 6 to 9 tokens a second, so it stays a backup until milestone 0 tests it.

## Architecture

Build a native Kotlin app with the game rules in plain Kotlin modules that run on any laptop. Agents can then test nearly the whole game without a phone.

```mermaid
flowchart TD
  app[":app<br/>Compose screens, ink map, view models, wiring, story queue"] --> core
  sim[":tools:simulator<br/>bots play 10,000 runs"] --> core
  subgraph core["Core: pure Kotlin, no Android imports"]
    engine[":core:engine<br/>every change to the game"]
    worldgen[":core:worldgen<br/>seed to streets, floor plans, loot, threats"]
    director[":core:director<br/>facts, requests, checks, templates"]
    content[":core:content<br/>presets"]
    model[":core:model<br/>shared types, ids, interfaces"]
  end
  storage[":platform:storage<br/>Room database"] -- implements GameStore --> core
  nano[":platform:nano<br/>Gemini Nano through ML Kit"] -- implements StoryWriter --> core
```

### Stack

| Choice | Use | Why |
| --- | --- | --- |
| Language | Kotlin 2.3 | The Prompt API’s structured output is Kotlin only |
| Screens | Jetpack Compose with Canvas | The ink map is lines and hatching, which Canvas draws well |
| Storage | Room | Local, inspectable, supports upgrades between versions |
| Data files | kotlinx.serialization JSON | Agents can edit and validate presets as text |
| AI | `com.google.mlkit:genai-prompt:1.0.0` | Runs on the phone, with no model file to ship |
| AI build tools | `com.google.mlkit:genai-schema-compiler:1.0.0` and KSP 2.3.16 | Structured output needs them to turn Kotlin types into a reply format |
| AI in the probe | `com.anthropic:anthropic-java:3.24.0`, in `:tools:probe` only | The Haiku speed test and the AI lab, which run only when Dean taps them (ADR 0028 and 0049) |
| Android version | Minimum API 36 | One target phone; lower it only for a store release |
| Sound | Android `SoundPool`, with files in the app | Short sounds that start at once, with no library to add |
| Letters | Newsreader, under the SIL Open Font License, in the app | The font of the Wash study, and it works offline |
| Screen pictures | Robolectric 4.18, in tests only | Draws the real screens without a phone, so agents can see them |
| Wiring | Constructors, by hand, in `:app` | Nothing hidden for an agent to trace |

The prototype uses no game engine, because a turn-based map does not need physics, particles or animation. Keep movement and combat in their own packages inside `:core:engine`. They are the only rules a real-time version would replace.

### Rules every agent must follow

1. Modules under `:core` never import Android.
2. Only `:core:engine` changes game state, through one function: `reduce(state, action, random)`.
3. All randomness comes from a seeded generator passed in. City, loot, combat and stories each get their own stream.
4. The AI returns text and slot letters only. A number, item or id from the model never reaches game state.
5. A story is saved once accepted and is never written again.
6. Every AI request has a template that can answer it. The full game must be playable with AI switched off.
7. The full game must be playable offline. The internet permission is allowed while this is a personal prototype.
8. The core never reads the system clock.
9. A change to `:core:model` needs a short decision record in `docs/adr/`.

### Repository

```
CLAUDE.md               the nine rules above, plus build and test commands
docs/architecture.md    this doc, exported
docs/backlog/           the roadmap, one file per work item, ideas, and a generated board
.claude/skills/backlog/ how to work the backlog, and its script
docs/adr/               one page per decision
docs/screens/           a picture of every screen, checked by the build
docs/m0-results.md      what the phone can really do
docs/before-release.md  shortcuts to revisit before a public release
core/                   model, engine, worldgen, director, content
platform/               storage, nano
tools/simulator/
app/
```

The agent working on `:platform:nano` should start from Google’s own [agent skill for the Prompt API](https://developer.android.com/agents/skills/device-ai/ml-kit-genai-prompt-api/skill).

## Data and AI contracts

### What is stored

Today, before there is a city: `home.txt` (the home and its survivor, as plain names and numbers with a version), `run.txt` (the building they are in, as a door and the actions after it), `raids.txt` (one line for each life that ended) and `days.txt` (the longest life). The home outlives every update ([ADR 0051](adr/0051-a-home-and-days.md)). The tables below are for the city.

| Table | Holds | Notes |
| --- | --- | --- |
| `city`, `district`, `block`, `building`, `room` | The generated world and its current state | Buildings are generated on first need, then kept |
| `survivor` | Every survivor, living or dead | The dead keep their location and pack |
| `item_stack` | Items by owner: pack, room, home or body | One item is never in two places |
| `action` | Each player action, in order | Replays since the last snapshot |
| `snapshot` | Full state and random stream positions at each change of phase | Resume = latest snapshot + later actions |
| `event` | What each action caused | Append only |
| `fact` | Facts built from events | Place, people, day, resolved or not |
| `story` | Accepted stories | Links to place and to the facts used |
| `story_job` | The Director’s queue | Status, attempts, retry time |

An action and its events are written in one transaction, before the screen updates. If Android kills the app, no turn is lost.

### Presets

An effect preset is the only way a story can touch the game. A preset is a list of verbs from this fixed set: `give_item`, `take_item`, `reveal_building`, `open_route`, `block_route`, `add_noise`, `start_fight`, `hurt`, `heal`, `spend_time`, `change_standing`, `open_thread`.

```json
{
  "id": "fx.medicine_for_route",
  "summary": "Give medicine, learn a safe way through",
  "requires": [{ "itemTag": "medicine", "count": 1 }],
  "check": null,
  "success": [
    { "verb": "take_item", "itemTag": "medicine", "count": 1 },
    { "verb": "open_route", "scope": "next_block" },
    { "verb": "change_standing", "who": "speaker", "by": 1 }
  ]
}
```

### The model boundary

These types live in `:core:model`. The engine never sees which writer answered.

```kotlin
interface StoryWriter {
    suspend fun write(request: StoryRequest): WriterResult
}

sealed interface WriterResult {
    data class Draft(val draft: StoryDraft) : WriterResult
    data class Unavailable(val reason: Reason, val retryAfterMs: Long?) : WriterResult
}
```

The types the model fills in live in `:platform:nano` and are mapped to `StoryDraft`. Kotlin annotation values are fixed when the app is built, so presets and facts travel as slots `A` to `F` and `F1` to `F6`. The request says what each slot means this time.

```kotlin
@Generable
data class EncounterDraft(
    @Guide(description = "What the survivor sees. Two or three sentences, present tense.")
    val scene: String,
    @Guide(description = "The choices offered", minItems = 2, maxItems = 4)
    val choices: List<ChoiceDraft>,
    @Guide(description = "Facts this scene relies on", enumValues = ["F1", "F2", "F3", "F4", "F5", "F6"])
    val usedFacts: List<String>,
)

@Generable
data class ChoiceDraft(
    @Guide(description = "Button text, at most six words") val label: String,
    @Guide(description = "Slot of the effect", enumValues = ["A", "B", "C", "D", "E", "F"])
    val effect: String,
    @Guide(description = "One sentence if it works") val success: String,
    @Guide(description = "One sentence if it fails") val failure: String,
)
```

### One request, start to finish

```
PLACE  Stairwell, Alder Street Pharmacy
CAST   Theo (you), Inez (alive, wary), Mara (dead)
FACTS  F1 Mara braced the stairwell door from the inside.
       F2 Mara died in the stairwell.
       F3 Mara took water from Inez and promised to come back.
SLOTS  A Give medicine, learn a safe way through
       B Talk her down
       C Force the door, very loud
       D Leave, lose some time
```

```json
{
  "scene": "Inez sits with her back against the braced door. She says Mara owes her water. Behind her, something knocks, slow and patient.",
  "choices": [
    { "label": "Offer her your medicine", "effect": "A",
      "success": "She pockets it and draws you a way around.",
      "failure": "" },
    { "label": "Tell her Mara is dead", "effect": "B",
      "success": "She listens to the knocking, then moves aside.",
      "failure": "She calls you a liar and does not move." }
  ],
  "usedFacts": ["F1", "F2", "F3"]
}
```

### Checks on every draft

| Check | Rule |
| --- | --- |
| Slots | Every slot was offered in this request, and no effect is used twice |
| Memory | At least one fact is used when any were offered |
| People | Any known name in the text is in the cast list; new names come from code, never the model |
| Numbers | No digits in the text, so a story cannot promise an amount |
| Length | Scene up to 320 characters, label up to 40 |
| Freshness | Shares under 30% of its four-word phrases with the last 20 stories |
| Content | Passes the blocked-word list |

## Budgets, tests and failures

### Budgets

These are targets to design against. The AI speed and limit rows were measured on Dean’s phone with plain text, not structured output. Details are in `docs/m0-results.md`.

| Item | Target |
| --- | --- |
| Tap to result on screen | Under 100 ms |
| Map panning | Steady 60 frames a second or better |
| Generating a building | Under 200 ms |
| Resuming after the app is killed | Under 2 seconds |
| AI request | Up to 1,200 tokens in, 500 out |
| Writing one AI story | About 8 seconds, 10.3 at worst (measured) |
| AI stories in a row | 12, then about one every 18 seconds (measured) |
| AI stories per game day | About 7 |
| Story ready before the player arrives | 90% of the time |
| Drafts accepted within two tries | 90% |

### Tests

- **World:** for 10,000 seeds, every room can be reached, no key is locked behind its own door, and the same seed gives the same city.
- **Rules:** replaying a saved action list gives an identical state.
- **Balance:** simulator bots play careful, greedy and reckless styles. The careful bot’s typical survivor should last 6 to 10 days.
- **Director:** 50 saved model replies, including broken and contradictory ones, each give the expected accept or reject.
- **On the phone:** a fixed set of 40 requests reports acceptance rate, speed and repeated phrases after any prompt change.
- **Screens:** screenshot tests of the map, a floor plan and an encounter.

### When the AI fails

The player sees a template and no error message. The error names below come from Google’s [overview](https://developers.google.com/ml-kit/genai) and [structured output](https://developers.google.com/ml-kit/genai/prompt/android/structured-output) pages.

| What happens | What the app does |
| --- | --- |
| Model not downloaded or not supported | Use templates; show the status in Settings. Decide by trying a request, because Dean’s phone reports "not downloaded" while the model works |
| `BUSY` | Wait the time given, or back off in growing steps from 10 seconds. Dean’s phone gives no time |
| `PER_APP_BATTERY_USE_QUOTA_EXCEEDED` | Pause the queue for the time given, or one hour |
| `BACKGROUND_USE_BLOCKED` | Pause the queue until the app is open again |
| `STRUCTURED_OUTPUT_RESPONSE_ERROR` | Retry once, then use a template |
| `STRUCTURED_OUTPUT_MAX_TOKENS_ERROR` | Retry once asking for two choices, then use a template |

## Delivery plan

The plan is in [`docs/backlog/roadmap.md`](backlog/roadmap.md): the phases, which one is current, and the question that ends each. This section only explains the older milestones, because decision records and code comments still mention them.

| Milestone | Builds | Done when | Phase now |
| --- | --- | --- | --- |
| 0. Phone probe | A tiny app that tests Gemini Nano on Dean’s phone | Model version, token limit, speed, usage limits and airplane mode results are in `docs/m0-results.md` | P1, done |
| 1. One raid | Engine, one building generator, noise, all enemies, equipment, runs of linked buildings, crafting during a raid, a rough map | World and rule tests pass, and Dean plays five raids and wants a sixth | P1, done, with crafting added in P4 |
| 2. City and days | Five districts, travel, home with a stash and workbench, the horde, save and resume, 40 template encounters | Dean plays 10 days in airplane mode and survives a forced app kill mid-raid | Days and home in P8, the city in P5 |
| 3. Death and memory | Ledger, facts, new survivors, journal | A second survivor finds the first one’s body, pack and consequences | P5 |
| 4. The Director | Nano writer, queue, checks, on-phone test set | 90% of drafts are accepted, and a 10-day run has five true callbacks and no contradictions | Proofs of concept in P2, whether AI is worth it in the lab of P3, and what is kept in P5 |
| 5. Finish | Relays, broadcast night, final ink style, sound, vibration, balance | Dean wins one city and loses another | P9 |

**Prove the raid is fun before building the city around it.** No later work will fix a dull raid. If it stops being fun, tune noise, search times and room counts until it is.

### Real-time decision

Not planned (2026-12-28). If it ever comes back: the first step would be one building in real time with placeholder art.

| Part | In a real-time version |
| --- | --- |
| City and building generation, presets, history, Director, Gemini Nano, storage | Kept |
| Noise, loot, supplies, bites, horde, inheritance | Kept, with timings retuned |
| Movement and combat | Rewritten |
| Raid screen | Rebuilt in the engine |
| City map, home and encounter screens | Kept or restyled |
| Characters, animation, environments, sound | New work, and likely the largest cost |

The leading engine candidate is libGDX, because it runs Kotlin directly and the core modules could move over as they are. Unity would mean porting the core to C# or bridging to it.

The prototype cannot show whether real-time movement and combat feel good. It tests the tension of noise, the generated city and the AI’s use of history.

### Backlog

Work items, blockers and acceptance checks are in [`docs/backlog/`](backlog/README.md), one file per item.

## Risks and scope

| Risk | Early sign | Response |
| --- | --- | --- |
| The raid is not fun | Dean stops before the fifth raid | Stop adding, and tune |
| Crafting turns into menus | Dean spends more time in the pack than on the map | Show fewer recipes at once, and merge ones that do the same job |
| Phone limits AI use too tightly | Milestone 0 hits a limit before 7 stories | Write fewer stories, save the AI for callbacks, or test the Gemma backup |
| Stories feel the same | Freshness check rejects over 20% | Add presets and vary the scene instructions |
| Structured output changes, since it is experimental | A library update breaks the build | Pin the version; only `:platform:nano` is affected |
| The ink style looks cheap | Dean dislikes all three studies in W-10 | Settle the look before milestone 2 screens |

**Out of scope for version 1:** accounts, cloud saves, multiplayer, real-time play, AI-made images, voice, other phones, ads and purchases.

## Sources

- [ML Kit GenAI overview](https://developers.google.com/ml-kit/genai): supported phones, errors and limits
- [ML Kit release notes](https://developers.google.com/ml-kit/release-notes): Prompt API versions
- [Structured output guide](https://developers.google.com/ml-kit/genai/prompt/android/structured-output): field types, limits and error codes
- [Prompt API agent skill](https://developer.android.com/agents/skills/device-ai/ml-kit-genai-prompt-api/skill): setup steps for coding agents
- [LiteRT-LM issue 2227](https://github.com/google-ai-edge/LiteRT-LM/issues/2227): Gemma 4 speed on a Pixel 10 Pro
