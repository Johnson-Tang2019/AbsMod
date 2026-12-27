"""Pair two real game cameras by test scene and capture tick, preserving the local receipt offset."""

import argparse
import json
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

from stance_reel import SESSIONS, WINDOWS, capture, digest, load, package, read, require
from wrist_gallery import executable


CLIENTS = ("PetalBlade", "PetalView")
FPS = 10
SIZE = [1080, 660]


def camera(base, summary, name):
    view = summary["clients"][name]
    log = read(base / name / "session.log")
    trace = re.findall(r"(?m)^BLADE_FRAME (\w+) name=([\w.-]+) sequence=(\d+) frame=(\d+) pose=(\w+) millis=(\d+)", log)
    require("BLADE_FAIL" not in log and trace and [list(line) for line in trace] == view["frames"], "Trace mismatch")
    require({p.name for p in (base / name / "screenshots").glob("*.png")} == {s[1] for s in trace}, "Capture set")
    rows = {}
    for scene, file, sequence, frame, active, ms in trace:
        tick = int(Path(file).stem.rsplit("-", 1)[1])
        require((scene, tick) not in rows, "Duplicate capture")
        shot = capture(base / name, file, tick, int(ms), sequence, active, int(frame))
        path = base / name / "screenshots" / file
        require(path == path.resolve() and shot["dimensions"] == SIZE, "Unexpected size or linked screenshot")
        rows[scene, tick] = dict(file=file, sha256=digest(path), sequence=int(sequence), millis=int(ms))
    return rows


def collect(base, jar):
    name, signature = package(base)
    require(name == jar.name and signature == digest(jar), "Wrong release")
    summary, plan = load(base / "summary.json"), load(base / "plan.json")
    require(summary["exits"] == {key: 0 for key in ("server", *CLIENTS)}, "Unclean server or clients")
    require(plan["releaseCheck"] and plan["heavyFirst"] and plan["lang"] == "zh_cn" and not plan["compact"],
            "Use the standard Chinese release-check scenario")
    packs = [summary["clients"][key]["pack"] for key in CLIENTS]
    require(packs == ["MakeUp-UltraFast-9.6a.zip", "none"], "Unexpected shader labels")
    own, other = (camera(base, summary, key) for key in CLIENTS)
    require(own.keys() == other.keys(), "Camera timelines differ")
    frames, chapters = [], []
    for scene, (first, last, title) in WINDOWS.items():
        start = len(frames)
        for tick in range(first, last + 1):
            a, b = own[scene, tick], other[scene, tick]
            require(a["file"] == b["file"], "Wrong paired capture")
            if tick > first:
                require(all(frames[-1][k]["millis"] < row["millis"]
                            for k, row in (("own", a), ("other", b))), "Capture order")
            frames.append(dict(scene=scene, tick=tick, own=a, other=b))
        chapters.append(dict(scene=scene, title=title, start=start, end=len(frames) - 1))
    return dict(session=base.name, release=name, sha256=signature, fps=FPS, sources=packs,
                captures=len(own), chapters=chapters, frames=frames)


def encode(ffmpeg, out, data, base, font, quality):
    # Number the frames locally. The two original views stay at 1:1 with an independent title area.
    with tempfile.TemporaryDirectory(dir=out.parent) as temp:
        work = Path(temp)
        shutil.copyfile(font, work / "ui.ttc")
        inputs = []
        for key, player in zip(("own", "other"), CLIENTS):
            for i, row in enumerate(data["frames"]):
                picture = base / player / "screenshots" / row[key]["file"]
                require(row[key]["sha256"] == digest(picture), "Source changed while packing")
                shutil.copyfile(picture, work / f"{key}-{i:04d}.png")
            inputs.extend(["-framerate", str(FPS), "-i", key + "-%04d.png"])
        title = "drawtext=fontfile=ui.ttc:expansion=none:fontsize=29:fontcolor=0xFDEDF3:y=20"
        filters = ["[0:v][1:v]hstack=inputs=2,pad=iw:ih+76:0:76:color=0x322539",
                   title + ":x=32:text='持刀端   /   MakeUp'",
                   title + ":x=1112:text='旁观端   /   无光影'",
                   title + ":x=w-tw-32:text='两倍慢放    10 fps'"]
        for index, part in enumerate(data["chapters"], 1):
            window = f"between(n,{part['start']},{part['end']})"
            label = f"{index:02d}    {part['title']}"
            filters.append(title + f":x=1048-tw:text='{label}':enable='{window}'")
        trial = work / "paired.mp4"
        subprocess.run([ffmpeg, "-hide_banner", "-loglevel", "error", "-nostdin", *inputs,
                        "-filter_complex_threads", "1", "-filter_complex", ",".join(filters), "-an",
                        "-map_metadata", "-1", "-c:v", "libx264", "-pix_fmt", "yuv420p", "-threads", "4",
                        "-preset", "fast", "-crf", str(quality), "-movflags", "+faststart", str(trial)],
                       cwd=work, check=True, timeout=210)
        with trial.open("rb") as src, out.open("xb") as dest:
            shutil.copyfileobj(src, dest)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("session")
    parser.add_argument("--jar", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--font", type=Path, default=Path("C:/Windows/Fonts/msyh.ttc"))
    parser.add_argument("--ffmpeg")
    parser.add_argument("--quality", type=int, default=18, choices=range(15, 24))
    parser.add_argument("--verify", action="store_true")
    args = parser.parse_args()
    require(re.fullmatch(r"\d{13}", args.session), "Invalid session")
    base = SESSIONS / "blade" / args.session
    out = args.out.absolute()
    proof = out.with_suffix(".json")
    require(out.resolve() == out and out.suffix == ".mp4" and proof.resolve() == proof, "Choose an unlinked MP4 path")
    require(args.verify or not (out.exists() or proof.exists()), "Choose an unused output pair")
    subprocess.run([sys.executable, "-B", str(Path(__file__).with_name("blade.py")), "--verify", args.session,
                    "--release-check", "--pixels", "--lang", "zh_cn", "--jar", str(args.jar)], check=True, timeout=180)
    data = collect(base, args.jar)
    ffmpeg = executable(args.ffmpeg)
    if not args.verify:
        out.parent.mkdir(parents=True, exist_ok=True)
        encode(ffmpeg, out, data, base, args.font, args.quality)
    # Decode the entire result. A presentation copy is lossy, so store its own digest and both raw source hashes.
    verify = subprocess.run([ffmpeg, "-hide_banner", "-v", "error", "-xerror", "-i", str(out),
                             "-map", "0:v:0", "-fps_mode", "passthrough", "-f", "framemd5", "-"],
                            text=True, capture_output=True, check=True, timeout=90)
    decoded = [line.split(",") for line in verify.stdout.splitlines() if line and not line.startswith("#")]
    require("2160x736" in verify.stdout and f"1/{FPS}\n" in verify.stdout and
            [int(line[2]) for line in decoded] == list(range(len(data["frames"]))), "Frame duration, order or size")
    data["video_sha256"] = digest(out)
    if args.verify:
        require(load(proof) == data, "Mismatch in source frames or published video")
    else:
        with proof.open("x", encoding="utf-8", newline="\n") as stream:
            json.dump(data, stream, ensure_ascii=False, indent=2)
            stream.write("\n")
    delta = [abs(f["own"]["millis"] - f["other"]["millis"]) for f in data["frames"]]
    print("DUAL_REEL_OK", out.name, data["video_sha256"], len(delta), "max_offset_ms", max(delta),
          "different_attack_sequence", sum(f["own"]["sequence"] != f["other"]["sequence"] for f in data["frames"]))


if __name__ == "__main__":
    main()
