"""Exercise solo Nether seal storage and exchange against the production code in a disposable JVM."""

import argparse
import os
from pathlib import Path
import tempfile
from zipfile import ZipFile

from practice_checks import find_jdk
from reserve_checks import run


ROOT = Path(__file__).resolve().parents[2]
MODULE = ROOT / "1.21.1NeoForge"
PACKAGE = Path("com/abyssredemption/absmod/boss")
TEST = MODULE / "src/netherechochecks/java" / PACKAGE / "NetherEchoesCheck.java"
SOURCE = ROOT / "common/src/minecraft1211/java" / PACKAGE / "NetherEchoes.java"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    target = parser.add_mutually_exclusive_group()
    target.add_argument("--jar", type=Path, help="Read the production classes from this release JAR.")
    target.add_argument("--classes", type=Path, help="Compiled 1.21.1 dependencies for a source check.")
    parser.add_argument("--moddev", type=Path, default=MODULE / "build/moddev", help="ModDev output directory.")
    parser.add_argument("--player", type=Path, action="append", default=[], metavar="OLD_PLAYER_DAT",
                        help="Optionally verify a closed pre-0.49 player backup in memory. Repeat for more files.")
    args = parser.parse_args()
    base = (args.jar or args.classes or MODULE / "build/classes/java/main").resolve()
    if not (base.is_file() if args.jar else base.is_dir()):
        parser.error(f"Missing {'release JAR' if args.jar else 'compiled dependencies'} at {base}")
    inputs = [TEST]
    if args.jar:
        with ZipFile(base) as jar:
            files = set(jar.namelist())
            for name in ("NetherEchoes", "NetherEchoes$Snapshot", "NetherEchoes$Outcome", "GuardianKind"):
                if (PACKAGE / (name + ".class")).as_posix() not in files:
                    parser.error(f"Missing {name} in {base}")
            if (PACKAGE / "NetherEchoesCheck.class").as_posix() in files:
                parser.error("Offline checks must not be shipped")
    else:
        inputs.append(SOURCE)
    moddev = args.moddev.resolve()
    libraries = moddev / "clientLegacyClasspath.txt"
    runtime = moddev / "artifacts/neoforge-21.1.265.jar"
    players = [path.resolve() for path in args.player]
    for path in [*inputs, libraries, runtime, *players]:
        if not path.is_file():
            parser.error(f"Missing input {path}")
    dependencies = libraries.read_text(encoding="utf-8-sig").splitlines()
    if any("classes/java/main" in item.replace("\\", "/") for item in dependencies):
        parser.error("Unexpected development classes in the ModDev runtime")

    javac, java = find_jdk()
    parent = ROOT / "build"
    parent.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=parent, prefix="nether-echo-checks-") as directory:
        work = Path(directory)
        cp = os.pathsep.join(map(str, [work, base, runtime, *dependencies]))
        print("NETHER_ECHO_INPUT", base if args.jar else SOURCE, flush=True)
        run(javac, ["--release", "21", "-encoding", "UTF-8", "-proc:none", "-Xlint:all,-path,-classfile",
                    "-Werror", "-cp", cp, "-d", work, *inputs], work)
        main_class = ".".join((*PACKAGE.parts, "NetherEchoesCheck"))
        run(java, ["-ea", "-Xmx384m", "-XX:ActiveProcessorCount=2", "-cp", cp, main_class, *players], work)


if __name__ == "__main__":
    main()
