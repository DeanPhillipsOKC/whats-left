# Version 1: one home, six people, one winter

Agreed with Dean on 2026-12-29. **This is the plan.** It wins over every older one. What he wants for the whole game is in [vision.md](vision.md), and what is being built is in [the roadmap](backlog/roadmap.md).

You start alone and scared in late summer. If you and your people see the first morning of spring, you have won. You can keep playing after that.

It is the smallest game that has everything Dean called fun: the fight, the people and the winter. Everything else makes that game bigger, not possible.

## In version 1

Size is a rough guess: 1 is small, 3 is big. It is not a number of days.

| What | Size | Phase | Example |
| --- | --- | --- | --- |
| Walk and fight, with up to three people | 3 | P13 | [fight-walk](fight-walk/README.md), [figures](figures/README.md) |
| Your face and your background, 4 to choose from | 1 | P14 | [faces](faces/README.md) |
| A town with near and far, and a bicycle | 2 | P14 | |
| Skills that give new moves and new work, from books and from doing | 2 | P14 | |
| A fall isn't the end, and you can go on as somebody else | 1 | P14 | |
| Six people whom you meet by chance, with jobs at home | 3 | P15, P16 | [people](people/README.md) |
| Talks, trust, and one of the six is lying to you | 2 | P15 | [talk](talk/README.md) |
| Winter | 2 | P16 | [people](people/README.md) |
| Getting sick and hurt | 1 | P16 | |
| Falling in love with one of them | 1 | P16 | |
| The journal for support | 1 | P12 | [fight-places](fight-places/README.md#the-journal-for-support) |

19 in all, and there is room for 20. What is built stays: raids, eight kinds of buildings, the stash, the bench, the garden, the stove and the fence. The herd goes.

## Later, one update at a time

Children (2), the truck and a second town (3), the radio and its mystery (2), a dog (1), bandits at the fence (2), hard choices about theft and punishment (1), the book of the town (1), new buildings at home (2), more people, up to 24 (3), a much bigger skill tree (2).

## Not this game

AI while people play. The herd on a timer. Real time. Nameless workers. Hints that say what to do. Playing online.

## How you meet people

Dean: "You should start by yourself and meet NPCs through random encounters at home, the outside map, or while raiding."

1. **You start alone.** Nobody else is at home, and nobody is promised.
2. **There are three places to meet somebody.** At home: a knock at the gate, somebody in the garden at night. On the way: smoke, a light, somebody sitting beside the road. In a building: locked in, hurt, hiding, or taking the same things as you.
3. **Each of the six can be met in at least two of these places,** in a way that fits who they are. Each game draws who, when and where from its seed, so no two games start alike.
4. **Chance, but never cruel.** With every day without a meeting, the next one gets more likely. The first comes by day 5 at the latest. There are never two within three days.
5. **A meeting is a short talk with a choice:** help, trade, send away, or take along. Somebody who was sent away may turn up again, better or worse off. Not everybody is met in every game.
6. **Whoever you find in a building can come along at once.** You control both until you are out. At home you decide whether they stay, and so do they.
7. **You can get through the winter alone.** It is harder, and quieter.

All numbers are first guesses, easy on purpose, and live in the content.

## A day

- In the morning everybody has a job, and keeps the one from yesterday unless you change it.
- **You control whoever goes out,** on the map and in the building, up to three. One outing a day is played. Anybody else who goes out comes back with a short report. The outing can go without you.
- Work that keeps you alive (food, wood) pays for work that moves you on (learning, building).
- In the evening there is at most one small decision, and it is about a person.
- You always see how many days of winter the food and the wood will last.
- First guess for the length: 25 days until the snow, and 12 days of winter.

## The fight

**Where it is headed (Dean, 2026-12-30):** "Something with some complexity and tactics that's also fun and fast-paced." He loves the mechanics of Baldur's Gate 3, but its fights were so slow that he zoned out. So: **a lot to choose from, and little to wait for.**

- Depth comes from the choices: moves, places, doors, furniture, somebody beside you. Never from more to read.
- The dead all move at once. Their whole turn is over in about 1.5 seconds.
- A fight with one to three of them takes about a minute. One that takes longer has a reason, such as a swarm.
- When something new makes a fight slower, it has to make it clearly more fun too. If not, it stays out.

These are goals to check a playtest against, not reasons to take moves away. The minute is a first guess.

The rules are in [the example](fight-walk/README.md). Three things that the example does not show:

**Alone.** Checked with the example's rules, one person against a few of the dead, 100 fights each:

| Against | Only swings, wins | Plays well, wins | How the good player does it |
| --- | --- | --- | --- |
| 1 | 100% | 100% | guard, then hit the one on the floor |
| 2 | 58% | 100%, no hearts lost | the same |
| 3 | 22% | 100%, 2 hearts lost | the same |
| 4 | 0% | 100%, 2 hearts lost | the same, every turn |

So it can be won alone, but **guard and strike is always the answer, and that gets dull.** P13 has to give one person more than one good answer: guarding costs energy, so it can't be done every turn; doors can be shut between you and them; one that hasn't noticed you can be taken from behind; things can be thrown. A bot that only guards and strikes should do clearly worse than one that uses everything.

**More options come from what you have,** not from a longer list for everybody. Dean: "Would be nice to have more options."

- **Skills** give moves: trip, throw, two swings, a takedown from behind.
- **Each weapon** has one move of its own: a crowbar hooks a leg, an axe goes through two, a spear keeps one away.
- **Things in the pack** can be thrown: a bottle for noise, a brick.
- **Each kind of building** has one thing to use in its rooms. Eight of those rules exist already.

Nobody has more than six buttons at a time.

**Nobody is hurt in a turn that they didn't choose.** Anything that takes several turns stops when one of the dead comes into view, and the player chooses again. The rules are in [W-102](backlog/items/W-102.md).

**No hints.** The buttons show odds and results. What is clever is for the player to find out.

## Working from the examples

The examples in `docs/` were made for Dean to try, and he liked them. They show how something should look and feel. Open the `index.html` in a browser, and read `logic.js` for the rules.

- **The feel counts, the code doesn't.** Write the rules again in Kotlin, with numbers in the content. Don't port line by line.
- The drawings of faces and bodies are the exception. Their shapes can be taken over as they are, since they are only paths.
- Where an example and this page disagree, this page wins.

## The rule against scope creep

A new idea goes to [ideas.md](backlog/ideas.md). It gets into version 1 only if something of the same size leaves, and Dean decides that.
