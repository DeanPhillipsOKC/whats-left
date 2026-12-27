#!/usr/bin/env python3
"""Reads docs/backlog so that nobody has to open every item. Commands: next, phase, board, check."""

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
BACKLOG = ROOT / "docs" / "backlog"
BOARD = BACKLOG / "README.md"
FIELDS = ["id", "title", "type", "phase", "order", "status", "effort", "value", "blocked_by"]
TYPES = ["build", "poc", "playtest"]
STATUSES = ["Todo", "Doing", "Needs Dean", "Done", "Dropped"]
FINISHED = ["Done", "Dropped"]
PHASE_STATUSES = ["Done", "Current", "Later"]


class Item:
    def __init__(self, path):
        self.path = path
        self.problems = []
        text = path.read_text(encoding="utf-8")
        match = re.match(r"---\n(.*?)\n---\n(.*)", text, re.S)
        head, self.body = match.groups() if match else ("", text)
        fields = {}
        for line in head.splitlines():
            key, _, value = line.partition(":")
            if key.strip() in fields:
                self.problems.append(f"{key.strip()} is there twice")
            fields[key.strip()] = value.strip()
        for field in FIELDS:
            if not fields.get(field):
                self.problems.append(f"{field} is missing")
        self.id = fields.get("id") or path.stem
        self.title = fields.get("title", "")
        self.type = fields.get("type", "")
        self.phase = fields.get("phase", "")
        self.status = fields.get("status", "")
        self.order = self.number(fields, "order", 1, 999)
        self.effort = self.number(fields, "effort", 1, 5)
        self.value = self.number(fields, "value", 1, 5)
        blockers = fields.get("blocked_by") or "[]"
        if not re.fullmatch(r"\[.*\]", blockers):
            self.problems.append("blocked_by has to look like [W-01, W-02] or []")
        self.blocked_by = [b.strip() for b in blockers.strip("[]").split(",") if b.strip()]

    def number(self, fields, field, low, high):
        value = fields.get(field, "")
        if re.fullmatch(r"\d+", value) and low <= int(value) <= high:
            return int(value)
        if value:
            self.problems.append(f"{field} is {value}, expected {low} to {high}")
        return high

    def section(self, name):
        match = re.search(rf"^## {name}\n(.*?)(?=^## |\Z)", self.body, re.S | re.M)
        return match.group(1).strip() if match else ""

    @property
    def link(self):
        return f"[{self.id}](items/{self.path.name})"

    @property
    def file(self):
        return self.path.relative_to(ROOT)


class Phase:
    def __init__(self, id, title, text):
        self.id, self.title = id, title
        fields = dict(re.findall(r"^- \*\*(.+?):\*\* (.+)$", text, re.M))
        self.status = fields.get("Status", "")
        self.goal = fields.get("Goal", "")
        self.question = fields.get("Exit question", "")
        self.work_ahead = fields.get("Work ahead") == "Yes"


def load():
    items = [Item(path) for path in sorted((BACKLOG / "items").glob("*.md"))]
    roadmap = (BACKLOG / "roadmap.md").read_text(encoding="utf-8")
    parts = re.split(r"^## (P\d+) (.+)$", roadmap, flags=re.M)
    phases = [Phase(*parts[i:i + 3]) for i in range(1, len(parts), 3)]
    return items, phases


def in_phase(items, phase):
    return sorted((i for i in items if i.phase == phase.id), key=lambda i: (i.order, i.id))


def current(phases):
    found = [p for p in phases if p.status == "Current"]
    if len(found) != 1:
        sys.exit(f"roadmap.md has {len(found)} current phases, expected 1")
    return found[0]


def waiting_for(item, items):
    """The blockers that are not Done. A dropped one still blocks, until someone decides what that means."""
    done = {i.id for i in items if i.status == "Done"}
    return [b for b in item.blocked_by if b not in done]


def state(item, items):
    waiting = waiting_for(item, items)
    return f"{item.status}, waits for {', '.join(waiting)}" if waiting and item.status not in FINISHED else item.status


def show_next(items, phases):
    phase = current(phases)
    for item in items:
        if item.status in ("Doing", "Needs Dean"):
            print(f"{item.status}: {item.id} {item.title}")
    # Work ahead only once nothing in the current phase can start.
    choices = [phase] + [p for p in phases if p.work_ahead and p.status == "Later"]
    ready = [i for p in choices for i in in_phase(items, p) if i.status == "Todo" and not waiting_for(i, items)]
    if not ready:
        print("Nothing is ready to start.")
        for item in in_phase(items, phase):
            if item.status == "Todo":
                print(f"{item.id} {item.title}: {state(item, items)}")
        return
    item = ready[0]
    if item.phase != phase.id:
        print(f"Nothing in {phase.id} is ready to start, so this is work ahead.")
    print(f"Next: {item.id} {item.title} ({item.type}, {item.phase})")
    print(f"File: {item.file}")
    blockers = [i for i in items if i.id in item.blocked_by]
    if blockers:
        print("Read only the Outcome section of: " + ", ".join(str(b.file) for b in blockers))


def show_phase(items, phases):
    phase = current(phases)
    print(f"{phase.id} {phase.title}\nGoal: {phase.goal}\nExit question: {phase.question}")
    for item in in_phase(items, phase):
        print(f"{item.order}. {item.id} {item.title} ({item.type}): {state(item, items)}")


def for_dean(items):
    """What Dean has to do. Items that share the same steps are one job."""
    jobs = {}
    for item in items:
        if item.status == "Needs Dean":
            jobs.setdefault(item.section("For Dean"), []).append(item)
    if not jobs:
        return ["Nothing right now."]
    lines = []
    for text, those in jobs.items():
        time = re.search(r"^\*\*Time:\*\* (.+)$", text, re.M)
        steps = re.findall(r"^\d+\. .+$", text, re.M)
        lines.append(f"- **{', '.join(f'{i.link} {i.title}' for i in those)}** ({time.group(1) if time else 'time missing'})")
        lines += [f"  {step}" for step in steps]
    return lines


def board(items, phases):
    phase = current(phases)
    lines = [
        "# Backlog",
        "",
        "<!-- Generated by .claude/skills/backlog/scripts/backlog.py board. Do not edit. -->",
        "",
        "## Waiting on Dean",
        "",
        *for_dean(items),
        "",
        "Phases are in [roadmap.md](roadmap.md), and ideas nobody has committed to are in [ideas.md](ideas.md).",
        "",
        f"## Now: {phase.id} {phase.title}",
        "",
        f"**Goal:** {phase.goal}",
        "",
        f"**Exit question:** {phase.question}",
        "",
        "| Order | Item | Type | Status | Effort | Value |",
        "| --- | --- | --- | --- | --- | --- |",
    ]
    for i in in_phase(items, phase):
        lines.append(f"| {i.order} | {i.link} {i.title} | {i.type} | {state(i, items)} | {i.effort} | {i.value} |")
    lines += ["", "## Later", ""]
    for later in (p for p in phases if p.status == "Later"):
        titles = [f"{i.link} {i.title}" for i in in_phase(items, later) if i.status not in FINISHED]
        lines.append(f"- **{later.id} {later.title}:** {', '.join(titles) or 'nothing planned yet'}")
    counts = [(s, sum(i.status == s for i in items)) for s in FINISHED]
    lines += ["", "## Finished", "", ", ".join(f"{count} {name.lower()}" for name, count in counts) + "."]
    return "\n".join(lines) + "\n"


def problems(items, phases):
    found = []
    ids = {}
    for item in items:
        def bad(message, name=item.path.name):
            found.append(f"{name}: {message}")
        for message in item.problems:
            bad(message)
        if item.id in ids:
            bad(f"duplicate id {item.id}, also in {ids[item.id].path.name}")
        ids.setdefault(item.id, item)
        if item.path.name != f"{item.id}.md" or not re.fullmatch(r"W-\d{2,}", item.id):
            bad(f"the id {item.id} does not match the file name")
        for name, value, allowed in [
            ("type", item.type, TYPES), ("status", item.status, STATUSES), ("phase", item.phase, [p.id for p in phases]),
        ]:
            if value and value not in allowed:
                bad(f"{name} is {value}, expected one of {', '.join(allowed)}")
        if not item.section("Done when"):
            bad("the section Done when is missing")
        if item.status == "Needs Dean":
            steps = item.section("For Dean")
            if not re.search(r"^\*\*Time:\*\* .+$", steps, re.M) or not re.search(r"^1\. .+$", steps, re.M):
                bad("needs a section For Dean, with a **Time:** line and numbered steps")
        if item.status not in FINISHED:
            if not item.section("Why"):
                bad("the section Why is missing")
            if item.type == "poc":
                for label in ("Question", "Pass mark"):
                    if f"**{label}:**" not in item.body:
                        bad(f"a proof of concept needs a **{label}:** line")
        elif (item.type != "build" or item.status == "Dropped") and not item.section("Outcome"):
            bad("the section Outcome is missing")

    for item in items:
        for blocker in item.blocked_by:
            if blocker not in ids:
                found.append(f"{item.path.name}: unknown blocker {blocker}")
            elif ids[blocker].status == "Dropped" and item.status not in FINISHED:
                found.append(f"{item.path.name}: {blocker} was dropped, so it can never unblock this")

    # Take away whatever has no blockers left. Anything that remains is in a circle, or waits for one.
    left = {i.id: {b for b in i.blocked_by if b in ids} for i in ids.values()}
    while free := [i for i, blockers in left.items() if not blockers & left.keys()]:
        for i in free:
            del left[i]
    if left:
        found.append(f"circular blockers among {', '.join(sorted(left))}")

    for phase in phases:
        if phase.status not in PHASE_STATUSES:
            found.append(f"roadmap.md: {phase.id} has the status {phase.status or 'missing'}")
        if not phase.goal or not phase.question:
            found.append(f"roadmap.md: {phase.id} needs a goal and an exit question")
        orders = [i.order for i in in_phase(items, phase)]
        if len(orders) != len(set(orders)):
            found.append(f"{phase.id}: two items have the same order")
        if phase.status == "Done":
            found += [f"{i.path.name}: still open, but {phase.id} is Done"
                      for i in in_phase(items, phase) if i.status not in FINISHED]
    now = [p.id for p in phases if p.status == "Current"]
    if len(now) != 1:
        found.append(f"roadmap.md: {len(now)} current phases, expected 1 {now}")
    elif not BOARD.exists() or BOARD.read_text(encoding="utf-8") != board(items, phases):
        found.append("README.md is stale: run the board command")
    return found


def main():
    command = sys.argv[1] if len(sys.argv) == 2 else ""
    if command not in ("next", "phase", "board", "check"):
        sys.exit("Usage: backlog.py next | phase | board | check")
    items, phases = load()
    if command == "next":
        show_next(items, phases)
    elif command == "phase":
        show_phase(items, phases)
    elif command == "board":
        BOARD.write_text(board(items, phases), encoding="utf-8")
        print(f"Wrote {BOARD.relative_to(ROOT)}")
    else:
        found = problems(items, phases)
        if found:
            sys.exit("\n".join(["The backlog has problems:"] + found))
        print(f"The backlog is fine: {len(items)} items, {len(phases)} phases.")


if __name__ == "__main__":
    main()
