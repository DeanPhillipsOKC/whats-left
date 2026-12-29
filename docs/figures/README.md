# Characters on the map

An example for the builder. **For P13.** How to work from it is in [version-1.md](../version-1.md#working-from-the-examples).

- `index.html`: the diner with these characters, and a page that shows one of them from every side.
- `figures.js`: the source of the drawing. It uses `../faces/faces.js`.

A character is a small body with the head of the portrait. It is drawn from the same numbers, so there is nothing extra to save.

## Eight directions from five drawings

| Drawn | Mirrored |
| --- | --- |
| Toward you | |
| Half toward you, right | Half toward you, left |
| Right | Left |
| Half away, right | Half away, left |
| Away | |

- **No image files.** Eyes, brows, nose and mouth sit on a round head, and one angle moves them. Only the hair from the side and from behind has shapes of its own. The body has three shapes: straight, half turned and from the side. Half turned, the near shoulder is in front, the far arm is behind, and the feet point where they go.
- **A new hairstyle needs a look at three more views.** Most are fine with the shared side and back shapes. That is the whole price of the directions. A new coat or face part costs nothing extra.
- **The rules of the game don't know about directions.** `:app` picks the drawing from the way somebody walks, or from whom they are fighting.
- Mirroring moves a scar or an earring to the other side when somebody turns around. Accepted, because nobody sees it at this size.

## Rules

- The dead are drawn from the same parts, so no two look alike.
- Whoever stands lower on the screen is drawn on top.
- The number of a zombie sits at its feet, on the side where it hides no face.
- Each pose is drawn once when it is first needed and kept as a picture, with a limit on how many are kept.
