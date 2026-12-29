# 0052: Noise at home, and what makes it

Date: 2026-12-28
Status: Accepted. Replaced in part by 0057: the yard and those who get in.

**Context.** Step 2 of [the plan](../survival/PLAN.md), rules 8 to 11, 14 and 16 to 18: everything at home can be done slowly and in silence, or fast and heard. The plan leaves open how those who get in are fought, and how a grill is found.

**Decision.**
- **Model:** `Home` has its `noise`, the `garden`, the `things` found or built (the newest last, for rule 24), the `boards` on each `FenceSide`, and who is `inYard`. A survivor knows what they `read`. A raid remembers how `loudest` it was. New actions: `Nap`, `Read`, `Tend`, `Harvest`, `Cook`, `Defend`. All numbers are in `rules.json` under `home`.
- **Work needs light.** A job can't be started when it would last into the night. Eating cold and sleeping can be done at any hour.
- **Who comes tonight** follows from the seed, the day and the noise, so the screen can show them at the fence before the player goes to bed. More noise adds to them and moves nobody.
- **A loud raid and a late return together stay under 40,** and a night takes that away again. So whoever is quiet at home is never visited, whatever they do outside. The content check refuses numbers that would break this.
- **The yard** is not a raid. Those who got in stand there in the morning, and nothing else can be done first. A strike costs 1 energy and always hits, for as much as the weapon does at least. Catching their breath gives 2 energy. Then each of them hurts for 1. They never take the last health: the plan says that the night hurts nobody, so it shouldn't kill in the morning. The herd (W-79) can use the same two actions.
- **Things for the home are items** with the tag `home`. One is the prize of a building in place of what the building usually has, next to the food from it. The grill is in a quarter of the usual places, and the hot plate in a quarter of the risky ones, since there is no "further out" before step 3. It takes two slots in the pack, and gets its place at home by itself. A place never offers what the home has, or something worse.
- **The save** is version 2. A home from version 1 starts quiet, with a whole fence.

**Consequences.** Carpentry can be read already, and does something from W-78 on.
