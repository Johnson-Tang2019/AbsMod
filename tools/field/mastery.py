"""Exercise weapon history in an isolated NeoForge client and its integrated server."""

import argparse
import os
from pathlib import Path
import re
import subprocess
import time

import run as field


def launch(base, world, libraries, classes, resources, timeout, reopen=False, resonance=False, arsenal=False):
    phase = "reopen" if reopen else "initial"
    vm = [line for line in field.read(field.MD / "clientRunVmArgs.txt").splitlines()
          if "-Dabsmod." not in line and "-Dfml.modFolders=" not in line]
    vm += [f"-Dabsmod.masteryField={world}", f"-Dabsmod.masteryReopen={str(reopen).lower()}",
           f"-Dabsmod.masteryResonance={str(resonance).lower()}",
           f"-Dabsmod.masteryArsenal={str(arsenal).lower()}",
           "-Xms384m", "-Xmx3584m", "-XX:ActiveProcessorCount=5", "-Dfile.encoding=UTF-8",
           field.quote(f"-Dfml.modFolders=absfield%%{classes};absfield%%{resources}"),
           "-cp", field.quote(os.pathsep.join([*libraries, str(classes), str(resources)]))]
    program = field.read(field.MD / "clientRunProgramArgs.txt").split("# User Supplied Program Arguments")[0]
    field.write(base / f"{phase}.args", "\n".join(vm) + "\n" + program + "\n")
    logfile = base / f"{phase}.log"
    with logfile.open("w", encoding="utf-8") as stream:
        game = subprocess.run([str(field.JAVA), f"@{phase}.args"], cwd=base, stdout=stream,
                              stderr=subprocess.STDOUT, timeout=timeout,
                              creationflags=subprocess.CREATE_NO_WINDOW if field.WINDOWS else 0)
    # Windows can mix local-charset JVM diagnostics with UTF-8 mod logs. The verdicts are ASCII.
    log = logfile.read_text(encoding="utf-8-sig", errors="replace")
    for line in log.splitlines():
        if re.match(r"FIELD_(PASS|FAIL|RESULT)\b", line):
            print(line, flush=True)
    if game.returncode or re.search(r"(?m)^FIELD_FAIL\b", log) or not re.search(
            rf"(?m)^FIELD_PASS mastery={phase}\b", log):
        print(log[-1700:])
        raise SystemExit(f"Mastery {phase} failed, inspect {logfile}")
    if resonance and "FIELD_RESULT resonance=normal_IX+dark_VIII unique=2" not in log:
        raise SystemExit(f"Missing resonance checks, inspect {logfile}")
    if arsenal and ("FIELD_RESULT gunSave=normal_IX+dark_VIII unique=2" not in log or
                    (not reopen and log.count("FIELD_RESULT gunPayment=") != 16)):
        raise SystemExit(f"Missing gun workbench checks, inspect {logfile}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, help="Packaged candidate with the mastery component")
    parser.add_argument("--compile-only", action="store_true")
    parser.add_argument("--resonance", action="store_true", help="Include paid blade upgrades and spirit handoffs")
    parser.add_argument("--arsenal", action="store_true", help="Fire two independent guns and upgrade both to their caps")
    parser.add_argument("--reopen", action="store_true", help="Restart once to verify the fresh save")
    parser.add_argument("--timeout", type=int, default=480, help="Per client, in seconds")
    options = parser.parse_args()
    stamp = str(time.time_ns() // 1_000_000)
    # Preserve the runner's safety checks in a dedicated output tree for this process.
    field.TESTS = field.ROOT / "build/forge18"
    base = field.TESTS / "mastery" / stamp
    libraries, classes, resources = field.prepare("mastery", base, options.jar)
    if options.compile_only:
        return
    name = f"absmod-mastery-{stamp}"
    launch(base, name, libraries, classes, resources, options.timeout, resonance=options.resonance, arsenal=options.arsenal)
    if options.reopen:
        launch(base, name, libraries, classes, resources, options.timeout, reopen=True,
               resonance=options.resonance, arsenal=options.arsenal)


if __name__ == "__main__":
    main()
