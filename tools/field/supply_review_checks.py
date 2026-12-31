"""Exercise the 1.21.1 supply review logic and vanilla menu packet codec without starting a game."""

import argparse
import json
import os
from pathlib import Path
import re
import tempfile
from zipfile import ZipFile

from practice_checks import find_jdk
from reserve_checks import run


ROOT = Path(__file__).resolve().parents[2]
MODULE = ROOT / "1.21.1NeoForge"
PACKAGE = Path("com/abyssredemption/absmod/growth")


def languages(jar):
    fields = {
        "resume": ["%s"], "next": ["%s"], "resume_tip": [], "preview": ["%1$s", "%2$s", "%3$s"],
        "original": [], "old_gap": [], "paid": [], "resume_help": [], "finished": [],
        "hud.multiple": [], "hud.partial": ["%s"], "hud.reached": ["%s"], "hud.final": ["%s"],
    }
    for locale in ("zh_cn", "en_us"):
        table = json.loads(jar.read(f"assets/absmod/lang/{locale}.json"))
        for key, expected in fields.items():
            text = table["supply.absmod." + key]
            if not text.strip() or sorted(re.findall(r"%(?:[0-9]+\$)?s", text)) != expected:
                raise ValueError(f"Invalid {locale} review label {key}")
        if ("接续" if locale == "zh_cn" else "Resume") not in table["guide.absmod.page.159"]:
            raise ValueError(f"Missing {locale} resume instructions")
    print("SUPPLY_REVIEW_LABELS_PASS locales=2 labels=13 page=159", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, help="Check the packaged mod and both locales.")
    parser.add_argument("--classes", type=Path, default=MODULE / "build/classes/java/main")
    parser.add_argument("--moddev", type=Path, default=MODULE / "build/moddev")
    options = parser.parse_args()
    inputs = [MODULE / "src/supplychecks/java" / PACKAGE / "SupplyReviewCheck.java"]
    if options.jar:
        with ZipFile(options.jar) as jar:
            for name in ("SupplyReview", "SupplyPlan", "TemperingMenu"):
                jar.getinfo((PACKAGE / (name + ".class")).as_posix())
            if any(name.endswith(("SupplyReviewCheck.class", "SupplyReviewProbe.class")) for name in jar.namelist()):
                raise ValueError("Test class in release")
            languages(jar)
    else:
        inputs += [ROOT / "common/src/minecraft1211/java" / PACKAGE / (name + ".java")
                   for name in ("SupplyPlan", "SupplyReview", "TemperingMenu")]

    moddev = options.moddev.resolve()
    deps = (moddev / "clientLegacyClasspath.txt").read_text(encoding="utf-8-sig").splitlines()
    if any("classes/java/main" in item.replace("\\", "/") for item in deps):
        parser.error("Development output in ModDev dependencies")
    runtime = moddev / "artifacts/neoforge-21.1.265.jar"
    javac, java = find_jdk()
    work = ROOT / "build"
    work.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=work, prefix="supply-review-") as directory:
        path = Path(directory)
        cp = os.pathsep.join(map(str, [path, (options.jar or options.classes).resolve(), runtime, *deps]))
        run(javac, ["--release", "21", "-encoding", "UTF-8", "-proc:none", "-Xlint:all,-path,-classfile",
                    "-Werror", "-cp", cp, "-d", path, *inputs], path)
        run(java, ["-ea", "-Xmx384m", "-XX:ActiveProcessorCount=2", "-cp", cp,
                   ".".join((*PACKAGE.parts, "SupplyReviewCheck"))], path)


if __name__ == "__main__":
    main()
