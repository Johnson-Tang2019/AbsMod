"""Check personal geology rules and real NBT round trips without launching a world."""

import argparse
import os
from pathlib import Path
import subprocess
import tempfile

from practice_checks import find_jdk


ROOT = Path(__file__).resolve().parents[2]
MODULE = ROOT / "1.21.1NeoForge"
PACKAGE = Path("com/abyssredemption/absmod/survey")
CHECKS = MODULE / "src/geologychecks/java" / PACKAGE
SOURCE = ROOT / "common/src/minecraft1211/java" / PACKAGE


def run(tool, params, work):
    # An argument file avoids the Windows command-length limit for ModDev's legacy classpath.
    arguments = work / "java-args.txt"
    lines = []
    for value in params:
        text = str(value).replace("\\", "/")
        if any(char in text for char in '"\r\n'):
            raise ValueError(f"Unsupported JVM argument {text!r}")
        lines.append(f'"{text}"')
    arguments.write_text("\n".join(lines) + "\n", encoding="utf-8")
    subprocess.run([tool, "@" + str(arguments)], timeout=60, check=True, cwd=work)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, help="Check classes from a 1.21.1 candidate instead of sources.")
    parser.add_argument("--moddev", type=Path, default=MODULE / "build/moddev",
                        help="Existing ModDev output with the 21.1.265 game classes and client classpath.")
    args = parser.parse_args()
    moddev = args.moddev.resolve()
    libraries = moddev / "clientLegacyClasspath.txt"
    runtime = moddev / "artifacts/neoforge-21.1.265.jar"
    if not libraries.is_file() or not runtime.is_file():
        parser.error("Prepare the 1.21.1NeoForge ModDev dependencies first or specify --moddev.")
    sources = [CHECKS / f"{name}.java" for name in ("GeologyCheck", "GeologyLedgerCheck")]
    dependencies = [runtime, *libraries.read_text(encoding="utf-8-sig").splitlines()]
    if args.jar:
        dependencies.insert(0, args.jar.resolve())
    else:
        sources.extend(SOURCE / f"{name}.java" for name in ("GeologyNotes", "GeologyLedger"))
    for path in [*sources, *dependencies]:
        if not Path(path).is_file():
            parser.error(f"Missing input {path}")
    javac, java = find_jdk()
    output = ROOT / "build"
    output.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="geology-checks-", dir=output) as directory:
        work = Path(directory)
        cp = os.pathsep.join(str(path) for path in [work, *dependencies])
        print("GEOLOGY_INPUT", args.jar.resolve() if args.jar else SOURCE, flush=True)
        run(javac, ["--release", "21", "-encoding", "UTF-8", "-proc:none", "-cp", cp,
                    "-d", work, *sources], work)
        for name in ("GeologyCheck", "GeologyLedgerCheck"):
            run(java, ["-cp", cp, f"com.abyssredemption.absmod.survey.{name}"], work)


if __name__ == "__main__":
    main()
