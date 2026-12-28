# 0049: The AI lab runs its own tests on the phone

Date: 2026-12-28
Status: Accepted. Replaces the checks by hand of 0029 for typed actions, the voice behind the door and buildings. The rest of 0029 stays.

**Context.** The Claude app was no fair test of Haiku, because thinking can't be turned off there. Dean asked for a lab that calls it the way a game would, and approved [its plan](../ai-lab/PLAN.md).

**Decision, by Dean.**
- The tests run in the probe app, only when he taps a button, with a key he types in himself. The stop at $5 of 0025 stays.
- No build, test or GitHub run ever calls a paid AI. That is unchanged.
- The pass marks are in the plan. They were fixed before the code was written.

**Decision, to fit that.**
- "Run everything" now runs the lab: 120 calls for typed actions, 60 for talks and 20 for buildings. The speed test of W-13 has its answer, so it only has its own button.
- **Typed actions.** An action that is not possible is one judgment, whatever effect the reply names with it, because the game would do the same. Difficulty and noise are a matter of opinion and do not count.
- **The voice.** The model names everything the player did in the newest line, and code keeps the list. The secret goes into the prompt of the line after the one that earned it. One call for each line keeps the first word fast.
- **A secret that slips out** is found by its words. "Nobody is bitten" has such a word too, so a marked line is read by a person. No marked line means the secret was kept. How often it was earned at the right line is reported, without a pass mark.
- **Buildings.** The model picks rooms, what they open off, a rough size and the words. Code picks every number. A building is accepted when the content check finds nothing wrong and the generator lays it out five times.
- **A copy** is a building of a kind the player was already in, by the kind the model gives or by its name.
- A failed request counts as not valid and as too slow. After five failures in a row a test stops, because the connection is gone.
- `:tools:probe` may use `:core:content`, `:core:model` and `:core:worldgen`. Nothing depends on the probe.

**Consequences.** A run is 200 calls and about 3 cents. Made-up facts still need a reader, so the results hold every talk, and everything each person knows.

## The second run, 2026-12-28
Typed actions and speed passed. The talks and the buildings missed, and get the one retry of the plan. The pass marks, talks, pasts and facts stay the same.

- **Talks.** Answers are shorter, the prompt says that every extra detail is a mistake, and shows three examples about somebody who is in none of the talks. Once the secret is given, the request asks for it until it is told. The report now says what counts as made up.
- **Buildings, rooms.** If rooms open off one that is not in the list, code adds it next to the entry, and the report says so. What is meant is clear, and code draws the plan anyway.
- **Buildings, kinds.** Code offers four kinds that the game does not have, and the model takes the one that fits best. Left to itself it chose clinics. This also makes copies less likely, so a pass says less about the model alone, and more about the two together. That is how the game would use it.

**Try anything (W-73).** The model names the kind of action, how hard and how loud it is, and writes one sentence for each outcome. Code decides everything else. The way out has odds of its own. A typed action that is not possible costs no turn. "Break it" is part of this scene too, because "Behind the door" may be dropped.
