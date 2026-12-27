# 0024: The Wash style on the phone

Date: 2026-12-27
Status: Accepted

**Context.** W-29 draws the raid screen in the style Dean picked in W-10. The plan is only about 200 dp high, so the smallest rooms are about 45 dp wide. The study never had to fit a name, four of the dead, the survivor and two door letters into one of those.

**Decision.**
- `PlanLayout` decides where everything goes before anything is drawn. It is plain math, so tests check it on every plan from 60 runs: no circle covers another or a name, and no path runs through a name.
- A room that is too small or too crowded has its name in the margin beside the building, with a pointer. Names are never broken inside a word.
- Circles shrink from 8 dp to as little as 5 dp in a crowded room. Two letters in one corner slide apart along their walls.
- Every line is shaken by a generator seeded with what is drawn and where, never with the turn. Seeds must not use the `hashCode` of an enum, because that changes every time the app starts. This is decoration, so it is not one of the game's random streams.
- Furniture depends only on the type and shape of the room and on where its doors and windows are. It is laid out in `:app`, and the rules know nothing of it.
- The unseen part of the building keeps a thin outline in the dark, where the study let it disappear.
- The lamp shines on top of the gray of a searched room, so the room you are in always stands out.
- Letters are Newsreader, as in the study. Both font files are in the app, and the license is in `assets/licenses`. Circles keep the phone's own font, which is clearer that small.
- The colors are in `values` and `values-night`, so the screen follows the phone's setting. Since ADR 0041 there is one look, by day and by night.

**Consequences.** The name of a crowded room can move to the margin when the dead come in, and back when they are gone. A new type of room needs furniture, and a test says so. Pictures now come in light and dark, sixteen in all. The speed on the phone has not been measured. The plan has a layer of its own, so opening the pack does not draw it again.
