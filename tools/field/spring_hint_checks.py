"""Check the six packaged spring tray hints and both translations without starting a game."""

import argparse
import hashlib
import json
import os
from pathlib import Path
import tempfile
from zipfile import ZipFile

from practice_checks import find_jdk
from reserve_checks import run


ROOT = Path(__file__).resolve().parents[2]
PACKAGE = "com.abyssredemption.absmod.commission"
GOALS = ("seed", "tint", "chime", "harvest", "blossom", "harmony")
MESSAGES = ("seed", "bud", "ready", "heat", "space", "survival", "plain", "wrong",
            "note", "chime", "tint", "tint_full", "full", "harvest", "empty")

# The ripe-state oracle is a table, independent of the production branch order.
# Within each row the columns are purple, purple with three notes, pink and pink with three notes.
PROBE = """
package com.abyssredemption.absmod.commission;

import java.nio.file.Files;
import java.nio.file.Path;

public final class SpringHintCheck {
    private static final String[][] RIPE = {
        {"seed",    "collect", "collect", "collect", "collect"},
        {"tint",    "tint",    "tint",    "collect", "collect"},
        {"chime",   "chime",   "collect", "chime",   "collect"},
        {"harvest", "collect", "collect", "purple",  "purple"},
        {"blossom", "tint",    "tint",    "collect", "collect"},
        {"harmony", "tint",    "tint",    "chime",   "collect"}
    };

    public static void main(String[] args) throws Exception {
        var source = SpringTrayHints.class.getProtectionDomain().getCodeSource().getLocation().toURI();
        if (!Files.isSameFile(Path.of(source), Path.of(args[0]))) throw new AssertionError(source);
        int checks = 0, tint = 0;
        for (var row : RIPE) {
            String key = "spring_tray." + row[0];
            for (int age = 0; age <= 3; age++) {
                for (boolean pink : new boolean[] {false, true}) {
                    for (int notes = 0; notes <= 3; notes++) {
                        int column = 1 + (pink ? 2 : 0) + (notes == 3 ? 1 : 0);
                        String want = age == 0 ? "seed" : age < 3 ? "wait" : row[column];
                        String got = SpringTrayHints.step(key, age, pink, notes);
                        if (!want.equals(got)) throw new AssertionError(key + " age=" + age + " pink=" + pink
                                + " notes=" + notes + " expected=" + want + " actual=" + got);
                        if (key.equals("spring_tray.tint") && age == 3 && !pink && "tint".equals(got)) tint++;
                        checks++;
                    }
                }
            }
        }
        if (checks != 192 || tint != 4) throw new AssertionError("Incomplete hint matrix");
        System.out.println("SPRING_HINTS_OK goals=6 states=" + checks + " tint_ripe_purple=" + tint);
    }
}
"""


def languages(jar):
    expected = {"pin.absmod.hint.spring_tray." + action
                for action in (*GOALS, "mode", "wait", "purple", "collect")}
    expected.update("message.absmod.spring_tray." + key for key in MESSAGES)
    expected.add("pin.absmod.hint.travel.overworld")
    for page, goal in enumerate(GOALS, start=233):
        expected.add(f"guide.absmod.page.{page}")
        display = json.loads(jar.read(f"data/absmod/advancement/progression/spring_tray/{goal}.json"))["display"]
        for field in ("title", "description"):
            key = f"advancement.absmod.spring_tray.{goal}.{field}"
            if display[field].get("translate") != key:
                raise ValueError(f"Wrong advancement translation for {key}")
            expected.add(key)
        expected.update(f"journey.absmod.spring_tray.{goal}.{key}" for key in ("name", "action"))
    for locale in ("zh_cn", "en_us"):
        table = json.loads(jar.read(f"assets/absmod/lang/{locale}.json"))
        for key in sorted(expected):
            value = table.get(key, "")
            if not isinstance(value, str) or not value.strip() or value == key:
                raise ValueError(f"Missing {locale} text for {key}")
        for page, goal in enumerate(GOALS, start=233):
            name = table[f"journey.absmod.spring_tray.{goal}.name"]
            if table[f"guide.absmod.page.{page}"].splitlines()[0] != name:
                raise ValueError(f"Wrong {locale} page {page} for {goal}")
    print("SPRING_HINT_LOCALES_OK locales=2 keys=" + str(len(expected)) + " pages=6", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, required=True, help="Packaged NeoForge 1.21.1 release candidate.")
    parser.add_argument("--moddev", type=Path, default=ROOT / "1.21.1NeoForge/build/moddev")
    args = parser.parse_args()
    target = args.jar.resolve(strict=True)
    package = PACKAGE.replace(".", "/")
    with ZipFile(target) as jar:
        for name in ("JourneyHints", "SpringTrayHints"):
            jar.getinfo(f"{package}/{name}.class")
        if f"{package}/SpringHintCheck.class" in jar.namelist():
            raise ValueError("Test class in release")
        languages(jar)
    print("SPRING_HINT_JAR", hashlib.sha256(target.read_bytes()).hexdigest(), flush=True)
    moddev = args.moddev.resolve()
    libraries = (moddev / "clientLegacyClasspath.txt").read_text(encoding="utf-8-sig").splitlines()
    runtime = moddev / "artifacts/neoforge-21.1.265.jar"
    if not runtime.is_file() or any("classes/java/main" in Path(name).as_posix() for name in libraries):
        parser.error("Expected NeoForge libraries without development classes.")
    javac, java = find_jdk()
    output = ROOT / "build"
    output.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=output, prefix="spring-hints-") as directory:
        work = Path(directory)
        source = work / "SpringHintCheck.java"
        source.write_text(PROBE, encoding="utf-8")
        cp = os.pathsep.join(map(str, [work, target, runtime, *libraries]))
        run(javac, ["--release", "21", "-encoding", "UTF-8", "-proc:none", "-cp", cp,
                    "-d", work, source], work)
        run(java, ["-ea", "-Xmx256m", "-cp", cp, PACKAGE + ".SpringHintCheck", target], work)


if __name__ == "__main__":
    main()
