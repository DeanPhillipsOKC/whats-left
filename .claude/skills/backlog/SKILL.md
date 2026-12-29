---
name: backlog
description: How to plan and work the What's Left backlog. Use when asked for the next item, to work on or start W-xx, to add an item or idea, what the plan is, to record a playtest or phone result, or to close a phase.
---

# Backlog

```
python3 .claude/skills/backlog/scripts/backlog.py next    # what to do now, and its file
python3 .claude/skills/backlog/scripts/backlog.py phase   # the plan for the current phase
python3 .claude/skills/backlog/scripts/backlog.py board   # rebuild docs/backlog/README.md
python3 .claude/skills/backlog/scripts/backlog.py check   # also runs in CI
```

**Read as little as possible.** Run the script, then open only the chosen item, plus the Outcome section of its blockers. Never read all the item files.

- `docs/backlog/items/W-xx.md`: one item each. The frontmatter is the only place its status lives.
- `docs/backlog/roadmap.md`: the phases. Only one is current.
- `docs/backlog/ideas.md`: ideas nobody has committed to.
- `docs/backlog/README.md`: generated. Never edit it by hand.

## Pick

1. Take the item named in the request. If none is named, take what `next` gives.
2. If Dean names an item outside the current phase, that is his say-so. If its blocker is not Done, do the blocker first when you can, and tell him.
3. When everything left in the phase waits for Dean, `next` gives an item from the phase marked "Work ahead" that does not depend on his answer. Take it.

Order decides what comes next. Effort and value only explain it. You may reorder within a phase, split an item, or add one that the phase needs. Say why in the item.

`CLAUDE.md` lists what to decide yourself and the few things to stop for. Nothing else waits for Dean.

## Work

1. One item at a time, each on its own branch, named like `w-05-reduce`. Set the status to `Doing`.
2. Read the sections of `docs/architecture.md` that the item touches.
3. Write tests for the "Done when" checks.
4. If a screen changes, redraw its pictures in `docs/screens` in the same change, and look at them before calling it done. (From W-33 on.)
5. If the design is wrong or silent, choose the simplest option that keeps the rules in `CLAUDE.md`, record it in `docs/adr/`, and mention it in your summary.

### Proofs of concept

- Each answers one question. The pass mark is written before any code, and does not change afterwards.
- One session to build, and at most one retry. Rough is fine.
- Any code goes in `:tools:probe`. `:app` and `:core` never depend on it.
- Those that need code but no AI sit behind one "Run everything" button in the probe app, with one "Copy all results" button. What runs by itself comes first, and what needs Dean's hands comes last.
- It ends as `Needs Dean`, because only his phone can run it. If another proof is already waiting, extend its steps and use the same "For Dean" text in both, so the board shows one job.
- A measured pass mark decides by itself: a pass is a "go", and a miss after the retry is a "drop". Ask Dean for a verdict only where the pass mark is a matter of taste.
- Those that need AI use Claude Haiku 5.5, within the limits in `docs/adr/0025-haiku-for-the-proofs.md`. Read it before building one. They go in the AI lab of the probe app, which only Dean starts (`docs/adr/0049-the-ai-lab.md`). Builds, tests and GitHub use a fake model.
- Only "go" creates build items, and those are written fresh. Proof of concept code is never promoted into the game.

## Add

- New work goes to `ideas.md` as one line without an ID, unless the current phase cannot finish without it.
- If it can't, copy `templates/build.md`, `poc.md` or `playtest.md` to `items/` under the next free ID. IDs are never reused.
- Do not grow the item you are on.

## Finish

1. Run `./gradlew build`.
2. Write the Outcome: what the next item needs to know, in a few lines, with a link to the ADR.
3. Set the status to `Done`. Use `Needs Dean` only for playing the game, a test on his phone, or a matter of taste. Then add a "For Dean" section: a `**Time:**` line and numbered steps, exact enough to follow without asking. The board lists it at the top.
4. Run `board`, then `check`. Commit it all together, then merge as `CLAUDE.md` says.
5. If the item ended as `Needs Dean`, do not sit idle: go on with what `next` gives.

## Record Dean's result

- Never fill in a playtest or phone result, or guess a verdict.
- Put his words and the evidence in the Outcome, with the date, and take out the "For Dean" section. Long phone reports go in `docs/m0-results.md`, with a link.
- **Build or playtest:** set `Done` if the checks are met. Otherwise set `Todo` and note what is missing.
- **Proof of concept, go:** set `Done`. Add the build items to the phase that needs them, with titles and a line of why.
- **Proof of concept, change, or a first miss:** set `Todo` and note what to change. This is the one retry.
- **Proof of concept, drop:** set `Dropped`. `check` then names any item it was blocking. Decide what happens to those, and say why in each.

### Between playtests

1. Dean plays the newest build twice and finishes the sentence "I stopped because...". Nothing new is built on a guess about it.
2. "Too hard" or "too slow": change numbers. The same complaint after two tries: change the mechanic.
3. At most one new mechanic for each playtest, and only if it changes what he would tap.
4. "Nothing to play for": stop fixing and go to the next step of the roadmap.

**From P12 to P16 this waits.** There is no balance playtest and no tuning for one. Every new number is easy on purpose, and Dean's complaints about numbers are written down for P10. The four rules are in `docs/survival/PLAN.md`, "Adding features without balancing them".

## Close a phase

1. A phase closes only when Dean answers its exit question. Show him the question, the evidence and what is still open.
2. Write his answer and the date in `roadmap.md`. Move open items to a later phase, or drop them, and say why.
3. Set the phase to `Done` and the next one to `Current`.
4. Now plan the new phase's items in detail, and not before. Settle its exit question too, and tell Dean what you chose.
