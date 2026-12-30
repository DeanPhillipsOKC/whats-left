# 0074: Who made the noise

Date: 2026-12-30
Status: Accepted

**Context.** There is one noise in the building, but it looked like one for each person: the bar stood still while somebody acted, and jumped at the end of the turn ([W-113](../backlog/items/W-113.md)). And nobody could tell what had drawn the dead.

**Decision.**

- **`RaidEvent.NoiseMade`** says who made how much noise with what, at the moment they do it. The building still hears it at the end of the turn, as before. So the rules and the odds are the same.
- **`Crowd.lastNoise`** has what somebody did last in this turn, as a `Noise`: a `Sound` and who made it. It is empty again when the turn is over.
- **`NoiseThresholdCrossed.by`** names what was heard: the last thing that somebody did, unless a lure, an alarm or a scream was louder than everything they did together.

**Consequences.** The screen can move the bar and draw a ring for each noise, and the news can name it. Older saves open, and have no last noise until somebody makes one.
