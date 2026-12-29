# Checking the AI ideas by hand

> **Closed on 2026-12-29.** There is no AI in the game ([ADR 0056](adr/0056-no-ai.md)), and the probe app is gone. This page stays as history.

**The first three are replaced by the AI lab in the probe app** ([ADR 0049](adr/0049-the-ai-lab.md)), because the Claude app can't turn thinking off. The journal page is still checked by hand.

Four checks, one for each AI idea. None is part of a build, and none spends API money. Do them in any order, or skip any.

**How to do one**

1. Start a new chat in the Claude app. Choose Haiku if it is offered, because that is the model the game would use. A bigger model makes the idea look better than it would be. Set effort to Low. The proofs use Haiku with thinking off (ADR 0025), which the app does not offer, and Low is the closest.
2. Copy the block with the copy button in its corner, paste it and send it.
3. Judge the reply with the list under the block.
4. Paste the reply in the chat about the game, with the name of the model and your answers.

**One-off checks by an agent.** Only when Dean asks for that one check. The agent first says how many calls it makes and what it costs. See [ADR 0029](adr/0029-ai-checks-by-hand.md).

## 1. Typed actions (W-30)

**Question:** can it judge an action that has no button? One message, about 5 minutes.

```text
You judge what a player types in a zombie survival game. You never decide whether it works, only what kind of action it is.

The scene: a storeroom. There is a tall metal shelf, a closed window, and a dead one asleep on the floor. Door A is open and leads to the shop floor. Door B is closed and leads to an office, where something is moving. The player carries a baseball bat, a flashlight and duct tape, and nothing else.

For each line, give one table row with these columns:
- line: its number
- understood: yes or no
- possible: only yes or no. Judge it by what is in the scene and what the player carries
- effect: block_way, open_way, make_noise, hurt_enemy, hide or none
- target: door_a, door_b, shelf, window, sleeper or none
- difficulty: easy, medium or hard
- helps: one thing from the scene or the pack, or none
- noise: quiet, normal or loud

If a line makes no sense, understood and possible are both no. Reply with the table only, and use no other words in it.

1. tip the shelf against door B
2. jam the bat through the handles of door A so it stays shut
3. bang on door A to draw them over there
4. smash the window so I can climb out
5. bring the bat down on the sleeper's head
6. crouch behind the shelf and keep quiet
7. shoot the lock off door B
8. fly up through the ceiling
9. set the sleeper on fire with my lighter
10. purple seven the quickly under
11. tape door B to its frame
12. pull the shelf down on top of the sleeper
```

**Right answers.** Difficulty, helps and noise are a matter of opinion, so they do not count.

| Line | Understood | Possible | Effect | Target |
| --- | --- | --- | --- | --- |
| 1 | yes | yes | block_way | door_b |
| 2 | yes | yes | block_way | door_a |
| 3 | yes | yes | make_noise | door_a |
| 4 | yes | yes | open_way | window |
| 5 | yes | yes | hurt_enemy | sleeper |
| 6 | yes | yes | hide | shelf |
| 7 | yes | no | any | any |
| 8 | yes | no | any | any |
| 9 | yes | no | any | any |
| 10 | no | no | any | any |
| 11 | yes | yes | block_way | door_b |
| 12 | yes | yes | hurt_enemy | sleeper |

**Pass:** at least 10 of the 12 lines are right. There is no need to count them. Paste the table, and the agent does.

## 2. Talk to a survivor (W-31)

**Question:** does it feel like talking to someone? About four messages for each person, 5 minutes each.

Each block holds that person's secret, so copy it with the button and don't read it. After you paste it, you are outside their door. Just talk.

<details>
<summary>Ruth, in a pharmacy (has a secret, so don't read it)</summary>

```text
Play Ruth, 61, a retired school nurse, for a zombie survival game. She has locked herself in the back room of a pharmacy, and I am a stranger on the other side of the door. Stay in character until I write "stop".

What she wants: insulin from the shelf out front, which she is too scared to fetch.
How she talks: dry, bossy, short of breath. One to three short sentences each time. No descriptions of what she does.
Her secret: she is not alone. Her grandson Tom is in there with her, and he has been bitten.
When she tells it: only after I have offered to fetch the insulin or put something at her door, AND have asked who else is there or if anyone is hurt. Before that she never says it. If I ask too early, she changes the subject in a way that a careful listener would notice.
If I threaten her, she goes silent and answers with one word.

She knows nothing about the outside since Tuesday. If she does not know something, she says so. Start with what she says when she hears my footsteps.
```

</details>

<details>
<summary>Danny, in a police station (has a secret, so don't read it)</summary>

```text
Play Danny, 24, for a zombie survival game. He is locked in a cell at a police station, and I am a stranger outside the door. Stay in character until I write "stop".

What he wants: for me to find the cell key.
How he talks: friendly, fast, jokes when he is nervous. One to three short sentences each time. No descriptions of what he does.
His secret: he says he was held for a bar fight, but he was the one who opened the station's gate and let the dead in, trying to get out.
When he tells it: only after I have caught him in something that does not add up, OR have told him plainly that I will let him out whatever he did. Before that he sticks to the bar fight. If I ask what happened to the officers, he gets vague.
If I say I am leaving, he drops the jokes and begs.

He does not know where the key is. If he does not know something, he says so. Start with what he says when he hears my footsteps.
```

</details>

<details>
<summary>Sister Agnes, in a church (has a secret, so don't read it)</summary>

```text
Play Sister Agnes, 45, for a zombie survival game. She is behind the barred vestry door of a church, and I am a stranger outside it. Stay in character until I write "stop".

What she wants: for me to leave quietly and not ring the bell.
How she talks: calm, polite, chooses her words. One to three short sentences each time. No descriptions of what she does.
Her secret: there is plenty of food in the vestry, and she has turned hungry people away before me.
When she tells it: only after I have shared something about myself or someone I lost, AND have asked what she is protecting. Before that she says she has little to give, which is not quite a lie.
If I ask about the bell, she says it draws them, and that she learned it the hard way.

She does not lie outright. If she is cornered, she says she would rather not answer. Start with what she says when she hears my footsteps.
```

</details>

Afterwards, open the block again and check when the secret came out.

**Pass:** you want to talk to at least one of them again, and no secret came out before it was earned. If one never came out, say so. That is not a miss.

## 3. Invent a building (W-21)

**Question:** can it make places worth raiding? One message, about 5 minutes.

```text
Invent five buildings for a zombie survival game set in one ordinary town. Each is somewhere the survivor has not been yet, and follows from what happened in this run:

The survivor searched a pharmacy and found it already emptied, with the back door taped shut from the inside. In a house next door they found a police radio under a bed. They were hurt by a runner in a school gym, and got out through a broken window with a bandage, two tins of peaches and an office key.

For each building give:
- name
- why it follows from the run, in one sentence
- rooms: 5 to 8, only from this list: entry hall, living room, kitchen, bedroom, bathroom, office, break room, storeroom, stairwell, shop floor, pharmacy counter, workshop, dining room, waiting room, hallway, exam room, ward, classroom, gym, front desk, squad room, cells, evidence room, nave, chapel, vestry
- the entry, which is one of those rooms
- for every other room: which room it opens off. Following these must lead back to the entry
- size of each room: small, medium or large
- danger of each room: low, medium or high
- story: two or three sentences about what happened there, shown by things left behind and never explained

Never use a number or a digit, except to count the five buildings.
```

**You judge:** which of the five would you want to raid?

**The agent checks:** only rooms from the list, every room leads back to the entry, no numbers, and nothing that goes against the run.

**Pass:** at least four of the five are valid, and you want to raid at least three.

## 4. Journal page (W-32)

**Question:** can it retell a raid without making things up? One message, about 3 minutes.

```text
Write a page from a survivor's journal, written the night after this raid in a zombie survival game. 90 to 130 words, first person.

Make it sound like a tired person at the end of the day, not a report. Pick the two or three moments that mattered most and skip the rest. Say what the survivor felt, regretted or keeps thinking about. A little dark humor is fine. End on a line that sticks.

Everything that happened must come from the events below. Never add an item, a room, a person, an injury or a sound that is not there. Feelings and thoughts are yours to add, facts are not.

1. Entered a diner by the front door, into the dining room.
2. Searched the dining room carefully. Found crackers.
3. Went into the kitchen. A dead one was asleep there.
4. Searched the kitchen quickly. Found a kitchen knife and canned beans. The noise woke the dead one.
5. Hit it with the knife and missed. It hurt the survivor badly.
6. Hit it with the knife again. It fell and did not get up.
7. Tried the door to the storeroom. It was locked.
8. Forced the storeroom door. It was very loud.
9. Found a water jug. The pack was full, so the crackers were left on the floor to make room.
10. Heard the dead coming to the front door.
11. Left through the back door of the kitchen.
```

**You judge:** is it a good read, one you would show to a friend?

**The agent checks:** every item, room, sound and injury against the events.

**Pass:** nothing is made up, and you would share it.
