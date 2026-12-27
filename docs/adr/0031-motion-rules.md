# 0031: Rules for motion and sound

Date: 2026-12-27
Status: Accepted

**Context.** Dean approved the look of a playable mockup, "What's Left motion mockup" (a private Claude artifact), and wrote a spec from it. W-38 to W-44 build it. The mockup's code is the reference for how things move and sound. The spec wins where they differ, and the rooms, odds and fights in the mockup are made up.

**Decision: rules for all of them.**
- No game rule changes. An animation only shows what the engine already decided. It never changes an outcome.
- Keep the Wash style: the same colors, Newsreader, brush strokes and lamp. Lines never wobble between taps.
- A tap while something moves finishes it at once, and does nothing else. No motion ever makes the player wait.
- With the phone's animations turned off, jump to the end. Nothing blinks or loops.
- Never reveal what the player can't know, in picture or sound.
- The last frame of any motion matches the still picture in `docs/screens`, which is redrawn in the same change.

**Skipped for now:** music, flickering light, zooming, a walking animation for legs, and tapping rooms on the map.
