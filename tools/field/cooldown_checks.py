"""Check mastery cooldown NBT and expiry offline. No player save, game or network is used."""

import argparse
import os
from pathlib import Path
import tempfile

from practice_checks import find_jdk
from reserve_checks import run


ROOT = Path(__file__).resolve().parents[2]
MODULE = ROOT / "1.21.1NeoForge"
PACKAGE = Path("com/abyssredemption/absmod")
CHECK = MODULE / "src/cooldownchecks/java" / PACKAGE / "growth/CooldownDataCheck.java"
SOURCE = ROOT / "common/src/minecraft1211/java" / PACKAGE / "growth/MasteryCombat.java"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, help="Use this candidate jar instead of the current mastery source.")
    parser.add_argument("--classes", type=Path, default=MODULE / "build/classes/java/main")
    parser.add_argument("--moddev", type=Path, default=MODULE / "build/moddev")
    args = parser.parse_args()
    moddev = args.moddev.resolve()
    libraries = moddev / "clientLegacyClasspath.txt"
    runtime = moddev / "artifacts/neoforge-21.1.265.jar"
    if not libraries.is_file() or not runtime.is_file():
        parser.error("Prepare the 1.21.1NeoForge ModDev dependencies or supply --moddev.")
    target = (args.jar or args.classes).resolve()
    if not (target.is_file() if args.jar else target.is_dir()):
        parser.error(f"Missing jar or compiled dependencies: {target}")
    javac, java = find_jdk()
    sources = [CHECK] if args.jar else [CHECK, SOURCE]
    output = ROOT / "build"
    output.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="cooldown-checks-", dir=output) as folder:
        work = Path(folder)
        deps = [work, target, runtime, *libraries.read_text(encoding="utf-8-sig").splitlines()]
        cp = os.pathsep.join(map(str, deps))
        print("COOLDOWN_INPUT", target if args.jar else SOURCE, flush=True)
        run(javac, ["--release", "21", "-encoding", "UTF-8", "-proc:none", "-cp", cp,
                    "-d", work, *sources], work)
        run(java, ["-cp", cp, "com.abyssredemption.absmod.growth.CooldownDataCheck"], work)


if __name__ == "__main__":
    main()
