"""Launch one opt-in field test against an actual release JAR in a new game folder."""

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import time


ROOT = Path(__file__).resolve().parents[2]
MOD = ROOT / "1.21.1NeoForge"
MD = MOD / "build/moddev"
TESTS = ROOT / "build/field17"
WINDOWS = os.name == "nt"
JAVA = Path(os.getenv("FIELD_JAVA", Path.home() / ".jdks/jbr-21.0.10/bin/java.exe" if WINDOWS else "java"))
JAVAC = Path(os.getenv("FIELD_JAVAC", "C:/Program Files/Java/jdk-25/bin/javac.exe" if WINDOWS else "javac"))


def read(path):
    return Path(path).read_text(encoding="utf-8-sig")


def write(path, value):
    path = Path(path)
    path.parent.mkdir(exist_ok=True, parents=True)
    path.write_text(value, encoding="utf-8", newline="\n")


def quote(value):
    return '"' + str(value).replace("\\", "/") + '"'


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def prepare(group: str, base: Path, jar: Path | None = None, *, mods_from: Path | None = None,
            quests_from: Path | None = None, private_window: bool = False) -> tuple[list[str], Path, Path]:
    """Build a separate test mod without rewriting production classes or any user profile."""
    base = base.resolve()
    if TESTS.resolve() not in base.parents or not re.fullmatch("[a-z]+", group):
        raise ValueError(f"Use a fresh folder under {TESTS}")
    sources = sorted((MOD / f"src/{group}field/java").rglob("*.java"))
    if group == "travel":
        core = MOD / "src/bladefield/java/test/local/absfield"
        sources.extend((core / "BladeField.java", core / "BladeDelay.java"))
    if group in ("twilight", "cataclysm"):
        sources.extend(sorted((MOD / "src/expeditionfield/java").rglob("*.java")))
    if group in ("guiderecipe", "compass", "companion"):
        sources.append(MOD / "src/readingroutesfield/java/test/local/absfield/RouteProbe.java")
    if group == "picnic":
        sources.append(MOD / "src/homecomingrecoveryfield/java/test/local/absfield/RecoveryOre.java")
    if group == "third":
        sources.extend(p for p in sorted((MOD / "src/emptyfield/java").rglob("*.java")) if p.name != "EmptyField.java")
    if group in ("firstcamp", "empty", "third"):
        supply = MOD / "src/supplyfield/java/test/local/absfield"
        sources.extend(supply / f"Supply{name}.java" for name in ("Gather", "Craft", "Spot", "Survey"))
    if group == "supper":
        sources.extend(sorted((MOD / "src/springtrayfield/java").rglob("*.java")))
    if group == "traywild":
        sources.append(MOD / "src/springtrayfield/java/test/local/absfield/TrayRendererProbe.java")
    if not sources:
        raise FileNotFoundError(f"No {group} field test sources")
    if private_window:
        # This is opt-in. Mouse and focus tests may require their own specific window configuration.
        mixins = ["HiddenWindowMixin", "LocalCursorMixin"]
        window = MOD / "src/heavyinputfield/java/test/local/absfield/mixin"
        sources.extend(p for name in mixins if (p := window / (name + ".java")) not in sources)
    release = json.loads(read(ROOT / "docs/RELEASE_1211.json"))
    dependencies = json.loads(read(MOD / "runtime-mods.json")) + release["local_dependencies"]
    source = mods_from or Path(os.getenv("FIELD_MODS", MOD / "build/trail-chosen/mods"))
    mods, classes, cfg = base / "mods", base / "classes", base / "resources"
    mods.mkdir(parents=True, exist_ok=False)
    classes.mkdir()
    for dep in dependencies:
        local = source / dep["file"]
        if digest(local) != dep["sha256"]:
            raise ValueError(f"Different integration dependency: {local}")
        shutil.copy2(local, mods / local.name)
    if jar is None:
        jar = MOD / "build/libs" / release["file"]
        if digest(jar) != release["sha256"]:
            raise ValueError("Local build differs from the recorded release. Pass --jar to test a candidate.")
    jar = jar.resolve()
    if not jar.name.startswith("absmod-neoforge-") or jar.name.endswith("-sources.jar"):
        raise ValueError(f"Expected the packaged mod, got {jar}")
    shutil.copy2(jar, mods / jar.name)
    manifest = {p.name: digest(p) for p in sorted(mods.glob("*.jar"))}
    write(base / "profile.json", json.dumps(manifest, indent=2) + "\n")
    print("FIELD_PROFILE", base, jar.name, manifest[jar.name], flush=True)
    quest_dir = quests_from or ROOT / "quest-packs/ftb-1.21.1/config/ftbquests/quests"
    shutil.copytree(quest_dir, base / "config/ftbquests/quests")
    write(base / "options.txt", "lang:zh_cn\npauseOnLostFocus:false\nenableVsync:false\n"
          "maxFps:60\nrenderDistance:6\nsimulationDistance:6\nsoundCategory_master:0.0\n")
    write(cfg / "META-INF/neoforge.mods.toml", '''modLoader="javafml"
loaderVersion="[1,)"
license="All Rights Reserved"
[[mods]]
modId="absfield"
version="1.0.0"
displayName="Local expedition verification"
[[dependencies.absfield]]
modId="absmod"
type="required"
versionRange="[0.16,)"
ordering="AFTER"
side="BOTH"
''')
    if private_window:
        write(base / "config/fml.toml", "earlyWindowControl = false\n")
        toml = cfg / "META-INF/neoforge.mods.toml"
        write(toml, read(toml) + '[[mixins]]\nconfig="absfield.window.json"\n')
        write(cfg / "absfield.window.json", json.dumps({
            "required": True, "minVersion": "0.8", "package": "test.local.absfield.mixin",
            "compatibilityLevel": "JAVA_21", "client": mixins, "injectors": {"defaultRequire": 1},
        }, indent=2) + "\n")
    lib = read(MD / "clientLegacyClasspath.txt").splitlines() + [str(MD / "artifacts/neoforge-21.1.265.jar")]
    if any("classes/java/main" in item.replace("\\", "/") for item in lib):
        raise ValueError("Dev classes on field test classpath")
    cp = os.pathsep.join([*lib, *map(str, sorted(mods.glob("*.jar")))])
    write(base / "compile.args", "\n".join(["-proc:none", "-encoding UTF-8", "--release 21",
            "-classpath", quote(cp), "-d", quote(classes), *map(quote, sources)]) + "\n")
    subprocess.run([str(JAVAC), "@compile.args"], check=True, cwd=base)
    return lib, classes, cfg


def launch_client(base, lib, classes, cfg, properties, timeout):
    """Use ModDev arguments with only the isolated test mod and supplied packaged dependencies."""
    args = [line for line in read(MD / "clientRunVmArgs.txt").splitlines()
            if "-Dabsmod." not in line and "-Dfml.modFolders=" not in line]
    args += [*properties,
             "-Xms384m", "-Xmx3584m", "-XX:ActiveProcessorCount=5", "-Dfile.encoding=UTF-8",
             quote(f"-Dfml.modFolders=absfield%%{classes};absfield%%{cfg}"),
             "-cp", quote(os.pathsep.join([*lib, str(classes), str(cfg)]))]
    program = read(MD / "clientRunProgramArgs.txt").split("# User Supplied Program Arguments")[0]
    write(base / "launch.args", "\n".join(args) + "\n" + program + "\n")
    with (base / "qa.log").open("w", encoding="utf-8") as stream:
        game = subprocess.run([str(JAVA), "@launch.args"], cwd=base, stdout=stream,
                              stderr=subprocess.STDOUT, timeout=timeout,
                              creationflags=subprocess.CREATE_NO_WINDOW if WINDOWS else 0)
    log = (base / "qa.log").read_text(encoding="utf-8-sig", errors="replace")
    return game.returncode, log


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("group", choices=["twilight", "cataclysm", "balance"])
    cli.add_argument("boss", type=str)
    cli.add_argument("role", choices=["blade", "bow", "staff", "gun"])
    cli.add_argument("--jar", type=Path)
    cli.add_argument("--compile-only", action="store_true")
    cli.add_argument("--timeout", type=int, default=900)
    cli.add_argument("--property", action="append", default=[], help="Additional absmod.<name>=<value>")
    opts = cli.parse_args()
    if not re.fullmatch("[a-z0-9_,-]+", opts.boss):
        cli.error("Use the boss identifier")
    if any(not re.fullmatch(r"[a-zA-Z]+[a-zA-Z0-9]*=[a-zA-Z0-9_.,:+/-]+", s) for s in opts.property):
        cli.error("Invalid test property")
    stamp = str(time.time_ns() // 1_000_000)
    base = TESTS / opts.group / stamp
    lib, classes, cfg = prepare(opts.group, base, opts.jar)
    if opts.compile_only:
        return
    name = f"absmod-{opts.group}-{stamp}"
    properties = [f"-Dabsmod.{opts.group}Field={name}", f"-Dabsmod.fieldRole={opts.role}",
                  f"-Dabsmod.fieldBoss={opts.boss}", *(f"-Dabsmod.{x}" for x in opts.property)]
    code, log = launch_client(base, lib, classes, cfg, properties, opts.timeout)
    for line in log.splitlines():
        if re.search(r"\b(FIELD_PASS|FIELD_FAIL|FIELD_RESULT|FIELD_MASTERY|FIELD_LEG)\b", line):
            print(line, flush=True)
    if code or re.search(r"(?m)^FIELD_FAIL\b", log) or not re.search(r"(?m)^FIELD_PASS\b", log):
        print(log[-1800:])
        raise SystemExit(f"Field test failed, inspect {base / 'qa.log'}")


if __name__ == "__main__":
    main()
