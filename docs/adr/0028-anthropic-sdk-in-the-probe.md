# 0028: Anthropic's own library in the probe

Date: 2026-12-27
Status: Replaced by [0056](0056-no-ai.md)

**Context.** W-13 builds what all the AI proofs share, as ADR 0025 describes. The probe has to call Claude Haiku from the phone, stream the reply and ask for a fixed format.

**Decision.**
- The probe uses `com.anthropic:anthropic-java` (MIT). `:app` and `:core` do not. It never tries again by itself, because a hidden second try would spoil the measurements.
- `AiModel` is the one interface. `HaikuModel` is the real one, and `PaidModel` wraps it to count the cost. A proof only ever gets the wrapped one.
- The most a request could cost is written to the total before it is sent, and corrected once the reply says what it did cost. So a killed app forgets nothing. An error answer from the service (HTTP 400 and up) counts as free. A total that cannot be read stops all spending.
- `Shape` describes a reply format once. It makes the JSON Schema for the request, and checks the reply. A format that only the prompt can ask for, such as the number of choices, is checked too.
- The API key is encrypted with a key from Android's own key store. `Report` takes the API key out of every line, whatever wrote it.
- A new proof implements `Proof` and is added to `ProbeViewModel.proofs`. Then "Run everything" includes it.
- GitHub also keeps the probe app's APK after each build.

**Consequences.** The debug APK of the probe grew from 32 to 95 MB. The library is made for servers. R8 finds no class in it that Android lacks, and the tests run it against a stand-in server, but only Dean's phone shows that it works there. The encryption also runs only on a phone.
