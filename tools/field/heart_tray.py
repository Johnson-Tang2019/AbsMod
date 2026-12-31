"""Run the packaged 0.50 single-client crop-to-workshop smoke test in an isolated game directory."""
import argparse
import json
from pathlib import Path
import re
import shutil
import time

import run
import shader_profile
from ore_mining import java_tools
from verify import check, read_table

SESSION = run.ROOT / "build/season50/spring-tray"
SHA = "4075c381d203355182406098d2b3e1e7d7fa5bde8df5119a7e32fa09ed966b2e"


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    mode = cli.add_mutually_exclusive_group()
    cli.add_argument("--jar", type=Path)
    cli.add_argument("--quests", type=Path)
    cli.add_argument("--mods", type=Path)
    cli.add_argument("--profile", choices=shader_profile.PROFILES, help="Local renderer in a fresh test world")
    mode.add_argument("--verify", type=Path, help="Run ID or a closed run directory under build/")
    mode.add_argument("--compile-only", action="store_true")
    opts = cli.parse_args()
    if opts.verify:
        if opts.jar or opts.quests or opts.mods or opts.profile:
            cli.error("--verify uses the archived inputs only")
        existing = SESSION / opts.verify if re.fullmatch(r"\d{13}", str(opts.verify)) else opts.verify.resolve()
        check(existing.is_relative_to(run.ROOT / "build") and re.fullmatch(r"\d{13}", existing.name),
              "Expected a closed test directory under build/")
        from heart_check import verify
        verify(existing, SHA, False)
        return
    java_tools()
    candidate = opts.jar or run.MOD / "build/libs/absmod-neoforge-0.50.0+1.21.1.jar"
    check(run.digest(candidate) == SHA, "Expected 0.50.0 RC6")
    stamp = str(time.time_ns() // 1_000_000)
    base = SESSION / stamp
    check(base.resolve() == base and not base.exists(), "Expected fresh test directory")
    prior = run.TESTS
    try:
        run.TESTS = SESSION
        client = run.prepare("springtray", base, candidate, mods_from=opts.mods,
                             quests_from=opts.quests, private_window=True)
    finally:
        run.TESTS = prior
    if opts.compile_only:
        return
    renderer = opts.profile or "plain"
    shader_profile.configure(base, renderer)
    run.write(base / "renderer.txt", renderer + "\n")
    pack = base / "config/ftbquests/quests"
    shutil.copytree(pack, base / "quest-input")
    check(len(read_table(pack / "chapters/absmod_progression.snbt")["quests"]) == 347
          and all(len(read_table(pack / "lang" / (key + ".snbt"))) == 795 for key in ("zh_cn", "en_us")),
          "Wrong quest pack")
    world = "absmod-spring-tray-" + stamp
    run.write(base / "options.txt", run.read(base / "options.txt") + "guiScale:2\nchatHeightUnfocused:0.10\n")
    props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.springTray=" + world,
             "-Dabsmod.trayMode=heart", "-Dabsmod.testLocale=zh_cn",
             "-Dabsfield.pack=" + shader_profile.active_pack(renderer)]
    sources = {p.relative_to(run.MOD).as_posix(): run.digest(p)
               for p in sorted((run.MOD / "src/springtrayfield").rglob("*.java"))}
    run.write(base / "fixture.json", json.dumps(sources, indent=2) + "\n")
    code, log = run.launch_client(base, *client, props, 450)
    for line in log.splitlines():
        if line.startswith(("TRAY_PASS ", "TRAY_FAIL ", "TRAY_CLOCK ", "HEART_")):
            print(line)
    check(code == 0 and "TRAY_PASS " in log and "TRAY_FAIL " not in log, f"Exit {code} in {base}")
    from heart_check import verify
    verify(base, SHA, True)


if __name__ == "__main__":
    main()
