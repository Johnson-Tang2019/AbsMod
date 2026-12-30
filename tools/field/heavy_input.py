"""Exercise the packaged 1.21.1 client through its keyboard and mouse handlers in a disposable world."""

import argparse
import json
from pathlib import Path
import re
import shutil
import time

import run
from ore_mining import java_tools
from verify import check, read_table


BASE = run.ROOT / "build/season46/input-qa"
BASELINE = "745f66753ff5f34bd596fc4753f53c67b0e74b26db877784246cd4745c004884"


def launch(args, base, guns, digest):
    java_tools()
    run.TESTS = BASE
    libs, classes, resources = run.prepare("heavyinput", base, args.jar)
    check(run.digest(base / "mods" / args.jar.name) == digest, "JAR changed during setup")
    run.write(base / "config/fml.toml", "earlyWindowControl = false\n")
    toml = resources / "META-INF/neoforge.mods.toml"
    mixins = ["HiddenWindowMixin", "LocalCursorMixin"]
    if args.modifiers:
        mixins.append("ModifierStateMixin")
    run.write(toml, run.read(toml) + '[[mixins]]\nconfig="absfield.input.json"\n')
    run.write(resources / "absfield.input.json", json.dumps({
        "required": True, "minVersion": "0.8", "package": "test.local.absfield.mixin",
        "compatibilityLevel": "JAVA_21", "client": mixins, "injectors": {"defaultRequire": 1},
    }, indent=2) + "\n")
    if args.compile_only:
        return
    if not guns:
        tacz, = (base / "mods").glob("tacz-*.jar")
        profile = read_table(base / "profile.json")
        check(tacz.resolve() == tacz and profile.pop(tacz.name) == run.digest(tacz), "Unexpected isolated TaCZ path")
        tacz.rename(base / (tacz.name + ".disabled"))
        run.write(base / "profile.json", json.dumps(profile, indent=2) + "\n")
    run.write(base / "options.txt", run.read(base / "options.txt") + "guiScale:3\n")
    world = "absmod-heavy-input-" + base.name
    for reopen in ((False,) if args.modifiers else (False, True)):
        props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.inputField=" + world,
                 "-Dabsmod.inputModifiers=" + str(args.modifiers).lower(),
                 "-Dabsmod.inputBaseline=" + str(args.baseline).lower(),
                 "-Dabsmod.inputGuns=" + str(guns).lower(), "-Dabsmod.inputReopen=" + str(reopen).lower()]
        code, log = run.launch_client(base, libs, classes, resources, props, args.timeout)
        for line in log.splitlines():
            if re.match(r"INPUT_(START|CASE|DAMAGE|MODE|CHAT|NOTICE|SCREEN|BREAK|RELOADED|COMPLETE|FAIL) ", line):
                print(line, flush=True)
        check(code == 0 and "INPUT_FAIL " not in log and "INPUT_COMPLETE " in log, f"See {base / 'qa.log'}")
        if not reopen and not args.modifiers:
            shutil.copy2(base / "qa.log", base / "first.log")
            shutil.copy2(base / "options.txt", base / "first-options.txt")
            shutil.copytree(base / "saves" / world / "playerdata", base / "first-playerdata")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, required=True)
    parser.add_argument("--without-guns", action="store_true")
    parser.add_argument("--modifiers", action="store_true", help="Extra chord and switch cases with local modifier emulation")
    parser.add_argument("--baseline", action="store_true", help="Only compare against the recorded 0.45.0 JAR")
    parser.add_argument("--timeout", type=int, default=360)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--compile-only", action="store_true")
    mode.add_argument("--verify", metavar="SESSION")
    args = parser.parse_args()
    guns = not args.without_guns
    check(not args.modifiers or guns, "Use the modifier profile with TaCZ")
    args.jar = args.jar.resolve(strict=True)
    digest = run.digest(args.jar)
    check((digest == BASELINE) == args.baseline, "Use --baseline only with the 0.45.0 release")
    stamp = args.verify or str(time.time_ns() // 1_000_000)
    check(re.fullmatch(r"[0-9]{13}", stamp), "Use a numeric QA session")
    base = BASE / stamp
    check(base.resolve() == base, "Unexpected test directory")
    if not args.verify:
        launch(args, base, guns, digest)
    if not args.compile_only:
        from heavy_input_check import verify
        # A later build can replace the original path while this isolated client runs.
        jar = args.jar if args.verify else base / "mods" / args.jar.name
        verify(base, jar, guns, args.baseline, bool(args.verify), args.modifiers)


if __name__ == "__main__":
    main()
