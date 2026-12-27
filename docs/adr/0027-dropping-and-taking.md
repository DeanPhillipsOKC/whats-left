# 0027: Dropping and taking

Date: 2026-12-27
Status: Accepted

**Context.** W-12 asks for a way to choose what to carry once the pack is full. What did not fit stayed in the room's hidden loot, and nothing could be dropped.

**Decision.**
- A room has a `floor`: what lies in plain sight, because it did not fit or was dropped. `loot` holds only what is still hidden. A second search no longer finds again what was already seen.
- One item moves at a time. Dropping takes no time and picking up takes 1 turn, so a swap costs 1 turn. Both are silent. Loading refuses a free pickup, so moving things back and forth always costs something.
- Neither is possible with one of the dead in the way, like using an item.
- Dropping the last of what is in hand or worn takes it out of hand or off. Picking up a weapon with empty hands takes it in hand, as finding one does.
- The open pack shows the floor of this room above what is carried, and stays open while things are moved. It closes when a fight starts. The room's line says how much lies on the floor.
- "You found" at the end of a run counts everything searches turned up, once, whether or not it fit at first.

**Changes to `:core:model`.** `Room` has `floor`. New actions are `DropItem` and `TakeItem`, and new events are `ItemDropped` and `ItemTaken`.

**Consequences.** Whole runs of the simulator do not move, because its bots never drop anything and leave once the pack is full. Nothing marks a room on the map where something was left, so the player has to remember it.
