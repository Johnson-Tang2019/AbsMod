"""Exercise the solo blade lessons and combat input timing without a Minecraft process."""

import argparse
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile


ROOT = Path(__file__).resolve().parents[2]
PACKAGE = Path("com/abyssredemption/absmod/combat")
TEST = ROOT / "1.21.1NeoForge/src/practicechecks/java" / PACKAGE / "PracticeCourseCheck.java"
COMBAT = ROOT / "common/src/minecraft1211/java" / PACKAGE
CLASSES = ("AttackCadence", "AttackInputSession", "AttackInputTracker", "CombatProbeSettings", "PracticeCourse")


def find_jdk():
    suffix = ".exe" if os.name == "nt" else ""
    home = os.environ.get("JAVA_HOME")
    folders = [Path(home.strip('"')) / "bin"] if home else []
    if os.name == "nt":
        folders.append(Path(os.environ.get("ProgramFiles", "C:/Program Files")) / "Java/jdk-21/bin")
    if found := shutil.which("javac"):
        folders.append(Path(found).resolve().parent)
    for folder in folders:
        javac, java = (folder / (tool + suffix) for tool in ("javac", "java"))
        if not (javac.is_file() and java.is_file()):
            continue
        version = subprocess.run([javac, "-version"], capture_output=True, timeout=10)
        match = re.search(rb"javac (\d+)", version.stdout + version.stderr)
        if version.returncode == 0 and match and int(match[1]) >= 21:
            print(f"PRACTICE_JDK {folder} release=21", flush=True)
            return javac, java
    raise SystemExit("Set JAVA_HOME to JDK 21 or later with both javac and java.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, help="Read shipped combat classes directly from a 1.21.1 candidate JAR.")
    args = parser.parse_args()
    files = [TEST]
    if args.jar:
        files.append(args.jar.resolve())
    else:
        files.extend(COMBAT / (name + ".java") for name in CLASSES)
    for path in files:
        if not path.is_file():
            parser.error(f"Missing input {path}")
    javac, java = find_jdk()
    build = ROOT / "build"
    build.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="practice-checks-", dir=build) as output:
        classpath = os.pathsep.join([output, str(files[-1])]) if args.jar else output
        sources = [TEST] if args.jar else files
        print("PRACTICE_INPUT", files[-1] if args.jar else COMBAT, flush=True)
        subprocess.run([javac, "--release", "21", "-encoding", "UTF-8", "-proc:none",
                        "-classpath", classpath, "-d", output, *sources], check=True, timeout=60)
        subprocess.run([java, "-cp", classpath, "com.abyssredemption.absmod.combat.PracticeCourseCheck"],
                       check=True, timeout=30)


if __name__ == "__main__":
    main()
