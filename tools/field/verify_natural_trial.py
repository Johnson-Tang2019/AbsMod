"""Read-only checks for the optional field temper trial during a natural trek."""
import json
from pathlib import Path
import re
from uuid import UUID


_STATES = (
    "NATURAL_TRIAL_STATE start SEARCH 0 0",
    "NATURAL_TRIAL_STATE mined DEFEAT 1 1",
    "NATURAL_TRIAL_STATE defeated RETURN 3 3",
    "NATURAL_TRIAL_STATE finished null 15 15",
)
_SHOTS = ("07-trial-sample.png", "08-trial-return.png", "09-trial-done.png")


def _check(condition: bool, message: str) -> None:
    if not condition:
        raise ValueError(f"Natural trial: {message}")


def verify(base: Path, target: tuple, owner: str) -> None:
    """Verify the ordered trial, personal saved progress and unedited captures."""
    log = (base / "qa.log").read_text(encoding="utf-8-sig", errors="replace").splitlines()
    events = [line for line in log if line.startswith(
        ("NATURAL_TRIAL_STATE", "NATURAL_TRIAL_OPPONENT", "TREK_NATURAL_BREAK"))]
    _check(len(events) == 6 and (events[0], events[2], events[4], events[5]) == _STATES,
           f"unexpected event order or personal/FTB masks {events!r}")
    coords = ", ".join(map(str, target))
    _check(re.fullmatch(r"TREK_NATURAL_BREAK " + re.escape(coords)
                        + r" tool=minecraft:iron_pickaxe state=Block\{absmod:(?:deepslate_)?dawn_opal_ore\}\[natural=true\]",
                        events[1]) is not None, f"expected one natural break at {coords}, got {events[1]!r}")
    combat = re.fullmatch(r"NATURAL_TRIAL_OPPONENT type=husk ai=true health=20 armor=none hits=(\d+)"
                          r" damage=(\d+(?:\.\d+)?) deaths=1 mastery=0->1 points=0->1 phase=RETURN role=BLADE",
                          events[3])
    _check(combat is not None and int(combat[1]) >= 2 and float(combat[2]) >= 19.99,
           "expected one full-health opponent and a single direct blade credit")

    worlds = [path for path in (base / "saves").iterdir() if path.is_dir()]
    _check(len(worlds) == 1, f"expected one saved world, found {len(worlds)}")
    progress_file = worlds[0] / "advancements" / f"{UUID(owner)}.json"
    progress = json.loads(progress_file.read_text(encoding="utf-8-sig"))
    for name in ("sample", "defeat", "complete", "overworld", "nether", "end"):
        key = f"absmod:progression/field_temper/{name}"
        expected = name not in ("nether", "end")
        entry = progress.get(key, {})
        _check(isinstance(entry, dict) and entry.get("done", False) is expected
               and ("complete" in entry.get("criteria", {})) is expected,
               f"{owner} expected {key} done={expected}, got {entry!r}")

    frames = set()
    for name in _SHOTS:
        data = (base / "screenshots" / name).read_bytes()
        _check(len(data) > 5000 and data.startswith(b"\x89PNG\r\n\x1a\n")
               and data.endswith(b"\x00\x00\x00\x00IEND\xaeB\x60\x82"), f"incomplete PNG {name}")
        _check(data not in frames, f"duplicate screenshot {name}")
        frames.add(data)
