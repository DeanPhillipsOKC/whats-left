# 0080: Who you are belongs to the survivor

Date: 2026-12-31
Status: Accepted

**Context.** A new home starts with somebody that the player makes: a face, a name and what they were before ([W-88](../backlog/items/W-88.md)). A stranger who moves in is somebody too.

**Decision.**

- **`Survivor` gets two fields.** `features` is the face, hair and coat, and `background` is what they were. Both can be null. Without features the face comes from the name, as before. Without a background nobody has said it yet.
- **`Features` moved to the model.** It is only numbers, one for each part of [the example](../faces/README.md). The lists that they point into, and everything that is drawn, stay in the app. A number that the app can't draw gives the face from the name, so no save is ever lost by it.
- **The four backgrounds are in `backgrounds.json`:** what they start with, what is in hand, one technique, one advantage as a plain number, and three lines to say. The loader checks that each is good at something and that no advantage is larger than what it changes.
- **`Settle` is an action,** offered at home for as long as there is no background. It costs nothing. A new home, a home from before this and a stranger all go through the same function, and the journal can play it again.
- **`Engine.use` says what an item gives you.** Nothing on the screen reads the number of the item itself any more, because it isn't the same for everybody.
- **The home before is given up at the very end,** when the last button is pressed. Until then every way back leads to it.

**Consequences.** Saved homes are version 7. Another background is one entry in the content. When skills get levels (W-85) an advantage can become one, and only `Before.kt` in the engine changes.
