# 0022: Wait for Dean less

Date: 2026-12-27
Status: Accepted. Changes parts of 0021.

**Context.** The rules made agents stop for new libraries, for work outside the current phase and for every verdict. Dean wants to be asked only for what nobody else can do.

**Decision, by Dean.** `CLAUDE.md` lists what agents decide themselves, the few things to stop for, and what counts as `Needs Dean`. Where it differs from 0021, it wins:
- Agents choose libraries, within the limits listed there.
- When everything left in the current phase waits for Dean, work goes on in P4 with items that do not depend on his answer.
- A measured pass mark decides a proof of concept by itself. Dean is asked only about taste.
- All proofs of concept run from one button in the probe app, and their results are copied with another.

**Decision, to fit that.**
- The board starts with a "Waiting on Dean" list. It is generated from a "For Dean" section in each waiting item, and `check` fails without one. Items with the same steps show as one job.
- The phase to work ahead in is marked in `roadmap.md`, so `next` can find it.
- W-30, W-31 and W-21 no longer wait for W-13. All the proofs can be built first, and Dean runs them in one go. The price is that some of that work is wasted if W-13 shows the phone cannot keep up.
- Dean checks the tap speed of W-29 during W-28 and not before it, so the playtest can start at once.

**Consequences.** P4 work can change the game while Dean is playtesting, so he stays on one build for all of W-28. (Changed 2026-12-27: he plays the newest build, because he does not want to wait for new features.)
