# Brief: hunger, stamina and staying alive

For the planning agent. Work this out with Dean and write a plan. Do not build anything.

Date: 2026-12-28. The numbers are from the game as it is on `main` that day.

## What Dean wants

He finds the loop "very simple" and expects it to get boring without more depth (W-51). While talking about turns, he found the gap himself: he "never understood what the cost of the turns is".

His own ideas so far:

- **Turns should cost something.** Otherwise "everybody would just lie low".
- **Hunger takes stamina, not health.** Food and drink give stamina back, and medicine gives health back, so "using medicine to combat hunger doesn't really make sense".
- **At 0 stamina you starve**, and health starts to go. That is a reason to keep it topped up.
- **Stamina needs more uses.** Someone who kills in one hit has no reason to shove.
- He likes that the big weapons use stamina.
- He wants the things you would normally find in survival games, fleshed out.
- **Not too easy, not brutal.** Levels of difficulty may come later, once there is enough depth.

These are ideas from a conversation and not decisions, so test them with him.

## How it works now

A turn-based raid on one building after another, until the survivor dies. There are no days, no home and no map of the city yet. A survivor has 10 health and 10 stamina.

**What a turn costs**

- The dead act on every turn.
- One of the dead walks in on turn 20 in a building, and then every 10 turns.
- Noise falls by 1 every two turns, which helps the player.
- Nothing else. There is no hunger inside a building.

**What uses stamina**

| Action | Stamina |
| --- | --- |
| Strike with a baseball bat or crowbar | 1 |
| Strike with a fire axe | 2 |
| Shove (80%, staggers one of the dead for 2 turns) | 2 |
| Force a door | 2 |
| Sprint past the dead (always works) | 5 |
| Knife, hammer, bare hands, guns, walking, sneaking, searching | 0 |

**What happens without enough of it**

- Shoving, forcing a door and sprinting can't be chosen.
- A heavy weapon can still be "swung", but the strike is one with bare hands: 65% for 1 to 2 damage, against 80% for 2 to 3 with a crowbar. **Dean remembers swinging big weapons at 0.** The Strike button does still work. All that shows is a changed picture and the words "too tired to swing" in small type. So this is already a rule that the player can miss, and any new one has to be easier to see.
- Nothing else. A survivor at 0 stamina with a knife is as good as a fresh one.

**What gives stamina back**

| | Stamina |
| --- | --- |
| Food in the pack | 1 to 3 each, and 1 or 2 turns |
| Drinks in the pack | 1 to 4 each, and 1 or 2 turns |
| The meal eaten on the way to the next building | 5, and 3 health |

Going on without food costs up to 3 **health**, but never the last one. That goes against what Dean wants above, so the plan should replace it.

**What gives health back:** bandage 2, first aid kit 5, painkillers 1, antiseptic 1, and the 3 from a meal. Antibiotics do nothing yet, because bites are designed but not built.

**What the bots measure,** as averages:

| | First building | Later ones |
| --- | --- | --- |
| Turns in a building | 14 to 26 | 11 to 20 |
| Stamina spent | 2 to 7 | 2 to 5 |
| Things found that give stamina | 1.4 to 2.7 | 0.6 to 1.4 |

So a drain of 1 stamina every 10 turns takes about 2 in a building, which is as much as many bots spend now. Food is already short later in a run, because one meal goes for each building.

## What to work out

For each: what the player decides differently because of it. If the answer is nothing, leave it out. The options are there to start from, and better ones are welcome.

### 1. The cost of time
- Does stamina drain the same on every turn, or more for hard work and less for lying low?
- Does it carry over from one building to the next?
- How does the player see it coming? A counter for the dead is on the screen already.

### 2. What low stamina does
- Nothing until 0, or steps on the way: tired, exhausted, starving?
- What gets worse: the chance to hit, damage, noise, how many turns things take, or how much can be carried?
- **Watch the spiral.** A penalty that makes the next fight worse can end a run several rooms before the survivor dies. What is the way out of it?
- At 0: how fast does health go, can it kill, and can everything still be done?

### 3. Reasons to spend it
- Something every build wants, also the one that kills in a single hit with a knife or a gun.
- For example a stronger swing, a dodge that cancels a hit, a dash through two rooms, holding a door shut, or kicking one of the dead into another.
- What can a shove do that a kill can't? For example push one out through the door and shut it, make room to get by, or do it without noise.
- Heavy weapons, shoving and sprinting should stay worth their price.

### 4. Hunger, thirst and rest
- One need or two? Food and water are different items already, but both only give stamina.
- Is stamina one bar that both work and hunger empty, or does hunger lower how full it can get? The second is what the old design does at dawn.
- Can the survivor get their breath back by resting, and what does that cost? "Lie low" already spends 3 turns to bring the noise down.
- Sleep and tiredness: now, or only with days and a home?

### 5. What else survival games have
Go through these and say for each: now, with days and a home base, or never.

| System | What is there already |
| --- | --- |
| Wounds that need their own treatment, such as bleeding or a sprain | Health is one number |
| Bites and infection | Designed: six steps, one each dawn. Not built. Antibiotics wait for it |
| Weapons that wear out, and repair | Planned for the home |
| Weight | 12 pack slots, and heavy things take 2 |
| Food that spoils, or is risky to eat | None |
| Cooking | None. A diner has a kitchen |
| Weather, cold, light and dark | Flashlight and headlamp only |
| Fear, morale or loneliness | None |

### 6. How it grows
The design has days, a home, and 1 food and 1 water each dawn (`docs/architecture.md`, "The survivor"). Say whether the new rules grow into that or replace it. Do not design the city and the home here, but do not block them.

## Limits

- Every rule has to fit a phone screen that is almost full: about 25 words for each screen, two big buttons that never move, and a tap that only chooses until a button is pressed. See `docs/screens/` and `docs/new-look/PLAN.md`.
- Prefer few rules that touch each other to many separate ones. No bar for each need.
- The player sees the price before paying it. Buttons show turns, noise and stamina.
- It has to stay possible to put the phone down at any tap. No clock runs in real time.
- Game numbers live in content JSON. The bots tune them, so the plan gives goals and starting values, and not exact ones.
- It has to be fun without AI.
- The rules in `CLAUDE.md` hold.

## What to bring back

A plan in `docs/survival/PLAN.md`, in the shape of `docs/new-look/PLAN.md`:

1. What Dean decided, in his words where it matters, and what was left out and why.
2. The rules, with starting values, and one example of a raid that shows them at work.
3. What the player sees when stamina is low, and before it gets there.
4. The items to build in order, the smallest that can be played first. Each has checks that can be answered yes or no.
5. Goals for the bots to measure. For example: lying low as often as possible is not the best way to play, and stamina runs out in some raids but not in most.
6. What Dean plays to judge it, and the question he answers.
7. **The order of work.** The current phase is AI (P3), starting with W-64, and nothing of it is built. Does this go first? Does he agree to a limit of $5 in total for AI calls made by the game with his own key?

## Questions for Dean to start with

1. When you run out of stamina, should it feel like a warning, a handicap or an emergency?
2. Should a careful player ever starve, or only one who takes too long?
3. Food and water: one need or two?
4. What do you wish you could have done in a fight and couldn't?
5. Which survival game has the hunger you like best, and which one is only a chore?
6. Is this a small change to play next week, or part of the step to days and a home base?
