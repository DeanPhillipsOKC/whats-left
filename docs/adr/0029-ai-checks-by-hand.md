# 0029: AI ideas are checked by hand

Date: 2026-12-27
Status: Accepted. Replaced by 0049 for typed actions, talks and buildings. Replaces the automatic runs for W-30, W-31, W-21 and W-32 in 0022 and 0025.

**Context.** The four AI proofs left in P2 were planned as test runs in the probe app, with 157 to 177 calls together. Dean does not want them. He cannot afford tests that spend money again and again.

**Decision, by Dean.**
- No build, test or GitHub run ever calls a paid AI.
- The four proofs become manual procedures. An agent may do a one-off check when he asks for it.

**Decision, to fit that.**
- The procedures are in `docs/manual-ai-checks.md`. He pastes them into the Claude app, which uses his plan and no API money.
- Before a one-off check through the API, the agent says how many calls it makes and what it costs. It is never put in a script that something else runs. Agents still have no key, so he would have to supply one then.
- The probe's tests can look up no server but the computer they run on, and a test checks that. GitHub has no Anthropic key.
- The Haiku speed test from W-13 stays in the probe app. It spends money only when he taps it.
- The pass marks of the four proofs are smaller, to fit a few messages. No work on them had started.

**Consequences.** A check by hand shows whether an idea is any good, but not how often it goes wrong. If one gets a "go", its build item has to handle a wrong or missing reply anyway, as rule 6 says. The Claude app may use another model than Haiku, so each result names the model.
