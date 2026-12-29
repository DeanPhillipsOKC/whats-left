# Talks

An example for the builder. **Nothing here is ready to build yet.** It waits for the end of the brainstorm in [vision.md](../vision.md).

- `index.html`: the talk with Mara, to tap through in a browser. It shows the look and the feel.
- `mara.json`: the same talk as data. It is the source of the page.
- `check.mjs`: walks every path. Run `node docs/talk/check.mjs docs/talk/mara.json`. In the game this becomes a test in `:core:content`, and `mara.json` one of its content files.

## What makes a talk work

1. **One person, a few truths, and one of them is drawn when a home starts.** Every clue follows from that truth, so a careful player can find out. The same clue never fits two truths.
2. **Short.** Two to four replies at a time, about five to eight steps for an evening. Paths part and meet again.
3. **Replies are what somebody would say or do.** They never say what they cause.
4. **A label shows a reply that comes from a background or a skill.** At most one that the player can't use is shown, dimmed, with the label it needs.
5. **What somebody remembers is in their own words.** It is shown later, and later talks can ask for it.
6. **Trust is never shown as a number.**
7. **An ending changes something in the game,** and even a bad one says what the player could have seen.

## The data

| Field | What it is |
| --- | --- |
| `truths` | The possible secrets. The key is used everywhere else |
| `steps` | Each has a `scene`, a `face`, `lines` and `replies` |
| `lines` | `say` for the person, `tell` for what the player notices |
| Any text or face | One value, or one for each truth |
| `when` | `truth`, `has` and `not` for marks, `trust` for at least, `trustUnder` for less than |
| `set` | Marks that are remembered inside this talk, such as `house` or `told` |
| `needs` | The label of a background or a skill |
| `trust`, `remember` | What a reply changes, and what the person will say about it |
| `to` | The next step, or `END` |
| `endings` | The first one whose `when` fits. `joins` means that the person moves in |

The rules of the core hold: the truth is drawn from a seeded stream of its own, and a talk is an action like any other, so it can be replayed.

## Not settled

How a face is painted, how many people there are, and how talks follow each other over weeks.
