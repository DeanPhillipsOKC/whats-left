#!/usr/bin/env python3
"""Makes the sounds in the app from the recordings in sources.json.

    python3 -I tools/sounds/prepare.py FOLDER

Downloads each recording once into FOLDER, which stays outside the repo. Then it writes app/src/main/assets/sounds and the
license list next to it. It needs ffmpeg and numpy. A file is called moment-set-take.ogg, and "far" at the end means
muffled, as from another room.
"""
import hashlib
import json
import subprocess
import sys
import urllib.parse
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import numpy as np

HERE = Path(__file__).resolve().parent
ASSETS = HERE.parent.parent / "app/src/main/assets"
RATE = 44_100
LOUDNESS = 10 ** (-17 / 20)  # Of the loudest tenth of a second.
PEAK = 0.8
# Against the loudest sample. The start is cut closer, or a blow would be heard after it is seen.
STARTS, ENDS = 10 ** (-28 / 20), 10 ** (-42 / 20)
FADE_IN, FADE_OUT = 0.004, 0.03

# One of the dead in another room, or its blows on a door.
MUFFLED = {"groan": 420, "clank": 600, "gurgle": 420, "rasp": 420, "scrape": 600, "slam": 420}

OCULUS = "Oculus Audio Pack 01, by Oculus VR, LLC", "CC BY 4.0"
AUTHORS = {
    "kenney_impactsounds": "Impact Sounds, by Kenney (kenney.nl)",
    "kenney_rpgaudio": "RPG Audio, by Kenney (kenney.nl)",
    "bb - Toolbox Rummaging (Sept 2021)": "Toolbox Rummaging, by Ben Burnes",
    "MMRetroArcadeSoundsPack1_0_5": "Retro Arcade Sounds Pack, by The Motion Monkey",
    "100-CC0-SFX": "100 CC0 SFX, by rubberduck",
    "100-cc0-sfx-2": "100 CC0 SFX #2, by rubberduck",
    "100-CC0-wood-metal-SFX": "100 CC0 metal and wood SFX, by rubberduck",
    "25-CC0-bang-sfx": "25 CC0 bang / firework SFX, by rubberduck",
    "30-cc0-sfx-loops": "30 CC0 SFX loops, by rubberduck",
    "50-cc0-sci-fi-sfx": "50 CC0 sci-fi SFX, by rubberduck",
    "75-cc0-breaking-falling-hit-sfx": "75 CC0 breaking / falling / hit SFX, by rubberduck",
    "80-CC0-RPG-SFX": "80 CC0 RPG SFX, by rubberduck",
    "80-CC0-creature-SFX": "80 CC0 creature SFX, by rubberduck",
    "40-cc0-water-splash-slime-sfx": "40 CC0 water / splash / slime SFX, by rubberduck",
    "80-CC0-creature-sfx-2": "80 CC0 creature SFX #2, by rubberduck",
}


def address(source, bases):
    base, path = source.split(":", 1)
    return bases[base] + urllib.parse.quote(path)


def download(source, bases, folder):
    file = folder / (hashlib.sha1(source.encode()).hexdigest()[:16] + Path(source).suffix)
    if not file.exists():
        part = file.with_suffix(".part")
        subprocess.run(["curl", "-sSfL", "--retry", "4", "-o", part, address(source, bases)], check=True)
        part.rename(file)
    return file


def decode(file, start=0.0, length=None):
    cut = ["-ss", str(start)] + (["-t", str(length)] if length else [])
    command = ["ffmpeg", "-v", "error", "-i", file, *cut, "-ac", "1", "-ar", str(RATE), "-f", "f32le", "-"]
    return np.frombuffer(subprocess.run(command, check=True, capture_output=True).stdout, np.float32).copy()


def heartbeat():
    """Two beats of two soft low thumps. The higher part is there because a phone cannot play the low one."""
    sound = np.zeros(int(RATE * 1.05))
    for start, strength in (0, 1), (0.17, 0.75), (0.62, 0.95), (0.79, 0.7):
        time = np.arange(int(RATE * 0.2)) / RATE
        turns = 2 * np.pi * (45 * time + 25 * 0.05 * (1 - np.exp(-time / 0.05)))
        thump = np.sin(turns) + 0.6 * np.sin(2 * turns) + 0.45 * np.sin(3 * turns) + 0.25 * np.sin(4 * turns)
        thump *= np.minimum(time / 0.008, 1) * np.exp(-time / 0.045)
        at = int(start * RATE)
        sound[at:at + len(thump)] += strength * thump
    return sound


def muffle(sound, above):
    spectrum = np.fft.rfft(sound)
    pitch = np.fft.rfftfreq(len(sound), 1 / RATE)
    return np.fft.irfft(spectrum / np.sqrt(1 + (pitch / above) ** 6), len(sound))


def tidy(sound):
    sound = sound - sound.mean()
    level = np.abs(sound) / np.abs(sound).max()
    start = max(np.argmax(level > STARTS) - int(FADE_IN * RATE), 0)
    sound = sound[start:np.flatnonzero(level > ENDS)[-1] + int(FADE_OUT * RATE)]
    window = min(RATE // 10, len(sound))
    loudest = np.sqrt(np.convolve(sound ** 2, np.ones(window) / window, "valid").max())
    sound = sound * (LOUDNESS / loudest)
    # A short hard blow would need more than there is, so its top is rounded off.
    over = np.abs(sound) > PEAK / 2
    sound[over] = np.sign(sound[over]) * (PEAK / 2 + PEAK / 2 * np.tanh((np.abs(sound[over]) - PEAK / 2) / (PEAK / 2)))
    for fade, part in (FADE_IN, slice(None)), (FADE_OUT, slice(None, None, -1)):
        length = min(int(fade * RATE), len(sound))
        sound[part][:length] *= np.linspace(0, 1, length)
    return sound


def write(name, sound):
    file = ASSETS / "sounds" / name
    command = ["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", str(RATE), "-ac", "1", "-i", "-", "-map_metadata", "-1"]
    command += ["-fflags", "+bitexact", "-flags:a", "+bitexact", "-c:a", "libvorbis", "-q:a", "3", file]
    subprocess.run(command, input=sound.astype(np.float32).tobytes(), check=True)


def main(folder):
    sources = json.loads((HERE / "sources.json").read_text())
    bases = sources["from"]
    jobs = []
    for moment in sources["moments"]:
        for number, use in enumerate(moment["use"], 1):
            for take, one in enumerate(use["files"], 1):
                one = {"file": one} if isinstance(one, str) else one
                jobs.append((f"{moment['id']}-{number}-{take}", moment["id"], use, one))
    with ThreadPoolExecutor(8) as pool:
        files = sorted({one["file"] for _, _, _, one in jobs})
        raw = dict(zip(files, pool.map(lambda source: download(source, bases, folder), files)))
    (ASSETS / "sounds").mkdir(parents=True, exist_ok=True)
    for old in (ASSETS / "sounds").glob("*.ogg"):
        old.unlink()

    def make(job):
        name, moment, use, one = job
        sound = decode(raw[one["file"]], one.get("start", 0), one.get("length"))
        write(f"{name}.ogg", tidy(sound))
        # Below the collection comes the folder of the pack.
        pack, license = OCULUS if use["oculus"] else (AUTHORS[one["file"].split("/")[2]], "CC0 1.0")
        lines = [f"{name}.ogg | {pack} | {license} | {address(one['file'], bases)}"]
        if moment in MUFFLED:
            write(f"{name}-far.ogg", tidy(muffle(sound, MUFFLED[moment])))
            lines.append(lines[0].replace(".ogg", "-far.ogg", 1))
        return lines

    with ThreadPoolExecutor(4) as pool:
        lines = [line for made in pool.map(make, jobs) for line in made]
    write("heart-1-1.ogg", tidy(heartbeat()))
    lines.append("heart-1-1.ogg | Made for this app in tools/sounds/prepare.py | CC0 1.0 | no recording")
    head = [
        '"Oculus Audio Pack 01" by Oculus VR, LLC, licensed under CC BY 4.0, trimmed and converted.',
        "https://creativecommons.org/licenses/by/4.0/",
        "The other sounds are CC0 1.0, which asks for no credit. They were trimmed and converted too.",
        "https://creativecommons.org/publicdomain/zero/1.0/",
        "",
        "file | from | license | address",
    ]
    (ASSETS / "licenses/sounds.txt").write_text("\n".join(head + sorted(lines)) + "\n")
    size = sum(file.stat().st_size for file in (ASSETS / "sounds").iterdir())
    print(f"{len(lines)} sounds, {size // 1024} KB")


if __name__ == "__main__":
    main(Path(sys.argv[1]))
