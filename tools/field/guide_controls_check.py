"""Check handbook shortcuts, search and pin dispatch against a packaged 1.21.1 build."""

import argparse
import os
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile

from practice_checks import find_jdk
from reserve_checks import run


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
PACKAGE = "com.abyssredemption.absmod."
CHECKS = ("client.GuideSearchTest", "client.GuideShortcutCheck", "commission.PinButtonCheck")


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--jar", type=Path, required=True)
    args = cli.parse_args()
    target = args.jar.resolve(strict=True)
    with ZipFile(target) as jar:
        for name in ("client.GuideSearch", "client.GuideShortcut", "commission.JourneyPinAction"):
            jar.getinfo((PACKAGE + name).replace(".", "/") + ".class")
        for name in CHECKS:
            if (PACKAGE + name).replace(".", "/") + ".class" in jar.namelist():
                cli.error("Verification class in release " + name)
    dev = ROOT / "1.21.1NeoForge/build/moddev"
    libraries = (dev / "clientLegacyClasspath.txt").read_text(encoding="utf-8-sig").splitlines()
    runtime = dev / "artifacts/neoforge-21.1.265.jar"
    if not runtime.is_file() or any("classes/java/main" in Path(item).as_posix() for item in libraries):
        cli.error("Expected ModDev libraries without development classes")
    javac, java = find_jdk()
    output = ROOT / "build"
    output.mkdir(exist_ok=True)
    with TemporaryDirectory(dir=output, prefix="guide-check-") as directory:
        work = Path(directory)
        sources = [HERE / (name.split(".")[-1] + ".java") for name in CHECKS]
        cp = os.pathsep.join(map(str, (work, target, runtime, *libraries)))
        run(javac, ["--release", "21", "-encoding", "UTF-8", "-proc:none", "-cp", cp,
                    "-d", work, *sources], work)
        for name in CHECKS:
            run(java, ["-ea", "-Xmx256m", "-cp", cp, PACKAGE + name], work)


if __name__ == "__main__":
    main()
