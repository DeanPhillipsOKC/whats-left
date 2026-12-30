# 0078: You shout, they do it

Date: 2026-12-30
Status: Accepted

**Context.** Whoever was along only ever protected you. Dean wants to keep control of his own person and yell what the other should do ([W-120](../backlog/items/W-120.md), [the example](../orders/README.md)).

**Decision.**

- **`Stand.job`** in the model says what somebody was told and how far they are: the `Order`, how long they are still afraid, what they found for you, and whether they guarded last.
- **`Crowd.fallen`** holds whoever is down. Nobody but you ends a raid by falling. Two turns beside them and they stand.
- **`IndoorAction.Shout` takes no turn.** It is an action like any other, so the journal replays it.
- **The rules are a short fixed list** in `engine/indoors/Companion.kt`. They go by what that person sees from where they are, and by the dead that anybody has met. No dice decide what somebody does, only whether a blow lands.
- **What they say are events** (`Said` with a `Line`). The engine has no text in it, and the app has the words.
- **People walk past each other,** and only the end of a walk has to be free.
- **`Manner`** in the content is who they are: how close the dead may come before they run, and how far they go ahead.
- **Whoever protects you comes along when you leave,** unless something has hold of them. Whoever has another job has to be near the door. `Engine.leftBehind` says who stays, so that the button can ask first.

**Consequences.** Somebody can be lost for good, by leaving them. A raid saved before this opens with everybody on "Protect me".
