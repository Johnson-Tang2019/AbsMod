"""Export a verified single-player step, deflection and return strike from real consecutive game ticks."""
import argparse
import json
import re
from pathlib import Path

from guard_showcase import BASE, data, verify
from stance_reel import capture, digest, encode, executable, require


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("session")
    parser.add_argument("--jar", type=Path, required=True)
    parser.add_argument("--ffmpeg")
    parser.add_argument("--fps", type=int, choices=(10, 20), default=20)
    parser.add_argument("--verify", action="store_true")
    args = parser.parse_args()
    require(re.fullmatch(r"[0-9]{13}", args.session), "Expected the showcase ID")
    base = BASE / args.session
    require(base.resolve() == base and base.is_dir(), "Not a showcase directory")
    options = data(base / "showcase.json")
    verify(base, options, args.jar, True)
    take = data(base / "take.json")
    require(take["skipped_ticks"] == 0, "Skipped game ticks. Keep this session as stills.")
    selected = []
    for index, frame in enumerate(take["frames"]):
        phases = [key for key, names in take["visible"].items() if frame["name"] in names]
        selected.append(capture(base, frame["name"] + ".png", frame["tick"],
                                frame["nanos"] // 1_000_000, index, phases))
    prefix = f"guard-{args.fps}"
    movie = base / (prefix + ".mp4")
    log = base / (prefix + ".json")
    require(log.is_file() == args.verify and not log.is_symlink() and not movie.is_symlink(),
            "Use --verify to check an existing reel")
    encode(executable(args.ffmpeg), movie, selected, args.fps, args.verify)
    report = dict(options=options, session=args.session, fps=args.fps, frames=selected,
                  release=digest(args.jar), footage=digest(movie), source=digest(base / "take.json"))
    if args.verify:
        require(data(log) == report, "Recorded sources or output changed")
    else:
        log.write_text(json.dumps(report, indent=2) + "\n", encoding="utf8")
    print("GUARD_REEL_OK", args.session, f"frames={len(selected)}", report["footage"], movie.stat().st_size)


if __name__ == "__main__":
    main()
