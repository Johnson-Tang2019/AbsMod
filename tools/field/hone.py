"""Verify an in-place repair, sustained input and reopening an isolated save with the same sword."""

import argparse
from pathlib import Path
import re
import time

import run as field


INITIAL = {"short", "preview", "sword", "staff"}
REOPEN = {"reopen"}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--lang", choices=["zh_cn", "en_us"], default="zh_cn")
    parser.add_argument("--compact", action="store_true", help="Use a 320 by 240 viewport at GUI scale 3")
    parser.add_argument("--compile-only", action="store_true")
    parser.add_argument("--timeout", type=int, default=420)
    options = parser.parse_args()
    stamp = str(time.time_ns() // 1_000_000)
    field.TESTS = field.ROOT / "build/season20"
    base = field.TESTS / "hone" / stamp
    libs, classes, resources = field.prepare("hone", base, options.jar)
    if options.compile_only:
        return
    settings = field.read(base / "options.txt").replace("lang:zh_cn", "lang:" + options.lang)
    field.write(base / "options.txt", settings + "guiScale:3\n")
    props = [f"-Dabsmod.honeField=absmod-hone-{stamp}", f"-Dabsmod.testLocale={options.lang}"]
    if options.compact:
        props.append("-Dabsfield.compact=true")
    for phase in ("initial", "reopen"):
        first = phase == "initial"
        launch = props + [f"-Dabsmod.honeReopen={str(not first).lower()}"]
        code, log = field.launch_client(base, libs, classes, resources, launch, options.timeout)
        (base / "qa.log").rename(base / (phase + ".log"))
        (base / "launch.args").rename(base / (phase + ".args"))
        for line in log.splitlines():
            if re.match(r"(FIELD_(PASS|FAIL)|HONE_(NEGATIVE|EXTRA|RESULT))\b", line):
                print(line, flush=True)
        files = list((base / "screenshots").glob("hone-*.png"))
        shots = {f.stem.removeprefix("hone-") for f in files if f.stat().st_size}
        expected = INITIAL if first else INITIAL | REOPEN
        complete = f"FIELD_PASS hone={phase} spent=6 original=1 damage=1171" in log
        checks = re.findall(r"(?m)^HONE_EXTRA index=(\d+) same=true cooldown=20", log)
        if (code or re.search(r"(?m)^FIELD_FAIL\b", log) or not complete
                or (first and "HONE_NEGATIVE rejected=12 named=protected" not in log)
                or checks != (["0", "1", "2", "3"] if first else [])
                or len(re.findall(r"(?m)^HONE_RESULT ", log)) != (4 if first else 1)
                or shots != expected):
            print(log[-1200:])
            raise SystemExit(f"Honing checks failed. Inspect {base / (phase + '.log')} and {len(shots)} screenshots.")
    print("HONE_REOPEN_PASS spent=6 original=1 damage=1171 screenshots=5", flush=True)


if __name__ == "__main__":
    main()
