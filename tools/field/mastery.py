"""Exercise weapon history in an isolated NeoForge client and its integrated server."""

import argparse
import json
import os
from pathlib import Path
import re
import subprocess
import time

import run as field


def check_feedback(base, log, reopen, resonance, arsenal):
    hits = re.findall(r"(?m)^MASTERY_HIT role=(\w+) tick=(\d+) gain=(\d+) points=(\d+) ticks=(\d+) trigger=(\w+)", log)
    bursts = re.findall(r"(?m)^MASTERY_BURST tick=(\d+) aura=(\w+)", log)
    timers = [(int(t), int(n)) for t, n in re.findall(r"(?m)^MASTERY_TIMER tick=(\d+) ticks=(\d+)", log)]
    if not timers:
        raise ValueError("Missing authoritative recovery sync")
    if reopen:
        _, deadline = map(int, field.read(base / "mastery-cooldown.txt").splitlines())
        if hits or bursts or timers[-1][1] != 0 or any(n != max(0, deadline - t) for t, n in timers):
            raise ValueError(f"Replayed kill or incorrect resumed cooldown {deadline=} {timers=}")
        print("MASTERY_FEEDBACK_REOPEN", timers, flush=True)
        return
    blades = 32 + 4 * resonance
    expected = ["BLADE"] * blades + ["STAFF", "BOW", "STAFF", "BOW"] + ["GUN"] * (1 + arsenal) + ["STAFF"]
    if [hit[0] for hit in hits] != expected or [t for t, aura in bursts] != [hit[1] for hit in hits]:
        raise ValueError(f"Wrong defeat attribution {hits=} {bursts=}")
    trigger_rows = [(hit[0], burst[1]) for hit, burst in zip(hits, bursts) if hit[-1] == "true"]
    if trigger_rows != [("BLADE", "RISE"), ("STAFF", "RISE"), ("GUN", "TRAIL"), ("STAFF", "HALO")]:
        raise ValueError(f"Wrong activation or duplicate trigger {trigger_rows}")
    deadline = 0
    for (role, tick, gain, points, ticks, trigger), (_, aura) in zip(hits, bursts):
        if trigger == "true":
            if int(tick) < deadline:
                raise ValueError("A weapon swap bypassed the shared cooldown")
            deadline = int(tick) + 200
        if int(ticks) != max(0, deadline - int(tick)) or (aura == "NONE") != (trigger == "false"):
            raise ValueError(f"Wrong aura or feedback timer {role=} {tick=}")
    if hits[-1][2:4] != ("5", "6") or int(hits[blades+1][4]) <= 0 or int(hits[blades+3][4]) != 0:
        raise ValueError("Wrong boss gain, cross-role cooldown or stronger-effect exclusion")
    print("MASTERY_FEEDBACK_PASS", len(hits), "hits", len(bursts), "bursts", trigger_rows, flush=True)


def launch(base, world, libraries, classes, resources, timeout, reopen=False, resonance=False, arsenal=False, feedback=False):
    phase = "reopen" if reopen else "initial"
    vm = [line for line in field.read(field.MD / "clientRunVmArgs.txt").splitlines()
          if "-Dabsmod." not in line and "-Dfml.modFolders=" not in line]
    vm += [f"-Dabsmod.masteryField={world}", f"-Dabsmod.masteryReopen={str(reopen).lower()}",
           f"-Dabsmod.masteryResonance={str(resonance).lower()}",
           f"-Dabsmod.masteryArsenal={str(arsenal).lower()}",
           f"-Dabsmod.masteryFeedback={str(feedback).lower()}",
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
    check_phase(base, phase, resonance, arsenal, feedback, game.returncode)


def check_phase(base, phase, resonance, arsenal, feedback, code=0):
    logfile = base / f"{phase}.log"
    reopen = phase == "reopen"
    # Windows can mix local-charset JVM diagnostics with UTF-8 mod logs. The verdicts are ASCII.
    log = logfile.read_text(encoding="utf-8-sig", errors="replace")
    for line in log.splitlines():
        if re.match(r"FIELD_(PASS|FAIL|RESULT)\b", line):
            print(line, flush=True)
    if code or re.search(r"(?m)^FIELD_FAIL\b", log) or not re.search(
            rf"(?m)^FIELD_PASS mastery={phase}\b", log):
        print(log[-1700:])
        raise SystemExit(f"Mastery {phase} failed, inspect {logfile}")
    if resonance and "FIELD_RESULT resonance=normal_IX+dark_VIII unique=2" not in log:
        raise SystemExit(f"Missing resonance checks, inspect {logfile}")
    if arsenal and ("FIELD_RESULT gunSave=normal_IX+dark_VIII unique=2" not in log or
                    (not reopen and log.count("FIELD_RESULT gunPayment=") != 16)):
        raise SystemExit(f"Missing gun workbench checks, inspect {logfile}")
    if feedback:
        check_feedback(base, log, reopen, resonance, arsenal)


def verify(base, options):
    """Recheck both logs and the original package hashes without running a client."""
    manifest = json.loads(field.read(base / "profile.json"))
    actual = {p.name: field.digest(p) for p in (base / "mods").glob("*.jar")}
    if actual != manifest or options.jar and manifest.get(options.jar.name) != field.digest(options.jar):
        raise ValueError("Mastery run used different packages")
    phases = ["initial"]
    if options.reopen or (base / "reopen.args").exists():
        phases.append("reopen")
    for phase in phases:
        flags = field.read(base / f"{phase}.args").splitlines()
        if f"-Dabsmod.masteryField=absmod-mastery-{base.name}" not in flags:
            raise ValueError("Wrong mastery test world")
        settings = {}
        for name in ("resonance", "arsenal", "feedback"):
            settings[name] = f"-Dabsmod.mastery{name.title()}=true" in flags
            if getattr(options, name) and not settings[name]:
                raise ValueError(f"{phase} did not exercise {name}")
        check_phase(base, phase, **settings)
    print("MASTERY_SAVED", base.name, "phases=" + ",".join(phases), flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, help="Packaged candidate with the mastery component")
    parser.add_argument("--compile-only", action="store_true")
    parser.add_argument("--resonance", action="store_true", help="Include paid blade upgrades and spirit handoffs")
    parser.add_argument("--arsenal", action="store_true", help="Fire two independent guns and upgrade both to their caps")
    parser.add_argument("--reopen", action="store_true", help="Restart once to verify the fresh save")
    parser.add_argument("--feedback", action="store_true", help="Verify private cues, shared art timing and relog sync")
    parser.add_argument("--verify", help="Recheck one closed mastery session without starting Minecraft")
    parser.add_argument("--timeout", type=int, default=480, help="Per client, in seconds")
    options = parser.parse_args()
    stamp = str(time.time_ns() // 1_000_000)
    # Preserve the runner's safety checks in a dedicated output tree for this process.
    field.TESTS = field.ROOT / "build/forge18"
    if options.verify:
        if not re.fullmatch(r"[0-9]{13}", options.verify):
            parser.error("Expected a numeric mastery session")
        verify(field.TESTS / "mastery" / options.verify, options)
        return
    base = field.TESTS / "mastery" / stamp
    libraries, classes, resources = field.prepare("mastery", base, options.jar)
    if options.compile_only:
        return
    name = f"absmod-mastery-{stamp}"
    launch(base, name, libraries, classes, resources, options.timeout, resonance=options.resonance, arsenal=options.arsenal,
           feedback=options.feedback)
    if options.reopen:
        launch(base, name, libraries, classes, resources, options.timeout, reopen=True,
               resonance=options.resonance, arsenal=options.arsenal, feedback=options.feedback)


if __name__ == "__main__":
    main()
