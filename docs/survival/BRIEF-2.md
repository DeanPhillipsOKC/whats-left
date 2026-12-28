# Brief: too hard, or something missing

For the planning agent. Work this out with Dean and write a plan. Do not build anything.

Date: 2026-12-28. The numbers are from the game as it is on `main` that day. It follows `PLAN.md`, whose step 1, "Turns cost something", is built. This is what came out of its playtest (W-69).

## The question

Is the game too hard because of its numbers, or because features are missing that would make it easier? Dean suspects the second: "We might just be missing features that will make it easier". Tuning was stopped at Dean's request until there is an answer.

## What Dean said

After two runs:

- "I feel like the game is too hard."
- "If you're not lucky enough to find armor you take up to three damage from each shambler hit"
- "when you try to lie low they keep coming in from the street"
- "I can push them but food is fairly rare to get the stamina back up"
- About leaving a room because of the clock: "I wasn't aware of the clock so no."
- "I was forced to kind of cheese the system by searching the first room and running to the street rinse and repeat hoping to get some food or armor or healing items. Didn't work because eventually pushing past failed and I was killed"

**So the question of step 1, "Did you feel the price of staying?", is answered with no.** Dean felt the effects, and not the rule behind them.

Not known: whether Dean ever paid with health on purpose, how far each run got, and whether "pushing past" was a shove or slipping past.

## What the rules do behind each complaint

| Complaint | The rule now |
| --- | --- |
| Hits hurt too much | A shambler or a sleeper hits 75% of the time for 1 to 3. The survivor has 10 health. Armor takes off 1 or 2, and only luck or two of the prizes give it |
| They keep coming in | One of the dead comes in on turn 20 and then every 10 turns, however quiet it is. It uses **the way in nearest to the player's room**. Boards only go on doors between rooms, and whoever comes in from the street breaks through anything |
| Lying low doesn't help | It takes 3 turns and lowers only the noise. It does nothing about the dead that come by the clock |
| Food is rare | A shove costs 2 of 10 energy, the clock 1 every 10 turns, and the road 1. Food gives 4 to 6, drinks 3 to 7. Most rooms have 0 to 2 finds |
| The clock went unnoticed | It is a small bolt with a number, beside "More dead in 15". `PLAN.md` says that a new rule a player can miss is not finished |

**The loop:** waiting brings more of the dead, pushing them away costs energy, and without energy the price comes out of health.

## Why searching only the first room fails

It is a sensible answer to a game in which going deeper looks like a bad deal. Nothing tells the player that it can't work:

- Every building has one guaranteed meal, but it is **never in the first room**, unless every other room is locked off. So this way of playing never finds it.
- The prize is never in the first room either.
- A building only scores after two searched rooms, or with its prize.
- Each move to the next building costs 1 energy, and there is one more of the dead for every two buildings.
- Slipping past works 75% of the time, and 15 points less for each extra one of the dead. A shove works 80% of the time. Repeated often enough, one fails. Only a sprint always works, for 5 energy.

## What the bots say

They disagree with Dean: they score higher than the goals in `PLAN.md`. They know every rule and never miss a number, so trust the player over them.

Trying the obvious numbers one at a time barely moves them. 300 runs each, so differences of a few tenths are noise. Nothing of this is in the game.

| Average score | Now | Hits 1 to 2 | From the street every 20 turns | Food and drink twice as likely |
| --- | --- | --- | --- | --- |
| Fights whatever it meets | 5.5 | 5.9 | 5.9 | 5.6 |
| Greedy | 5.6 | 6.1 | 5.8 | 6.2 |
| Careful | 6.6 | 6.8 | 6.7 | 7.3 |
| Goes for the prize | 6.6 | 7.2 | 6.9 | 7.1 |

That fits Dean's suspicion, but does not prove it. A person may feel such a change more than a bot does. No bot plays the way Dean did, searching one room and leaving.

## What to work out

The options are there to start from, and better ones are welcome.

### 1. Numbers, features, or both
- `PLAN.md` says that "too hard" means changing numbers first, and the mechanic only after two tries. Does that still hold here?
- If numbers come first: which one, and what should Dean notice?

### 2. A way back for somebody who is short of everything
Now it is luck. For example:
- a safe place to rest, or a way to keep the street out for a while
- a building that is known to have food, shown before going in
- a stash and a bed, which is step 2, "A home worth raiding for"
- armor or healing that can be made or counted on

### 3. Lying low
- What should it promise the player? Dean expected to be left alone.
- It can't become free, or "everybody would just lie low", as Dean said.

### 4. The clock
- Make it impossible to miss, make it simpler, or drop it?
- Two things run on the same screen: when more of the dead come, and when a turn costs energy. Can they be one?

### 5. A reason to go deeper
- How does the player learn that food and the prize are further in?
- Should hopping between first rooms be a real way to play, or clearly not worth it?

### 6. One bad roll
- A single failed push ended a run. Should there be a last way out, or a clearer warning before it?

## Limits

- The limits in `BRIEF.md` still hold: a phone screen that is almost full, two big buttons that never move, every price shown before it is paid, numbers in content JSON, and fun without AI.
- What Dean decided in `PLAN.md` stands unless Dean changes it. That includes "Not too easy, not brutal", and levels of difficulty only at the end.
- At most one new mechanic for each playtest.

## What to bring back

1. The answer to the question at the top, and why.
2. The change to `PLAN.md`: is step 1 repaired first, or does step 2 start now and solve it?
3. The rules with starting values, and one example of a raid by a player without armor and with little food.
4. The items to build in order, the smallest that can be played first, with checks that can be answered yes or no.
5. Goals for the bots, with one new bot that searches the first room and leaves.
6. What Dean plays to judge it, and the question to answer.

## Questions for Dean to start with

1. When you lie low, what did you expect to happen?
2. Which would have saved your run: softer hits, more food, or somewhere safe to stop?
3. What made you leave after the first room: low health, low energy, or not knowing what was further in?
4. Would you rather have a home to go back to next, or a fairer version of what is there now?
5. When you died, did it feel like your mistake or like bad luck?
