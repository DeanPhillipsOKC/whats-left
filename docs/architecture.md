# What’s Left: game design and architecture

Dec 26, 2026 · Dean

**What is being built is in [version 1](version-1.md), and it wins over this page.** The rules of what is built are here. The city further down is an older sketch.

## Decisions for Dean

This is a turn-based prototype of a game Dean would like to see in real time, with an engine and full art. The prototype tests whether the idea is feasible and fun at the lowest cost.

**Settled for the prototype**

- **Turn-based**, playable with one thumb.
- **Drawn in code** as a building at night, seen from above and lit by the survivor’s lamp (`docs/new-look`, ADR 0042). Buildings open as floor plans. Rooms you have seen are dim, and rooms you have not seen are dark and show nothing.

**Still open, with the default this doc assumes**

1. **What happens when you die?** Default: that survivor is gone for good, and the city stays exactly as they left it.
2. **What tone?** Default: grounded and sad, with dry humor in the margins.
3. **Which phones?** Default: only your Pixel 10 Pro XL, until P9.

## The game

You scavenge one ruined city, one survivor at a time. When a survivor dies, the city keeps everything they did: the rooms they emptied, the people they cheated, and their body. The next survivor walks into that.

Here is the moment the whole game is built to produce. On day 9, Mara braces a pharmacy stairwell from the inside and dies there with two antibiotics in her pack. On day 14, your new survivor, Theo, finds the door braced. Inez is sitting against it, still waiting for the water Mara took from her. Behind the door, something is knocking.

That something is one of the ordinary dead. A dead survivor never comes back as an enemy (Dean, 2026-12-28), but their body and pack lie where they fell.

**In one line, by Dean:** "Keep one home alive. Raid by day, hold the door at night, build it up." The steps to get there are in `docs/survival/PLAN.md` and the roadmap.

The feel to aim for is a turn-based Project Zomboid: many things to find, many uses for each, and deep crafting, with no need for quick hands.

Five rules settle design arguments:

- **The city remembers.** Every raid, death and broken promise can come back.
- **Noise is the real enemy.** Staying longer finds more and wakes more.
- **Everything is written by hand or drawn from a seed.** There is no AI in the game ([ADR 0056](adr/0056-no-ai.md)).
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

An hour is 10 turns, counted from the door of the building, and it is the only clock. Building noise runs from 0 to 100, and falls by 4 in every turn in which nobody makes any.

| Action | Turns | Noise |
| --- | --- | --- |
| Walk three steps | 1 | 0 |
| Search carefully | 3 | 0 |
| Search fast (finds half) | 1 | 8 |
| Lie low | Until it is quiet | Falls by 12 a turn |
| Open the prize | 1 | 0 |
| Unlock a door with its key | 1 | 0 |
| Pick a lock with a screwdriver | 3 | 0 |
| Leave the building | 1 | 0 |
| Melee strike | 1 | 8 unarmed, 8 to 16 by weapon |
| Force a door | 1 | 20 |
| Break a window | 1 | 25 |
| Fire a gun | 1 | 45 for a pistol, 60 for a shotgun |
| Shove | 1 | 4 |
| Open a door that was shut on the dead | 1 | 0 |
| Take a weapon in hand | 1 | 0 |
| Put on gear, or take off armor | 1 | 0 |
| Drop an item | 0 | 0 |
| Pick up an item | 1 | 0 |
| Board up a door | 2 | 12 |
| Take boards down | 2 | 8 |
| Rig a noise lure | 2 | 2, and 15 when it goes off |

The dead come only because of noise, never because time passes ([ADR 0077](adr/0077-noise-ends.md)).

- **At 40:** sleepers within two rooms wake.
- **At 100:** a group of 4 is there 3 turns later, through a way in that nobody of you is near, and goes to where the loudest noise was. The noise drops to 35, so the same one never draws twice. Whoever comes and sees nobody turns around once, and stands there.
- **Lying low** works whenever none of the dead sees you. It goes on until it is quiet and nobody is on the way, or until somebody finds you. While you do, they only see you from less than two steps away.
- **When the hour strikes,** it costs 1 energy, and nothing else.

### Home and the day

There is one home, in Harrow Falls ([ADR 0051](adr/0051-a-home-and-days.md), [ADR 0082](adr/0082-a-town-with-near-and-far.md)). [The survival plan](survival/PLAN.md) has every rule, and what comes next.

- **The day** has 10 hours of light, for the town and home together. An hour in a building that has begun counts as a whole one. Nobody goes out in the dark.
- **The town:** five neighborhoods with 25 places, in `town.json`. A road takes 1 hour within your own neighborhood and up to 3 to another one. The next place in the same neighborhood costs nothing. A searched place is empty for 14 days.
- **Danger** is 1 to 3, and makes the dead in a building 0.6, 1 or 1.5 times as many. Downtown is 3.
- **Known from outside:** the name, the kind, the danger, the way there and back, and whether your pack is in it. Not what is inside. In the building, the map marks the room with the meal, and roughly where the prize is.
- **At home:** the stash holds any number of items. Eating takes from it first. Sleep gives 5 health, costs 2 energy and lasts until the morning. Nobody is ever hurt at night.
- **Quiet and loud:** the button on the left is slow and silent, and the one on the right is fast and heard. Work takes hours of light. There is a garden, two books, and a stove that gets quieter in three stages ([ADR 0052](adr/0052-quiet-and-loud-at-home.md)).
- **Noise at home** goes from 0 to 100 and falls by 30 a night. The first raid of a day that gets as loud as 45 adds 15 ([ADR 0055](adr/0055-a-days-raids-are-heard-once.md)), and so does coming home in the dark. Under 40 nobody comes. From 40 two come at night, and from 75 four. They stand at the fence from the moment they are drawn. Each breaks a board and walks away. A side without boards costs one step of the garden for that night, or one thing from the biggest pile in the stash when nothing grows. The morning says it in one line ([ADR 0057](adr/0057-no-herd.md)).
- **Things for the home** are the prize of some buildings: a propane grill, a hand drill, and a hot plate in the most dangerous ones.
- **Scrap** is what everything at home is built from. It lies in three of four rooms behind the entry, 5 to a slot, and boards and nails break up into 2 each. What was carried home goes to the stash.
- **The workbench** costs 3 scrap. It makes any blade or club hit 1 harder, twice at most, and board armor. **The fence** gets one more board on every side for 1 scrap, up to 6 ([ADR 0053](adr/0053-scrap-and-the-bench.md)).
- **People:** the state has everybody by id, and says which one is you. A raid has the ids of its team, three at most. For now there is only you ([ADR 0058](adr/0058-people-by-id.md)).
- **After a death** a stranger moves in the next morning. The home loses its boards and its newest thing, and keeps the stash. When it has neither, nobody moves in, and that ends the game ([ADR 0054](adr/0054-the-herd-and-the-stranger.md)).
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
| Offices | The inner walls are glass. Everybody sees through them, also the dead, and the rooms behind them are seen from the door |
| Bank | One way in and no windows. The safe in the vault takes 5 turns and 60 noise, and nothing else opens it |
| Hotel | One long hall with many small rooms. What is done in one room is not heard in the next, and nobody there wakes from the noise. Only the noise that the street hears counts as always |
| Department store | Rows of clothes racks on one huge floor. A rack that is pulled over takes every one it reaches down with it |
| Freight hall | Containers block the view. A crane drops its load on the middle of the freight floor, once, and only after you have seen that room (4 damage, and a crash of 45 noise over there) |
| Barn | One big door. The prize is in the hayloft, up a ladder, and whoever jumps down from there is out for 2 health, but never for the last of it |

### The survivor

- **Body:** 10 health and 10 energy. Shoving and forcing doors cost 2 energy, sprinting past the dead costs 5, a sure strike 2 more than usual, and each strike with a heavy weapon 1 or 2.
- **Running on nothing:** what energy can't pay, health pays, one for one. Nothing is locked at 0 energy. A price that the player chooses never takes the last health, but the clock can. A weapon too heavy for somebody with 1 health left is swung as bare hands.
- **Supplies:** 1 food and 1 water each dawn. Missing either cuts maximum energy by 2 until fixed.
- **Pack:** 12 slots. Heavy items take 2. What does not fit lies on the floor of the room, unless a free hand or a free place on the body can take it. Anything can be dropped or picked up, except while an enemy is in the way.
- **Using items:** first aid and sleep give health, and food and drink give energy. Nothing gives both. Each takes turns, and none can be used while an enemy is in the way. A flashlight in the pack shows every room behind an open door.
- **Stats:** Strength, Aim and Stealth, each 3 at the start. A point of Strength adds 1 damage to strikes, a point of Aim adds 10% to hit with any weapon, and a point of Stealth takes 25% off the noise of every action. Points below 3 do the opposite. All other numbers here are for a survivor with 3 in each.
- **Equipment:** one weapon is in hand, and only that one counts. Changing it takes a turn, even in a fight. Gear such as work gloves, a headlamp or running shoes raises a stat by 1 once it is worn. Armor stops the first 2 to 4 damage in every building. Only one piece of armor is worn at a time. What is in hand or worn takes no slots (W-133). The old one goes in the pack when you change, and the button says so beforehand when it has to stay on the floor.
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

**One choice a turn.** You choose one thing, whoever is with you does something, and then all the dead move at once ([ADR 0075](adr/0075-one-choice-a-turn.md)). Walking there is part of the choice: three steps and a blow fit in one turn. What is farther away takes more turns, which run by themselves until something stops them: one of the dead gets hold of you, somebody is hurt, or a new one comes into view.

| Choice | What it does |
| --- | --- |
| Strike | The damage of the weapon |
| Shove | It goes back and falls, and takes down whoever is behind it |
| The move of the weapon | Each weapon has its own ([ADR 0070](adr/0070-a-move-for-each-weapon.md)) |
| Guard | Nobody bites you in this turn, and the first one that would have falls. It takes energy |
| Shoot, throw, pull something over, shut a door | As far as you can see, or right there |
| Wait | Nothing. The dead come to you |

**The dead.** One that touches you has hold of you, and bites in the next turn. So every bite is shown before the choice that lets it happen. With one of them on you, you still get two steps far, with two one and a half, and with three none. They are slow and stupid, and there are many: about 8 in a small building and 16 in the school, mostly in groups where there is something to find. One that stands around sees only in front of it, and notices whoever is right next to it. Now and then it looks another way, or goes to another room. One that hears something goes there to look. One that is after you forgets you when it hasn't seen you for 5 turns, and until then it takes along whoever stands right beside it. A bottle draws everybody near it for 5 turns, except those who have hold of somebody ([ADR 0076](adr/0076-the-dead-forget.md)). One that hasn't noticed you can't be missed, takes more damage and dies with hardly a sound. Their numbers are in `rules.json`, and their moves in `engine/fight/DeadTurn.kt`.

**A body that falls is heard in its room,** however quiet the blow was, and so is anything that breaks there ([ADR 0084](adr/0084-the-dead-notice-you.md)). Whoever is awake turns around to it, and is after you in its next turn if it sees you. Whoever sleeps stirs, and is up and after you the second time. So one or two are free, and the rest of the room is a fight. The danger of a place says how many are awake: 30%, 60% and 90%.

**Whoever is with you** has a job, and you change it by shouting, which takes no time: protect me, search ahead, stay here, get out ([ADR 0078](adr/0078-you-shout.md)). They act by fixed rules in `engine/indoors/Companion.kt`, and only go by what they can see. Whoever falls is down until somebody helps them up, and lost if you leave without them.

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

## Architecture

Build a native Kotlin app with the game rules in plain Kotlin modules that run on any laptop. Agents can then test nearly the whole game without a phone.

```mermaid
flowchart TD
  app[":app<br/>Compose screens, view models, wiring"] --> core
  sim[":tools:simulator<br/>bots play 10,000 runs"] --> core
  subgraph core["Core: pure Kotlin, no Android imports"]
    engine[":core:engine<br/>every change to the game"]
    worldgen[":core:worldgen<br/>seed to streets, floor plans, loot, threats"]
    director[":core:director<br/>picks from the written stories"]
    journal[":core:journal<br/>what was done, and playing it again"]
    content[":core:content<br/>presets"]
    model[":core:model<br/>shared types, ids, interfaces"]
  end
  storage[":platform:storage<br/>Room database"] -- implements GameStore --> core
```

### Stack

| Choice | Use | Why |
| --- | --- | --- |
| Language | Kotlin 2.3 | One language for the rules, the tools and the app |
| Screens | Jetpack Compose with Canvas | The ink map is lines and hatching, which Canvas draws well |
| Storage | Room | Local, inspectable, supports upgrades between versions |
| Data files | kotlinx.serialization JSON | Agents can edit and validate presets as text |
| Android version | Minimum API 36 | One target phone; lower it only for a store release |
| Sound | Android `SoundPool`, with files in the app | Short sounds that start at once, with no library to add |
| Letters | Newsreader, under the SIL Open Font License, in the app | The font of the Wash study, and it works offline |
| Screen pictures | Robolectric 4.18, in tests only | Draws the real screens without a phone, so agents can see them |
| Wiring | Constructors, by hand, in `:app` | Nothing hidden for an agent to trace |

The prototype uses no game engine, because a turn-based map does not need physics, particles or animation. Movement and combat have their own packages inside `:core:engine`, `walking` and `fight`. They are the only rules a real-time version would replace.

**Places.** Inside a building they are whole points, 8 to a square of the plan and 4 to a step. The player chooses on the map ([ADR 0068](adr/0068-the-fight-on-the-screen.md)). The furniture is part of the building, and the app only draws it ([ADR 0063](adr/0063-furniture-is-part-of-the-building.md)).

**People.** Up to two are inside. The player is always `GameState.you`. Whoever is with them acts by rules of the engine ([ADR 0071](adr/0071-somebody-in-the-building.md), [ADR 0075](adr/0075-one-choice-a-turn.md)).

**Choices.** An action is a whole choice, with the way there. `engine/order` walks it and says what stops it. `Engine.bitesAfter` says what bites follow a button ([ADR 0075](adr/0075-one-choice-a-turn.md)).

**Searches.** A search has a round: where each of its turns goes. It is worked out once, from the room and the start ([ADR 0073](adr/0073-a-search-goes-somewhere.md)).

**Parts.** The engine is a list of parts: fight, indoors, home, town and gear. Each has its own package with its actions, prices, rules and events, and the engine itself names none of them. To add an action, put it in the actions of its part and answer what the compiler asks for ([ADR 0059](adr/0059-parts-of-the-game.md)).

**Jobs and days.** What can be done at home is content, in `jobs.json`. When a day ends, everybody and everything at home has a turn: work, food, the garden, noise, health ([ADR 0060](adr/0060-jobs-and-the-end-of-a-day.md)).

**Saving.** Each part writes and reads its own piece of the saved home, with its own version. A piece that is missing gets its beginning, and a test fails when a field of the state is not saved ([ADR 0061](adr/0061-each-part-saves-itself.md)).

**The journal.** Every action is written down with what was seen, what else was possible and what came of it, and the tools can play it again, exactly ([ADR 0062](adr/0062-the-journal.md)).

### Rules every agent must follow

1. Modules under `:core` never import Android.
2. Only `:core:engine` changes game state, through one function: `reduce(state, action, random)`.
3. All randomness comes from a seeded generator passed in. City, loot, combat and stories each get their own stream.
4. The app has no internet permission.
5. The core never reads the system clock.
6. A change to `:core:model` needs a short decision record in `docs/adr/`.

### Repository

```
CLAUDE.md               the six rules above, plus build and test commands
docs/architecture.md    this doc, exported
docs/backlog/           the roadmap, one file per work item, ideas, and a generated board
.claude/skills/backlog/ how to work the backlog, and its script
docs/adr/               one page per decision
docs/screens/           a picture of every screen, checked by the build
docs/m0-results.md      what the phone can really do
docs/before-release.md  shortcuts to revisit before a public release
core/                   model, engine, worldgen, director, content
platform/               storage
tools/simulator/
app/
```

## Data

### What is stored

Today, before there is a city: `home.txt` (the home and its survivor, as plain names and numbers with a version), `run.txt` (the building they are in, as a door and the actions after it), `raids.txt` (one line for each life that ended) `days.txt` (the longest life), and a file in `journal/` for each of the last 30 days of play ([ADR 0062](adr/0062-the-journal.md)). The home outlives every update ([ADR 0051](adr/0051-a-home-and-days.md)). The tables below are for the city.

| Table | Holds | Notes |
| --- | --- | --- |
| `city`, `district`, `block`, `building`, `room` | The generated world and its current state | Buildings are generated on first need, then kept |
| `survivor` | Every survivor, living or dead | The dead keep their location and pack |
| `item_stack` | Items by owner: pack, room, home or body | One item is never in two places |
| `action` | Each player action, in order | Replays since the last snapshot |
| `snapshot` | Full state and random stream positions at each change of phase | Resume = latest snapshot + later actions |
| `event` | What each action caused | Append only |
| `fact` | Facts built from events | Place, people, day, resolved or not |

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

## Budgets, tests and failures

### Budgets

These are targets to design against.

| Item | Target |
| --- | --- |
| Tap to result on screen | Under 100 ms |
| Map panning | Steady 60 frames a second or better |
| Generating a building | Under 200 ms |
| Resuming after the app is killed | Under 2 seconds |

### Tests

- **World:** for 10,000 seeds, every room can be reached, no key is locked behind its own door, and the same seed gives the same city.
- **Rules:** replaying a saved action list gives an identical state.
- **Balance:** simulator bots play careful, greedy and reckless styles. The careful bot’s typical survivor should last 6 to 10 days.
- **Screens:** screenshot tests of the map, a floor plan and an encounter.
- **Twice:** the everyday check runs all of it with few random games, and the deep check with the numbers above. `CLAUDE.md` says which is for when.

## Delivery plan

The plan is in [`docs/backlog/roadmap.md`](backlog/roadmap.md): the phases, which one is current, and the question that ends each. This section only explains the older milestones, because decision records and code comments still mention them.

| Milestone | Builds | Done when | Phase now |
| --- | --- | --- | --- |
| 0. Phone probe | A tiny app that tests Gemini Nano on Dean’s phone | Model version, token limit, speed, usage limits and airplane mode results are in `docs/m0-results.md` | P1, done |
| 1. One raid | Engine, one building generator, noise, all enemies, equipment, runs of linked buildings, crafting during a raid, a rough map | World and rule tests pass, and Dean plays five raids and wants a sixth | P1, done, with crafting added in P4 |
| 2. City and days | Five districts, travel, home with a stash and workbench, the horde, save and resume, 40 template encounters | Dean plays 10 days in airplane mode and survives a forced app kill mid-raid | Days and home in P8, the city in P5 |
| 3. Death and memory | Ledger, facts, new survivors, journal | A second survivor finds the first one’s body, pack and consequences | P5 |
| 4. The Director | AI writes the stories | Dropped | Tried in P2 and P3. There is no AI in the game |
| 5. Finish | Relays, broadcast night, final ink style, sound, vibration, balance | Dean wins one city and loses another | P9 |

**Prove the raid is fun before building the city around it.** No later work will fix a dull raid. If it stops being fun, tune noise, search times and room counts until it is.

### Real-time decision

Not planned (2026-12-28). If it ever comes back: the first step would be one building in real time with placeholder art.

| Part | In a real-time version |
| --- | --- |
| City and building generation, presets, history, written stories, storage | Kept |
| Noise, loot, supplies, bites, horde, inheritance | Kept, with timings retuned |
| Movement and combat | Rewritten |
| Raid screen | Rebuilt in the engine |
| City map, home and encounter screens | Kept or restyled |
| Characters, animation, environments, sound | New work, and likely the largest cost |

The leading engine candidate is libGDX, because it runs Kotlin directly and the core modules could move over as they are. Unity would mean porting the core to C# or bridging to it.

The prototype cannot show whether real-time movement and combat feel good. It tests the tension of noise and the generated city.

### Backlog

Work items, blockers and acceptance checks are in [`docs/backlog/`](backlog/README.md), one file per item.

## Risks and scope

| Risk | Early sign | Response |
| --- | --- | --- |
| The raid is not fun | Dean stops before the fifth raid | Stop adding, and tune |
| Crafting turns into menus | Dean spends more time in the pack than on the map | Show fewer recipes at once, and merge ones that do the same job |
| The ink style looks cheap | Dean dislikes all three studies in W-10 | Settle the look before milestone 2 screens |

**Out of scope for version 1:** AI while people play, accounts, cloud saves, multiplayer, real-time play, voice, other phones, ads and purchases.
