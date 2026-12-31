"""Exercise two isolated inventory owners, calendar rollbacks and menu reopenings on loopback."""
import argparse
import json
from pathlib import Path
import re
import shutil
import time
from zipfile import ZipFile

import party
import run
from echo_party import SIDES, monitor
from ore_mining import java_tools
from verify import check

ROOT = run.ROOT
BASE = ROOT / "build/season54/bond-pair"
PACKAGE = Path("java/test/local/absfield")


def folder(session):
    check(re.fullmatch("[0-9]{13}", session), "Expected a 13-digit private session")
    base = BASE / session
    check(base.resolve() == base, "Linked profile")
    return base


def prepare(base, args):
    module = run.MOD
    source = module / "src/bondprivacyfield" / PACKAGE
    check(source.is_dir() and not base.exists(), "Use a fresh isolated profile")
    with ZipFile(args.jar) as jar:
        check("com/abyssredemption/absmod/spirit/BondAdvice.class" in jar.namelist(), "Missing advice implementation")
    fixture = base / "fixture"
    copy = fixture / "src/bondprivacyfield" / PACKAGE
    copy.mkdir(parents=True)
    for name in ("PrivacyStep.java", "PrivacyClient.java", "PrivacyHover.java", "PrivacyServer.java"):
        shutil.copy2(source / name, copy / name)
    shutil.copy2(module / "runtime-mods.json", fixture)
    mixins = Path("src/heavyinputfield") / PACKAGE / "mixin"
    (fixture / mixins).mkdir(parents=True)
    for name in ("LocalCursorMixin.java", "HiddenWindowMixin.java"):
        shutil.copy2(module / mixins / name, fixture / mixins)
    previous = run.TESTS
    try:
        run.MOD, run.TESTS = fixture, BASE
        _, classes, resources = run.prepare("bondprivacy", base, args.jar, private_window=True,
                                            mods_from=args.mods, quests_from=args.quests)
    finally:
        run.MOD, run.TESTS = module, previous
    return classes, resources


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    choice = parser.add_mutually_exclusive_group(required=True)
    choice.add_argument("--verify", nargs="+")
    choice.add_argument("--run", action="store_true")
    choice.add_argument("--compile-only", action="store_true")
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--quests", type=Path, default=ROOT / "quest-packs/ftb-1.21.1/config/ftbquests/quests")
    parser.add_argument("--mods", type=Path, default=ROOT / "build/season49/prepared-profile/mods")
    parser.add_argument("--timeout", type=int, default=420)
    args = parser.parse_args()
    if args.verify:
        from bond_privacy_check import verify
        for stamp in args.verify:
            verify(folder(stamp))
        return
    if not args.jar or not args.jar.is_file() or not args.quests.is_dir() or not args.mods.is_dir():
        parser.error("Supply the built jar, matching chapters and isolated dependencies")
    java_tools()
    base = folder(str(time.time_ns() // 1_000_000))
    classes, resources = prepare(base, args)
    if args.compile_only:
        print("BOND_COMPILED", base.name, flush=True)
        return
    args.matrix, args.profile, args.separate, args.unbound_sync = "pair", "bondprivacy", False, "off"
    party.setup(base, classes, resources, args)
    inputs = {}
    for side in SIDES:
        path = base / side / "launch.args"
        run.write(path, "-Dstdout.encoding=UTF-8\n-Dstderr.encoding=UTF-8\n" + run.read(path))
        quests = base / side / "config/ftbquests/quests"
        inputs[side] = {p.relative_to(quests).as_posix(): run.digest(p) for p in sorted(quests.rglob("*.snbt"))}
    run.write(base / "quest-inputs.json", json.dumps(inputs, indent=2) + "\n")
    monitor(base, args.timeout)
    from bond_privacy_check import verify
    verify(base, archive=True)


if __name__ == "__main__":
    main()
