"""Check reserve choices, charge lifetime and Minecraft NBT without launching a world."""

import argparse
import os
from pathlib import Path
import subprocess
import tempfile

from practice_checks import find_jdk


ROOT = Path(__file__).resolve().parents[2]
MODULE = ROOT / "1.21.1NeoForge"
PACKAGE = Path("com/abyssredemption/absmod/growth")
CHECKS = MODULE / "src/reservechecks/java" / PACKAGE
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
    parser.add_argument("--classes", type=Path, default=MODULE / "build/classes/java/main",
                        help="Existing compiled common dependencies for a source check.")
    parser.add_argument("--moddev", type=Path, default=MODULE / "build/moddev",
                        help="Existing ModDev output with the 21.1.265 game classes and client classpath.")
    args = parser.parse_args()
    moddev = args.moddev.resolve()
    libraries = moddev / "clientLegacyClasspath.txt"
    runtime = moddev / "artifacts/neoforge-21.1.265.jar"
    if not libraries.is_file() or not runtime.is_file():
        parser.error("Prepare the 1.21.1NeoForge ModDev dependencies first or specify --moddev.")
    sources = [CHECKS / "ReserveArtCheck.java"]
    dependencies = [runtime, *libraries.read_text(encoding="utf-8-sig").splitlines()]
    if args.jar:
        dependencies.insert(0, args.jar.resolve())
    else:
        if not args.classes.is_dir():
            parser.error("Compile the current 1.21.1 target first, or supply --jar.")
        dependencies.insert(0, args.classes.resolve())
        sources.append(SOURCE / "ReserveArts.java")
    for path in [*sources, *[p for p in dependencies if p != args.classes.resolve()]]:
        if not Path(path).is_file():
            parser.error(f"Missing input {path}")
    javac, java = find_jdk()
    output = ROOT / "build"
    output.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="reserve-checks-", dir=output) as directory:
        work = Path(directory)
        cp = os.pathsep.join(str(path) for path in [work, *dependencies])
        print("RESERVE_INPUT", args.jar.resolve() if args.jar else SOURCE, flush=True)
        run(javac, ["--release", "21", "-encoding", "UTF-8", "-proc:none", "-cp", cp,
                    "-d", work, *sources], work)
        run(java, ["-cp", cp, "com.abyssredemption.absmod.growth.ReserveArtCheck"], work)


if __name__ == "__main__":
    main()
