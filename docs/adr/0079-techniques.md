# 0079: A technique is learned by using the weapon

Date: 2026-12-31
Status: Accepted

**Context.** Every weapon has one move of its own in `moves.json`, and whoever held the weapon could do it. Dean wants them to be learned, so that they are special and the menu stays small ([W-122](../backlog/items/W-122.md)).

**Decision.**

- **`Survivor` gets three fields.** `practice` counts who went down by each weapon whose technique isn't known yet. `techniques` is what they know. `untried` is what they know and never used, which costs no energy the first time.
- **What counts** is a strike or a shot that kills, with the weapon in your own hand. A shove, a throw, fire or a blow with a gun doesn't. Whoever is with you learns nothing.
- **The number is `learnsAfter`** in the rules of the fight. It is the same for every weapon.
- **`TechniqueLearned` is an event,** so the news, the journal and the card on the screen all come from it.
- **`techniques` is always written,** also when it is empty. A save or an open raid without that field comes from before this. Then everybody knows the technique of what they had in hand.
- **A technique can also go through everybody in line** (`Also.IN_LINE`). It is only used by the pistol.

**Consequences.** Books and people can teach one later by adding to `techniques`. A new person after a death starts with none, because the fields belong to the person and not to the home.
