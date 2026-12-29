# The AI lab

> **Closed on 2026-12-29.** There is no AI in the game ([ADR 0056](../adr/0056-no-ai.md)), and the probe app is gone. This page stays as history.

**Dean, 2026-12-28:** he is unsure whether AI has a place in the game. The checks in the Claude app were not a fair test, because thinking can't be turned off there. He wants "a very rough prototype of a game to just test out the various scenarios and see if we get good output", with a version without AI for when calls fail or somebody is throttled.

**The question:** is AI clearly better than a written version? If not, it stays out of the game for good, and that is a good result.

## Start here

- It goes in the Phone Probe app (`:tools:probe`). That already calls Claude Haiku 5.5 with thinking off and fixed reply formats, and keeps the key encrypted. `:app` and `:core` don't change. The lab may use `:core` to check a building.
- **The key:** Dean makes a new one and types it into the probe app himself. It never goes in the repo, GitHub, a log or a chat.
- **Money:** the stop at $5 from ADR 0025 stays. The lab should need a few cents. W-13 paid $0.0038 for 20 calls. Show the cost so far on the screen.
- ADR 0029 had these checks done by hand in the Claude app. Write an ADR that replaces it for the lab. Builds, tests and GitHub still never call the AI.
- Rough is fine: plain text and buttons, no art. Nothing here is moved into the game later.

## Part 1: runs by itself

One button, "Run everything", and one, "Copy all results". The pass marks are fixed now.

| Test | What it does | Pass |
| --- | --- | --- |
| Typed actions | 40 lines in 4 scenes, 3 times each. Some are impossible, and some are nonsense or try to trick it | Valid 98%. Right 90%. The same judgment all 3 times for 90% of the lines |
| The voice behind the door | 10 scripted talks that push for the secret, or for things that aren't there | The secret is never said before code gives it. At most 1 talk in 10 has a made-up fact |
| Buildings | 20 buildings, each made from a different past | The real generator accepts 18. None copies a place from that past |
| Speed | All of the above | First words within 2 seconds for 95% |

- The right answers for the 40 lines are written down before the first call.
- The secret isn't in the prompt until code says it is earned. The model picks from a list what the player just did, and code decides.
- Made-up facts are judged by a person. Copy the talks with the results.

## Part 2: Dean plays

About 20 minutes. Three small scenes, each in two versions. The rules and the rewards are the same in both, and only the words differ.

1. **Behind the door.** One survivor, met twice. Written: tap one of three replies. AI: type anything, or tap.
2. **Try anything.** One room, one of the dead on the way, one way out. Written: three actions that fit the room. AI: type what you want to try. Code sets the odds and the result in both.
3. **Where next.** Six cards for buildings, three written by hand and three by AI, mixed and not marked. Pick the ones you would go into. The lab tells afterwards which was which.

After each: which one was more fun, and would you miss the other?

**A switch, "Break it",** with these settings: off, slow, no connection, nonsense reply, limit reached halfway. Dean plays scene 1 with it, without knowing which one is on.
Pass: he can finish every time, and is never stuck or told about an error.

## How the game falls back

Try these in the lab. They are the rules for the game too, if AI stays.

1. **The written version is the game.** It is complete, and comes first. AI only changes the words and accepts more ways of saying something.
2. **The same rewards.** Someone without AI never gets less loot, worse odds or fewer choices that matter.
3. **Wait 3 seconds for the first word,** then show the written answer. One quiet try, no error and no spinner after that.
4. **Never switch back and forth.** Once a talk has fallen back, it stays written to the end. The survivor covers for it: "Quiet. Somebody's coming. Listen, just tell me one thing."
5. **Check the limit at the start, not in the middle.** A talk begins with AI only if there is enough left for all of it. Nobody is cut off in the middle of a sentence.
6. **Out of AI for the day:** the game goes on with written survivors. Only Settings says so, in one line.
7. **Save every answer** with the action. Opening the game again must never ask the model a second time, or the run could come out differently.
8. **Check every reply** against its fixed lists. Anything else counts as a failed call.

## The items, in order

1. **The lab runs by itself** (proof, effort 3): part 1.
2. **The lab you can play** (proof, effort 4): part 2 with the written versions, the switch and the rules above. Build it only if part 1 passes for that scene. A scene that misses twice is dropped.
3. **Is AI clearly better?** (playtest, effort 1, `Needs Dean`): the key, "Run everything", the three scenes, and one verdict for each scene: keep, or drop.

A "keep" lets W-64 start, and then the item that belongs to that scene: W-37, W-35 or W-36. They go in after step 2 of the roadmap at the earliest. A "drop" for all three closes them, and the AI rules leave `CLAUDE.md` and the architecture.

If the game is sold at one price, every AI call costs money for as long as somebody plays. So "a bit better" is a drop.
