# 0042: A lamp in the dark

Date: 2026-12-27
Status: Accepted. Replaces the look of the map in ADR 0024. Newsreader and the seeded hand stay.

**Context.** The Wash style drew the map as a diagram. Dean approved a map that is a dark building with a lamp in it (`docs/new-look`).

**Decision.**
- The app paints the building in full light (`RoomArt`), then lays the night over it, and cuts out what has been seen (dim) and what the lamp reaches (bright).
- The building is kept as one picture and painted again only when something in it changes. The graphics chip draws that picture, so it needs no bitmap of our own. A frame draws only the night, the light and the people.
- The lamp is five points close together (`Lamp.kt`). Each sends rays against the wall lines, and together they have soft edges. They are worked out again only when the survivor moves.
- `PlanView` never holds an unseen room, so the map can't give one away. Behind an open door the light shows bare floor for a little way and nothing else. No light leaves the building.
- A search leaves scraps on the floor, more after a careful one, so a searched room can be told from the map.
- The room you are in has no name on the map, because the dock names it. Names next door go on bare floor where they can, and the dead come before the name.

**Not measured.** The frame time on the phone. Dean's look in W-58 shows whether walking is smooth.
