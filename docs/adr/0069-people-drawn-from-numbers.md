# 0069: People drawn from numbers

Date: 2026-12-30
Status: Accepted

**Context.** From above, everybody was a blob with a number. Dean chose characters that look like their portraits ([W-105](../backlog/items/W-105.md)).

**Decision.**

- **A package of its own, `app/people`,** that knows nothing about the raid or the home. `Features` is somebody's 13 numbers, `Figure` adds what they wear and hold, and `person(…)` draws them.
- **The shapes of `docs/figures` and `docs/faces` are taken over as they are,** as paths in code. There are no image files.
- **Eight directions from five drawings.** The three to the left are mirrored, also when that moves the knife to the other hand.
- **Every kind of the dead has its own outline:** a runner leans forward in running clothes, a sleeper drags a blanket, a screamer has both hands at the face, a riot dead has a helmet and a shield, a bloater is round, and a crawler has no legs.
- **Each pose is drawn once and kept,** without its empty edges, up to 160 of them.
- **Whoever stands lower on the screen is in front.** A tap on a head chooses the one it belongs to.
- **Faces come from names,** and those of the dead from the home, the day and their number. Nothing new is saved until P14.

**Consequences.** Children and portraits with shoulders are in the examples, but not in the code. P14 brings them.
