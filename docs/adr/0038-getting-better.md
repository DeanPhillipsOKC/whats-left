# 0038: Getting better

Date: 2026-12-27
Status: Accepted

**Context.** Every survivor stayed as good as they started, so building 6 played like building 1 (W-50).

**Decision.** The skills are in `skills.json`.
- Every building that counted for the score is worth one lesson: one of three skills, chosen before the next building. Leaving from the front door teaches nothing, for the same reason that it scores nothing.
- The run's seed puts all skills in an order for each lesson. The first three are offered, and one that was learned as often as possible is passed over.
- Skills last for the run. They are shown with the stats in the pack, and at the end of the run.
- More health or stamina is there at once, not only as a higher limit.
- The words for what a skill does are made from its numbers, so they can't be wrong after tuning.

| Skill | Each time | Times |
| --- | --- | --- |
| Strong arms, Steady hands, Light feet | 1 more strength, aim or stealth | 2 |
| Tough | 2 more health | 3 |
| Good lungs | 3 more stamina | 2 |
| Deep pockets | 3 more pack slots | 2 |
| Light eater | A meal on the way gives 2 more health | 2 |
| Slippery | 10% more likely to slip past | 2 |
| Keen eye | A careful search takes 1 turn less | 1 |

**Tuning,** 1,000 runs. One more of the dead is now inside after every 2 buildings and not 3, because a survivor who gets better needs a harder game.

| Bot | Entered before | With skills | And with more dead |
| --- | --- | --- | --- |
| Careful | 10.3 | 12.7 | 10.7 |
| Greedy | 7.0 | 8.3 | 7.4 |
| Reckless | 1.9 | 2.3 | 2.1 |

One more after every single building was too much: careful play entered 8.0 and scored 2.1.

**Consequences.** This is the second look at the `run` numbers that 0034 asked for. Bots take the first skill offered, so a player who chooses well does better than they do.
