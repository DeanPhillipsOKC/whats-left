# Roadmap

The only plan. One phase is current at a time, and it closes only when Dean answers its exit question. Its items are planned in detail when it starts, not before. If everything left in it waits for Dean, work goes on in the phase marked "Work ahead", with items that do not depend on his answer.

**The game, in Dean's words (2026-12-28):** "Keep one home alive. Raid by day, hold the door at night, build it up." Later that day he made home safe, except when the herd comes.

From P7 on there are five steps: features first, balance once, and only then the finish. Each has one question that only playing can answer. They come from [the survival plan](../survival/PLAN.md), which also says why.

| Step | Phase | What is new |
| --- | --- | --- |
| 1 | P7 Turns cost something | Energy, food, two moves |
| 2 | P8 A safe place to come home to | Days, a home with things to do in it, noise at home, the herd, a home that outlives you |
| 3 | P5 Outside | A map of the streets, two ways to every place, places that stay empty, where you died |
| 4 | P10 One round of balance | Numbers only, for everything at once |
| 5 | P9 Finish and sell | Levels of difficulty, painted art |

**Until P10 nothing is balanced.** Four rules keep that safe: every new number is easy on purpose, no feature adds a new meter, every number is in the content JSON, and each feature works alone. What Dean says about balance is written down for P10.

**Not doing:** real time, thirst as a second need, food that spoils, weather and morale as bars, wounds that each need their own treatment. The dead never come back as enemies.

## P1 One raid

- **Status:** Done
- **Goal:** One raid that is fun on its own, before anything is built around it.
- **Exit question:** After five raids, does Dean want a sixth?
- **Answer:** Yes, 2026-12-27. He found it fun and addictive, despite its shortcomings (W-11). Runs of three buildings came after that (W-27).

## P2 Decide what this game is

- **Status:** Done
- **Goal:** The game looks as it should, Dean plays it for real, and cheap proofs of concept show what AI could add.
- **Exit question:** Do I start runs without being asked, and which AI ideas are worth building, if any?
- **Answer:** Not yet, 2026-12-27. There is not enough in the game, and it "gets boring quick" (W-28). Three AI ideas are worth building: W-35, W-36 and W-37.

## P4 Depth

- **Status:** Done
- **Goal:** Enough in the game to keep playing: a run that goes on until you die, a survivor who gets better, fairer fights, and more uses for each thing.
- **Exit question:** After three runs, does it still get boring quickly?
- **Answer:** Not in two runs, 2026-12-28, but he expects it to: "I think it would get boring pretty quick because we haven't added the other features like the outside map and the home base" (W-51). What he misses is planned in P5, so nothing more is added here.

## P6 Look like a game

- **Status:** Later
- **Goal:** It stops looking like a prototype, and there is a reason to go past the second room. The plan is in `docs/new-look/PLAN.md`.
- **Exit question:** Would you hand it to a friend without saying it's only a prototype?
- **Only W-58 is open.** The playtest of P7 can answer it too.

## P7 Turns cost something

- **Status:** Done
- **Goal:** Staying has a price, so that every search, wait and fight is a choice. The plan is "Step 1" in `docs/survival/PLAN.md`.
- **Exit question:** Did you feel the price of staying?
- **Answer:** No, 2026-12-28. "I wasn't aware of the clock so no" (W-69). It was too hard, and he suspects that features are missing. P8 answers it, and nothing is repaired on its own.

## P3 The AI lab

- **Status:** Later
- **Work ahead:** Yes
- **Goal:** Find out in a test app, and not in the game, whether AI is clearly better than a written version. It never holds up a step. The plan is in `docs/ai-lab/PLAN.md`.
- **Exit question:** Is AI clearly better than the written version, scene by scene?
- **If it is a "drop" for all three scenes:** W-64, W-35, W-36, W-37 and W-65 are dropped, and the AI rules leave `CLAUDE.md` and the architecture.

## P8 A safe place to come home to

- **Status:** Current
- **Goal:** The first complete version: wake up, choose a place, raid it, get home, do things there, sleep safely, and get ready for the herd. A stranger takes over when somebody dies. The plan is "Step 2" in `docs/survival/PLAN.md`.
- **Exit question:** Did you pick a place because home needed something?
- **Answer so far:** No, 2026-12-29. "I keep picking the easiest place" (W-82).

## P5 Outside

- **Status:** Later
- **Goal:** A map of the streets around home, two ways to every place, places that stay empty, and the spot where you died. The sketch is "Step 3" in `docs/survival/PLAN.md`.
- **Exit question:** Did you choose a way, and not only a place?
- **AI:** whatever the lab keeps goes in here, after P8.

## P10 One round of balance

- **Status:** Later
- **Goal:** Numbers only, for everything at once.
- **Exit question:** Did you lose, and know why?
- **Written down for it:**
  - Since the hour (W-74), energy runs out in 16% of the raids of the fighting bot. It was meant to be 20 to 40%. The check for that is gone.
  - A miss should make no noise, or less (Dean, 2026-12-29, W-82). Today it is as loud as a hit. Three misses in a row made him stop.
  - He always picks the easiest place (W-82).
  - A death shortly before the herd puts it off to at least 4 days later, so he never saw one (W-82).

## P9 Finish and sell

- **Status:** Later
- **Goal:** Levels of difficulty and painted art. Levels come last, because earlier every new rule would have to be tuned for each of them.
- **Exit question:** Would a stranger pay for this?
