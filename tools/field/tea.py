"""Verify tea notes, a second soul, a simulated guest and a fresh restart in an isolated profile."""

import argparse
from pathlib import Path
import re
import time

import run as field


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--lang", choices=["zh_cn", "en_us"], default="zh_cn")
    parser.add_argument("--compact", action="store_true", help="Use a 320 by 240 viewport at GUI scale 3")
    parser.add_argument("--compile-only", action="store_true")
    parser.add_argument("--timeout", type=int, default=420)
    options = parser.parse_args()
    stamp = str(time.time_ns() // 1_000_000)
    field.TESTS = field.ROOT / "build/season19"
    base = field.TESTS / "tea" / stamp
    libs, classes, resources = field.prepare("tea", base, options.jar)
    if options.compile_only:
        return
    settings = field.read(base / "options.txt").replace("lang:zh_cn", "lang:" + options.lang)
    field.write(base / "options.txt", settings + "guiScale:3\n")
    props = [f"-Dabsmod.teaField=absmod-tea-{stamp}", f"-Dabsmod.testLocale={options.lang}"]
    if options.compact:
        props.append("-Dabsfield.compact=true")
    for phase in ("initial", "reopen"):
        launch = props + [f"-Dabsmod.teaReopen={str(phase == 'reopen').lower()}"]
        code, log = field.launch_client(base, libs, classes, resources, launch, options.timeout)
        for suffix in (".log", ".args"):
            source = "qa" if suffix == ".log" else "launch"
            (base / (source + suffix)).rename(base / (phase + suffix))
        for line in log.splitlines():
            if re.match(r"(FIELD_(PASS|FAIL)|TEA_(RACE|REMATCH|SERVED|ISOLATION|EXPIRE))\b", line):
                print(line, flush=True)
        shots = sorted((base / "screenshots").glob("tea-*.png"))
        served = re.findall(r"(?m)^TEA_SERVED cups=(\d+) flavors=(\d+) affection=1 original=true", log)
        expected = [(str(i), str(min(i, 4))) for i in range(1, 6)] if phase == "initial" else []
        if (code or re.search(r"(?m)^FIELD_FAIL\b", log) or not re.search(rf"(?m)^FIELD_PASS tea={phase}\b", log)
                or served != expected or len(shots) != (8 if phase == "initial" else 9)
                or any(not shot.stat().st_size for shot in shots)):
            print(log[-1200:])
            raise SystemExit(f"Tea checks failed. Inspect {base / (phase + '.log')} and {len(shots)} screenshots.")
    print("TEA_REOPEN_PASS initial=5 reopen=0 quests=2 screenshots=9", flush=True)


if __name__ == "__main__":
    main()
