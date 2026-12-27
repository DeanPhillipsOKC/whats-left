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
2. If a named item is outside the current phase, or a blocker is not Done, say so and ask Dean first.
3. If nothing is ready, tell Dean what is waiting for him. Do not start later work instead.

Order decides what comes next. Effort and value only explain it.

## Work

1. One item per session, on one branch named like `w-05-reduce`. Set the status to `Doing`.
2. Read the sections of `docs/architecture.md` that the item touches.
3. Write tests for the "Done when" checks.
4. If the design is wrong or silent, choose the simplest option that keeps the rules in `CLAUDE.md`, record it in `docs/adr/`, and mention it in your summary.

### Proofs of concept

- Each answers one question. The pass mark is written before any code, and does not change afterwards.
- One session to build, and at most one retry. Rough is fine.
- The code goes in `:tools:probe`. `:app` and `:core` never depend on it.
- It ends as `Needs Dean`. He runs it on his phone and decides: go, change or drop.
- Only "go" creates build items, and those are written fresh. Proof of concept code is never promoted into the game.

## Add

- New work goes to `ideas.md` as one line without an ID, unless the current phase cannot finish without it.
- If it can't, copy `templates/build.md`, `poc.md` or `playtest.md` to `items/` under the next free ID. IDs are never reused.
- Do not grow the item you are on.

## Finish

1. Run `./gradlew build`.
2. Write the Outcome: what the next item needs to know, in a few lines, with a link to the ADR.
3. Set the status to `Done`. If any check needs Dean, use `Needs Dean` and tell him exactly what to do.
4. Run `board`, then `check`. Commit it all together, then merge as `CLAUDE.md` says.

## Record Dean's result

- Never fill in a playtest or phone result, or guess a verdict.
- Put his words and the evidence in the Outcome, with the date. Long phone reports go in `docs/m0-results.md`, with a link.
- **Build or playtest:** set `Done` if the checks are met. Otherwise set `Todo` and note what is missing.
- **Proof of concept, go:** set `Done`. Add the build items to P3, with titles and a line of why.
- **Proof of concept, change:** set `Todo` and note what to change. This is the one retry.
- **Proof of concept, drop:** set `Dropped`. `check` then names any item it was blocking. Ask Dean about those.

## Close a phase

1. A phase closes only when Dean answers its exit question. Show him the question, the evidence and what is still open.
2. Write his answer and the date in `roadmap.md`. Move open items to a later phase or drop them, as he decides.
3. Set the phase to `Done` and the next one to `Current`.
4. Now plan the new phase's items in detail with Dean, and not before. Settle its exit question too.
