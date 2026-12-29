# 0007: Phone probe

Date: 2026-12-26
Status: Replaced by [0056](0056-no-ai.md)

**Context.** W-02 measures Gemini Nano on the phone. The backlog does not say whether the 20 requests are per prompt size, what happens if no limit ever appears, or whether structured output is tried or only reported.

**Decision.**
- The speed test sends 20 requests at each of the three sizes, 60 in all. Sizes take turns, so a run stopped early still covers all three.
- Sizes are about 200, 600 and 1,200 tokens. The largest matches the input budget, and every request may write up to 500 tokens. The report shows the real counts.
- Every prompt is different from its first line on, so the model cannot save time by reusing an earlier one.
- The quota test uses the middle size. It stops at the first `BUSY` or `PER_APP_BATTERY_USE_QUOTA_EXCEEDED`, after three other errors in a row, or after 300 requests.
- If the app leaves the screen, the phone refuses requests. The probe waits until it is back and repeats the request.
- Structured output is reported as supported or not, but not tried. Trying it needs `genai-schema-compiler` and KSP, which are outside the stack table, so that is a question for Dean.
- The probe calls ML Kit directly instead of going through `:platform:nano`, which has no code yet.

**Consequences.** The speeds are for plain text. Structured output may be slower, and it has to be measured before milestone 4 relies on it.
