# 0070: A move for each weapon, throwing and ambush

Date: 2026-12-30
Status: Accepted

**Context.** Alone, guard and strike was always the best answer ([W-106](../backlog/items/W-106.md)). `Dead` and `Lure` in `:core:model` had no room for the new rules.

**Decision.**

- **Each weapon has one move of its own.** All of them are data in `moves.json`: what it hits, how far it reaches and what else it does. An item only names its move. One function, `movesOf`, says who can do what, and the skills of P14 can add theirs there.
- **A thing that can be thrown says so in `items.json`.** A brick or a can makes one fall and lies on the floor afterwards. A bottle breaks, and is a lure that works at once and for one turn. It doesn't draw whoever is on somebody already.
- **`Lure.isSudden`** marks that lure. It also draws those in the same room, and says nothing in the news.
- **`Dead.isSurprised`** marks the one that walks into an ambush. The first one that comes into view right next to somebody who was quiet and out of sight is open, as if hit from behind. It lasts until the dead have moved.
- **Still at most six buttons.** A gun could do more than fit, so what it offers depends on who is chosen. Throwing starts in the pack: "Throw", a tap on the map, "Throw" again, or "Not now".
- **A blow says what it does, also when it is loud.** The noise is red. Before, "Draws a group" took the place of the result.

**Consequences.** Both new fields have a default, so older saves open. The starting stash has a brick and a bottle, and both can be found.
