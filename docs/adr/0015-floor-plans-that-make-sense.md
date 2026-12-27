# 0015: Floor plans that make sense

Date: 2026-12-27
Status: Accepted. Replaces parts of 0009.

**Context.** Dean played a house where the living room and the entry were on opposite sides. The generator put room types anywhere and joined neighbors at random. The design doc does not say how real buildings are laid out.

**Decision.**
- Each building type in `buildings.json` has a `layout`, with one rule for each type of room:
  - `opensOff`: the rooms it can be entered from, on the way in from the front door. Every room has a door from one of these, and no door joins two rooms unless one opens off the other.
  - `sides`: its shortest and longest wall, so a bathroom is never bigger than the shop floor.
  - `backDoor`: whether the back door can be here.
- `entryFillsFront` makes the entry as wide as the building. Stores use it, so everything else is behind the shop floor.
- The generator picks the rooms first. Then it cuts up the footprint, again and again, until they fit. Still only the city stream is used.
- The back door is at the top of the map if a room that can have it is there, and otherwise on a side.
- Loading refuses a layout with a missing or duplicate rule, a room that might have nothing to open off, or a back door with nowhere sure to go. It cannot tell whether the sizes fit together. If they never do, generating stops with an error that names the rooms, and the tests over 10,000 seeds catch it.

**The rules in short.**

| Building | Rules |
| --- | --- |
| House | The entry hall opens into the living room, and perhaps the kitchen or office. Bedrooms open off the living room, bathrooms off the living room or a bedroom, and the storeroom off the kitchen. |
| Pharmacy | The counter opens off the shop floor. The office and break room are behind the counter or storeroom. |
| Hardware store | The workshop opens off the shop floor or storeroom. The break room is behind one of those two. |

**Tuning.** Fewer pairs of rooms can share a door now, so `extraDoorPercent` went from 25 to 75 to keep ways around the dead. Buildings still have fewer loops than before: about 0.5 in a house and 0.7 to 0.8 in a store, where it was 0.9 to 1.0.

**Changes to `:core:model`.** None.

**Consequences.** The simulator barely moves:

| Bot | Died | Before |
| --- | --- | --- |
| Careful | 0.7% | 0.6% |
| Greedy | 14.4% | 15.2% |
| Reckless | 51.2% | 52.4% |

The same seed gives a different building than it did before. There are still no corridors, so a living room or shop floor does that job. The slowest of 30,000 buildings took 28 ms on the build machine.
