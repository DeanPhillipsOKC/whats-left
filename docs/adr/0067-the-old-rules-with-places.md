# 0067: The old rules, with places

Date: 2026-12-29
Status: Accepted

**Context.** The kinds of the dead, the buildings, doors, guns and lures were made for rooms. They have to work for people who stand somewhere ([W-103](../backlog/items/W-103.md), which also lists every old rule).

**Decision.**

- **`IndoorAction` has everything that isn't a fight.** What takes turns goes through the same loop as a search. What is quick takes one action.
- **Work on the building is kept in the building:** `Door.picked`, `Door.halfBoarded`, `Prize.forced`, `Feature.worked`. So anybody can go on with it.
- **At a door they walk there first.** In a fight that is only possible when an action is left for the door itself.
- **A hidden crawler is left out of everything that is offered or shown.** Nobody even bumps into it. It comes out at the nearest free place.
- **Lures lie at a place** (`Lure.at`). The dead go to the nearest loud one, but not away from somebody in the same room.
- **`withPlaces` gives everybody a place when a raid begins.** The generator still says which room, so the same seed has the same dead.
- **Which furniture can be pulled over is content** (`topples`), and so are its damage, noise and reach.

**Consequences.** The old rules for rooms are still in the game, and go with W-104.
