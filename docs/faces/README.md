# Faces

An example for the builder. **For P14.** How to work from it is in [version-1.md](../version-1.md#working-from-the-examples).

- `index.html`: a crowd, a character screen and a family, to tap through in a browser.
- `faces.js`: the source of the drawing. In the game this is Compose Canvas, like the rooms.

## How it works

1. **A face is 13 small numbers and woman or man,** one for each part: head, skin, eyes, eye color, brows, nose, mouth, hair, hair color, beard, age, details and coat. That is all a save needs.
2. **`face(numbers, mood)` draws it.** Nothing in it is random, so a person always looks the same. Every face has every mood: warm, wary and afraid.
3. **`person(seed)`** picks parts that go together. Hair turns gray with age.
   **Women look like women and men like men.** Jaw, brows, lashes, lips, neck and shoulders follow it, and so does the choice of hair and beard. One in ten has hair you would not expect. Screens also say it in words ("Woman, was a farmer").
4. **`child(a, b, seed)`** takes each part from one of the parents, and a skin between the two.
5. Hair has a part behind the face and one in front. It is drawn once and stretched to the width of the head.

## Rules

- `:core` only holds the numbers. Drawing stays in `:app`, in a package of its own that knows nothing about the rest of the game.
- A new part is one more entry in a list. Entries are never reordered, because a save holds their numbers.
- Checks: every part with every head draws without an error, and the same numbers always give the same picture.
- The talk with Mara (`docs/talk`) uses an older drawing. In the game her face comes from here.
