# What a turn costs, and where the game is going

Answers `BRIEF.md`. Dean decided the points marked **Dean** on 2026-12-28. The rest comes from a game design review and the simulator, and can be changed without asking him.

## Start here

Step 1 is built, and its playtest is answered: the price was not felt (W-69, `BRIEF-2.md`). **Step 2 starts now.**

1. Record Dean's answers in W-69, close P7 with "No", and make P8 the current phase. Its goal is now the [first complete version](#the-first-complete-version).
2. Add the items in [Step 2](#step-2-a-home-worth-raiding-for) with the next free IDs, in that order. Merge that, then work them.
3. The AI lab stays "Work ahead".
4. Don't wait for Dean before the playtest at the end of the step. Decide gaps yourself.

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
| 2. A home worth raiding for: **the first complete version** | Days, a stash, a bed, a door to hold at night, a home that outlives you | Did you pick a building because home needed something? |
| 3. A city that remembers | A map, streets, places that stay empty, where you died | Did something from days ago change what you did today? |
| 4. Finish and sell | An ending, levels of difficulty, painted art | Would a stranger pay for this? |

**On the side:** the AI lab, marked "Work ahead". It is a test app and never holds up a step.

What moves:

- W-64, W-35, W-36, W-37 and W-65 leave the current phase and wait for the verdict of the lab.
- W-19 (streets) goes to step 3. Without a home, a street is today's choice of buildings drawn outdoors.
- W-58 stays open. The playtest of step 1 can answer it too.

**Between playtests,** use this rule. It is put aside during step 2, until the first complete version can be played:

1. Dean plays the newest build twice and finishes the sentence "I stopped because...". Nothing new is built on a guess about it.
2. "Too hard" or "too slow": change numbers. The same complaint after two tries: change the mechanic.
3. At most one new mechanic for each playtest, and only if it changes what he would tap.
4. "Nothing to play for": stop fixing and go to the next step.

**Not doing:** real time, thirst as a second need, food that spoils, weather and morale as bars, wounds that each need their own treatment.

# Step 1: Turns cost something

Built on 2026-12-28. The rules for the clock, the road and sleep are replaced in step 2.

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

# Step 2: A home worth raiding for

Planned on 2026-12-28, after the playtest of step 1. It answers `BRIEF-2.md`.

## Too hard, or something missing

**Something is missing.** Dean: "It might just be that we need to get more of the features built", so that a mostly incomplete system isn't tweaked before it resembles an MVP.

The numbers agree. In a trial with days and a home, hits of 1 to 2 in place of 1 to 3 changed how long a survivor lasts by a day at most. A home changed what a bad day means: after a night in bed, the bots start the next day with about 9 of 10 health.

| Complaint | What answers it |
| --- | --- |
| Armor is luck | A workbench that makes some |
| Food and healing are rare | A stash, a bed, a garden box, and a meal that the map shows |
| Lying low doesn't help | It hides you, and daylight is the price |
| They keep coming in | One of them each hour, seen coming, and avoidable |
| The clock went unnoticed | One clock, the sun, that everything hangs on |
| Searching first rooms only | A short trip is allowed, but it brings home nothing to build with |

**So step 1 is not repaired on its own.** Its two broken parts, the clock and lying low, are fixed here, because the day needs them.

## What Dean decided

- **At night,** boards stop some of the dead, and the player fights the rest.
- **There is no last day.** The game counts the days.
- **If the night is lost,** the survivor dies and the home is damaged. A stranger moves in.
- **Lying low:** nobody finds you if it's quiet. It still uses up daylight and energy.

## The first complete version

This step ends in one: wake up, choose a place, raid it, get home before dark, build, hold the door, sleep, and do it again. A stranger takes over when somebody dies.

**Until all of that works, there is no playtest about balance and no tuning for one.** The rule of one new mechanic for each playtest is put aside for this step only. The bots keep the numbers sane. Dean may play any build, and what he says about balance is written down for the end of the step.

## The rules

### The clock

1. **Everything counts in hours.** An hour is 10 turns. A day has 8 hours of light. The road takes 1 hour each way, and 1 hour between two places. There is no other clock: "More dead in 15" and the bolt are gone.
2. **Each time the hour strikes in a building,** it costs 1 energy, and from the second one on, one of the dead walks in. Hours in a building are counted from the door, as now. A started hour counts as a whole one for the day.
3. **Lying low lasts until the hour strikes.** If the noise is under 30 then, nobody comes in, and the noise falls as it does now. It is not possible with one of the dead awake in a room you can see. The button says "Until the hour. Nobody finds you", or what is in the way of that.
4. **After dark** two walk in each hour in place of one, and one more comes to the door that night.

### Places

5. **Each morning there are three places** to choose from. Each card shows the kind, the dead, the prize and the meal. A place that was searched doesn't come back for 5 days.
6. **The map marks two things from the start:** roughly where the prize is, as now, and the room with the meal that every building has. So the player sees that both are further in.
7. **Scrap** is new. Each searched room past the first has it 3 times out of 4. Five pieces take one slot. Boards and a box of nails can be broken up for 2 each at home.

### Home

8. **The stash** holds everything, without a limit. Food, medicine and gear are taken from it in the morning. It starts with 2 cans of beans, a bottle of water, a bandage, a kitchen knife and 2 scrap.
9. **Building takes 2 hours of light,** so it competes with one more raid.

| Build | Scrap | What it does |
| --- | --- | --- |
| Door | 2 | 3 more strength, up to 9. It starts at 2 |
| Bed | 4 | Sleep gives 7 health in place of 4 |
| Garden box | 4 | 3 energy each morning |
| Workbench | 4 | Makes board armor for 3 scrap, and makes one weapon hit 1 harder for 3 scrap |

10. **Sleep** comes once a night. It costs 2 energy and gives 4 health. Sleeping on the road goes away.

### The night

11. **How many come:** 1, and 1 more for every 3 days, and 1 more if the noise passed 45 that day, or 2 if it passed 90. The evening shows the sum, and what each part came from.
12. **The door stops as many as its strength.** It loses 1 strength for every 2 it stopped, rounded up.
13. **The rest get in,** one after another, 3 turns apart. They are fought at home with the usual rules, on a small floor plan of three rooms with doors that can be shut. Lures and boards work there.
14. **The last way out is the back door.** Whoever leaves lives, and the home is damaged as if they had died. They don't sleep that night.

### Death, and the end

15. **A damaged home** loses all strength of the door and one thing that was built, the newest first. The stash stays.
16. **A stranger moves in** the next morning with full health and no skills. The first night is quiet. The days that count for the dead are halved, in raids and at night.
17. **The home is lost** when it is damaged with nothing left to lose. Then the game ends. It shows two numbers: how long this home stood, and the longest that one person lived in it.

Rule 17 is needed because Dean chose a game without a last day. Without it nothing could ever end.

## One day, from the player who has nothing

Day 2. No armor, a kitchen knife, 4 health, 3 energy. The door is at 2. In the stash: crackers, a bandage, 1 scrap.

| Hour | What happens | Health | Energy |
| --- | --- | --- | --- |
| 8 left | Crackers and the bandage. Three places: a clinic, a school, a house. The house shows a meal in the kitchen, and 2 of the dead | 6 | 7 |
| 7 | The road | 6 | 6 |
| | Search the hall: nothing. Sneak on. Search the living room: 1 scrap | 6 | 6 |
| 6 | The hour strikes. Into the kitchen. One of the dead, not looking. A sure strike puts it down | 6 | 3 |
| | Search the kitchen: beans and 1 scrap | 6 | 3 |
| 5 | Noise is 22, and the next hour would bring somebody. Lie low. The steps outside go past | 6 | 2 |
| | The prize is two rooms further, behind a locked door. Not today | 6 | 2 |
| 4 | Out, and the road | 6 | 1 |
| 2 | Beans. 2 scrap go on the door, which is now at 5 | 6 | 7 |
| Dusk | "Tonight: 1. Your door: 5." Nobody gets in | 6 | 7 |
| Night | Sleep | 10 | 5 |

A bad start, a short trip, one good decision, and full health the next morning. Yesterday that run was over.

## What the player sees

- **The sun** is where "More dead in" was: hours of light left, and a ring that fills until the hour strikes. In the last 3 turns before it strikes the ring turns red, with "+1 dead" and "-1" energy beside it. The map gets a little darker with each hour.
- **Home** is a room drawn like the others, by lamplight, seen from above. Tap the bed, the door, the stash, the garden box, the bench or the front door, and the dock offers its two buttons.
- **What isn't built yet** is drawn as an outline on the floor, with its price. That is the wish list.
- **The evening** is one line: "Tonight: 3. Your door: 2. One gets in." With two or more it is red. In the trial, one was usually survived, two killed nearly half of the time, and three nearly always.
- **The morning after a death:** the stranger's name, one line, and the home as it was left.
- No new bars, and no tutorial. The first day has one short line at each new thing.

## The items, in order

Each can be played when it is done, and each leaves a game that works.

1. **One clock** (build, effort 3). Rules 1 to 3, in the game as it is now.
   Done when: there is one clock on the screen; the hour is announced before it strikes; lying low under 30 noise is never followed by somebody walking in at that hour; the button says when it won't help.
2. **A save that lasts** (build, effort 3). The home, the stash and the days are saved apart from the raid, with a version number, and later versions read earlier ones.
   Done when: a test opens a home saved by each earlier version; a change of the rules restarts the raid at most, and never the home.
3. **Home and the day** (build, effort 5). Rules 5, 6, 8 and 10, and the road. The home screen with stash, bed and front door. The score of buildings goes away and days take its place.
   Done when: ten days can be played in a row; every item can be put away and taken along; the meal is where the map says.
4. **Scrap and building** (build, effort 4). Rules 7 and 9.
   Done when: each build does what its line says; the price and the hours are on the button; what isn't built shows as an outline.
5. **The night** (build, effort 5). Rules 4 and 11 to 14.
   Done when: the number shown in the evening is the number that comes; the fight uses the same buttons as in a raid; leaving by the back door always works for the usual price.
6. **The next stranger** (build, effort 3). Rules 15 to 17.
   Done when: a home can go through three survivors; the end shows both numbers; nobody dead ever comes back.
7. **Bots that live through days** (build, effort 3), and one round of tuning to the goals below.
8. **Ten days** (playtest, effort 1, `Needs Dean`). Below.

Skills stay as they are: a prize teaches one, and they die with the survivor. Bites, the city map, streets, AI and levels of difficulty are not part of this step.

## Goals for the bots

Measured on 2026-12-28 with a rough model of days and nights around the real raids, 300 to 400 homes for each bot. The model is not in the repo. Its bots choose places at random and build in a fixed order, so expect to land near these and not on them.

| Bot | First survivor lives (days, middle) | Home stands (days, middle) |
| --- | --- | --- |
| Fights whatever it meets | 5 | 13 |
| Goes for the prize | 7 to 8 | 11 |
| Careful | 9 | 12 |
| **Hopper**, new: searches the first room and leaves | 6 | 6 |

- **The hopper must do worse than the careful bot.** When every room had scrap, it did as well as the best. That is why the first room has none.
- **Lying low** at every hour is no better than doing it now and then. In the trial the home stood 10 days with it and 11 to 13 without.
- Somebody gets in on 10 to 25% of nights.
- Nobody dies in the first two nights without having been loud.
- After a night in bed, health is 8 or more on most mornings.

## Ten days: the playtest

One evening, or a few short sittings. Play until day 10 or until the home is lost.

1. "I stopped because..."
2. Did you pick a place because home needed something?
3. What did you want to build next when you stopped?
4. Was there a night you were afraid of?

If the answer to 2 is yes, the step is done. Only then is balance worth a round, with everything that was written down on the way.

# What else survival games have

| System | When |
| --- | --- |
| Bites and infection, the dark, wear and repair, one stove for cooking | With days and home |
| Weight | As it is: 12 slots |
| Wounds with their own treatment, spoiling, weather, morale | Not planned |
