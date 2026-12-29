# 0063: Furniture is part of the building

Date: 2026-12-29
Status: Accepted

**Context.** The app made up the furniture while drawing. For P13 people walk around it, get shoved into it and hide behind it, so the rules have to know it.

**Decision.**
- **Points.** Places inside a building are whole numbers. A square of the plan is 8 points wide, which is two steps of four points each. So a room of 2 by 3 squares has 4 by 6 steps, close to the example, and no building had to grow. The same moves end in the same place on every phone.
- **`Room.furniture`** in `:core:model`: what it is, the box that it covers, the side its back is to, and the boxes that nobody can walk through.
- **`furniture.json`** has the size of each thing in points, and whether it blocks nothing (mats), the way (a table) or the view as well (shelves). Pews are solid in rows, with an aisle and gaps to walk through. `rooms.json` says what stands in which kind of room.
- **`FurniturePlacer`** in `:core:worldgen` puts it at the walls. It leaves out whatever would cut off a door, or the front of something else, from the rest of the room. The wall and a body each take 1 point on every side.
- **Its own chances,** taken from the building's seed without drawing from it. So the plan, the loot and the dead of every seed are the same as before.
- **The app** only knows how each thing is drawn, and fits the drawing to its box.

**Consequences.** Furniture stands in other places than before, and its sizes moved by up to 3 dp. Nothing else in the pictures changed. An open raid goes on as before, because its building is made again from the seed.
