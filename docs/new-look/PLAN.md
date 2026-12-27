# The new look, and a reason to go deeper

Dean approved this look on 2026-12-27 ("a significant improvement"), and made the icon art himself. This file is the plan for the next phase. `mockup/index.html` is a playable reference (open it in a browser), and `pictures/` shows its screens. The code in the mockup shows how the map, the light and the search are drawn. This file wins where they differ. Rooms, odds and texts in the mockup are made up.

## Start here

1. Add a phase after P4, before P3: **P6 Look like a game**. Goal: it stops looking like a prototype, and there is a reason to go past the second room.
2. Exit question: "Would you hand it to a friend without saying it's only a prototype?"
3. Add the items below in this order, with the next free IDs. Merge that, then work them.
4. W-51 is still Dean's to answer, so P4 stays open. Work goes on in this phase meanwhile. He can play the newest build for W-51 whenever he likes.
5. Don't wait for Dean. Decide gaps yourself, as `CLAUDE.md` says. The only thing for him is one look at the end of part 1 and the exit question.

Part 1 is approved. Part 2 comes from a game design review and Dean had no objection. If he drops something from it, take it out.

# Part 1: the look

## Rules for all of part 1

- **Choose, then act.** Tapping the map or a chip only chooses. The big buttons act. Nothing on the map ever spends a turn.
- **The big buttons never move or change size.** No size depends on the length of a text. This is what made the old screen ragged.
- One look, day and night: a dark map lit by the lamp, over a paper-colored dock. The separate light and dark versions go away.
- Colors are in the mockup's `:root`. Newsreader stays for all words. Numbers in badges use the system font.
- Red means danger only. The lamp's yellow means "chosen" or "found".
- Everything the old screen told the player is still there or one tap away. TalkBack reads every button with its odds, turns, noise and stamina.
- The rules in ADR 0031 stay, except that rooms and doors on the map can now be tapped. Write a new ADR for this layout.
- No game rule changes in part 1.
- Large font sizes: the dock grows and the map shrinks. No text is cut off.

## 1. The painted icons (effort 2)

`app/src/main/res/drawable-nodpi/` holds 48 pictures, 256 px, clear background: every item in `items.json`, the actions, and the menu. The four kinds of key share `icon_key`, and Running shoes use `icon_sprint`. The knife is `icon_strike`.

- Move them into the app as drawables that aren't scaled by density. Remove them from `docs/`.
- Strike shows the weapon in hand, not always a knife. Bare hands use `icon_shove`.
- Small signs stay drawn in code: heart, bolt, sound, turn dots.
- Shoot uses the gun in hand. Use shows the item itself.
- Done when: a test shows that every item and action has a picture, and none is blurry at 50 dp.

## 2. The dock (effort 5)

From top to bottom, on a panel with 22 dp round top corners:

- **Head:** the name of what is chosen, and one line about it.
- **Chips, 50 dp high, equal widths:** This room, then each way out with its letter. In a fight, the dead come first, each with number, turns until it strikes, and health. More than five: the row scrolls sideways, with the next chip peeking in.
- **Two big buttons, equal size, 94 to 102 dp high:** picture, name, one short line, then the cost: a dot for each turn, noise, stamina.
- **Bar, 56 dp:** Pack, Build, Journal, More.

| Chosen | Left button | Right button |
| --- | --- | --- |
| This room | Slow search | Fast search |
| A door | Sneak | Walk |
| A locked door | Unlock | Force it |
| A window that is shut | Break it | |
| A way out to the street | Sneak out, if the rules allow it | Leave |
| One of the dead | Strike | Shove |
| A door, in a fight | Slip past | Sprint past |
| An item in the pack | Use, Hold, Wear or Take off | Drop |

- With a loaded gun, a small switch on the Strike button changes it to Shoot.
- Build opens a list: board up a door, rig a lure, take down boards. What can't be made shows what is missing.
- Journal is the raid log. More holds sound, credits and the rest.
- A button that can't be used stays in place, faded, and says why: "Needs 2 stamina".
- If the noise would cross a mark, the button says so in red: "Wakes sleepers". The engine works this out, because noise also falls.
- While a finger is down, the noise bar shows what would be added.
- What is chosen at the start of a turn: the most urgent of the dead, else this room if it isn't searched, else the only way on, else nothing new.
- For 250 ms after a motion ends, the big buttons ignore taps. Leave needs a 400 ms hold when the building won't count or there is no food. With TalkBack, a normal tap is enough.
- Done when: in every picture in `docs/screens` the big buttons have the same place and size; there are never more than two; four of the dead and seven ways out can all be reached.

## 3. The map as a place (effort 5)

- The map fills the width and everything above the dock. The status sits on top of it: building and countdown, health and stamina in ten parts each, noise with its three marks and the name of the next one.
- **Unseen rooms are dark and show nothing:** no furniture, no inner walls. Seen rooms are dim. The room you are in is lit.
- **The lamp stops at walls and spills through open doors.** See `beam()` in the mockup: rays against the wall lines, a soft edge, and a warm tint. Compute it when the survivor moves, not on every frame.
- Light through a door may show the floor just inside, never what is in there.
- Floors by room: checked tile, kitchen tile, wooden boards, concrete, carpet. Walls are thick and dark with a lighter edge.
- Every piece in `Furniture.kt` gets colors, detail and one shadow direction. Booths, stoves with pans, shelves with goods, desks with papers. As now, it depends only on the room, so it can't hint at loot.
- Paint the still parts once into a bitmap for each building, and again only when something in them changes.
- A room's name shows on rooms you aren't in, and never covers furniture that matters.
- Done when: Dean can tell unseen, seen and lit apart without words; frames stay under 16 ms on the phone while walking.

## 4. People you can tell apart (effort 3)

- The survivor: coat, backpack and a lamp in one hand. See `person()` in the mockup.
- The dead: greenish skin, torn clothes in a few muted colors, reaching arms, a red number badge. Runners are lean and lean forward. Shamblers are wide. Sleepers lie curled up.
- What the survivor wears shows on them: jacket, police vest, board armor.
- Badges never cover each other or a door letter.
- Done when: each kind can be told apart in a gray picture at the smallest size.

## 5. Searching the room (effort 3)

Dean asked for this one: the survivor walks to the furniture and digs through it.

- A slow search visits three pieces of furniture, one for each turn. A fast search visits one.
- They walk around furniture, not over it. At each stop they face it, their hands move, a ring fills around it, and a little dust rises.
- What they find rises from that spot with its name, while they walk on.
- Something that happens partway, such as an arrival, shows on its own turn.
- A room with fewer than three pieces uses walls or corners. While fighting, or with the dead in the room, they stay where they are.
- One tap finishes it.
- Done when: stops equal turns, no path crosses furniture or walls, and a test covers every room type.

## 6. Pack and the screens between (effort 4)

- **Pack:** a grid of 4 by 3, one square for each slot. Heavy things take two squares side by side. Tap one, and the dock shows what it is with Use and Drop. Things on the floor are a second row group, with Take. Strength, Aim, Stealth and Armor are four numbers under the grid.
- **Next building:** two large pictures, each a building front at night, with the dead and the loot in one line. Draw the eight fronts in code first, like the two in the mockup. Painted ones may come later, so keep them easy to swap.
- **A skill:** three cards with a picture and one line each.
- **Death:** one headline, the score, what killed you, a row of pictures of what you carried, and New run. No bars.
- **Journal:** one line per run: score, what killed you, where, when. Tap for the rest.
- **Title:** the name over one night scene, Continue, New run, best score.
- Done when: no screen has more than 25 words before a tap, not counting names and credits.

## 7. One look from Dean (playtest, effort 1)

`Needs Dean`, 10 minutes: play two buildings. Is anything hard to read, hard to reach or slow? One round of changes, and then part 1 is finished. Part 2 doesn't wait for this.

# Part 2: a reason to go deeper

Checked in the rules: a building counts after two searched rooms, and the first room never starts with any of the dead. So the best way to play is to search two rooms and leave. Shamblers and sleepers have the same numbers, and all of them keep 3 health for the whole run, while the survivor gets stronger.

Numbers below are starting points. Tune them with the simulator. Its goal: going for the prize scores at least as well as leaving after two rooms, and later buildings hurt more than early ones.

## 8. Small fixes (effort 2)

- Flashlight: see who is in the next room before going in. Screwdriver: open a lock in 3 turns, almost silent. Antiseptic: +1 health. Antibiotics: leave them out of the loot until survivors want them.
- Hunger between buildings stops at 1 health. A run ends in a room, not in a menu.
- At noise 45, one runner comes. Nothing happens between 30 and 70 today.
- Done when: no item says there is nothing to do with it.

## 9. The prize room (effort 3)

- Each building names one prize, in a room far from the way in: the gun locker, the medicine cabinet, the safe. The player sees what it is and roughly where before going in.
- Two searched rooms still make a building count. Only reaching the prize teaches a skill. In a risky building it also counts double.
- The choice of the next building shows its prize.
- Done when: in the simulator, a bot that goes for the prize scores at least as well as one that leaves after two rooms.

## 10. Four new kinds of the dead (effort 4)

From the third building on, one kind at a time, each with its own look and sound:

- **Screamer:** weak, but +20 noise each turn it sees you. Deal with it first.
- **Riot dead:** 5 health, and blocks 1 damage. Use a heavy weapon, or shove it and go.
- **Bloater:** bursts for 2 damage when killed up close. Shoot it, or leave it.
- **Crawler:** hidden until you search its room. Slow.

Done when: the first time each one appears, one short line says what to do about it; in the simulator, no single way of fighting is best against all of them.

## 11. One building, one rule (effort 4)

Each kind of building has one thing only it has, used through the dock like a door:

- **Church:** ring the bell. +40 noise, and all the dead gather in the nave for 8 turns.
- **School:** the fire bell sends all of the dead to the gym.
- **Police station:** a lever opens the gun cage, and three cells.
- **Pharmacy:** opening the cabinet starts an alarm, +5 noise a turn, until you smash it.
- **Hardware store:** the bench makes one weapon hit 1 harder, for 4 turns and 15 noise.
- **Diner:** gas in the kitchen. A gunshot there clears the room, with you in it if you are.
- **Clinic:** the best medicine is behind a ward full of sleepers.
- **House:** a cellar, with one more room under the building.

Done when: each rule is told in one line on the way in, and using it is never the only way through.

# Not in this phase

Live AI, a backend, streets, the city, music, and new art styles. Dean is not sure the game should have AI at all, so nothing here may depend on it. The survivor behind a door (W-37) comes next, as a written conversation that works without AI. Only then is one AI version tried beside it, and Dean decides whether AI stays. W-35 and W-36 wait for that. Still, leave room in the dock for a conversation and a text box. Dead survivors never come back.
