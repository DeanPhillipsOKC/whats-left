# 0017: Clear, fair fights

Date: 2026-12-27
Status: Accepted

**Context.** W-25 fixes what the raid screen left unclear during a fight. Two equal hits showed as one, and an enemy's next move read like a rate. The exits scrolled out of reach behind four of the dead. This changes parts of 0013.

**Decision: words.**
- The news starts with the damage taken: every hit, and the total when there is more than one. Enemies of the same kind doing the same thing share a line that counts them. Only the swarm line is merged without a count.
- The news says when noise passes 30, whether or not anything woke, so it gives nothing away about unseen rooms. It has room for three lines.
- An enemy about to hit shows "About to hit you", in red, or "1 free turn, then it hits". The damage is only said after a hit lands (W-41). Only a hit due this turn is red. (Until 2026-12-27 the first was "Hits you for 2 this turn", which Dean read as a hit that had already landed.)
- Shove says that it stops the next hit, and a search says how many sleepers in the room it wakes. Each mark on the noise meter has a label.
- A line above the exits says which of the dead in view a walk outruns, worked out from the paces in content.
- Food, medicine and gear that has to be put on say in the pack why they have to wait during a fight.

**Decision: layout.**
- The dead and the room scroll. The ways out sit below them and stay in view.
- A way with one button takes half a line, so the eight ways of the fullest room fit in a fight. Ways to the street always have one button and come first.
- Outside a fight, the ways scroll if they need more than 300 dp. With every inner door open, that is about 1% of rooms.

**Changes to `:core:engine`.** New questions a screen can ask: `isFight`, `wokenBySearch` and `walkingOutruns`. No rule changed, so the simulator results stand.

**Consequences.** With several of the dead in a room with many open ways, the list of the dead is what scrolls. Four of them do not all fit even with few exits.
