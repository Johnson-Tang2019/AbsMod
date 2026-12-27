"""Exercise the backup reader against all ordered pairs of six isolated trophy snapshots."""

from argparse import ArgumentParser
from hashlib import sha256
import json
from pathlib import Path
import re
from shutil import copyfile
from tempfile import TemporaryDirectory

from inspect_trophies import check_backup
from trophy import BASE, MODES
from verify import check


def snapshots(stamp, conflict):
    check(re.fullmatch(r"\d{13}", stamp), "Expected an isolated test session ID")
    base = BASE / stamp
    check(base.resolve() == base, "Unexpected session path")
    proof = json.loads((base / "trophy-proof.json").read_bytes())
    receipt = proof["sha256"]
    files = []
    for mode in MODES:
        root = base / ("snapshot-" + mode)
        player, = (root / "playerdata").glob("*.dat")
        files += [root / "level.dat", player]
        yield root, player
    files.append(base / "fresh.log")
    for file in files:
        check(file.resolve() == file and file.is_file(), "Unexpected snapshot path")
        check(sha256(file.read_bytes()).hexdigest() == receipt[file.relative_to(base).as_posix()],
              "Snapshot changed after verification")
    check(("TROPHY_CONFLICT values=431,432" in files[-1].read_text(encoding="utf-8")) == conflict,
          "Swapped conflict and control sessions")


def main():
    cli = ArgumentParser(description=__doc__)
    cli.add_argument("conflict")
    cli.add_argument("control")
    args = cli.parse_args()
    sources = list(snapshots(args.conflict, True)) + list(snapshots(args.control, False))
    check(len({path.name for _, path in sources}) == 1, "Use the same solo owner in both sessions")
    # The control injects an invalid marker after draining, then removes it in the proof phase.
    # The restricted projection cannot see the primary queue in either session.
    inbox_views = [(2, 0), (0, 2), (0, 2), (0, 0), (0, 2), (0, 2)]
    accepted = [0, 0]
    with TemporaryDirectory(dir=BASE) as scratch:
        copy = Path(scratch)
        (copy / "playerdata").mkdir()
        for i, (root, _) in enumerate(sources):
            copyfile(root / "level.dat", copy / "level.dat")
            for j, (_, player) in enumerate(sources):
                copyfile(player, copy / "playerdata" / player.name)
                for partial in (False, True):
                    expected = inbox_views[i] == inbox_views[j] if partial else i == j and i in (3, 5)
                    try:
                        result = check_backup(copy, inbox_only=partial)
                    except ValueError:
                        check(not expected, f"Rejected compatible records {i}/{j}/{partial}")
                    else:
                        check(expected, f"Accepted incompatible records {i}/{j}/{partial}")
                        check((len(result.inbox), len(result.held)) == inbox_views[i], "Unexpected inbox or inventory")
                        check(len(result.queue) == (2 if i == 3 and not partial else 0), "Unexpected primary queue")
                        accepted[int(partial)] += 1
    check(accepted == [2, 18], "Unexpected projection totals")
    check(sources == list(snapshots(args.conflict, True)) + list(snapshots(args.control, False)), "Source changed")
    print("TROPHY_PAIRS_PASS checks=72 full=2 inbox_only=18 rejected=52")


if __name__ == "__main__":
    main()
