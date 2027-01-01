# Grime

An example for the builder, for [W-127](../backlog/items/W-127.md). Dean, 2027-01-01: "The game is a post apocalypse zombie survival game but the maps and characters lack that grungy appearance." He thought it had to wait for painted art. It doesn't.

![The same street, clean and with grime](clean-and-grungy.jpg)

`index.html` draws the same street twice with the same code. The second one has these layers, and no picture files:

| Layer | How |
| --- | --- |
| A dirt texture | Soft noise, made once in code and laid over every wall, floor, car and coat at 35 to 55% |
| Stains that run down | Short dark streaks under each window sill, a few long rusty ones from the roof |
| Things that broke | Windows smashed or boarded up, plaster gone with brick behind it, thin cracks |
| Time | Weeds in the cracks of the road, ivy up a wall, paper on the ground, rust on cars |
| People who were here | A few words in paint on a wall. Never a hint about what to do |
| Light | A warm gray sky, colors a little duller, corners a little darker |

## Rules

- **The dead and your own person always stand out.** In the first try everything was brown and you couldn't find yourself. People get much less dirt than walls, and your own person is drawn after the light.
- **Nothing that matters gets harder to see:** doors, things to take, who notices you, bites that are coming.
- **Different places are dirty in different ways.** A clinic has stains and papers, a diner has grease, a church has ivy. Everything in the same brown is boring.
- **Dirt stays.** The blood and broken doors of a raid are there as long as the raid is. Coats get dirtier when somebody was hurt, and clean again at home.
- Painted once and kept with the building, never again for each frame.
