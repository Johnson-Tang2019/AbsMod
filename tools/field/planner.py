"""Exercise the four-role upgrade planner and its FTB condition in an isolated packaged client."""

import argparse
from pathlib import Path
import re
import struct
import time

import run as field


def correct_size(shot):
    with shot.open("rb") as stream:
        header = stream.read(24)
    expected = (960, 720) if shot.stem.startswith("320-") else (1320, 816)
    return (len(header) == 24 and header[:8] == b"\x89PNG\r\n\x1a\n"
            and struct.unpack(">II", header[16:]) == expected)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--lang", choices=["zh_cn", "en_us"], default="zh_cn")
    parser.add_argument("--compact", action="store_true", help="Start with a 320 by 240 viewport at GUI scale 3")
    parser.add_argument("--echo-hints", action="store_true",
                        help="Check bow shortage tooltips and handbook page 109 in both private-window sizes")
    parser.add_argument("--compile-only", action="store_true")
    parser.add_argument("--timeout", type=int, default=420)
    options = parser.parse_args()
    stamp = str(time.time_ns() // 1_000_000)
    field.TESTS = field.ROOT / ("build/season49" if options.echo_hints else "build/season19")
    base = field.TESTS / ("echo-hints" if options.echo_hints else "planner") / stamp
    libs, classes, resources = field.prepare("planner", base, options.jar, private_window=options.echo_hints)
    if options.compile_only:
        return
    settings = field.read(base / "options.txt").replace("lang:zh_cn", "lang:" + options.lang)
    field.write(base / "options.txt", settings + "guiScale:3\n")
    props = [f"-Dabsmod.plannerField=absmod-planner-{stamp}", f"-Dabsmod.testLocale={options.lang}"]
    if options.compact:
        props.append("-Dabsfield.compact=true")
    if options.echo_hints:
        props.append("-Dabsfield.echoHints=true")
    code, log = field.launch_client(base, libs, classes, resources, props, options.timeout)
    for line in log.splitlines():
        if re.match(r"FIELD_(PASS|FAIL|RESULT)\b", line):
            print(line, flush=True)
    pictures = sorted((base / "screenshots").glob("*.png"))
    passed = re.search(r"(?m)^FIELD_PASS planner\b", log) and len(pictures) == 12
    if options.echo_hints:
        cases = ["01-route-missing", "02-plan-missing", "03-other", "04-plan-ready", "05-route-ready", "06-handbook"]
        widths = [320, 440] if options.compact else [440, 320]
        expected = [f"{width}-{case}" for width in widths for case in cases]
        passed = ("FIELD_PASS echo_hints viewports=2 tooltips=10 books=2 mutation=0" in log
                  and [shot.stem for shot in pictures] == sorted(expected)
                  and all(correct_size(shot) for shot in pictures)
                  and re.findall(r"(?m)^FIELD_RESULT echo_hint=(\S+)", log) == expected)
    if (code or re.search(r"(?m)^FIELD_FAIL\b", log) or not passed
            or any(not shot.stat().st_size for shot in pictures)):
        print(log[-1600:])
        raise SystemExit(f"Planner checks failed. Inspect {base / 'qa.log'} and {len(pictures)} screenshots.")


if __name__ == "__main__":
    main()
