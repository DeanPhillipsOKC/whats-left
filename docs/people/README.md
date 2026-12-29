# A day with your people

An example for the builder. **For P15 and P16.** How to work from it is in [version-1.md](../version-1.md#working-from-the-examples).

- `index.html`: eight days of autumn and eighteen of winter, to play in a browser.
- `logic.js`: the rules, apart from the screen.
- `sim.js`: `node docs/people/sim.js` plays 600 winters in each of several ways.

## The question it answers

Is it fun to run a home full of people, or is it a chore? Only Dean can say.

## What keeps it from being a chore

1. **Everybody keeps doing what they did yesterday.** The player only changes what should change.
2. **Two rows and one date.** Each row has 18 squares, one for each day of winter, and fills up with food or wood. The row never changes its scale. A first version did, and Dean could not see his food running out.
3. **One decision each evening,** and it is about a person, not about a number.
4. **A face shows how somebody is.** No bar for it.
5. **You are one of them.** Whoever you work beside, you get to know.
6. **Two kinds of work.** Some keeps you alive (garden, wood, going out). Some moves you forward (learning, the truck) and has to be paid for with the first kind. Dean asked for this.

## The rules in short

- Work tires. Cooking, a day off and kind words help. Somebody who is worn out gets half as much done.
- Two who often work together become friends and get more done. Two can't stand each other until you do something about it.
- When food or wood runs out, there is one hard choice for each. After that, people get ill, and may die.
- In spring, everybody remembers one thing you did.

## What the simulator says

| How it is played | Winters in which nobody dies |
| --- | --- |
| With an eye on the two rows | about 99% |
| The same, and repairing the truck too | about 88% |
| Never changing anybody's work | about 60% |
| At random | about 5% |

**What Dean said (2026-12-29):** by itself it is not very fun yet, but he thinks it will be with the rest around it. Going out gives food at the tap of a button here. In the game he goes out himself and plays it.

**A weakness:** the kind answer is nearly always the best one. In the game, kindness has to cost something more often.

All numbers are first guesses for a small example. In the game a year, a day and a meal have other lengths.
