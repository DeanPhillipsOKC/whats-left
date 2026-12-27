# 0021: A backlog in phases, one file per item

Date: 2026-12-27
Status: Accepted

**Context.** `docs/backlog.md` held every item in full, so each session read all of it, and it kept growing. It was a flat list that did not say what to work on when. The AI ideas were written as commitments, though nobody knew whether they work.

**Decision: the layout.**
- `docs/backlog/items/` has one file per item, finished ones included. Its frontmatter is the only place an item's status lives.
- `docs/backlog/roadmap.md` has the phases and is the only plan. `ideas.md` holds what nobody has committed to. `README.md` is a generated board.
- `.claude/skills/backlog` says how to work it. Its script finds the next item, so a session opens that item and not the rest. CI runs the script's `check`.

**Decision: phases.** One phase is current. It closes only when Dean answers its exit question, and only then is the next one planned in detail. The old milestones are mapped to phases in `docs/architecture.md`, because older records and some code comments mention them.

**Decision: proofs of concept.** An AI idea first answers one question in `:tools:probe`, with the pass mark written before any code. Dean tries it on his phone and says go, change or drop. Only a "go" creates build items, and those are written fresh.

**Changes made while moving,** approved by Dean on 2026-12-27. Everything else moved word for word.
- W-13 and W-21 became proofs of concept with new titles and checks. Their old checks are in their notes. W-21's effort went from 4 to 2, for the smaller job.
- W-28 waits for W-29, and helps answer the exit question of P2 instead of deciding on milestone 2.
- W-29 waits for W-33, which is new and lets agents see the screens. It may use Robolectric, in tests only.
- W-30, W-31 and W-32 are new proofs of concept. W-30 and W-31 wait for W-13, because they need many short replies.
- The rest of milestone 4 comes after milestone 3, because the Director needs the city's memory. The real-time decision comes after that.
- The old introduction was dropped. The roadmap replaces it.

**Consequences.** Finished items link to their decision record, and have no "why" where the old backlog gave none. A dropped item keeps blocking what waited for it, so `check` fails until someone decides what happens to those.
