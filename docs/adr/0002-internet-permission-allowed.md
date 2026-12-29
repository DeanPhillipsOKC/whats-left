# 0002: Allow the internet permission in the prototype

Date: 2026-12-26
Status: Replaced by [0056](0056-no-ai.md)

**Context.** Rule 7 banned the internet permission. ML Kit's `genai-prompt` 1.0.0 brings it in through a Google telemetry library, `transport-backend-cct`. Dean is the only user and does not mind the app connecting.

**Decision.** Leave the permission in and drop the planned manifest check. The full game must still be playable offline. Shortcuts that are only fine for one person go in `docs/before-release.md`.

**Consequences.** The AI library runs as Google ships it. A public release has to revisit the permission.
