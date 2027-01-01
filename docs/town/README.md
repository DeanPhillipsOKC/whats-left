# Harrow Falls

An example for the builder, for [W-86](../backlog/items/W-86.md), [W-130](../backlog/items/W-130.md), [W-129](../backlog/items/W-129.md), [W-132](../backlog/items/W-132.md) and [W-87](../backlog/items/W-87.md). How to work from it is in [version-1.md](../version-1.md#working-from-the-examples).

Dean, 2027-01-01: "Brilliant idea. I love the new city. I would expect downtown to be the most challenging neighborhood though." Downtown is the hardest since then.

![Harrow Falls](city.jpg)

- `index.html`: the example. Open it in a browser. Fights are only told in it.
- `logic.js`: its rules, and all its numbers.
- `city.jpg`, `city-night.jpg`, `bend.jpg`, `copper.jpg`, `mercy.jpg`, `iron.jpg`, `orchard.jpg`: the pictures. They can go into the app as they are, or as WebP.
- `places.json`: for each picture, where every building, neighborhood, chimney and the waterfall is, and the roads between them.
- `model`: the city itself, built from code with Blender. Claude in the chat changes it and takes the pictures again. Nobody needs it to build the app.

**A raid stays as it is in the game:** room by room, with walking, searching and fighting. The three boxes, the hour for each and "Upstairs" in the example only stand in for a raid, so that the city could be tried alone. Don't build that screen. Only the city map, the roads and the nights are meant to be built like this.

## How it looks

1. **The city is one picture, and each neighborhood is another.** They are taken of the same 3D model. The game has no 3D in it.
2. **A tap on a neighborhood flies down into it.** The city grows around the spot that was tapped, and the picture of the neighborhood comes up out of it with soft edges. "Whole city" goes back. About 0.6 seconds.
3. **The whole city always fits on the screen.** No moving the map around.
4. **Small things move,** and are drawn by the app: smoke from a chimney and from ruins, mist under the waterfall, birds, shadows of clouds, a light that flickers.
5. **Night** is a second picture of the city, mixed in as it gets dark. In a neighborhood it is a dark blue layer, with a warm light where somebody is. On the first night there are two lights in the whole city: yours, and one under the cliff.
6. Your own person stands at the place where you are, and walks along the roads in `places.json`.
7. A label has the name of a neighborhood and how dangerous it is. In a neighborhood, each building that can be entered has one to three skulls. A chosen one has a pin and its name. A searched one says "Empty".

## `places.json`

One entry for each picture. All numbers are parts of its width and height, from the top left.

| Key | What it is |
| --- | --- |
| `places` | For each building: where its door is (x, y), and the height where a pin goes (x, y) |
| `hoods` | The middle of each neighborhood, and a spot above it |
| `paths` | The road from one neighborhood to another (in `city`) or from one building to another. Each pair is there once, so turn it around for the way back |
| `smoke`, `falls` | Where the smoke starts (a chimney first), and the foot of the waterfall |

## The neighborhoods

| Name | Danger | From home | What it is |
| --- | --- | --- | --- |
| Willow Bend | 1 | 1 hour between any two of its places and home | Home. The river goes around it on three sides |
| Ironside | 2 | 3 hours | Smokestacks, freight, a train that never left |
| Mercy Hill | 2, the hospital 3 | 2 hours | The hospital with its tents, the school |
| Orchard Hollow | 2, the last house 3 | 3 hours | Farms under the cliff. The light is there |
| Copper Square | 3 | 2 hours | Downtown. The most of them, and the most to find |

**The hardest place is right across the bridge.** That is on purpose: it is always tempting.

Inside one neighborhood, the next building costs no time. Between neighborhoods it is 1 or 2 hours. All of them are in `FAR` in `logic.js`. With the bicycle every road is an hour shorter, and never less than one.

## The rules it tries out

- **Nothing outside says what is in a building** (W-129). You see what can be opened once you are in, and whether it is loud. The right tool makes it quiet.
- **Every search without something rare makes the next one more likely.**
- **June and Ray** share a meal and tell you where something is. One of them lies, and another one each game. That comes with the people in P15.
- **Stay the night** where you have searched something (W-132).
- **Floors.** Tall buildings have three or four in the example. In the game they have one for now ([ideas](../backlog/ideas.md)).
