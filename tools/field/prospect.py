"""Check the Vein Lens on a real client with controlled specimens and an isolated save restart."""

import argparse
from pathlib import Path
import re
import time

import run as field


INITIAL = {"chest", "quiet", "wait", "mode", "cherry", "rose", "deep"}
REOPEN = {"surface", "ember", "tide", "return"}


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
    base = field.TESTS / "prospect" / stamp
    libs, classes, resources = field.prepare("prospect", base, options.jar)
    if options.compile_only:
        return
    settings = field.read(base / "options.txt").replace("lang:zh_cn", "lang:" + options.lang)
    field.write(base / "options.txt", settings + "guiScale:3\n")
    props = [f"-Dabsmod.prospectField=absmod-prospect-{stamp}", f"-Dabsmod.testLocale={options.lang}"]
    if options.compact:
        props.append("-Dabsfield.compact=true")
    deadline = None
    for phase in ("initial", "reopen"):
        first = phase == "initial"
        launch = props + [f"-Dabsmod.prospectReopen={str(not first).lower()}"]
        code, log = field.launch_client(base, libs, classes, resources, launch, options.timeout)
        (base / "qa.log").rename(base / (phase + ".log"))
        (base / "launch.args").rename(base / (phase + ".args"))
        for line in log.splitlines():
            if re.match(r"(FIELD_(PASS|FAIL)|LENS_(NO_LOAD|RESULT))\b", line):
                print(line, flush=True)
        files = list((base / "screenshots").glob("lens-*.png"))
        shots = {f.stem.removeprefix("lens-") for f in files if f.stat().st_size}
        expected = INITIAL if first else INITIAL | REOPEN
        complete = re.search(rf"(?m)^FIELD_PASS prospect={phase} saved=(\d+)\b", log)
        if (code or re.search(r"(?m)^FIELD_FAIL\b", log) or not complete
                or (first and "LENS_NO_LOAD missing=9 changed=0" not in log)
                or (not first and complete[1] != deadline)
                or len(re.findall(r"(?m)^LENS_RESULT signal ", log)) != (3 if first else 4)
                or shots != expected):
            print(log[-1200:])
            raise SystemExit(f"Lens checks failed. Inspect {base / (phase + '.log')} and {len(shots)} screenshots.")
        deadline = complete[1]
    print("LENS_REOPEN_PASS signals=7 dimensions=3 screenshots=11", flush=True)


if __name__ == "__main__":
    main()
