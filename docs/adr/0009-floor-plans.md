# 0009: Floor plans

Date: 2026-12-26
Status: Accepted. 0015 replaces how rooms, doors and the back door are placed.

**Context.** W-06 generates buildings. The design asks for rooms that can all be reached and keys that are never behind their own door. It does not say what a floor plan looks like, which buildings exist, or how locks are placed.

**Decision.**
- Changes to `:core:model`: a room has an `area` in map squares, a door or window has a `spot` in a wall, and a building has a `type` and a `frontDoor`. The map can be drawn from the saved state alone.
- A building is one rectangle on one floor, cut into rectangular rooms with no corridors. The front door is always at the bottom of the map.
- `buildings.json` holds the size, rooms and chances for each type. The first three are a house, a pharmacy and a hardware store, with 5 to 7 rooms each. Each filler room is used at most once, so a store never gets two bathrooms. Loading refuses a footprint too small for its rooms.
- Doors spread outward from the entry until every room has one, then some extra doors make loops. Only extra doors can be braced, so no room ever needs force.
- `rooms.json` names the key for an office, storeroom or stairwell. At most one room of each kind is locked, on every side. A locked room can stand in the way of others.
- Keys go in rooms that can be walked to without opening any shut door, and in the entry only if there is nowhere else.
- The plan and the keys use the city stream. Other items use the loot stream, so a loot change never moves a wall.

**Consequences.** One key is never locked away behind another, which is safe but rules out longer key hunts. The stairwell is an ordinary room until buildings have more floors. The generator places no enemies, because W-07 defines them. Something still has to put a survivor and enemies into a new building to start a raid, and W-08 needs that first. All sizes and chances are first guesses for W-11.
