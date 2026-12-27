"""Make a silent, side-by-side variable-rate replay from two hash-verified plain wrist sessions.

Each cut starts at its own first rendered acknowledgement. Independent render clocks are aligned only at
that sample. Every saved PNG is shown, in order, at its original relative render time multiplied by the
slowdown. While one camera updates, the other holds its current sample. No motion interpolation, redraw,
retiming to constant FPS or fabricated in-between poses. Temporary layout labels live above both views.
"""

import argparse
from bisect import bisect_right
from hashlib import sha256
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile

import run
import wrist_showcase as wrist
from verify import check

SLOW = 4
HEADER = 64
NAMES = wrist.CUTS[:10]
SIZE_LIMIT = 10 * 1024 * 1024


def executable(given):
    choices = (given, os.getenv("IMAGEIO_FFMPEG_EXE"), shutil.which("ffmpeg"),
               "D:/Program Files/PCL2/.minecraft/ffmpeg-8.0-essentials_build/bin/ffmpeg.exe")
    for file in choices[:1] if given else choices:
        if file and Path(file).is_file():
            return Path(file).resolve()
    raise ValueError("Supply --ffmpeg with libx264 and drawtext")


def source(session, jar):
    base = wrist.folder(session)
    if jar is None:
        jar, = (base / "mods").glob("absmod-neoforge-*.jar")
    proof = wrist.verify(base, jar, "plain", True)
    check(re.fullmatch(r"absmod-neoforge-[0-9.]+\+1\.21\.1\.jar", proof["jar"]), "Unexpected candidate name")
    return proof


def identity(take):
    base = wrist.folder(take["id"])
    info = {key: take[key] for key in ("id", "renderer", "jar", "sha256", "joined")}
    info["take_sha256"] = run.digest(base / "take.json")
    info["log_sha256"] = run.digest(base / "qa.log")
    info["frames"] = {name: [{k: row[k] for k in ("name", "tick", "nanos", "age", "sha256")}
                             for row in take["shots"][name]["frames"]] for name in NAMES}
    return info


def timeline(takes):
    """Use timestamps from wristOutput(), rounded only once to the MP4 microsecond clock."""
    cursor = 0
    events, scenes = [], []
    for name in NAMES:
        clips = [t["shots"][name] for t in takes]
        times = []
        for clip in clips:
            rows = clip["frames"]
            origin = int(rows[clip["first"]]["nanos"])
            ticks = [round((int(row["nanos"]) - origin) * SLOW / 1000) for row in rows]
            check(all(a < b for a, b in zip(ticks, ticks[1:])), "Duplicate capture time " + name)
            times.append(ticks)
        # Each shot ends after the last sample. Its observed preceding interval is the tail hold.
        ends = [series[-1] + series[-1] - series[-2] for series in times]
        start = min(series[0] for series in times)
        stop = max(ends)
        stamps = sorted((set(times[0]) | set(times[1]) | set(ends)) - {stop})
        first = len(events)
        for stamp in stamps:
            frames = []
            for clip, series, end in zip(clips, times, ends, strict=True):
                i = bisect_right(series, stamp) - 1
                frames.append(None if i < 0 or stamp >= end else clip["frames"][i]["name"])
            check(any(frames), "Empty interval")
            events.append(dict(pts=cursor + stamp - start, left=frames[0], right=frames[1]))
        scenes.append(dict(name=name, first=first, last=len(events) - 1, align=cursor - start))
        cursor += stop - start
    for side, take in zip(("left", "right"), takes, strict=True):
        shown = [e[side] for e in events if e[side] is not None]
        expected = [row["name"] for name in NAMES for row in take["shots"][name]["frames"]]
        check(list(dict.fromkeys(shown)) == expected, "Skipped or reordered real samples")
        for scene in scenes:
            clip = take["shots"][scene["name"]]
            anchor, = [e for e in events if e["pts"] == scene["align"]]
            check(anchor[side] == clip["frames"][clip["first"]]["name"], "Could not align " + scene["name"])
    return dict(segments=scenes, frames=events, end=cursor)


def chunks(indices):
    start = last = None
    for index in indices:
        if last is not None and last + 1 != index:
            yield start, last
            start = None
        if start is None:
            start = index
        last = index
    if last is not None:
        yield start, last


def prepare(directory, takes, plan, font, rehearsal, width):
    shutil.copyfile(font, directory / "label.ttc")
    views = []
    events = plan["frames"]
    height = width * 9 // 16
    for i, (side, take) in enumerate(zip(("left", "right"), takes, strict=True)):
        root = wrist.folder(take["id"]) / "screenshots"
        lines = ["ffconcat version 1.0"]
        missing = [j for j, row in enumerate(events) if row[side] is None]
        fallback = next(e[side] for e in events if e[side] is not None)
        for j, row in enumerate(events):
            end = events[j + 1]["pts"] if j + 1 < len(events) else plan["end"]
            # When the other camera started earlier, a black panel replaces the absent side in full.
            path = root / ((row[side] or fallback) + ".png")
            try:
                filename = Path(os.path.relpath(path, directory)).as_posix()
            except ValueError:
                filename = path.as_posix()
            escaped = filename.replace("'", "'\\''")
            lines.extend([f"file '{escaped}'", "option framerate 1000000", f"duration {(end-row['pts'])/1e6:.6f}"])
        run.write(directory / f"{side}.ffconcat", "\n".join(lines) + "\n")
        version = take["jar"].split("-")[2].split("+")[0]
        label = "自检  SAME TAKE" if rehearsal else ("更新前  BEFORE" if i == 0 else "更新后  AFTER")
        filters = ["setsar=1"]
        if width != 1280:
            filters.append(f"scale={width}:{height}:flags=lanczos")
        filters.append(f"pad={width}:{height + HEADER}:0:{HEADER}:color=0x251d2b")
        for begin, finish in chunks(missing):
            filters.append(f"drawbox=x=0:y={HEADER}:w=iw:h={height}:t=fill:color=black:enable='between(n,{begin},{finish})'")
        font_args = "drawtext=fontfile=label.ttc:fontsize=25:fontcolor=0xffedf6:y=(64-text_h)/2"
        filters.append(f"{font_args}:text='{version}    {label}':x=26")
        for scene in plan["segments"]:
            direction, number = scene["name"].split("-")
            hand = "右手  RIGHT" if direction == "right" else "左手  LEFT"
            title = f"{hand}   {number} / 5     0.25x"
            filters.append(f"{font_args}:text='{title}':x=w-text_w-26:enable='between(n,{scene['first']},{scene['last']})'")
        views.append(f"[{i}:v]" + ",".join(filters) + f"[{side}]")
    views.append("[left][right]hstack=inputs=2:shortest=1,format=yuv420p[view]")
    run.write(directory / "views.ffgraph", ";\n".join(views) + "\n")


def ffmpeg(binary, command, cwd):
    result = subprocess.run([str(binary), "-nostdin", "-hide_banner", *command], cwd=cwd,
                            capture_output=True, timeout=240)
    check(result.returncode == 0, result.stderr.decode(errors="replace")[-1800:])
    return result.stdout.decode(errors="replace"), result.stderr.decode(errors="replace")


def audit(binary, path, plan, width):
    """Decode every frame and verify exact timestamps and the absence of an audio stream."""
    packet_text, _ = ffmpeg(binary, ["-loglevel", "error", "-i", path.name, "-map", "0:v:0", "-c:v", "copy",
                                     "-f", "framehash", "-"], path.parent)
    packets = [line.split(",") for line in packet_text.splitlines() if line.startswith("0,")]
    times = [event["pts"] for event in plan["frames"]] + [plan["end"]]
    check("#tb 0: 1/1000000" in packet_text and [int(row[3]) for row in packets] == [
        b - a for a, b in zip(times, times[1:])], "An MP4 sample duration changed")
    text, log = ffmpeg(binary, ["-i", path.name, "-map", "0:v:0", "-vsync", "passthrough", "-enc_time_base", "1:1000000",
                                "-f", "framehash", "-"], path.parent)
    check("Audio:" not in log and "Video: h264" in log and "yuv420p" in log, "Unexpected media streams")
    check("#tb 0: 1/1000000" in text and f"#dimensions 0: {width*2}x{width*9//16+HEADER}" in text, "Wrong video size or clock")
    rows = [line.split(",") for line in text.splitlines() if line.startswith("0,")]
    check([int(r[2]) for r in rows] == [frame["pts"] for frame in plan["frames"]], "Frame timestamps changed")
    return sha256("\n".join(r[-1].strip() for r in rows).encode()).hexdigest()


def encode(binary, output, takes, plan, font, rehearsal):
    with tempfile.TemporaryDirectory(prefix="wrist-encode-", dir=output.parent) as scratch:
        directory = Path(scratch)
        for width, crf in ((1280, 20), (960, 23), (800, 26)):
            prepare(directory, takes, plan, font, rehearsal, width)
            temp = directory / f"view-{width}.mp4"
            # The PNG demuxer otherwise truncates the last unpaired duration to one microsecond.
            tail = plan["end"] - plan["frames"][-1]["pts"]
            finish = rf"setts=duration=if(eq(N\,{len(plan['frames'])-1})\,{tail}\,DURATION)"
            ffmpeg(binary, ["-loglevel", "error", "-filter_complex_threads", "1", "-safe", "0", "-i", "left.ffconcat",
                            "-safe", "0", "-i", "right.ffconcat", "-filter_complex_script", "views.ffgraph",
                            "-map", "[view]", "-an", "-vsync", "passthrough", "-enc_time_base", "1:1000000",
                            "-video_track_timescale", "1000000", "-c:v", "libx264", "-threads", "3",
                            "-x264-params", "fps=60/1", "-bf", "0", "-pix_fmt", "yuv420p", "-crf", str(crf),
                            "-preset", "veryfast", "-bsf:v", finish, "-movflags", "+faststart", temp.name], directory)
            if temp.stat().st_size >= SIZE_LIMIT:
                continue
            decoded = audit(binary, temp, plan, width)
            check(not output.exists(), "Output already exists")
            temp.rename(output)
            return width, crf, decoded
    raise ValueError("Could not fit under 10 MiB")


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("old", help="ID of the previous plain wrist run")
    cli.add_argument("new", help="ID of the joined plain wrist run")
    cli.add_argument("--old-jar", type=Path, help="Optional original baseline package for independent hash verification")
    cli.add_argument("--jar", type=Path, help="Optional original updated package for independent hash verification")
    cli.add_argument("--out", type=Path, help="Destination MP4. Also writes a frame and SHA-256 manifest beside it.")
    cli.add_argument("--ffmpeg")
    cli.add_argument("--font", type=Path, default=Path("C:/Windows/Fonts/msyh.ttc"))
    cli.add_argument("--verify", action="store_true", help="Read back the saved evidence without encoding")
    cli.add_argument("--self-check", action="store_true", help="Test-only same-session replay, marked in both headers")
    args = cli.parse_args()
    binary = executable(args.ffmpeg)
    takes = [source(args.old, args.old_jar), source(args.new, args.jar)]
    first, second = takes
    if args.self_check:
        check(first == second and args.out is not None, "Self-check requires the same session and a separate destination")
    else:
        check(not first["joined"] and second["joined"] and first["sha256"] != second["sha256"]
              and first["id"] != second["id"] and first["setup"]["dummy"] != second["setup"]["dummy"],
              "Need two independent before and after sessions")
    check(first["dependencies"] == second["dependencies"] and [h["damage"] for h in first["hits"]]
          == [h["damage"] for h in second["hits"]], "Different game dependencies or primary losses")
    plan = timeline(takes)
    video = (args.out or wrist.folder(args.new) / "wrist-comparison.mp4").absolute()
    manifest = video.with_suffix(".json")
    check(video.suffix == ".mp4" and video.resolve() == video and manifest.resolve() == manifest,
          "Use an unlinked MP4 destination")
    check(video.exists() == manifest.exists() == args.verify, "Use --verify for an existing complete pair")
    if args.verify:
        saved = wrist.load(manifest)
        width, crf = saved["view_width"], saved["crf"]
        decoded = audit(binary, video, plan, width)
    else:
        video.parent.mkdir(parents=True, exist_ok=True)
        width, crf, decoded = encode(binary, video, takes, plan, args.font, args.self_check)
    report = dict(inputs=list(map(identity, takes)), rehearsal=args.self_check, slowdown=SLOW,
                  alignment="first recorded confirmed hand draw per clip, independent runs",
                  sampling="render sample nanos, first two cut draws then selected draws, no interpolation",
                  timebase="microseconds", plan=plan, view_width=width, crf=crf, header=HEADER,
                  decoded_sha256=decoded, sha256=run.digest(video), bytes=video.stat().st_size)
    if args.verify:
        check(saved == report, "Changed video, sampled images, timing or source evidence")
    else:
        run.write(manifest, json.dumps(report, indent=2) + "\n")
    print("WRIST_GALLERY_OK", video, report["sha256"], f"{report['bytes']} bytes", f"frames={len(plan['frames'])}",
          f"duration~{plan['end']/1e6:.2f}s", f"self_check={args.self_check}", flush=True)


if __name__ == "__main__":
    main()
