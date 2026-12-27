"""Reel from actual blade.py and stance.py screenshots. No game, drawing, scaling or synthesized frames."""

import argparse
import csv
import hashlib
import io
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile

HERE = Path(__file__).resolve().parents[2]
ROOT = next(p for p in (HERE, *HERE.parents) if (p / "tools/field/run.py").is_file() and (p / "docs/README.md").is_file())
SESSIONS = ROOT / "build/forge18"
EXPORTS = HERE / "exports" if HERE != ROOT else ROOT / "build/season20/reels"
WINDOWS = {
    "START": (4, 38, "右手一阶"),
    "POSE": (4, 38, "右手正面，关闭刀光"),
    "FLOW": (71, 106, "右手九阶，背面连斩"),
    "FAST": (4, 38, "左手九阶"),
    "DARK": (4, 38, "左手暗黑"),
    "HEAVY": (5, 37, "左手重击"),
    "INTERRUPT": (5, 37, "左手中断蓄力"),
}
HASH_ARGS = ["-map", "0:v:0", "-c:v", "rawvideo", "-pix_fmt", "rgb24", "-threads", "1",
             "-fps_mode", "passthrough", "-f", "framehash", "-hash", "sha256", "pipe:1"]


def require(condition, message):
    if not condition:
        raise ValueError(message)


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def read(path):
    return path.read_text(encoding="utf-8-sig", errors="replace")


def load(path):
    return json.loads(read(path))


def relative(path):
    return path.resolve(strict=True).relative_to(ROOT).as_posix()


def executable(given):
    binary = given or os.getenv("IMAGEIO_FFMPEG_EXE") or shutil.which("ffmpeg")
    if not binary:
        try:
            import imageio_ffmpeg
        except ImportError as exc:
            raise SystemExit("Provide --ffmpeg <path> or a local imageio-ffmpeg installation.") from exc
        binary = imageio_ffmpeg.get_ffmpeg_exe()
    return str(Path(binary).resolve(strict=True))


def package(base):
    files = {k: v for k, v in load(base / "profile.json").items() if k.startswith("absmod-neoforge-")}
    require(len(files) == 1, "Expected exactly one candidate in " + str(base))
    name, expected = next(iter(files.items()))
    require(Path(name).name == name and digest(base / "mods" / name) == expected, "Changed candidate")
    return name, expected


def capture(folder, name, tick, millis, sequence, active, render=""):
    require(re.fullmatch(r"[\w-]+\.png", name), "Unexpected screenshot name")
    path = folder / "screenshots" / name
    with path.open("rb") as source:
        header = source.read(24)
    require(header[:8] == b"\x89PNG\r\n\x1a\n" and header[12:16] == b"IHDR", "Not a PNG")
    dimensions = [int.from_bytes(header[i:i+4], "big") for i in (16, 20)]
    return dict(png=relative(path), dimensions=dimensions, tick=int(tick), millis=millis,
                sequence=int(sequence), active=active, render_frame=render)


def runs(rows):
    """A missing game tick always starts a new shot. Never interpolate or hold the previous image."""
    groups = []
    for row in rows:
        if not groups or row["tick"] != groups[-1][-1]["tick"] + 1:
            groups.append([])
        groups[-1].append(row)
    return groups


def blade_takes(base, strict):
    summary = load(base / "summary.json")
    plan = load(base / "plan.json")
    subject = base / "PetalBlade"
    client = summary["clients"]["PetalBlade"]
    require(all(exit_code == 0 for exit_code in summary["exits"].values()), "Unclean blade session")
    log = read(subject / "session.log")
    rows = re.findall(r"(?m)^BLADE_FRAME (\w+) name=([\w.-]+) sequence=(\d+) frame=(\d+) pose=(\w+) millis=(\d+)", log)
    require([list(row) for row in rows] == client["frames"] and "BLADE_FAIL" not in log, "Mismatched blade trace")
    require({p.name for p in (subject / "screenshots").glob("*.png")} == {row[1] for row in rows}, "Blade files")
    selected = {"first-person": [], "third-person": []}
    for scene, (first, last, title) in WINDOWS.items():
        if scene == "INTERRUPT" and not any(r[0] == scene for r in rows):
            continue
        frames = []
        for group, name, seq, render, active, millis in rows:
            if group == scene:
                tick = int(Path(name).stem.rsplit("-", 1)[1])
                if first <= tick <= last:
                    frames.append(capture(subject, name, tick, int(millis), seq, active, int(render)))
        require(len(frames) >= 5, f"Insufficient {scene} material")
        if strict:
            require([f["tick"] for f in frames] == list(range(first, last + 1)), f"Interrupted {scene} recording")
        outside = scene in ("POSE", "FLOW") or scene in ("HEAVY", "INTERRUPT") and not plan["heavyFirst"]
        for shot in runs(frames):
            selected["third-person" if outside else "first-person"].append((title, shot))
    return selected, client["pack"]


def stance_takes(base, strict):
    log = read(base / "qa.log")
    rows = re.findall(r"(?m)^STANCE_FRAME ([\w-]+) (.+)$", log)
    require("FIELD_FAIL" not in log and f"FIELD_PASS stance cuts=10 files={len(rows)}" in log, "Failed stance session")
    saved = load(base / "screenshots.json")
    require(len(rows) == len(saved) and {name for name, _ in rows} == set(saved), "Stance recording list")
    require({p.stem: digest(p) for p in (base / "screenshots").glob("*.png")} == saved, "Stance images changed")
    continuous = "STANCE_TAKE from=92 through=184" in log
    require(continuous or not strict, "Stance was captured without --continuous")
    issued = re.findall(r"(?m)^STANCE_ACK number=(\d+) id=\S+ sequence=(\d+) hand=(\w+) hidden=(\w+) tick=(\d+)", log)
    require([int(row[0]) for row in issued] == list(range(1, 11)), "Incomplete attack trace")
    takes = []
    for arm, label in (("right", "右手，关闭刀光"), ("left", "左手，开启刀光")):
        acks = [row for row in issued if row[2] == arm.upper()]
        require(len(acks) == 5 and all(hidden == str(arm == "right").lower() for _, _, _, hidden, _ in acks),
                "Unexpected hand or FX setting")
        frames = []
        for name, attributes in rows:
            if not name.startswith(arm + "-"):
                continue
            info = dict(field.split("=", 1) for field in attributes.split())
            match = re.fullmatch(arm + r"-cut([1-5])-(\d+)", name)
            if continuous:
                if info.get("take") != "true":
                    continue
                tick = int(info["tick"])
                sequence = max((int(row[1]) for row in acks if int(row[4]) <= tick), default=0)
            elif match:
                ack = acks[int(match[1]) - 1]
                sequence = int(ack[1])
                tick = int(ack[4]) + int(match[2])
            else:
                continue
            millis = int(info["millis"]) if "millis" in info else None
            frames.append(capture(base, name + ".png", tick, millis, sequence, info["active"]))
        if continuous:
            first = (280 if arm == "right" else 505) + 92
            require([f["tick"] for f in frames] == list(range(first, first + 93)), "Missing continuous tick")
            require(all(f["millis"] is not None for f in frames), "No monotonic clock on continuous recording")
        require({int(a[1]) for a in acks}.issubset({f["sequence"] for f in frames}), "Missing a cut")
        for i, shot in enumerate(runs(frames), 1):
            name = label if continuous else f"{label}，片段 {i}"
            takes.append((name, shot))
    return takes, read(base / "renderer.txt").strip(), continuous


def channel_hashes(text, dimensions, count, fps):
    """Check the complete decoded RGB stream, its time base and its exact number of frames."""
    width, height = dimensions
    require(f"#tb 0: 1/{fps}" in text and f"#dimensions 0: {width}x{height}" in text, "Unexpected output format")
    hashes = []
    for row in text.splitlines():
        if not row or row.startswith("#"):
            continue
        fields = [s.strip() for s in row.split(",")]
        index = len(hashes)
        require(list(map(int, fields[:5])) == [0, index, index, 1, width * height * 3],
                f"Wrong duration, order or RGB size at frame {index}")
        hashes.append(fields[5])
    require(len(hashes) == count, "Frame count changed")
    return hashes


def encode(binary, path, frames, fps, check_only):
    dims = frames[0]["dimensions"]
    require(all(f["dimensions"] == dims for f in frames), "Mixed dimensions would require rescaling")
    command = [binary, "-nostdin", "-hide_banner", "-loglevel", "error", "-threads", "1"]
    source = command + ["-f", "image2pipe", "-framerate", str(fps), "-vcodec", "png", "-i", "pipe:0"]
    if not check_only:
        require(not path.exists(), "Existing reel, use --verify or a new label")
        source += ["-map", "0:v:0", "-an", "-map_metadata", "-1", "-c:v", "libx264rgb", "-crf", "0",
                   "-pix_fmt", "rgb24", "-preset", "veryfast", "-tune", "zerolatency", "-threads", "2",
                   "-fps_mode", "passthrough", "-movflags", "+faststart", str(path)]
    # Bound memory even when both input and hash output exceed the size of a Windows pipe.
    with tempfile.TemporaryFile(dir=path.parent) as hashes:
        with subprocess.Popen(source + HASH_ARGS, stdin=subprocess.PIPE, stdout=hashes) as proc:
            with proc.stdin as incoming:
                for row in frames:
                    with (ROOT / row["png"]).open("rb") as png:
                        shutil.copyfileobj(png, incoming, length=65536)
            require(proc.wait(timeout=120) == 0, "FFmpeg could not read or encode the source frames")
        hashes.seek(0)
        expected = channel_hashes(hashes.read().decode(), dims, len(frames), fps)
    result = subprocess.run(command + ["-i", str(path), *HASH_ARGS], stdout=subprocess.PIPE, check=True, timeout=120)
    actual = channel_hashes(result.stdout.decode(), dims, len(frames), fps)
    require(expected == actual, "Decoded RGB samples or frame order do not match the screenshots")
    for row, checksum in zip(frames, actual):
        row["rgb_sha256"] = checksum



def describe(movie, shots, fps, renderer):
    info = {"renderer": renderer, "dimensions": shots[0][1][0]["dimensions"], "sha256": digest(movie),
            "frames": 0, "segments": []}
    for title, shot in shots:
        n = len(shot)
        first = info["frames"]
        timing = [f["millis"] for f in shot]
        timed = None not in timing and n > 1
        gaps = [b-a for a, b in zip(timing, timing[1:])] if timed else []
        require(all(gap > 0 for gap in gaps), f"Non-increasing screenshot clock in {title}")
        elapsed = timing[-1] - timing[0] if timed else None
        for i, row in enumerate(shot, first):
            row.update(movie=movie.name, segment=title, frame=i, output_ms=i*1000//fps)
        info["frames"] += n
        info["segments"].append(dict(title=title, first=first, last=first+n-1, start_ms=first*1000//fps,
                                     end_ms=(first+n)*1000//fps, start_png=shot[0]["png"], end_png=shot[-1]["png"],
                                     wall_ms=elapsed, error_ms=elapsed-(n-1)*50 if timed else None,
                                     max_interval_ms=max(gaps) if timed else None))
    return info


def report(data):
    fps = data["fps"]
    lines = [f"# 喵刀实机回看片 · {data['label']}", "",
             "本组是固定机位实机截图的无声回放。逐帧校对 RGB，无补帧、改色、描画、裁切或缩放。"
             "保留原图和现场渲染。不同场次直接切换，每段从零开始核对游戏刻。",
             "", f"受测包为 {data['jar']}，SHA-256 为 {data['jar_sha256']}。结果只对应这份包。",
             "", f"每秒 {fps} 帧，" + ("按 20 TPS 计算为半速慢放。" if fps == 10 else "按 20 TPS 计算为正常速度。") +
             "每刻选用一张真实截图，无法反映刻间渲染。实耗为首尾两次记录的系统毫秒差。"
             "误差与每刻 50 毫秒比较，正值表示现场较慢。空白表示没有实测时钟。",
             "", "视频时间区间含起点、不含终点。frames.csv 按零起始帧号列出每张原图路径、时间、动作和校验值。"
             "原始截图均留在以下目录。"]
    if data["stance"] and not data["continuous"]:
        lines += ["", "本轮斜前视角使用旧版间断采样，连斩之间有空缺。每段有独立编号，无法据此检验衔接流畅度。"]
    for movie, item in data["movies"].items():
        dims = " × ".join(map(str, item["dimensions"]))
        lines += ["", f"## {movie}", "",
                  f"{dims}，共 {item['frames']} 帧，渲染环境为 {item['renderer']}。",
                  "", str(Path(item["segments"][0]["start_png"]).parent.as_posix()), "",
                  "| 场次 | 播放秒 | 帧号 | 原图首尾 | 实耗毫秒 | 误差毫秒 | 最大间隔毫秒 |",
                  "|---|---|---|---|---|---|---|"]
        for s in item["segments"]:
            times = ["" if s[k] is None else str(s[k]) for k in ("wall_ms", "error_ms", "max_interval_ms")]
            lines.append(f"| {s['title']} | {s['start_ms']/1000:.2f}–{s['end_ms']/1000:.2f} | "
                         f"{s['first']}–{s['last']} | {Path(s['start_png']).name} → {Path(s['end_png']).name} | "
                         + " | ".join(times) + " |")
    return "\n".join(lines) + "\n"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--stance", help="stance.py session number")
    parser.add_argument("--blade", help="blade.py session number")
    parser.add_argument("--jar", type=Path, help="require this exact candidate in every session")
    parser.add_argument("--label", required=True, help="new export name")
    parser.add_argument("--fps", type=int, choices=(10, 20), default=10)
    parser.add_argument("--ffmpeg", help="FFmpeg executable with libx264rgb support")
    parser.add_argument("--verify", action="store_true", help="read back an existing export")
    parser.add_argument("--continuous", action="store_true", help="require full capture windows in every session")
    args = parser.parse_args()
    require(re.fullmatch(r"[a-zA-Z0-9][a-zA-Z0-9_-]{0,63}", args.label), "Unsafe export label")
    require(args.blade or args.stance, "Supply --stance or --blade or both")
    require(all(re.fullmatch(r"[0-9]{13}", i) for i in (args.stance, args.blade) if i), "Invalid session")
    binary = executable(args.ffmpeg)
    sessions = [SESSIONS / kind / stamp for kind, stamp in (("blade", args.blade), ("stance", args.stance)) if stamp]
    packages = {package(path) for path in sessions}
    require(len(packages) == 1, "Blade and stance have different candidate builds")
    name, checksum = packages.pop()
    if args.jar:
        require(digest(args.jar) == checksum, "Requested candidate does not match these sessions")
    movies, renderers, folders, continuous = {}, {}, [], None
    if args.blade:
        blade = SESSIONS / "blade" / args.blade
        movies, renderer = blade_takes(blade, args.continuous)
        renderers = {key: renderer for key in movies}
        folders.append(blade / "PetalBlade" / "screenshots")
    if args.stance:
        stance = SESSIONS / "stance" / args.stance
        movies["orbit"], renderers["orbit"], continuous = stance_takes(stance, args.continuous)
        folders.append(stance / "screenshots")
    data = dict(label=args.label, fps=args.fps, jar=name, jar_sha256=checksum, blade=args.blade,
                stance=args.stance, continuous=continuous, movies={})
    data["sources"] = {relative(p): digest(p) for folder in folders for p in sorted(folder.glob("*.png"))}
    target = EXPORTS / args.label
    if args.verify:
        require(target.is_dir(), "Missing export")
    else:
        target.mkdir(parents=True, exist_ok=False)
    fields = "movie frame output_ms segment png tick millis sequence render_frame active rgb_sha256".split()
    table = io.StringIO(newline="")
    out = csv.DictWriter(table, fieldnames=fields, extrasaction="ignore", lineterminator="\n")
    out.writeheader()
    for key, shots in movies.items():
        movie = target / (key + ".mp4")
        frames = [row for _, shot in shots for row in shot]
        encode(binary, movie, frames, args.fps, args.verify)
        data["movies"][movie.name] = describe(movie, shots, args.fps, renderers[key])
        out.writerows(frames)
        print(movie, f"{len(frames)} frames / {len(shots)} shots / {len(frames)/args.fps:.2f}s", flush=True)
    require(all(digest(ROOT / p) == value for p, value in data["sources"].items()), "Original PNG changed")
    for name, value in [("README.md", report(data)), ("frames.csv", "\ufeff" + table.getvalue()),
                        ("manifest.json", json.dumps(data, indent=2, ensure_ascii=False) + "\n")]:
        path = target / name
        if args.verify:
            require(path.read_bytes() == value.encode("utf-8"), f"Changed {name}")
        else:
            with path.open("xb") as file:
                file.write(value.encode("utf-8"))
    print("RGB and timing checked.", len(data["sources"]), "original screenshots.", "Continuous orbit:", continuous)


if __name__ == "__main__":
    main()
