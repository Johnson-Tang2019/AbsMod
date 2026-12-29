"""Run the four-role Homecoming ledger checks against an actual candidate JAR without a game process."""
import argparse
import os
from pathlib import Path
import tempfile
from zipfile import ZipFile

from geology_checks import MODULE, PACKAGE, ROOT, find_jdk, run


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, required=True)
    parser.add_argument("--moddev", type=Path, default=MODULE / "build/moddev")
    args = parser.parse_args()
    jar = args.jar.resolve()
    with ZipFile(jar) as archive:
        for name in ("Homecoming", "HomecomingLedger"):
            if (PACKAGE / f"{name}.class").as_posix() not in archive.namelist():
                parser.error(f"Missing {name} in {jar}")
    md = args.moddev.resolve()
    sources = MODULE / "src/homecomingchecks/java" / PACKAGE / "HomecomingCheck.java"
    dependencies = [jar, md / "artifacts/neoforge-21.1.265.jar",
                    *(md / "clientLegacyClasspath.txt").read_text(encoding="utf-8-sig").splitlines()]
    for path in [sources, *dependencies]:
        if not Path(path).is_file():
            parser.error(f"Missing input {path}")
    javac, java = find_jdk()
    output = ROOT / "build/season45/recovery"
    output.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="checks-", dir=output) as directory:
        work = Path(directory)
        cp = os.pathsep.join(map(str, (work, *dependencies)))
        print("HOMECOMING_INPUT", jar, flush=True)
        run(javac, ["--release", "21", "-encoding", "UTF-8", "-proc:none", "-cp", cp,
                    "-d", work, sources], work)
        run(java, ["-cp", cp, "com.abyssredemption.absmod.survey.HomecomingCheck"], work)


if __name__ == "__main__":
    main()
