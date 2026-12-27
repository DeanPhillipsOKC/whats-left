# 0025: Claude Haiku for the proofs of concept

Date: 2026-12-27
Status: Accepted. The way the proofs are run is replaced by 0029. Replaces Gemini Nano in the proofs of concept of 0021 and 0022.

**Context.** The proofs of concept in P2 were planned for Gemini Nano, which stops after about a dozen long replies in a row. Several were shaped around that limit and not around the question they ask.

**Decision, by Dean.**
- The proofs use Claude Haiku 5.5 (`claude-haiku-5-5`), with thinking off, structured outputs, and conversation replies streamed.
- He approves sending the test prompts and what he types to Anthropic's API, up to $5 in total. The probe app shows the total spent and stops at $5.
- Added by Dean later the same day: the $5 is a limit for everything together, not for each run. Each test that uses AI needs his approval before it is built, and tests only what is critical.
- The probe app calls the API directly from his phone. He types the key into a settings field, and it is stored encrypted on the phone. It is never in the repo, a build, a log or "Copy all results", because the repo and its builds are public.
- Waits that were only there for Nano's limit are dropped. Nano tests that work now stay as an optional comparison, and no new ones are built.
- All AI sits behind one interface. The game still plays fully with AI off or offline, and gets no AI, key field or backend yet.
- `docs/before-release.md` lists what a public release would need.

**Decision, to fit that.**
- Thinking is on by default for this model, so every request turns it off.
- The $5 is for all proofs together and is kept between runs of the app. The cost comes from the tokens each reply reports. Before a request is sent, the most it could cost is added, and it is not sent if that passes $5. A reply that breaks off counts as the most it could cost.
- On 2026-12-27 the price was $0.10 for a million tokens in and $0.50 for a million out. It is kept in one place in the probe. Check it again when W-13 is built.
- Uninstalling the probe forgets the total, so updates are installed over it.
- Agents have no key. They test against a fake model, and only Dean's phone calls the real one.
- Rule 4 still holds. A word picked from a list the game supplies is the same as a slot letter, and code turns it into a number.

**Consequences.** The proofs need a connection. They say what Haiku can do, not what Nano can. If one gets a "go", the choice for the game is still open: Haiku needs a backend before anyone else can play, and the player needs a template whenever there is no connection.
