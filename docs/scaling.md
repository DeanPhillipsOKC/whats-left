# Can this code carry the big game?

Looked at on 2026-12-29, at `80788c2`. For the planning of the next phase. Nothing here is an item yet.

**The foundation, yes. Its shape, not yet.** No rewrite. A few changes come before people move in, because they get more expensive with every feature.

## What stays

- The core knows nothing about Android, and one function changes the game. So everything can be tested and replayed.
- Every number is in content files with a check. That fits hundreds of talks, people and skills.
- Chance comes from seeds, so bugs and bots can be repeated.
- The save has a version, and a test opens a home from every earlier one.
- The engine has more lines of tests than of code (2,584 and 2,257).

## What has to change first

| Today | Why it breaks | Change |
| --- | --- | --- |
| `GameState` has one `survivor` | A town has many people, and you may go on as another | People by id, and "you" is one of them. Health, skills, pack and memory belong to a person |
| 42 actions in one list, sorted out in 13 places | Each new thing to do touches most of them | Each part of the game brings its own actions, prices, rules and events |
| Home is seven fixed spots, and the garden is one number | A town has buildings that are added and get better | Buildings and jobs are content: hours, material, noise, a skill, and what comes of it |
| Only you use time. A night changes the garden, the noise and the day | Others work, eat, get sick and talk while you are out | One step for the end of each day, in which everybody and everything has a turn |
| The home is written field by field, by hand | Every new thing is four places to remember | Each part saves itself, in a module of its own, with the same versions and tests |
| Conditions are written in code | Talks, skills, jobs and events all ask "if" | One small language for conditions and results, as in `docs/talk/mara.json` |

## To measure, not to assume

- `legalActions` is worked out several times for each tap, and the places of a day are built again when the home changes. It is fast enough today. With 24 places and 20 people it needs a test with a time limit.
- How big a save gets after 200 days.
