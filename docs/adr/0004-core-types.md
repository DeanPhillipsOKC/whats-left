# 0004: Core types and random streams

Date: 2026-12-26
Status: Accepted

**Context.** W-03 creates the first types in `:core:model`. The design names the tables and streams, but not how random positions are saved or how far the first types should go.

**Decision.**
- State, actions, events and ids are immutable. Saved names are written out with `@SerialName`, so renaming a Kotlin class does not break a save.
- A snapshot holds the state and the position of all four random streams. Replaying later actions needs the same rolls as well as the same state.
- The streams are the one thing that changes in place. `reduce` receives them and moves them as it draws.
- The generator is SplitMix64, written in `:core:model`. Kotlin does not promise that its own generator stays the same between versions.
- The types cover one raid. Limits such as maximum health and the noise cap stay in content JSON.

**Consequences.** Later items extend these types, each with its own record: W-05 for arrivals caused by noise, W-06 for the shape of the floor plan, W-07 for an enemy's next move. Bites, traits, days and the city wait for milestone 2. The order in which streams get their start values is fixed, so a new stream must be added last.
