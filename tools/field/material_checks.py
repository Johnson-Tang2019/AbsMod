"""Check the actual material guide navigation and packaged translations without launching Minecraft."""

import argparse
import json
import os
from pathlib import Path
import tempfile
from zipfile import ZipFile

from practice_checks import find_jdk
from reserve_checks import run


ROOT = Path(__file__).resolve().parents[2]
MODULE = ROOT / "1.21.1NeoForge"
PACKAGE = Path("com/abyssredemption/absmod/client")
UI = ("MaterialPages", "MaterialGuideScreen", "GuideCompanionCards", "SupplyPlanScreen", "TemperingScreen")
PAGES = (3, 4, 5, 6, 7, 8, 45, 65, 66, 77, 78, 92, 93, 108, 109, 110, 117, 119, 120, 151, 159,
         233, 234, 235, 236, 237, 238)


def languages(jar):
    keys = set()
    for locale in ("zh_cn", "en_us"):
        table = json.loads(jar.read("assets/absmod/lang/" + locale + ".json"))
        for page in PAGES:
            if not table.get(f"guide.absmod.page.{page}") or not table.get(f"guide.absmod.material.page.{page}"):
                raise ValueError(f"Missing {locale} material guide link {page}")
        labels = {key for key in table if key.startswith("guide.absmod.material.")}
        if keys and labels != keys:
            raise ValueError(f"Material guide label mismatch: {keys ^ labels}")
        keys = labels
        required = [f"guide.absmod.companion.{kind}.{id_}" for kind in ("hand", "use")
                    for id_ in ("cherries", "rose_gold")]
        required += ["guide.absmod.material." + name for name in
                     ("open", "compact", "back", "sources", "source", "previous", "next", "stale",
                      "price", "help", "tray", "tint")]
        sources = [key for key in table if key.startswith("mastery.absmod.plan.source.")]
        if len(sources) < 26 or not all(table.get(key, "").strip() for key in required + sources):
            raise ValueError(f"Missing {locale} ingredient sources or controls")
    print("MATERIAL_LOCALES_OK locales=2 articles=" + str(len(PAGES)), flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, help="Run on a packaged release, including the handbook translations.")
    parser.add_argument("--classes", type=Path, default=MODULE / "build/classes/java/main",
                        help="Existing dependencies for a source check.")
    parser.add_argument("--moddev", type=Path, default=MODULE / "build/moddev")
    args = parser.parse_args()
    inputs = [MODULE / "src/materialchecks/java" / PACKAGE / "MaterialGuideCheck.java",
              MODULE / "src/materialchecks/java" / PACKAGE.parent / "garden/SpringCreelCheck.java",
              MODULE / "src/materialchecks/java" / PACKAGE.parent / "garden/SupperOrderCheck.java",
              MODULE / "src/materialchecks/java" / PACKAGE.parent / "spirit/BondAdviceCheck.java",
              MODULE / "src/materialchecks/java" / PACKAGE.parent / "spirit/LedgerCheck.java"]
    if args.jar:
        with ZipFile(args.jar) as jar:
            for name in UI:
                jar.getinfo((PACKAGE / (name + ".class")).as_posix())
            jar.getinfo((PACKAGE.parent / "garden/SpringCreel.class").as_posix())
            jar.getinfo((PACKAGE.parent / "garden/SupperOrder.class").as_posix())
            jar.getinfo((PACKAGE.parent / "spirit/BondAdvice.class").as_posix())
            fixtures = tuple(p.stem + ".class" for p in inputs)
            if any(path.endswith(fixtures) for path in jar.namelist()):
                raise ValueError("Test class in release")
            languages(jar)
    else:
        inputs += [ROOT / "common/src/minecraft1211/java" / PACKAGE / (name + ".java") for name in UI]
        inputs.append(ROOT / "common/src/minecraft1211/java" / PACKAGE.parent / "garden/SpringCreel.java")
        inputs.append(ROOT / "common/src/minecraft1211/java" / PACKAGE.parent / "garden/SupperOrder.java")
        inputs.append(ROOT / "common/src/minecraft1211/java" / PACKAGE.parent / "spirit/BondAdvice.java")

    moddev = args.moddev.resolve()
    dependencies = (moddev / "clientLegacyClasspath.txt").read_text(encoding="utf-8-sig").splitlines()
    if any("classes/java/main" in item.replace("\\", "/") for item in dependencies):
        parser.error("Development output in ModDev dependencies")
    runtime = moddev / "artifacts/neoforge-21.1.265.jar"
    javac, java = find_jdk()
    work = ROOT / "build"
    work.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=work, prefix="materials-") as directory:
        path = Path(directory)
        cp = os.pathsep.join(map(str, [path, (args.jar or args.classes).resolve(), runtime, *dependencies]))
        run(javac, ["--release", "21", "-encoding", "UTF-8", "-proc:none", "-Xlint:all,-path,-classfile",
                    "-Werror", "-cp", cp, "-d", path, *inputs], path)
        run(java, ["-ea", "-Xmx384m", "-XX:ActiveProcessorCount=2", "-cp", cp,
                   ".".join((*PACKAGE.parts, "MaterialGuideCheck"))], path)


if __name__ == "__main__":
    main()
