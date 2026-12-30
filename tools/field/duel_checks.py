"""Check duel save data, all four timing windows and both guardian journal languages offline."""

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
CHECKS = MODULE / "src/duelchecks/java" / PACKAGE
SOURCES = ROOT / "common/src/minecraft1211/java" / PACKAGE
NAMES = ("DuelRecords", "DuelRanged", "DuelWindow", "DuelJournal")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    target = parser.add_mutually_exclusive_group()
    target.add_argument("--jar", type=Path, help="Check shipped classes and language files in this release JAR.")
    target.add_argument("--classes", type=Path, help="Compiled dependencies for a source run. Defaults to the ModDev classes.")
    parser.add_argument("--moddev", type=Path, default=MODULE / "build/moddev", help="ModDev output directory.")
    parser.add_argument("--player", action="append", type=Path, default=[], metavar="OLD_PLAYER_DAT",
                        help="Optionally read one closed pre-duel player backup in memory. Repeat for more files.")
    args = parser.parse_args()

    moddev = args.moddev.resolve()
    libraries = moddev / "clientLegacyClasspath.txt"
    runtime = moddev / "artifacts/neoforge-21.1.265.jar"
    resources = moddev / "artifacts/neoforge-21.1.265-client-extra-aka-minecraft-resources.jar"
    base = (args.jar or args.classes or MODULE / "build/classes/java/main").resolve()
    if not (base.is_file() if args.jar else base.is_dir()):
        parser.error(f"Missing {'packaged mod' if args.jar else 'compiled dependencies'} at {base}")
    sources = [CHECKS / (name + "Check.java") for name in NAMES]
    if not args.jar:
        sources.extend(SOURCES / (name + ".java") for name in NAMES)
        sources.append(SOURCES.parent / "network/DuelHintPayload.java")
    players = [p.resolve() for p in args.player]
    for source in [*sources, *players, runtime, resources, libraries]:
        if not source.is_file():
            parser.error(f"Missing input {source}")
    dependencies = libraries.read_text(encoding="utf-8-sig").splitlines()
    if any("classes/java/main" in item.replace("\\", "/") for item in dependencies):
        parser.error("Unexpected development classes on the test classpath")

    javac, java = find_jdk()
    output = ROOT / "build"
    output.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=output, prefix="duel-checks-") as folder:
        work = Path(folder)
        lang = MODULE / "src/main/language"
        if args.jar:
            lang = work / "language"
            lang.mkdir()
            with ZipFile(base) as jar:
                for name in NAMES:
                    if (PACKAGE / (name + ".class")).as_posix() not in jar.namelist():
                        parser.error(f"Missing {name} in {base}")
                if (PACKAGE.parent / "network/DuelHintPayload$Cue.class").as_posix() not in jar.namelist():
                    parser.error(f"Missing duel hints in {base}")
                for locale in ("zh_cn.json", "en_us.json"):
                    (lang / locale).write_bytes(jar.read("assets/absmod/lang/" + locale))
        cp = os.pathsep.join(map(str, [work, base, runtime, *dependencies]))
        print("DUEL_CHECK_INPUT", base if args.jar else SOURCES, flush=True)
        run(javac, ["--release", "21", "-encoding", "UTF-8", "-proc:none", "-cp", cp,
                    "-d", work, *sources], work)
        extra = {"DuelRecords": players, "DuelJournal": [resources, lang]}
        for name in NAMES:
            main_class = ".".join((*PACKAGE.parts, name + "Check"))
            run(java, ["-ea", "-cp", cp, main_class, *extra.get(name, ())], work)


if __name__ == "__main__":
    main()
