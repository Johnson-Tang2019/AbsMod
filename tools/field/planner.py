"""Exercise the four-role upgrade planner and its FTB condition in an isolated packaged client."""

import argparse
from pathlib import Path
import re
import struct
import time

import run as field
from ore_mining import java_tools
from supply_plan import GOAL, QUEST, TASK, profile
from verify import check, read_table


def correct_size(shot, *, compact=None):
    with shot.open("rb") as stream:
        header = stream.read(24)
    if compact is None:
        compact = shot.stem.startswith("320-")
    expected = (960, 720) if compact else (1320, 816)
    return (len(header) == 24 and header[:8] == b"\x89PNG\r\n\x1a\n"
            and struct.unpack(">II", header[16:]) == expected)


def check_echo(lines, cases, language):
    """Check the leading fields only. Localized text can itself contain '=' signs."""
    frames = [row for row in lines if row.startswith("FIELD_RESULT echo_hint=")]
    for row, name in zip(frames, cases, strict=True):
        width = int(name.split("-", 1)[0])
        height = 240 if width == 320 else 272
        prefix = f"FIELD_RESULT echo_hint={name} lang={language} viewport={width}x{height} "
        fields, marker, text = row.partition(" raw=")
        check(fields.startswith(prefix) and marker and text.strip(), f"Wrong Echoes view {name}")
        if name.endswith("-handbook"):
            match = re.fullmatch(r"page=109 lines=([0-9]+) width=([0-9]+)", fields[len(prefix):])
            check(match and 0 < int(match[1]) <= 14 and 0 < int(match[2]) <= 114, "Unreadable book page")
        else:
            match = re.fullmatch(r"tooltip=([0-9]+),([0-9]+),([0-9]+),([0-9]+) lines=([0-9]+)", fields[len(prefix):])
            check(match, "Missing tooltip bounds")
            x, y, w, h, count = map(int, match.groups())
            check(4 <= x and 4 <= y and x + w + 4 <= width and y + h + 3 <= height
                  and min(w, h, count) > 0, f"Cropped Echoes tooltip {name}")
    check([s for s in lines if s.startswith("FIELD_RESULT quest=")]
          == ["FIELD_RESULT quest=false mutation=0"] * 2, "Unexpected credit or payment")


def check_plans(states, narrow):
    """Compare the role, target and totals at each preview, including when credit first becomes valid."""
    before = "FIELD_RESULT quest=false mutation=0"
    after = "FIELD_RESULT quest=true mutation=0"
    size = "320 height=240" if narrow else "440 height=272"
    expected = ["FIELD_RESULT routes=280 sources=24", "FIELD_RESULT width=" + size, before, before, before]
    for role, route, target, steps, items, missing in (
        ("BLADE", "NORMAL", 3, 2, 4, 1),
        ("BLADE", "NORMAL", 9, 8, 13, 11),
        ("BOW", "DARK", 8, 8, 10, 8),
        ("STAFF", "NORMAL", 9, 8, 9, 5),
        ("GUN", "NORMAL", 9, 8, 9, 5),
        ("BLADE", "DARK", 8, 7, 8, 8),
    ):
        expected.append(f"FIELD_RESULT role={role} route={route} from=1 to={target} "
                        f"steps={steps} items={items} missing={missing}")
        if target == 3:
            expected.append(after)
    expected.extend((after, "FIELD_PASS planner roles=4 stale=1 replay=1 mutation=0 quest=1"))
    check(states == expected, "Unexpected route totals, credit sequence or payment")


def verify(base, jar, locale, compact, echo):
    """Read the closed profile, actual screen order and final player and team credit."""
    check(base.resolve() == base, "Linked planner directory")
    profile(base, jar, saved_list=False)
    launch = field.read(base / "launch.args").splitlines()
    recorded, = [s.removeprefix("-Dabsmod.testLocale=") for s in launch if s.startswith("-Dabsmod.testLocale=")]
    check(recorded in ("zh_cn", "en_us") and (locale is None or locale == recorded)
          and f"lang:{recorded}" in field.read(base / "options.txt").splitlines(), "Wrong planner language")
    check(("-Dabsfield.echoHints=true" in launch) == echo, "Wrong planner mode")
    check(f"-Dabsmod.plannerField=absmod-planner-{base.name}" in launch, "Unexpected world")
    narrow = "-Dabsfield.compact=true" in launch
    check(not compact or narrow, "Expected a compact planner")
    log = (base / "qa.log").read_bytes().decode("utf-8", errors="replace")
    states = re.findall(r"(?m)^FIELD_(?:PASS|FAIL|RESULT) [^\r\n]+", log)
    check(not any(s.startswith("FIELD_FAIL") for s in states), "Failed planner run")
    pictures = sorted((base / "screenshots").glob("*.png"))
    check(len(pictures) == 12 and all(p.stat().st_size > 5000 for p in pictures), "Expected 12 planner frames")
    if echo:
        cases = ["01-route-missing", "02-plan-missing", "03-other", "04-plan-ready", "05-route-ready", "06-handbook"]
        widths = [320, 440] if narrow else [440, 320]
        expected = [f"{width}-{case}" for width in widths for case in cases]
        check(states[-1:] == ["FIELD_PASS echo_hints viewports=2 tooltips=10 books=2 mutation=0"]
              and [p.stem for p in pictures] == sorted(expected) and all(correct_size(p) for p in pictures),
              "Wrong Echoes captures or final status")
        check_echo(states, expected, recorded)
    else:
        names = ("01-route 02-step 03-to-three 04-to-nine 05-material 06-ninth-step 07-convert "
                 "08-dark-bow 09-staff 10-gun 11-dark-blade 12-cap").split()
        check([p.stem for p in pictures] == names and all(correct_size(p, compact=narrow) for p in pictures),
              "Wrong planner captures")
        check_plans(states, narrow)
        world = base / "saves" / ("absmod-planner-" + base.name)
        progress, = (world / "advancements").glob("*.json")
        ledger, = (world / "ftbquests").glob("*.snbt")
        team = read_table(ledger)
        check(ledger.stem == progress.stem and read_table(progress)[GOAL]["done"]
              and team["task_progress"][TASK] == 1 and team["completed"][QUEST] > 0 and team["completed"][TASK] > 0,
              "Missing saved planner credit")
    print("PLANNER_VERIFIED", base.name, recorded, "compact=" + str(narrow), "echo=" + str(echo), "frames=12")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--lang", choices=["zh_cn", "en_us"], help="New run or expected archive language")
    parser.add_argument("--private-window", action="store_true", help="Launch in a hidden desktop window")
    parser.add_argument("--compact", action="store_true", help="Start with a 320 by 240 viewport at GUI scale 3")
    parser.add_argument("--echo-hints", action="store_true",
                        help="Check bow shortage tooltips and handbook page 109 in both private-window sizes")
    action = parser.add_mutually_exclusive_group()
    action.add_argument("--compile-only", action="store_true")
    action.add_argument("--verify", metavar="SESSION")
    parser.add_argument("--timeout", type=int, default=420)
    options = parser.parse_args()
    stamp = options.verify or str(time.time_ns() // 1_000_000)
    check(re.fullmatch(r"\d{13}", stamp), "Expected a numeric planner session")
    field.TESTS = field.ROOT / ("build/season49" if options.echo_hints else "build/season19")
    base = field.TESTS / ("echo-hints" if options.echo_hints else "planner") / stamp
    if options.verify:
        if options.private_window:
            parser.error("--private-window applies to launches only")
        verify(base, options.jar, options.lang, options.compact, options.echo_hints)
        return
    java_tools()
    options.lang = options.lang or "zh_cn"
    libs, classes, resources = field.prepare("planner", base, options.jar,
                                             private_window=options.private_window or options.echo_hints)
    if options.compile_only:
        return
    settings = field.read(base / "options.txt").replace("lang:zh_cn", "lang:" + options.lang)
    field.write(base / "options.txt", settings + "guiScale:3\n")
    props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
             f"-Dabsmod.plannerField=absmod-planner-{stamp}", f"-Dabsmod.testLocale={options.lang}"]
    if options.compact:
        props.append("-Dabsfield.compact=true")
    if options.echo_hints:
        props.append("-Dabsfield.echoHints=true")
    code, log = field.launch_client(base, libs, classes, resources, props, options.timeout)
    for line in log.splitlines():
        if re.match(r"FIELD_(PASS|FAIL|RESULT)\b", line):
            print(line, flush=True)
    check(code == 0, f"Planner client failed. See {base / 'qa.log'}")
    verify(base, options.jar, options.lang, options.compact, options.echo_hints)


if __name__ == "__main__":
    main()
