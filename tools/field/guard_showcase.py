"""A disposable first-person take of real framing, Dawn Dash, guard, deflection and the answering strike."""

import argparse
import json
from pathlib import Path
import re
import time
from uuid import UUID
from zipfile import ZipFile

import run
import shader_profile as shaders
from ore_mining import java_tools
from verify import check

BASE = run.ROOT / "build/forge18/guard-showcase"
CARRY = dict(version=1, outward=-6, lift=10, tilt=18, crop=12, showIdle=True)
STILLS = ["01-default", "02-framing", "03-calibrated"]
GOALS = ("field_temper/overworld", "mineral_step/dawn", "mineral_step/follow_up",
         "listening_guard/ready", "listening_guard/deflect", "listening_guard/sidestep", "listening_guard/answer")


def data(path):
    return json.loads(run.read(path))


def inspect_frames(base, lines):
    from PIL import Image

    frames = []
    for line in lines:
        if not line.startswith("SHOWCASE_FRAME "):
            continue
        _, name, *fields = line.split()
        raw = dict(field.split("=", 1) for field in fields)
        row = {k: int(raw[k]) for k in ("tick", "nanos", "step", "window", "stance", "answer")}
        row.update(name=name, guard=raw["guard"] == "true", cut=raw["cut"] == "true", z=float(raw["z"]))
        frames.append(row)
    take = frames[3:]
    names = STILLS + [f"take-{i:03}" for i in range(len(take))]
    check(len(take) >= 25 and [f["name"] for f in frames] == names, "Incomplete shot list")
    check(lines.count(f"SHOWCASE_PASS frames={len(take)} photos={len(frames)}") == 1, "Missing end marker")
    check({p.stem for p in (base / "screenshots").glob("*.png")} == set(names), "Missing or duplicate pictures")
    check(all(b["tick"] > a["tick"] and b["nanos"] > a["nanos"] for a, b in zip(frames, frames[1:])),
          "Nonchronological capture")
    check(max(row["z"] for row in take) - take[0]["z"] > .6, "No real step displacement")
    hashes, visible = {}, {}
    # The frame is 1280 x 720, scale 3, ceil(1280 / 3) = 427 logical pixels wide.
    def border(image, x, color):
        return all(sum(image.getpixel((int((i + .5) * 1280 / 427), y * 3 + 1)) == color
                       for i in range(x + 1, x + 87)) >= 72 for y in (211, 236))

    for row in frames:
        name = row["name"]
        path = base / "screenshots" / (name + ".png")
        hashes[name] = run.digest(path)
        with Image.open(path) as src:
            check(src.size == (1280, 720) and src.format == "PNG", f"Wrong capture dimensions {name}")
            src.load()
            if not name.startswith("take-"):
                continue
            rgb = src.convert("RGB")
            step = row["step"] > 0 and border(rgb, 334, (237, 141, 171))
            stage = None
            if step and row["window"] and row["guard"] and row["stance"] and border(rgb, 4, (255, 175, 209)):
                stage = "guard"
            elif step and row["window"] and row["guard"] and row["answer"] and border(rgb, 4, (145, 226, 216)):
                stage = "deflect"
            elif step and row["cut"] and not row["answer"]:
                stage = "reply"
            elif step and row["window"] and not row["stance"] and not row["answer"]:
                stage = "dash"
            if stage:
                visible.setdefault(stage, []).append(name)
    check(len(set(hashes[name] for name in STILLS)) == 3, "No before / menu / after variation")
    sections = ("dash", "guard", "deflect", "reply")
    check(all(visible.get(k) for k in sections), f"Missing render stages {visible}")
    check(all(visible[a][0] < visible[b][0] for a, b in zip(sections, sections[1:])), "Wrong stage order")
    check(not take[-1]["guard"] and not take[-1]["cut"] and not take[-1]["answer"], "Missing recovery")
    gaps = sum(b["tick"] - a["tick"] - 1 for a, b in zip(take, take[1:]))
    return dict(hashes=hashes, visible=visible, frames=take, skipped_ticks=gaps)


def verify(base, options, jar, replay):
    check(options == data(base / "showcase.json"), "Options do not match the recorded run")
    manifest = data(base / "profile.json")
    check(manifest.get(jar.name) == run.digest(jar), "Different package")
    log = run.read(base / "qa.log")
    lines = log.splitlines()
    check("SHOWCASE_FAIL" not in log and "SHOWCASE_PASS" in log, "No successful ending")
    mode = options["renderer"]
    shaders.verify(base, mode, manifest, log)
    active = str(shaders.shaders_enabled(mode)).lower()
    hand = "LEFT" if options["left"] else "RIGHT"
    expected = f"SHOWCASE_PIPELINE {shaders.active_pack(mode)} enabled={active} hand={hand}"
    check([s for s in lines if s.startswith("SHOWCASE_PIPELINE ")] == [expected, expected], "Wrong live Iris state")
    check(data(base / "config/absmod-blade-view.json") == CARRY, "Unexpected saved view")
    check(lines.count("SHOWCASE_SAMPLE assisted_ore=true tool=diamond_pickaxe") == 1, "Missing controlled trial")
    owner, = [s for s in lines if s.startswith("SHOWCASE_OWNER ")]
    player, blade = map(UUID, (owner.split()[1], owner.split("=")[1]))
    check([s for s in lines if s.startswith("SHOWCASE_KILL ")] == [
        f"SHOWCASE_KILL 1 blade={blade} incoming=0", f"SHOWCASE_KILL 2 blade={blade} incoming=1"], "Invalid kill count")
    strike, = re.findall(r"(?m)^SHOWCASE_DEFLECT stepAge=(\d+) raw=([\d.]+) lost=([\d.]+)", log)
    check(6 <= int(strike[0]) < 60 and float(strike[1]) > 0
          and abs(float(strike[2]) - float(strike[1]) * .55) < .0001, "Not a qualifying deflection")
    save = base / "saves" / ("absmod-showcase-" + base.name)
    progress = data(save / "advancements" / f"{player}.json")
    for name in GOALS:
        check(progress.get("absmod:progression/" + name, {}).get("done"), f"Missing personal mark {name}")
    proof = inspect_frames(base, lines)
    file = base / "take.json"
    if replay:
        check(data(file) == proof, "Changed pictures, timestamps or stages")
    else:
        run.write(file, json.dumps(proof, indent=2) + "\n")
    print("GUARD_SHOWCASE_OK", base.name, mode, hand, "frames", len(proof["frames"]),
          "skipped_ticks", proof["skipped_ticks"], {k: v[0] for k, v in proof["visible"].items()})


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("renderer", choices=tuple(shaders.PROFILES))
    parser.add_argument("--jar", type=Path, required=True)
    parser.add_argument("--lang", choices=("zh_cn", "en_us"), default="zh_cn")
    parser.add_argument("--left", action="store_true")
    parser.add_argument("--timeout", type=int, default=360)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--compile-only", action="store_true")
    mode.add_argument("--verify")
    args = parser.parse_args()
    options = dict(renderer=args.renderer, left=args.left, lang=args.lang)
    with ZipFile(args.jar) as jar:
        jar.getinfo("com/abyssredemption/absmod/client/BladeCalibrationScreen.class")
        check(not any("GuardShowcaseField" in path for path in jar.namelist()), "QA code in release")
    if args.verify:
        check(re.fullmatch(r"[0-9]{13}", args.verify), "Expected a showcase run ID")
        base = BASE / args.verify
        check(base.resolve() == base, "Linked QA folder")
    else:
        java_tools()
        run.TESTS = BASE
        base = BASE / str(time.time_ns() // 1_000_000)
        check(base.resolve() == base and not base.exists(), "Expected a new QA folder")
        print("SHOWCASE_OUTPUT", base, flush=True)
        libs, classes, cfg = run.prepare("guardshowcase", base, args.jar)
        shaders.configure(base, args.renderer)
        if args.compile_only:
            print("SHOWCASE_COMPILED", args.renderer)
            return
        run.write(base / "showcase.json", json.dumps(options, indent=2) + "\n")
        text = run.read(base / "options.txt").replace("lang:zh_cn", "lang:" + args.lang)
        run.write(base / "options.txt", text + "guiScale:3\nbobView:false\n")
        props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.showcase=absmod-showcase-" + base.name,
                 "-Dabsmod.showcasePack=" + shaders.active_pack(args.renderer), "-Dabsmod.showcaseLang=" + args.lang,
                 "-Dabsmod.showcaseLeft=" + str(args.left).lower()]
        code, log = run.launch_client(base, libs, classes, cfg, props, args.timeout)
        for line in log.splitlines():
            if line.startswith("SHOWCASE_") and not line.startswith("SHOWCASE_FRAME "):
                print(line, flush=True)
        check(code == 0 and "SHOWCASE_PASS" in log, f"See {base / 'qa.log'}")
    verify(base, options, args.jar, bool(args.verify))


if __name__ == "__main__":
    main()
