"""Click both tempering entry points in a fresh 1.21.1 client and check actual FTB progress."""

import argparse
import json
from pathlib import Path
import re
import time

import run as field
import shader_profile


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--profile", choices=shader_profile.PROFILES, default="plain")
    parser.add_argument("--lang", choices=["zh_cn", "en_us"], default="zh_cn")
    parser.add_argument("--compact", action="store_true", help="Use a 320 by 240 logical viewport at GUI scale 3")
    parser.add_argument("--compile-only", action="store_true")
    parser.add_argument("--timeout", type=int, default=420)
    options = parser.parse_args()
    stamp = str(time.time_ns() // 1_000_000)
    field.TESTS = field.ROOT / "build/forge18"
    base = field.TESTS / "tempering" / stamp
    libs, classes, resources = field.prepare("tempering", base, options.jar)
    if options.compile_only:
        return
    shader_profile.configure(base, options.profile)
    field.write(base / "renderer.txt", options.profile + "\n")
    settings = field.read(base / "options.txt").replace("lang:zh_cn", "lang:" + options.lang)
    field.write(base / "options.txt", settings + "guiScale:3\n")
    properties = [f"-Dabsmod.temperingField=absmod-tempering-{stamp}", f"-Dabsmod.testLocale={options.lang}"]
    properties.append(f"-Dabsfield.pack={shader_profile.active_pack(options.profile)}")
    if options.compact:
        properties.append("-Dabsfield.compact=true")
    code, log = field.launch_client(base, libs, classes, resources, properties, options.timeout)
    for line in log.splitlines():
        if re.match(r"FIELD_(PASS|FAIL|RESULT|RENDER)\b", line):
            print(line, flush=True)
    if code or re.search(r"(?m)^FIELD_FAIL\b", log) or not re.search(
            r"(?m)^FIELD_PASS tempering\b", log):
        print(log[-1600:])
        raise SystemExit(f"Tempering UI check failed, inspect {base / 'qa.log'}")
    shader_profile.verify_tempering(base, json.loads(field.read(base / "profile.json")), log)


if __name__ == "__main__":
    main()
