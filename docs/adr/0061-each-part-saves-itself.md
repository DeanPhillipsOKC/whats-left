# 0061: Each part saves itself

Date: 2026-12-29
Status: Accepted

**Context.** The home was written field by field in one class of the app. Each new thing was four places to remember, and a forgotten one would cost somebody their game.

**Decision.** The saved home is a few pieces, and each has a name, a version and a class of its own, in the package of its part.

| Piece | Where | What is in it |
| --- | --- | --- |
| `people` | `engine/Saving.kt`, because every part has something to do with people | Turns, who you are, and everybody with all that is theirs |
| `home` | `engine/home/HomePiece.kt` | The day, the stash, noise, garden, things, fence, who lived here |
| `town` | `engine/town/TownPiece.kt` | How close the dead have come, and what was searched |
| `record` | the app | What happened to this survivor, for the page after a death |

- **A new part** names its piece in `saved`, and nothing else has to know about it.
- **A piece that is missing** leaves everything as it is on the first day in a new home, so an older home opens in a newer game. A value that is missing inside a piece gets its default. What the content no longer knows is left out.
- **An older piece** goes through `renewed`, one version at a time. A newer one is never guessed at: then the whole home counts as unreadable.
- **Homes from versions 1 to 4** are sorted into pieces first, in `inPieces`. Nothing else knows how they looked.
- **Nothing that can't be read is deleted.** The home already was kept aside under another name. Now a raid that can't be opened is too, and the screen says both.
- **A raid left open** in the last version before P12 goes on where it was. A test plays one that was recorded with that version.

`docs/scaling.md` had a module of its own in mind. The pieces stand next to the rules they belong to instead, so that a new part is still one place.

**Consequences.** `SavingTest` fails when a field of the state is not saved: each field needs a value of its own in a full example, and the example has to come back the same. Both were tried, with a new field and with one that was left out. A file in `app/src/test/resources/homes` stands for each version there has been, five by now, and is never changed. The seed is outside the pieces, because without it there is no home.
