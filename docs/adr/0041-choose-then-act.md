# 0041: Choose, then act

Date: 2026-12-27
Status: Accepted. Replaces the part of ADR 0024 that follows the phone's dark setting, and the part of ADR 0031 that skips tapping the map.

**Context.** Every action used to have a button of its own, as tall as its text. The buttons moved each turn, so the player had to read the whole screen each turn. Dean approved a playable mockup with a fixed dock (`docs/new-look`).

**Decision.**
- The player chooses a thing, and two big buttons say what can be done with it. The buttons keep their place and size for the whole game. An empty place stays empty.
- `OfferMaker` turns the engine's legal actions into what the buttons offer. It makes no rule of its own. A test checks in random runs that every legal action can be reached, and that nothing else can.
- A tap on the map or on a chip only chooses. Only the big buttons take a turn.
- The engine predicts the noise (`Engine.noiseAhead`), because noise also falls. The app never works it out.
- What is chosen belongs to the screen, and is not saved with the run.
- One look for day and night: a dark building over a dock of paper. The colors are in `Look.kt`.
- Text shrinks to fit its place. A test plays random runs in normal and large letters and fails if a text is cut off.
- There is no "Sneak out". The rules have one way to leave, and the plan asks for it only if they allow it.

**Later.** The dock is the place for a conversation (W-37): it can swap the chips and buttons for replies and a text box without touching the map.
