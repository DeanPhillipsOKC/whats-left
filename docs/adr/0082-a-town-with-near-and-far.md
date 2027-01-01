# 0082: A town with near and far

Date: 2027-01-01
Status: Accepted

**Context.** Each morning there were three places, all 1 hour away, drawn by chance. Dean always took the easiest. W-86 puts [Harrow Falls](../town/README.md) in their place, and a place is now somewhere, every day.

**Decision.**

- **The town is content,** in `town.json`: five neighborhoods, the hours of each road between them, and 25 places with a number, a name, a kind, and a danger of their own if they have one. A home is saved with these numbers, so a number never gets another place.
- **The state says where you are.** `GameState.at` is the place whose door you stand in front of, or nothing at home. `Home.places` is gone. A building is made when you go there, from the seed, the number and how often it was searched, so the same choices still give the same building.
- **Out of a building is not home yet.** The next place in the same neighborhood costs no hour. `TownAction.GoHome` takes the road back.
- **Danger is 1 to 3** and is a factor on how many of the dead are inside: 0.6, 1 and 1.5. It takes the place of "risky".
- **What is inside is not told** before you are there.
- **The pictures are drawn at 1.5 times the size** of those in `docs/town`, with the same model, because the phone is 1344 pixels wide. The example keeps its own.

**Consequences.**

- The saved town has version 2, and the home version 9. An older home opens with its days, stash and things. What was known of its places is dropped, because they aren't in the town. A pack that lay in one comes home.
- A raid that was running during the update can't go on. The person is back home, as they were before they went out.
- Six kinds are missing until W-130. Their places have no kind in the content, no label, and can't be chosen.
