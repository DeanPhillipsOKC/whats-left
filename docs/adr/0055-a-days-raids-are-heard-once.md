# 0055: The raids of a day are heard at home once

Date: 2026-12-28
Status: Accepted

**Context.** The plan has a check for the bots: whoever is quiet at home is never visited before a herd. It failed. Three short loud raids on one day added 15 noise each, which is 45, and from 40 the dead come at night.

**Decision.** Only the first loud raid of a day adds its 15. `Home` counts the loud raids of the day in `loudRaids`, and the save keeps that. Coming home after dark still adds 15 of its own, so a day of raids adds 30 at most, which is what falls away in a night.

**Consequences.** What brings visitors is only what is done at home. The news says that the noise of a raid followed only when it did.
