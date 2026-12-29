# Review of the first complete version, and a draft of the next phase

Date: 2026-12-29. Reviewed at commit `160d718`, before reading Dean's playtest of it. Written before its author had read Dean's answers, and kept as it was.

**The draft at the end is out of date.** The plan that came of it is "Step 3" in [PLAN.md](PLAN.md), phase P11.

## After Dean's playtest

| Topic | Dean (W-82) | This review | Together |
| --- | --- | --- | --- |
| Choosing a place | "I keep picking the easiest place" | Home gives a weak reason, for about a week | Agree |
| More at home | Wants study that takes days | Books done by day 4, then 3 to 5 idle hours a day | Agree |
| The herd | Never met one in the game | 82% of careless homes never see one | Agree, and it is worse: he isn't careless |
| Being overwhelmed | Three misses, then noise, then too many | Deaths come from 2 or more in the room | Agree on the end. **Missed the start** |
| Misses | Why he stopped | Not mentioned | **Missed** |
| Noise before a death | The cause, for him | 82 to 85% of the deaths of the two loudest bots were at 45 noise or more | **Measured and left out** |
| Sure strike | May not have noticed it | "Every price is on its button" | **Contradicts.** The switch is a picture without a name |
| Loud work at home | Quiet, unless it is nearly dark and he can afford it | "Nothing makes it a hard choice" | **Partly contradicts.** He does weigh light against noise |
| Losing gear, bare second lives, no reason for a death | Not mentioned | Findings 2 and 3 | Still stands |

## The short version

1. **Home gives a reason to choose a building for about a week.** After that, every place is much the same to it.
2. **Dying makes the next life worse, so the game shrinks for whoever plays badly.** They may never see the herd.
3. **Fights kill faster than the screen warns,** and afterwards one line says who did it, not why.

**Next phase:** not "Step 3: Outside" as sketched. Take its map, its empty places and the body. Leave out the two ways to each place and the fights in the street. Add things that home wants from far away. See [the draft](#the-next-phase-a-town-worth-crossing).

## How far to trust this

- **I designed Step 2 and drew its mockup.** I am reviewing my own work, so I may be too kind to it.
- **Numbers marked "bot"** come from the simulator in the repo, or from trial code around the same engine that is not in the repo. Bots show what the rules do. They can't tell what is fun.
- **"Guess"** marks what only playing can answer.
- The bots in the repo never cook, never do a loud job at home, and never take the knife out of the stash. So the tests say almost nothing about the loud side of home.

### Opinions of Dean I already knew

- **The first playtest (W-69),** from before this review and again in the plan and ADR 0050: too hard, hits of up to 3, food is rare, not aware of the clock, lying low didn't help, and searching first rooms only.
- **His wishes for Step 2:** a safe home, quiet and loud work, better gear is quieter, no last day.
- **During this review** (2026-12-29) he wrote that the outside map is missing, asked what happens when everything nearby is cleared and how long longer trips take, and suggested a bicycle or a motor vehicle with gas and parts. **The three findings were already in my results by then. The draft changed because of it:** distance and the bicycle come from him.
- Not read: `main`, later commits, the outcomes of W-69 and W-82, and the briefs during this review.

# What I found

## 1. What works, and what may frustrate or bore

**Works**

- **Every price is on its button** before you pay: hours, scrap, noise, energy, and health in red (`home-fence`, `fight-full`).
- **The hour is announced.** The ring turns red with "+1 dead" and "-1" (`hour`), and arrows show where and when somebody arrives.
- **The herd night is a clear problem with a clear skill.** Bot, 400 nights with nothing prepared: going to the side with the most dead held every time. Staying on one side never did.
- **Home looks like a place.** What you build and find changes the picture (`home-bench`, `home-garden`).

**May frustrate**

- **Being surrounded.** 87 to 98% of deaths in a raid came with two or more of the dead awake in the room (bot).
- **The knife stays at home.** On day 1 the pack is 0/12 and the knife is in the stash. Neither the gate nor the page with the places says so. The careless bot died by day 2 in 64% of homes without it and 49% with it.
- **The fence has a hidden step.** A strike there does the least damage of the weapon, and the dead have 2 health. So knife, bat, hammer and bare hands are all the same there. One hour at the bench doubles it: from 4 health left at dawn to unhurt (bot).

**May bore**

- **Loud work is free once a day.** Hammering makes 30 noise, nobody comes under 40, and a night takes 30 away. Past the line, two of the dead take 2 boards, and 1 scrap puts back 4. The idea of quiet and loud is good. Nothing makes it a hard choice yet.
- **The second week,** see [4](#4-is-there-enough-to-do-at-home-for-seven-days).

## 2. Is there a real reason to choose one building over another?

**A weak one, and it runs out.**

| What home needs | Does the building matter? |
| --- | --- |
| Scrap | No. Every kind holds 3 to 4.6, and the card doesn't show it |
| A meal | Hardly. The card shows it, but beans, peaches, crackers and jerky all give 3 energy |
| Medicine | Yes. A clinic holds 14 health and a diner 3. But the bed heals 5 every night for free |
| Grill, drill, hot plate | **Yes, this is the real reason.** On 3 of 4 early mornings a card shows one |
| Weapons and armor | A little. Police and hardware have the most. The card names the "Gun locker", not what is in it |

- There are only three things for home. A bot that goes for them has 2 of 3 by day 7 on average. While it does, 2 of 3 mornings over 40 days offer nothing for home.
- **Choosing for home hardly pays.** Homes still standing on day 40: 82% when picking for home and 80% when picking the safest place. A bot that fights more: 70% and 60%. With 200 homes each, neither gap is certain.
- Every place is 1 hour away. A searched one comes back after 5 days, filled again. So nothing is ever near, far, or used up.

## 3. Can a player tell why they lost, and could they have prevented it?

**Prevented: often. Tell: rarely.**

- In 75 to 94% of deaths in a raid, the bot had 5 health or more four choices earlier. In 36 to 49% it still did two choices earlier.
- In 48 to 92%, one of its last four choices was a way out to the street with a chance of 60% or better.
- `fight-full` shows it well: four of the dead, each marked "Now", and a survivor with 5 health. Each can hit for up to 3. **No place says that 12 could be coming.**
- The death screen says "A shambler got you." or "You had nothing left to go on." It doesn't say what drew them, or when it was still possible to leave. The log keeps the loudest noise, but only behind a tap in the journal.
- **The herd is better.** The number, the sides and the next arrivals are shown. What isn't shown is that this fence and this weapon can't hold.

## 4. Is there enough to do at home for seven days?

**For the first four days. Then it thins out.** Bot with one trip a day that does every useful job quietly:

| Days | Hours a day with nothing useful left |
| --- | --- |
| 1 to 3 | 0.6 |
| 4 to 7 | 3.6 |
| 8 to 14 | 5.3 of 10 |

- Both books are read by day 4. The bench, a better knife and a full fence take about 21 quiet hours, once.
- After that home is a garden, a stove and a bed. Scrap holds the rest back: a raid brings 1 to 1.5 early on, and board armor costs 3. The repo's own test notes that a random player never saves enough for it.
- A second trip a day fills the hours, so whoever likes raids may not notice. Guess: by the second week, sleeping early feels like the best move.

## 5. Does every feature reach the player, also one who dies often?

**No.** 400 homes for each bot, played until the home was lost:

| Bot | First life, days | Later lives, days | Homes that never saw a herd |
| --- | --- | --- | --- |
| Careless | 2 | 1 | **82%** |
| Fights everything | 7 | 3 | 22% |
| Greedy | 10 | 5 | 8% |
| Careful | 19 | 6 | 0% |

- **Each death takes three things at once:** the pack with the best weapon, every board, and the newest thing in the home. The stranger starts with full health and empty hands.
- **The second death often ends the home.** With no bench or grill yet, there is nothing left to lose. That was the end in 61% of the careless bot's homes. Then it starts again at day 1.
- **Each death can push the herd away.** It is never less than 4 days off for a stranger. Whoever dies every few days never meets it.
- A stranger with 1 board on each side, 1 scrap and a knife lost the first herd in every trial.
- Not reached by anybody: antibiotics lie in no building. Bites, daily supplies, traits and city hordes have numbers in `rules.json`, but no rule uses them.

## 6. Is "Step 3: Outside" the right next phase?

**The right place, but the sketch starts at the wrong end.**

- Its question is "Did you choose a way, and not only a place?" The place is not much of a choice yet, so that comes first.
- **Two ways to every place** is quiet or loud once more. The loud one would add 15 noise at home, which costs nothing today.
- **Fights in the street** (W-19, effort 5) are more of what already works best, and none of the three findings needs them.
- **The map, places that stay empty, and your body** do answer findings 1 and 2. They should come now.

### What happens when everything nearby is cleared?

**You go further on the same map. There are no other maps to load.** The price is daylight, which the game already has. A raid takes about 3 hours inside, and a day has 10.

| Where | Road, each way | A whole trip | Left for home | A whole trip by bicycle |
| --- | --- | --- | --- | --- |
| Near | 1 h | 5 h | 5 h | the same |
| Across town | 2 h | 7 h | 3 h | 5 h |
| The edge | 3 h | 9 h | 1 h | 7 h |

- On foot the edge costs the whole day. That should be worth it only for something you really want.
- **A bicycle fits very well.** It is quiet, it is built from parts at home, and it turns one good find into a bigger town.
- **A motor vehicle fits too, but later.** It would be the loud version: fast, carries a lot, and heard everywhere. Gas and parts would be things you find, so there is no new meter. It needs somewhere to go that a bicycle can't reach, and that is a second town. That is a phase of its own.

# The next phase: A town worth crossing

**Goal:** Home wants something, you know where it might be, and getting there costs daylight. When you die, what you lost is still out there.

**Exit question:** Did you go further than you had to, because there was something you wanted?

| Order | Item | Type | Effort | Value |
| --- | --- | --- | --- | --- |
| 1 | A town with near and far | build | 5 | 5 |
| 2 | What you lost is still there | build | 3 | 5 |
| 3 | Three things to build, with parts from somewhere | build | 5 | 5 |
| 4 | The bicycle | build | 2 | 4 |
| 5 | Strangers bring something | build | 3 | 4 |
| 6 | Everybody meets the herd | build | 2 | 4 |
| 7 | What killed you | build | 3 | 5 |
| 8 | Ten days in town | playtest | 1 | 5 |

All numbers below are first guesses, and easy on purpose. There is no new meter.

### 1. A town with near and far

**Why:** All places are equally far, change every morning and fill up again. So there is no town, only three cards.

**Done when**

- One map shows home and all 24 places, always in the same spots. About 6 are near, 9 across town and 9 at the edge.
- Every place shows its road in hours, and what the cards show today. A trip that can't end in daylight says so before it is chosen.
- A searched place is marked, and stays empty for 14 days. Near ones run out first.
- The edge is dark until somebody has been across town.
- A home saved by an earlier version opens with its days, stash and things.

### 2. What you lost is still there

**Why:** A death now takes the best gear for good, and later lives are much shorter than the first.

**Done when**

- The place where a survivor died is marked with their name. Their pack lies in that room, with everything in it.
- It stays until somebody takes it, also when the place would have filled up again.
- The marked place can always be chosen, however recently it was searched.
- The body never gets up.

### 3. Three things to build, with parts from somewhere

**Why:** Only three things exist for home, and they are found in the first week by luck. A wish makes a building interesting before you have been there.

**Done when**

- Three projects stand at home as outlines. Each needs scrap and parts that only certain kinds of buildings have.

| Project | Parts from | What it does |
| --- | --- | --- |
| Rain barrel | Diner or church | The garden grows 1 more each night. No pump, no noise |
| Trip wires with cans | School or police station | The first of the dead on each side of the herd is stopped for 3 turns |
| Bicycle | House and hardware store | See item 4 |

- One can be pinned. The map then marks every known place that could have a part, with "might have" or "has".
- No more than a week of ordinary trips is needed for the first one (bot).

### 4. The bicycle

**Why:** It is the reward that changes where you can go, and it makes the edge of town a plan instead of a whole day. The idea is Dean's.

**Done when**

- The road across town takes 1 hour, and the one to the edge 2. It makes no noise.
- The map shows both times as soon as it is pinned, so the player sees what it is worth.
- If its rider dies, it stays at that place and can be fetched.

### 5. Strangers bring something

**Why:** The next survivor is a new name with empty hands. That is a punishment, and it could be a new start.

**Done when**

- Everybody who moves in has a trade, with one skill or book already learned and two or three things in the pack. There are at least six trades, such as nurse, carpenter and cook.
- One line says who they are, and no two in a row are the same.
- Later lives of the careless bot and the fighting bot last longer than at `160d718`.

### 6. Everybody meets the herd

**Why:** The best new part of the game doesn't reach a player who dies often.

**Done when**

- The herd belongs to the town. A death doesn't move its day.
- The first one a home sees comes on night 4 and is small. After that it comes every 7 nights.
- For a stranger's first herd, only half come.
- At least 6 of 10 homes of the careless bot see one. Today it is about 2.

### 7. What killed you

**Why:** Most deaths could have been avoided, and nothing says how.

**Done when**

- In a fight, one line adds it up: "Up to 12 next turn. You have 5." The same goes for the herd.
- The death screen shows three short lines: what drew them, how fast it went, and the last moment with a good way out. For example: "At turn 14 the street door was 75%."
- The lines come from what happened and are never guessed. If there was no good way out, it says that.
- The gate says so when a better weapon is at home than in the pack.

### 8. Ten days in town

**Type:** playtest, `Needs Dean`, about 45 minutes in as many sittings as he likes.

1. Did you go further than you had to, because there was something you wanted?
2. When you died, did you know why?
3. Did you want to go back for what you lost?

## Numbers only, for P10

- Loud work is free once a day, and a visit costs less than 1 scrap.
- The fence uses the least damage of a weapon, which is 1 for almost all of them.
- The herd grows by 2 each time. In trials with a full fence, a machete and 12 scrap, the 5th was held with 1 health and the 6th never.
- All four foods give 3 energy.
- A raid brings 1 to 1.5 scrap, and less from day 4 on, because raids get shorter. Board armor costs 3.
- The hot plate turned up in at most 1 of 4 homes within 40 days.
- Up to 3 damage from each of the dead, times everybody in the room.

## What I left out, and why

| Left out | Why |
| --- | --- |
| Two ways to every place | Quiet or loud again, and loud costs nothing yet. After P10 |
| Fights in the street (W-19) | Effort 5, and more of what works best already |
| A motor vehicle, gas and repairs | A phase of its own, together with a second town |
| A purpose or an ending | Dean wants no last day. But nothing new comes after the third herd, so this question will return |
| Bites, traits, daily supplies, city hordes | No finding asks for them. Their unused numbers could go |
| Anything with AI | It waits for the lab |
| More building types, enemies or weapons | The raid has enough variety. Guess |

**If eight items are too many,** build 1, 2, 3, 7 and 8. The bicycle then waits, and so do the trades and the earlier herd.
