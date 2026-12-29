# What a turn costs, and where the game is going

Answers `BRIEF.md`. Dean decided the points marked **Dean** on 2026-12-28. The rest comes from a game design review and the simulator, and can be changed without asking him.

> **Closed on 2026-12-29.** Steps 1 and 2 are built, and their rules hold until something replaces them. From step 3 on, [version 1](../version-1.md) is the plan. P14 takes some rules from step 3, and its items say which.

## Start here

Steps 1 and 2 are built and played. Dean's answers are in W-69 and W-82. **Step 3 is now**, as phase P11.

1. Work [the items of step 3](#step-3-a-town-worth-crossing) in order, W-83 to W-90. They are in the backlog.
2. Where step 3 changes a rule of step 2, step 3 wins.
3. The mockup of the home and the streets is in `docs/survival/mockup/`. It shows the look and the feel. Where it and this plan differ, the plan wins.
4. Don't wait for Dean before the playtest at the end of the step. Decide gaps yourself.

# What Dean decided

- **The game:** "Keep one home alive. Raid by day, hold the door at night, build it up." Later the same day he narrowed the night: **home is safe.** See [step 2](#what-dean-decided-for-this-step).
- **When a survivor dies:** home and stash stay, and a new stranger moves in. The dead never come back. So **the Former is dropped**, from the design and from `rules.json`. A body and its pack may lie where they fell, but it never gets up.
- **AI:** tested in a lab outside the game first. It goes in only if it is clearly better than a written version. See `docs/ai-lab/PLAN.md`.
- **Turns** cost something. Otherwise "everybody would just lie low".
- **Hunger** takes stamina, not health. Food gives stamina, medicine gives health.
- **At 0** you starve, and health starts to go.
- **Not too easy, not brutal.** Levels of difficulty come at the end, because earlier every new rule would have to be tuned for each level.

# Roadmap

Six steps so far. Features first, balance once, and only then the finish. Only the current one is planned in detail.

| Step | What is new | Question for Dean |
| --- | --- | --- |
| 1. Turns cost something | Energy, food, two moves | Did you feel the price of staying? **No** |
| 2. A safe place to come home to | Days, a home with things to do in it, noise at home, the herd, a home that outlives you | Did you pick a place because home needed something? **No** |
| 3. A town worth crossing | A map with near and far, skills that grow, a fall that isn't the end, a herd that everybody meets | Did you go further than you had to, because there was something you wanted? |
| 4. Outside | Two ways to a place, fights in the street | Did you choose a way, and not only a place? |
| 5. One round of balance | Numbers only, for everything at once | Did you lose, and know why? |
| 6. Finish and sell | Levels of difficulty, painted art, a tutorial, a price | Would a stranger pay for this? |

**More steps will come before the round of balance.** Dean sees a large game: characters to love, romance and children, a long climb in skills. Those ideas are in `docs/backlog/ideas.md`, and he decides them one at a time.

**On the side:** the AI lab, marked "Work ahead". It is a test app and never holds up a step.

What moves:

- W-64, W-35, W-36, W-37 and W-65 leave the current phase and wait for the verdict of the lab.
- W-19 (streets) goes to step 4.
- W-58 stays open.

## Adding features without balancing them

Dean: "I would almost rather keep adding cool features", but would that "just produce too many variables when nothing has been balanced"? It would, unless these four rules hold until the round of balance:

1. **Easy on purpose.** Every new number is set so that the player can afford it. A game that is too easy still shows whether a feature is fun. One that is too hard hides it.
2. **No new meters.** A feature uses health, energy, hours, noise or scrap. Five variables stay five, however many features there are.
3. **Every number is in the content JSON,** so step 5 can change all of them without touching a rule.
4. **Each feature must work alone.** Dean may play any build for ten minutes. The only question is "would you do that again?" If not, the feature is changed or cut, not tuned.

Bots check only that nothing is broken: no crash, no endless loop, nothing that wins every time.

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

# Step 2: A safe place to come home to

Planned on 2026-12-28, after the playtest of step 1, and changed the same day when Dean had read the first version. It answers `BRIEF-2.md`.

## Too hard, or something missing

**Something is missing.** Dean: "It might just be that we need to get more of the features built", so that a mostly incomplete system isn't tweaked before it resembles an MVP.

The numbers agree. In a trial with days and a home, hits of 1 to 2 in place of 1 to 3 changed how long a survivor lasts by a day at most. A bed changed what a bad day means.

| Complaint | What answers it |
| --- | --- |
| Armor is luck | A workbench that makes some |
| Food and healing are rare | A stash, a bed, a garden, a stove, and a meal that the map shows |
| Lying low doesn't help | It hides you, and daylight is the price |
| They keep coming in | One of them each hour, seen coming, and avoidable |
| The clock went unnoticed | One clock, the sun, that everything hangs on |
| Searching first rooms only | A short trip is allowed, but it brings home nothing to build with |
| No place to lick your wounds | Home is safe |

**So step 1 is not repaired on its own.** Its two broken parts, the clock and lying low, are fixed here.

## What Dean decided for this step

- **Home is safe.** The first version had a fight nearly every night. Dean: "There's no place to lick your wounds safely. Zombie encounters at home should be fairly rare except for certain events."
- **Noise at home decides it.** Loud things, like forging or a campfire, bring them. "Quietly tending to crops or sleeping or studying a book" doesn't.
- **Better gear is quieter gear.** Wood first, then a propane grill, then an electric hot plate: "the best find in that regard".
- **There is no last day.** The game counts the days.
- **If the herd wins,** the survivor dies and the home is damaged. A stranger moves in.
- **Lying low in a raid:** nobody finds you if it's quiet. It still uses up daylight and energy.

## The first complete version

This step ends in one: wake up, choose a place, raid it, get home, do things there, sleep safely, and get ready for the herd. A stranger takes over when somebody dies.

**There was no tuning for balance in this step.** What Dean says about balance is written down for step 5.

## The rules

### The clock

1. **Everything counts in hours.** An hour is 10 turns. A day has 10 hours of light, for the raid and for home together. The road takes 1 hour each way. There is no other clock: "More dead in 15" and the bolt are gone.
2. **Each time the hour strikes in a building,** it costs 1 energy, and from the second one on, one of the dead walks in. Hours in a building are counted from the door, as now. A started hour counts as a whole one for the day.
3. **Lying low lasts until the hour strikes.** If the noise is under 30 then, nobody comes in, and the noise falls as it does now. It is not possible with one of the dead awake in a room you can see. The button says "Until the hour. Nobody finds you", or what is in the way of that.
4. **After dark** two walk in each hour in place of one, and coming home late adds 15 noise there.

### Places

5. **Each morning there are three places** to choose from. Each card shows the kind, the dead, the meal, and what is said to be there ("A propane grill out front"). A place that was searched doesn't come back for 5 days.
6. **The map marks two things from the start:** roughly where the prize is, as now, and the room with the meal that every building has.
7. **Scrap** is new. Each searched room past the first has it 3 times out of 4. Five pieces take one slot. Boards and a box of nails can be broken up for 2 each at home.
8. **Things for home** are prizes: a propane grill, a hot plate, a hand drill. A grill or a plate can't be found twice.

### Home

9. **Left is quiet, right is loud.** Every thing at home offers two ways, like a room in a raid: slow and silent, or fast and heard. This is the one rule to learn.

| Thing | Quiet, on the left | Loud, on the right |
| --- | --- | --- |
| Bed | Sleep: 5 health, costs 2 energy, until morning | Nap: 1 health, 2 h. Also quiet |
| Books | A book: 2 h, twice. Then it is learned | Another book. Also quiet |
| Garden | Tend: 2 h, +1 growth | Pump: 1 h, +2 growth, 20 noise |
| Stove | Eat cold: 3 energy | Cook: 1 h, 6 energy and 1 health. Noise as below |
| Workbench | File: 4 h | Forge: 1 h, 35 noise |
| Fence | Screws: 3 h, or 1 h with a hand drill | Hammer: 1 h, 30 noise |

10. **The garden** grows 1 each night by itself and is ready at 4. It gives 4 meals.
11. **The stove has three stages.** Cooking gives the same meal on all of them.

| Stove | Noise for a meal | Where |
| --- | --- | --- |
| Wood fire | 25 | There from the start |
| Propane grill | 8 | A prize |
| Hot plate with a solar panel | 0 | A rare prize, further out |

12. **The workbench** is built for 3 scrap: 4 h quietly, or 2 h with 30 noise. It makes board armor for 3 scrap, and makes one weapon hit 1 harder for 1 scrap, twice at most.
13. **The fence** has four sides with up to 6 boards each and starts at 3. One scrap puts one board on every side.
14. **The first two books:** Carpentry (every board counts double) and First aid (sleep heals 2 more). What was read dies with the survivor. The books stay.
15. **The stash** holds everything, without a limit. It starts with 2 cans of beans, a bottle of water, a bandage, a kitchen knife and 2 scrap.

### Noise at home

16. **One number, from 0 to 100,** shown like the noise in a raid. Jobs add to it, and so does coming home from a raid that passed 45 noise (15). It falls by 30 every night.
17. **Under 40, nobody comes.** The bar says "nobody hears you", and sleep is safe.
18. **From 40, two come at night, and from 75, four.** The player sees them at the fence before going to bed. Each takes one board and leaves. They wake nobody and hurt nobody. Only on a side without boards does one get in, and it is met in the yard in the morning.

### The herd

19. **Every 7th night the herd comes past.** The days until then are always on the screen. It brings 6, and 1 more for every 20 noise at home, and 2 more for each herd this home has seen. That number is shown all day.
20. **The night has 10 turns.** They come at the four sides, and the screen shows where the next ones will be. Each of them breaks one board every turn. Where there are none left, they hurt the survivor for 1.
21. **Each turn** the player goes to one side, which is free, and does one thing: strike (1 energy, always hits), nail a board (1 energy, 1 scrap, +2), or catch their breath (+2 energy). A propane tank clears one side, once. Lures and boards from the raid work here too.
22. **At dawn they leave,** and something is left behind that can't be found in any building. Then it is quiet for a week.
23. **The last way out is the back door.** Whoever leaves lives, and the home is damaged as if they had died.

### Death, and the end

24. **A damaged home** loses all its boards and one thing that was built or found, the newest first. The stash stays.
25. **A stranger moves in** the next morning with full health. The next herd is at least 4 days away. The days that count for the dead are halved.
26. **The home is lost** when it is damaged with nothing left to lose. Then the game ends. It shows two numbers: how long this home stood, and the longest that one person lived in it.

Rule 26 is needed because Dean chose a game without a last day.

## The ladder

This is what makes a week from now better than today, and it is one sentence: **getting better means getting quieter.** Each thing at home has a loud start and a silent end, and the steps are found in raids. So a place is worth a trip because of something the player wants, and not because of a random box.

Later steps can add rungs without a new rule: a rain barrel in place of the pump, a hand crank for the forge, sandbags against the sound, a generator that is strong and very loud. None of them is part of this step.

## What the player sees

- **The mockup** shows the home, the streets and the herd: `docs/survival/mockup/`. The map of the town is step 3.
- **The sun** is where "More dead in" was: hours of light left, and in a raid a ring that fills until the hour strikes. In the last 3 turns the ring turns red, with "+1 dead" and "-1" energy beside it. The picture gets a little darker with each hour.
- **Home** is seen from above, with the yard and the fence. Tap a thing, and the dock offers its two buttons with hours, scrap and noise on them. "Quiet" is written in green.
- **What isn't built yet** is an outline on the floor. The stove, the bench, the garden and the boards change their picture when they get better or worse.
- **A loud job** shows rings that go out over the fence.
- **The morning after a death:** the stranger's name, one line, and the home as it was left.
- No tutorial. The first day has one short line at each new thing.

## The items, in order

Each can be played when it is done, and each leaves a game that works.

1. **One clock** (build, effort 3). Rules 1 to 3, in the game as it is now.
   Done when: there is one clock on the screen; the hour is announced before it strikes; lying low under 30 noise is never followed by somebody walking in at that hour; the button says when it won't help.
2. **A save that lasts** (build, effort 3). The home, the stash and the days are saved apart from the raid, with a version number, and later versions read earlier ones.
   Done when: a test opens a home saved by each earlier version; a change of the rules restarts the raid at most, and never the home.
3. **Home and the day** (build, effort 5). Rules 4 to 6 and 15, the bed, and eating cold. The home screen. The score of buildings goes away and days take its place.
   Done when: ten days can be played in a row; every item can be put away and taken along; the meal is where the map says; every night is safe.
4. **Quiet and loud** (build, effort 4). Rules 9 to 11, 14 and 16 to 18, and the grill and the hot plate of rule 8.
   Done when: a player who does only quiet things is never visited; the bar says who will come before the player goes to bed; the hot plate cooks without a sound.
5. **Scrap and building** (build, effort 4). Rules 7, 12 and 13, and the hand drill.
   Done when: the price, the hours and the noise are on every button; what isn't built shows as an outline.
6. **The herd** (build, effort 5). Rules 19 to 23.
   Done when: the number shown in the day is the number that comes; where the next ones come is always shown; leaving by the back door always works.
7. **The next stranger** (build, effort 3). Rules 24 to 26.
   Done when: a home can go through three survivors; the end shows both numbers; nobody dead ever comes back.
8. **Bots that live through days** (build, effort 2). Only the checks below.
9. **Seven days** (playtest, effort 1, `Needs Dean`). Below.

Bites, the map of the streets, AI and levels of difficulty are not part of this step.

## Checks for the bots

These find what is broken. They are not balance goals. All numbers in this step are first guesses, set to be easy.

- **The homebody,** who never goes out, must lose to the third herd at the latest. If a garden and a bed are enough, nobody has a reason to raid.
- **The hopper,** who searches first rooms and leaves, must not do better than the careful bot. In an earlier trial he did as well as the best when every room had scrap. That is why the first room has none.
- **The quiet one,** who does only quiet things at home, is never visited before a herd.
- **The first herd** is survived by the careful bot nearly always. In the mockup, a script that went to the worst side each turn lived, with 1 health left when badly prepared and 8 to 10 when well prepared. One that stayed on one side died.

## Seven days: the playtest

One evening, or a few short sittings. Play until the first herd is over.

1. "I stopped because..."
2. Did you pick a place because home needed something?
3. Did you ever do something slowly, to keep it quiet?
4. What did you want for home when you stopped?

If the answer to 2 is yes, step 3 starts. Complaints about numbers wait for step 5.

# Step 3: A town worth crossing

Planned on 2026-12-29, after Dean had played step 2 and after a review of it (`REVIEW.md`). This is phase P11.

## What Dean said

- **He never met a herd.** Every death near the seventh day put it off.
- **"I keep picking the easiest place."** Nothing at home made him want another.
- **"I wish there was more to do at home,"** such as study that takes days for one point.
- **He stopped after three misses in a row.** The noise overwhelmed him.
- **It may become a big game,** with a character that players love and a long climb. A game that lasts seven days on average isn't that. A death may have a price without losing the character for good.
- **He plays as somebody new.** What is hard for him isn't always wrong. So this step teaches before anything is rebalanced.

## What this step changes

| Today | After it |
| --- | --- |
| A death puts the herd off | The herd belongs to the town, and everybody meets it |
| 0 health ends a life and loses the best gear | The first fall costs time, health and a trip back for the pack |
| Two books, finished by day 4 | Five skills that take weeks |
| Three cards, all 1 hour away | One town with near and far, that empties as you use it |
| A grill, a drill and a hot plate, by luck | Things you wish for, with parts in known kinds of places |

## The rules

### The herd

1. **The herd belongs to the town.** A death never moves its day. If somebody dies on that day, it comes the night after.
2. **The first comes in the night of day 4,** with 3 of the dead. After that it comes every 7 nights, on day 11, 18 and so on. The second has 6, and each one after it 2 more. Noise adds to it as before.
3. **Half as many come,** rounded up, if the survivor moved in less than 7 days before.
4. **No home is lost before its first herd,** however bare it is.

This replaces rule 19 and a part of rules 25 and 26 of step 2.

| Share of homes that saw a herd (200 to 300 homes for each bot) | Careless bot | The others |
| --- | --- | --- |
| Today | 15% | 79 to 100% |
| Rules 1 to 3 | 51% | 98 to 100% |
| Rules 1 to 4 | **100%** | **100%** |

### A fall

5. **At 0 health in a building, the survivor is left for dead.** They wake up at home the next morning, as after a night in bed, without the pack. The clock can cause a fall too.
6. **They are wounded for 3 nights.** Another fall in that time is a death.
7. **At the fence,** a fall damages the home as the back door does.
8. **The pack stays in the room where it was lost,** after a fall and after a death. The place is marked, and can always be chosen until somebody has taken it. A dead survivor lies there too, and never gets up.
9. **How many falls somebody survives** is one number in the content. Levels of difficulty can use it later, from "never" to "always".

Nobody comes back from death. Whoever fell was never dead.

### Skills

10. **Five skills, five levels each.** They grow by doing and by reading, last through a fall, and end with a death.

| Skill | Grows by | What it gives | Books are in |
| --- | --- | --- | --- |
| Fighting | Putting down the dead | 3% more to hit for each level. From level 3 a miss makes half the noise | Police station |
| Carpentry | Work on the fence and the bench | From level 1 as the book does now. From level 3 quiet work takes an hour less | Hardware store, church |
| First aid | Using medicine | Sleep and medicine heal more. From level 3 a wound lasts 1 night less | Clinic, pharmacy |
| Quiet feet | Sneaking into rooms unnoticed | Less noise from moving and searching | School |
| Mechanics | Building and repairing things with parts | Needed for the bicycle, and later for more | Hardware store, house |

11. **A sitting is 2 hours** and gives points, not a level. The first level takes about 3 sittings, and each one after it about twice as many. Doing gives points too, a few each day.
12. **A book teaches up to a level:** a first book to 2, a second one to 4. Level 5 only comes from doing.
13. **A book is a thing for the home.** It is the prize of a building, shown on the card, and stays after a death. So the next survivor learns faster.

What a prize teaches today stays as it is.

### The town

14. **One map, always the same.** Home, and 24 places: about 6 near (1 hour each way), 9 across town (2 hours) and 9 at the edge (3 hours). There are no other maps to load.
15. **A searched place stays empty for 14 days.** So near ones run out first, and then the player goes further.
16. **The edge is dark** until somebody has been across town. Known places show what the cards show today.
17. **A trip that can't end in daylight** says so before it is chosen, and can still be made.

| Where | A whole trip on foot | By bicycle |
| --- | --- | --- |
| Near | about 5 h | 5 h |
| Across town | about 7 h | 5 h |
| The edge | about 9 h | 7 h |

This replaces rule 5 of step 2.

### Wishes

18. **Two things stand at home as outlines:** a bicycle and a rain barrel. Each shows its scrap, its parts and what it does.
19. **A part lies only in certain kinds of places.** The bicycle needs a frame from a house and a chain from a hardware store, and level 1 in mechanics. The barrel comes from a diner or a church.
20. **One wish can be pinned.** The map then marks where a part might be, and what the road would take on the bicycle.
21. **The bicycle** makes the far roads 1 hour shorter each way, without a sound. It stays where its rider falls. **The rain barrel** makes the garden grow 1 more each night.

### Who you are

22. **A new home starts with a person:** a name, a trade, hair and a coat. A trade gives one level in one skill, and two or three things.
23. **A stranger has all of that too,** and one line about them.
24. **One page tells their story so far:** days, skills, falls, and what they did.

### Knowing why

25. **A fight adds up what is coming,** and the herd does too: "Up to 9 next turn. You have 5."
26. **The sure strike is named on the screen,** and mentioned once after a miss.
27. **A strike that would cross a mark of the noise** says what that wakes.
28. **After a fall or a death,** three lines say what drew them, how fast it went, and the last moment with a good way out. They come from what happened, never from a guess.
29. **The gate mentions** a better weapon that was left in the stash.

## The items, in order

| Order | Item | Rules | Effort | Value |
| --- | --- | --- | --- | --- |
| 1 | W-83 Everybody meets the herd | 1 to 4 | 2 | 5 |
| 2 | W-84 Left for dead | 5 to 9 | 4 | 5 |
| 3 | W-85 Skills that grow | 10 to 13 | 5 | 5 |
| 4 | W-86 A town with near and far | 14 to 17 | 5 | 5 |
| 5 | W-87 The bicycle and the rain barrel | 18 to 21 | 4 | 4 |
| 6 | W-88 Who you are | 22 to 24 | 3 | 4 |
| 7 | W-89 A fight that warns, and an end that explains | 25 to 29 | 3 | 5 |
| 8 | W-90 Two weeks in town (playtest) | | 1 | 5 |

What each needs to be done is in its file. All numbers are first guesses, and easy on purpose.

## Two weeks in town: the playtest

About an hour, in as many sittings as Dean likes. Play until the second herd is over, on day 11.

1. "I stopped because..."
2. Did you go further than you had to, because there was something you wanted?
3. When you fell or died, did you know why?
4. Did you care what happened to your survivor?

If the answer to 2 is yes, the step is done. Complaints about numbers wait for step 5.

## Left out of this step

| What | Why |
| --- | --- |
| Romance, children, others in the house | They need a character who lasts. That comes first, here |
| Full character creation | A name, a trade and looks are the start of it |
| A motor vehicle | It needs somewhere to go that a bicycle can't reach |
| A tutorial | The rules still change. Rules 25 to 29 teach in place |
| The noise of a miss, and every other pure number | One round of balance, in step 5 |

# Step 4: Outside

A sketch. It is planned in detail when step 3 has been played.

- **Two ways to every place,** by the rule of home: back yards are slow and quiet, the main road is fast, and some follow you back.
- W-19 is part of it: a fight in the street, with cars and fences in place of walls.

# What else survival games have

| System | When |
| --- | --- |
| A stove, fuel, books, a garden | Step 2 |
| Skills that grow, a map, a bicycle | Step 3 |
| Bites and infection, the dark, wear and repair | Later, if the game still needs them |
| Weight | As it is: 12 slots |
| Wounds with their own treatment, spoiling, weather, morale | Not planned |
