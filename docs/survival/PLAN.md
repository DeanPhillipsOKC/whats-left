# What a turn costs, and where the game is going

Answers `BRIEF.md`. Dean decided the points marked **Dean** on 2026-12-28. The rest comes from a game design review and the simulator, and can be changed without asking him.

## Start here

1. Rewrite `docs/backlog/roadmap.md` as in [Roadmap](#roadmap). The step "Turns cost something" becomes the current phase.
2. Add the items in [Step 1](#step-1-turns-cost-something) and the ones in `docs/ai-lab/PLAN.md`, with the next free IDs. Merge that, then work them.
3. Step 2 is planned in detail when it starts. Its section here is the outline to start from.
4. Don't wait for Dean, except for the playtests.

# What Dean decided

- **The game:** "Keep one home alive. Raid by day, hold the door at night, build it up."
- **When a survivor dies:** home and stash stay, and a new stranger moves in. The dead never come back. So **the Former is dropped**, from the design and from `rules.json`. A body and its pack may lie where they fell, but it never gets up.
- **AI:** tested in a lab outside the game first. It goes in only if it is clearly better than a written version. See `docs/ai-lab/PLAN.md`.
- **Turns** cost something. Otherwise "everybody would just lie low".
- **Hunger** takes stamina, not health. Food gives stamina, medicine gives health.
- **At 0** you starve, and health starts to go.
- **Not too easy, not brutal.** Levels of difficulty come at the end, because earlier every new rule would have to be tuned for each level.

# Roadmap

Four steps. Each has one question that only playing can answer. Only the current one is planned in detail.

| Step | What is new | Question for Dean |
| --- | --- | --- |
| 1. Turns cost something | Energy, food, two moves | Did you feel the price of staying? |
| 2. A home worth raiding for | Days, a stash, a bed, a door to hold at night, a home that outlives you | Did you pick a building because home needed something? |
| 3. A city that remembers | A map, streets, places that stay empty, where you died | Did something from days ago change what you did today? |
| 4. Finish and sell | An ending, levels of difficulty, painted art | Would a stranger pay for this? |

**On the side:** the AI lab, marked "Work ahead". It is a test app and never holds up a step.

What moves:

- W-64, W-35, W-36, W-37 and W-65 leave the current phase and wait for the verdict of the lab.
- W-19 (streets) goes to step 3. Without a home, a street is today's choice of buildings drawn outdoors.
- W-58 stays open. The playtest of step 1 can answer it too.

**Between playtests,** use this rule and put it in the backlog skill:

1. Dean plays the newest build twice and finishes the sentence "I stopped because...". Nothing new is built on a guess about it.
2. "Too hard" or "too slow": change numbers. The same complaint after two tries: change the mechanic.
3. At most one new mechanic for each playtest, and only if it changes what he would tap.
4. "Nothing to play for": stop fixing and go to the next step.

**Not doing:** real time, thirst as a second need, food that spoils, weather and morale as bars, wounds that each need their own treatment.

# Step 1: Turns cost something

Stamina is called **energy** from now on. There is still one bar.

## The rules

1. **The clock.** Every 10 turns in a building costs 1 energy, also while lying low. It starts at 0 in each building. From turn 20 the same tick brings in one of the dead, as now. *Is this room worth a tick?*
2. **What energy can't pay, health pays, one for one.** At 0 nothing is locked and nothing gets weaker. The price just shows a heart in place of a bolt. A price you choose never takes the last health. The clock can, and only inside a building. *Bleed for this, or eat first?*
3. **Food and drink give energy, and only energy. Medicine and sleep give health.** The player chooses when to eat. *Now, or save it?*
4. **The road** to the next building costs 1 energy. Before it, the player may sleep once: 4 energy for 4 health. *Arrive hurt, or hungry?*
5. **Sure strike:** 2 energy more than usual. It can't miss and does the most damage the weapon can. *Pay, or risk a miss?*
6. **Shove through a door:** for the usual 2 energy and 80%, one of the dead goes through a door that the player picks, and the door is shut. It holds for 2 blows, about 4 turns. Never through the only way out. There, and where no door is open, it staggers as it does now. *Kill it, or buy time?*

Starting values for food:

| Beans | Peaches | Jerky | Crackers | Bottle | Jug | Sports drink |
| --- | --- | --- | --- | --- | --- | --- |
| 6 | 5 | 5 | 4 | 3 | 7 | 5 |

Unchanged: a shove 2, forcing a door 2, a sprint 5, a heavy strike 1 or 2.

**Goes away:** the automatic meal with its 3 health and 5 stamina; the health lost on the road without food; buttons that are locked for lack of stamina; the hidden change to bare hands when too tired. That one stays only for a survivor with 1 health left. The Light eater skill now gives 3 more health from sleep.

This replaces parts of ADR 0034, 0043 and the one on heavy weapons. Write a new one.

## One raid

Knife, 7 health, 9 energy after the road.

| Turn | What happens | Energy | Noise |
| --- | --- | --- | --- |
| 1 | Walk in | 9 | 3 |
| 4 | Slow search: crackers | 9 | 3 |
| 7 | Sneak into the kitchen and catch a shambler off guard | 9 | 3 |
| 8 | Sure strike. It goes down | 7 | 6 |
| 11 | Search: jerky. The clock ticked at 10 | 6 | 7 |
| 12 | Force the storeroom | 4 | 26 |
| 16 | Walk in and search: nothing. One of the dead is coming at 20 | 4 | 29 |
| 19 | Lie low | 4 | 19 |
| 21 | It walks in as the clock ticks. Go on to the bedroom and open the prize | 3 | 23 |
| 22 | Eat the jerky | 8 | 22 |
| 23 | It is here. Shove it out and shut the door | 6 | 27 |
| 25 | Out the back. Eat the crackers, sleep, and take the road | 5 | |

He leaves with 10 health and starts the next building with 5 energy and no food.

## What the player sees

- The line that says "More dead in 7" also carries the clock: a small bolt with the turns until the next tick.
- Every big button shows its whole price in energy. Whatever would come out of health is a red heart with its number, on the same button.
- At 2 energy or less, the bolts turn red and the pack in the bar gets a dot if there is food in it.
- The first time the clock takes health, one line of news: "You are running on nothing. Eat."
- Sure strike is a small switch on the Strike button, like the one for Shoot. The Shove button names its door, and a small switch on it goes to the next one.
- Between buildings, the dock has Sleep and Go there. The price of the road is on the button.
- "Too tired to swing" is gone. A new rule that a player can miss is not finished.

## The items, in order

1. **Energy, food and the clock** (build, effort 4). Rules 1 to 4, and what the player sees.
   Done when: every price is on its button before it is paid; a survivor with 0 energy can still do everything; no choice takes the last health; the clock can kill in a building and never between them; every food gives energy only.
2. **Sure strike and shoving through a door** (build, effort 3). Rules 5 and 6.
   Done when: a sure strike never misses; a shoved enemy stands on the other side of a shut door; it is never the only way out; the player picks the door; both fit in the two big buttons.
3. **Bots and tuning** (build, effort 2). The bots eat, sleep and use the new moves, and meet the goals below.
4. **Did you feel the price of staying** (playtest, effort 1, `Needs Dean`). Two runs, 20 minutes. "I stopped because...". Did he ever leave a room alone because of the clock? Did he ever pay with health on purpose?

## Goals for the bots

Measured on 2026-12-28 with a trial of these six rules, 600 to 1,000 runs for each bot. The trial is not in the repo. Build the rules fresh, and expect to land near these.

| Bot | Score before | After | Dies in building 1, before | After |
| --- | --- | --- | --- | --- |
| Fights whatever it meets | 3.1 | 4.3 | 19% | 10% |
| Goes for the prize | 4.4 | 4.8 | 3% | 2% |
| Greedy | 4.1 | 4.9 | 8% | 5% |
| Careful | 4.3 | 5.6 | 0% | 0% |

The first bot is not in the repo yet. It walks, fights sensibly, searches everything and never leaves because of noise. Add it, because it plays most like a person.

- Lying low whenever it is calm scores clearly less than doing it now and then. In the trial of the prize bot: 3.0 against 4.4, before food was raised.
- In buildings 2 to 4, energy reaches 0 in 25 to 40% of raids. In the trial it was 36 to 43%, except for the careful bot at 19%. In late buildings it was over half, which is too often. More food in later buildings is the first thing to try.
- At most 1 run in 10 ends in starvation.
- Going for the prize still beats leaving after two rooms, and later buildings are still deadlier than the first.
- The careful bot gains the most here. If the game got too easy for a careful person, make the clock faster before making the dead stronger.

What bots can't tell: whether paying with health is exciting or mean. They also hardly ever slept, so the price of sleep is a guess.

If the noise is still what stops Dean, the lever that worked best in tests was quieter strikes: bare hands 5, kitchen knife 3, hammer 5, bat 6, crowbar 7, fire axe 9.

# Step 2: A home worth raiding for (outline)

The smallest version. Plan it in detail when step 1 is done.

- **A day** is about 60 turns, or three buildings. After dark more of the dead walk in. Home by dark, or sleep rough and heal less.
- **Home is one screen:** a stash, a bed, a door, a workbench. Not a floor plan.
- **The night:** the loudest noise of the day decides how many come to the door. Boards hold it. Both numbers are shown before going to bed. It is a sum and not a fight.
- **Things to build,** each from parts with names: a stronger door, a better bed, a workbench.
- **The pull:** each evening shows the part that is missing, and a building where it may be.
- **Death:** pack and skills are lost, home and stash stay, and a stranger moves in.
- **Bites** arrive here, and antibiotics with them, because a bite is counted in days.
- Sleep moves home, and the road becomes streets later. Rules 1 to 3 of step 1 stay as they are.

**Watch out for:**

- **Saving.** Updates have made saved runs start over more than once. That can't happen to a home that somebody has kept for weeks. The home needs a save of its own that survives updates, and it comes first.
- **Bookkeeping.** If a night feels like moving cans around, cut the home down before adding to it.
- What happens when the door falls is open. Ask Dean when the step starts.

# What else survival games have

| System | When |
| --- | --- |
| Bites and infection, the dark, wear and repair, one stove for cooking | With days and home |
| Weight | As it is: 12 slots |
| Wounds with their own treatment, spoiling, weather, morale | Not planned |
