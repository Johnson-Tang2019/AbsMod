"""Check pollination, old fruit states and tasting against 1.21.1 sources or a packaged mod. No world is opened."""

import argparse
import json
import os
from pathlib import Path
import tempfile
from zipfile import ZipFile

from practice_checks import find_jdk
from reserve_checks import run


ROOT = Path(__file__).resolve().parents[2]
PACKAGE = Path("com/abyssredemption/absmod")
CHECKS = ROOT / "1.21.1NeoForge/src/orchardchecks/java" / PACKAGE
TESTS = ("block/PollinationRulesCheck", "block/PollinationStateCheck", "garden/OrchardServingCheck")
COMMON = ("block/PollinationRules", "block/CherryPollination", "block/HangingCherriesBlock",
          "garden/OrchardServing", "garden/OrchardSeason")
PLATFORM = "neoforge/orchard/OrchardPollinationEvents"
GOALS = ("gather", "pair", "pick", "cordial", "tart", "spring")


def require(condition, reason):
    if not condition:
        raise ValueError(reason)


def orchard_data(read):
    # Check all block state combinations, including states normally reached only by loading a saved world.
    parts = read("assets/absmod/blockstates/hanging_cherries.json")["multipart"]
    for age in range(4):
        for pollen in ("false", "true"):
            state = {"age": str(age), "pollinated": pollen}
            models = [part["apply"]["model"] for part in parts
                      if all(state.get(prop) == value for prop, value in part.get("when", {}).items())]
            expected = [f"absmod:block/hanging_cherries_{age}"]
            if pollen == "true":
                expected.append(f"absmod:block/orchard/extra_cherry_{age}")
            require(sorted(models) == sorted(expected), f"Unexpected model selection for {state}: {models}")
            for name in models:
                model = read("assets/absmod/models/" + name.split(":", 1)[1] + ".json")
                require(model.get("elements"), f"Empty fruit model {name}")

    # A broken ripe cluster keeps its old drop. The bonus only belongs to the server's hand harvest.
    pools = read("data/absmod/loot_table/blocks/hanging_cherries.json")["pools"]
    require(len(pools) == 1 and pools[0]["rolls"] == 1 and not pools[0].get("functions")
            and pools[0]["entries"] == [{"type": "minecraft:item", "name": "absmod:dew_cherries"}],
            "Breaking a branch must not grant hand-harvest loot")
    states = [entry for entry in pools[0]["conditions"] if entry["condition"] == "minecraft:block_state_property"]
    require(len(states) == 1 and states[0]["block"] == "absmod:hanging_cherries"
            and states[0]["properties"] == {"age": "3"}, "Breaking should depend on ripeness alone")

    labels = {f"orchard.absmod.{choice}" for choice in ("collect", "cancel", "need_bud", "already", "ripe",
                                                        "too_far", "pollinate", "harvest", "basket.ready",
                                                        "basket.cordial", "basket.tart", "basket.spring")}
    for goal in GOALS:
        adv = read(f"data/absmod/advancement/progression/orchard/{goal}.json")
        require(adv["criteria"] == {"complete": {"trigger": "minecraft:impossible"}},
                f"Unexpected automatic or missing completion trigger for {goal}")
        for field in ("title", "description"):
            key = f"advancement.absmod.orchard.{goal}.{field}"
            require(adv["display"][field]["translate"] == key, f"Wrong translation key for {goal}.{field}")
            labels.add(key)
    for locale in ("zh_cn", "en_us"):
        language = read(f"assets/absmod/lang/{locale}.json")
        for key in labels:
            require(language.get(key, "").strip() and language[key] != key, f"{locale}: missing {key}")
    print(f"ORCHARD_DATA_OK combinations=8 goals={len(GOALS)} labels={len(labels)} locales=2", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    target = parser.add_mutually_exclusive_group()
    target.add_argument("--jar", type=Path, help="Load production classes and resources exclusively from this mod.")
    target.add_argument("--classes", type=Path, help="Existing ModDev dependencies for a source check.")
    parser.add_argument("--project", type=Path, default=ROOT, help="Checkout containing the 1.21.1 module.")
    parser.add_argument("--moddev", type=Path, help="Override the module's build/moddev directory.")
    args = parser.parse_args()
    project = args.project.resolve()
    module = project / "1.21.1NeoForge"
    moddev = (args.moddev or module / "build/moddev").resolve()
    libraries = moddev / "clientLegacyClasspath.txt"
    runtime = moddev / "artifacts/neoforge-21.1.265.jar"
    base = (args.jar or args.classes or module / "build/classes/java/main").resolve()
    if not (base.is_file() if args.jar else base.is_dir()):
        parser.error(f"Missing {'release JAR' if args.jar else 'compiled dependencies'} at {base}")
    sources = [CHECKS / (name + ".java") for name in TESTS]
    common = project / "common/src/minecraft1211/java" / PACKAGE
    if not args.jar:
        sources.extend(common / (name + ".java") for name in COMMON)
        sources.append(module / "src/main/java" / PACKAGE / (PLATFORM + ".java"))
    for path in [*sources, libraries, runtime]:
        if not path.is_file():
            parser.error(f"Missing input {path}")
    deps = libraries.read_text(encoding="utf-8-sig").splitlines()
    if any("classes/java/main" in item.replace("\\", "/") for item in deps):
        parser.error("Unexpected development dependency on the ModDev classpath")

    print("ORCHARD_CHECK_INPUT", base if args.jar else common, flush=True)
    if args.jar:
        with ZipFile(base) as jar:
            files = set(jar.namelist())
            for name in (*COMMON, PLATFORM, "registry/CherryOrchard", "mixin/ServerAttackPacketMixin"):
                if (PACKAGE / (name + ".class")).as_posix() not in files:
                    parser.error(f"Missing {name} in {base}")
            for name in TESTS:
                if (PACKAGE / (name + ".class")).as_posix() in files:
                    parser.error(f"Test code packaged in {base}: {name}")
            orchard_data(lambda path: json.loads(jar.read(path)))
    else:
        def read(path):
            if path.startswith("assets/absmod/lang/"):
                return json.loads((module / "src/main/language" / Path(path).name).read_bytes())
            return json.loads((module / "src/main/resources" / path).read_bytes())
        orchard_data(read)

    javac, java = find_jdk()
    output = ROOT / "build"
    output.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="orchard-checks-", dir=output) as folder:
        work = Path(folder)
        cp = os.pathsep.join(map(str, [work, base, runtime, *deps]))
        run(javac, ["--release", "21", "-encoding", "UTF-8", "-proc:none", "-Xlint:all,-path,-classfile",
                    "-Werror", "-cp", cp, "-d", work, *sources], work)
        # Keep the registry fixture and the food fixture in separate throwaway processes.
        for name in TESTS:
            main_class = (PACKAGE / name).as_posix().replace("/", ".")
            run(java, ["-ea", "-Xmx384m", "-XX:ActiveProcessorCount=2", "-cp", cp, main_class], work)


if __name__ == "__main__":
    main()
