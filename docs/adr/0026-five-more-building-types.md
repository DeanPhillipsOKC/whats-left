# 0026: Five more types of building

Date: 2026-12-27
Status: Accepted

**Context.** W-34 adds five types, so that runs of three are not always the same three. The content format from 0015 covers most of it.

**Decision: the types.**

| Building | Shape |
| --- | --- |
| Diner | The dining room fills the front. The kitchen opens off it, and the storeroom is behind the kitchen. |
| Clinic | A waiting room, then a hallway. Exam rooms, the ward and the storeroom are only reached from the hallway. |
| School | A hallway from the front door, with every classroom and the gym opening off it. |
| Police station | The front desk fills the front. The cells and the evidence room are behind the squad room. |
| Church | The nave fills the front and is the largest room. The vestry and chapel open off it. |

- They bring 14 new types of room, 20 stories and one new key, for the evidence room.
- `layout` has a new optional number, `mostAcross`: the longest the shorter wall can be. Without it, hallways came out as wide as rooms.
- The room every other one opens off should not have a key. The police station first had an office there. It was usually locked, so its key lay at the front desk, and the evidence room could hardly ever be locked, because a door between two locked rooms would need two keys.
- Tight layouts are slow, because the generator cuts up the footprint until the rooms fit. The first school and police station took ten times as long as a house, and the tests never seemed to end. When adding a type, time a thousand of them first.

**Decision: the floor plan on the screen.** 200 runs instead of 60 are checked for overlaps, which also found some in the older types. A door's letter now goes to the nearest free spot when its own wall is full, and people stand closer to letters. Five circles or more in a room of 2 by 2 squares may still overlap, and the test leaves those out.

**Results,** 10,000 runs by each bot. The limits were written in W-34 before the types were made, and `SimulatorTest` now checks them.

| Building | Died: careful, greedy, reckless | Loot found: careful, greedy, reckless |
| --- | --- | --- |
| House | 1.3%, 12.7%, 41.0% | 3.5, 4.6, 2.7 |
| Pharmacy | 1.3%, 13.1%, 51.3% | 3.9, 5.2, 3.3 |
| Hardware store | 1.1%, 12.0%, 52.1% | 4.2, 5.8, 3.7 |
| Diner | 0.7%, 11.4%, 37.1% | 4.4, 5.9, 3.6 |
| Clinic | 2.1%, 14.6%, 51.6% | 3.2, 4.1, 2.4 |
| School | 1.4%, 12.3%, 45.5% | 3.2, 4.0, 2.8 |
| Police station | 1.2%, 12.7%, 50.8% | 3.2, 4.1, 2.5 |
| Church | 0.7%, 11.7%, 38.7% | 4.0, 5.2, 3.2 |

Whole runs barely move: careful bots died in 2.7% (3.1% before), greedy in 19.7% (19.2%) and reckless in 52.5% (54.3%).

**Changes to `:core:model`.** None.

**Consequences.** The same seed gives a different run than before. The diner is the kindest and richest, and the clinic the hardest and poorest, both within the limits.
