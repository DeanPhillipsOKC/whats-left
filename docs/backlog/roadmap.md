# Roadmap

The only plan. One phase is current at a time, and it closes only when Dean answers its exit question. Its items are planned in detail when it starts, not before. If everything left in it waits for Dean, work goes on in the phase marked "Work ahead", with items that do not depend on his answer.

**The game, in Dean's words (2026-12-28):** "Keep one home alive. Raid by day, hold the door at night, build it up." Later that day he made home safe. The next day the herd went too, and winter took its place.

**Version 1, agreed on 2026-12-29:** one home, six people, one winter. You start alone, find the others by chance, and win when you see the first morning of spring. [Version 1](../version-1.md) says what is in it, what waits, and how it plays. It wins over every older plan.

| Step | Phase | What is new |
| --- | --- | --- |
| 1 | P12 Ready to grow | Nothing to see: many people, parts that stand on their own, a journal |
| 2 | P13 Walk and fight | The new fight, alone and with somebody you meet |
| 3 | P14 A town and somebody to be | A face, a town with near and far, skills that give moves |
| 4 | P15 Somebody's out there | Chance meetings, jobs, talks, trust |
| 5 | P16 The first winter | Winter, illness, love, and an end |
| 6 | P10 One round of balance | Numbers only, for everything at once |
| 7 | P9 Finish and sell | Levels of difficulty, art, sound, a price |

**Scope:** a new idea goes to [ideas.md](ideas.md), and then gets its place in the order. Nothing has to leave for it. Things are dropped if the game gets too ambitious or cluttered ([version 1](../version-1.md#keeping-it-in-hand)).

**Until P10 nothing is balanced.** Four rules keep that safe: every new number is easy on purpose, no feature adds a new meter (food and wood for the winter are the exception), every number is in the content JSON, and each feature works alone. What Dean says about balance is written down for P10.

**Not doing:** AI while people play, a herd on a timer, nameless workers, hints that say what to do, playing online, real time, thirst as a second need, food that spoils, morale as a bar, wounds that each need their own treatment. The dead never come back as enemies.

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

- **Status:** Done
- **Goal:** It stops looking like a prototype, and there is a reason to go past the second room. The plan is in `docs/new-look/PLAN.md`.
- **Exit question:** Would you hand it to a friend without saying it's only a prototype?
- **Answer:** Not asked, 2026-12-29. The look changes again with version 1, where people look like their portraits. P9 asks it.

## P7 Turns cost something

- **Status:** Done
- **Goal:** Staying has a price, so that every search, wait and fight is a choice. The plan is "Step 1" in `docs/survival/PLAN.md`.
- **Exit question:** Did you feel the price of staying?
- **Answer:** No, 2026-12-28. "I wasn't aware of the clock so no" (W-69). It was too hard, and he suspects that features are missing. P8 answers it, and nothing is repaired on its own.

## P3 The AI lab

- **Status:** Done
- **Goal:** Find out in a test app whether AI is clearly better than a written version.
- **Exit question:** Is AI clearly better than the written version, scene by scene?
- **Answer:** Closed without one, 2026-12-29. Dean decided that there is no AI in the game: he wants to sell it, and can't work out how to charge for it or limit it.

## P8 A safe place to come home to

- **Status:** Done
- **Goal:** The first complete version: wake up, choose a place, raid it, get home, do things there, sleep safely, and get ready for the herd. A stranger takes over when somebody dies. The plan is "Step 2" in `docs/survival/PLAN.md`.
- **Exit question:** Did you pick a place because home needed something?
- **Answer:** No, 2026-12-29. "I keep picking the easiest place" (W-82). He also never got to a herd. P11 answers both. The review behind it is `docs/survival/REVIEW.md`.

## P11 A town worth crossing

- **Status:** Done
- **Goal:** Home wants something, and getting it costs daylight.
- **Exit question:** Did you go further than you had to, because there was something you wanted?
- **Answer:** Replaced before anything was built, 2026-12-29. Dean dropped the herd and described a bigger game. What still fits moved to P14.

## P12 Ready to grow

- **Status:** Done
- **Goal:** The game looks the same, and can carry version 1: no AI, no herd, many people instead of one, parts that bring their own rules, and a journal that says why. The reasons are in [scaling.md](../scaling.md).
- **Exit question:** Does it play as before, and did your journal reach Claude?
- **Answer:** Yes to both, 2026-12-29: "The game felt just like it did before." It also seemed harder to him, and no bug was behind that (W-98). He said to start P13 the same day.

## P13 Walk and fight

- **Status:** Done
- **Goal:** The fight from [the example](../orders/README.md), in every building: one choice a turn, slow and stupid dead in numbers, the whole room on the screen, and somebody who does what you shout. It has to be fun alone, because you start alone.
- **Exit question:** Is a fight as much fun as in the example, also alone?
- **Interruptions:** nobody is hurt in a turn that they didn't choose. Decided on 2026-12-29 after Dean's journal, in [W-102](items/W-102.md). In his words: "You should keep what you found so far, and then the option after the fight becomes finish searching, and it'll be the number of turns that you had left."
- **First answer:** No, 2026-12-30: "feels like a step backwards" (W-109). The moves are right, but he couldn't say what he wants when it is too far away, fights are hard to read, and searching looks dead. W-110 to W-114 repair that, and W-115 asks again. P14 waits for it.
- **Second answer:** No, 2026-12-30: "It's just not fun" (W-115). Two actions for two people were too much, the map was too close, one or two of the dead were too strong, and noise never ended. A new example followed the same day, and he liked it "a lot more". W-117 to W-122 build it, and W-123 asks a third time.
- **Third answer:** Yes, 2026-12-31: "It is fun" (W-123). It is also "way too easy", and that waits for P10. The one bug he found is W-124, the first item of P14.
- **What stays from the first two tries:** walking anywhere, choosing anything at any distance, searching from shelf to shelf, the faces and bodies, bites that are shown before, one noise with a ring, and somebody in the building.

## P14 A town and somebody to be

- **Status:** Current
- **Goal:** You choose who you are, get better at things, and have a reason to go further than the easiest place.
- **Exit question:** Did you go further than you had to, because there was something you wanted?
- **How it is built:** in small steps, with Dean playing after each. First somebody to be: W-124, W-88 and W-84, then he plays (W-125). After that the city, [Harrow Falls](../town/README.md): the map and its buildings (W-86, W-130), and he plays (W-131). Then loot, a night away, skills and the bicycle.

## P15 Somebody's out there

- **Status:** Later
- **Goal:** Three of the six people. You meet them by chance at home, on the way or in a building, and they become part of your days. What happens on the road is a picture and a choice for now. It is saved with its place, its people and its dead, so that a scene to play can take its place later (W-19). The examples are [a talk](../talk/README.md) and [a day with your people](../people/README.md).
- **Exit question:** Did you do something for one of them that made no sense by the numbers?

## P16 The first winter

- **Status:** Later
- **Goal:** The other three, winter, illness, love, and the first morning of spring.
- **Exit question:** Did you see spring, and do you want to start again?

## P10 One round of balance

- **Status:** Later
- **Goal:** Numbers only, for everything at once.
- **Exit question:** Did you lose, and know why?
- **Written down for it:**
  - Since the hour (W-74), energy runs out in 16% of the raids of the fighting bot. It was meant to be 20 to 40%. The check for that is gone.
  - A miss should make no noise, or less (Dean, 2026-12-29, W-82). Today it is as loud as a hit. Three misses in a row made him stop.
  - He always picks the easiest place (W-82).
  - Raids pay less since P13. In ordinary buildings, 60 games with each test player: 1.3 to 2.6 things a raid, where it was 2.2 to 4.5 before W-100. Most raids also take more turns. Look at whether the test players leave earlier, or whether the rules do it.
  - Dean, 2026-12-29: he plays as somebody new, and "just because something's hard for me doesn't necessarily mean it's bad or needs to be rebalanced". So look first at whether W-89 has taught it.
  - Loud work at home is free once a day: it makes 30 to 35, nobody comes under 40, and a night takes 30. A visit costs less than 1 scrap.
  - A strike at the fence does the least damage of the weapon, which is 1 for almost all of them.
  - The herd grows by 2 each time. In a trial with a full fence, a machete and 12 scrap, the 5th was held with 1 health left and the 6th never.
  - All four foods give 3 energy.
  - A raid brings the bots 1 to 1.5 scrap, and less from day 4 on. Board armor costs 3.
  - Each of the dead does up to 3 damage, times everybody in the room.
  - "Seems way harder than before and laying low isn't always an option" (Dean, 2026-12-29, W-98). The rules had not changed. Danger only halves after a death, so whoever moves in on day 12 starts with 2 more of the dead in each building than on day 1. Lying low was offered on 6 of his 38 turns.
  - The bat and the fire axe use so much energy that they do worst in long fights (W-106).
  - **The fight is "way too easy"** (Dean, 2026-12-31, W-123): four buildings, and he was hit once, for 1. More of the dead come first, before any new rule. The notes "For P10" in W-117 to W-122 say where the test players still die: only in the school. **Why it is easy, from his journals (2027-01-02, W-136):** one blow with any weapon kills a shambler, so each of the dead costs one turn, and they come one or two at a time, also downtown. In the one raid where 5 to 7 came together he lost 3 health a turn and fell. So look at how many come at once before anything else, then at weapons that differ, and at bites last. He said it again after W-125: "the game is really really easy". He played for days and never fell.
  - The town (W-86) is part of the answer: near stays easy and runs out, and far is dangerous. Look at how hard it is after that, not before.
  - After a fall you can wake up wounded and without energy, because sleep takes 2 and only food gives it back (W-88).
  - Energy only comes back from food. At 0, Guard and the techniques take health. In the example it came back in quiet turns.
  - Whoever is careful hardly ever dies: half of the careful bot's games reach day 60 (W-108).
  - What bursts and burns costs the careful bots more health than any bite (W-108).
  - "Call them" and "Wait" are almost never worth it for a bot (W-108).

## P9 Finish and sell

- **Status:** Later
- **Goal:** Levels of difficulty and painted art. Levels come last, because earlier every new rule would have to be tuned for each of them.
- **Exit question:** Would a stranger pay for this?

## P5 Outside

- **Status:** Later
- **Goal:** After version 1. Short scenes on the road that you play (W-19), two ways to every place and fights in the street, on the map that P14 builds. The sketch is "Step 4" in `docs/survival/PLAN.md`.
- **Exit question:** Did you choose a way, and not only a place?
