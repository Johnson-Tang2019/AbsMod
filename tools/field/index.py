"""Test handbook search, local page notes and unaffected journal links in a new client profile."""

import argparse
import json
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
    base = field.TESTS / "index" / stamp
    libs, classes, resources = field.prepare("index", base, options.jar)
    if options.compile_only:
        return
    settings = field.read(base / "options.txt").replace("lang:zh_cn", "lang:" + options.lang)
    field.write(base / "options.txt", settings + "guiScale:3\n")
    props = [f"-Dabsmod.indexField=absmod-index-{stamp}", f"-Dabsmod.testLocale={options.lang}"]
    if options.compact:
        props.append("-Dabsfield.compact=true")
    code, log = field.launch_client(base, libs, classes, resources, props, options.timeout)
    for line in log.splitlines():
        if re.match(r"FIELD_(PASS|FAIL|RESULT)\b", line):
            print(line, flush=True)
    pictures = sorted((base / "screenshots").glob("*.png"))
    if (code or re.search(r"(?m)^FIELD_FAIL\b", log) or not re.search(r"(?m)^FIELD_PASS index\b", log)
            or len(pictures) != 13 or any(not shot.stat().st_size for shot in pictures)):
        print(log[-1600:])
        raise SystemExit(f"Handbook checks failed. Inspect {base / 'qa.log'} and {len(pictures)} screenshots.")
    notes = json.loads(field.read(base / "config/absmod-guide.json"))
    if notes != {"last": 128, "stars": [117]}:
        raise SystemExit(f"Unexpected page notes. Inspect {base / 'config/absmod-guide.json'}")
    print("INDEX_NOTES_PASS last=128 stars=117", flush=True)


if __name__ == "__main__":
    main()
