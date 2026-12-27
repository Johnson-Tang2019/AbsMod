"""Play through one optional postcard album on a fresh copy of the six-landmark survey."""

import argparse
import json
from pathlib import Path
import re
import time
from uuid import UUID

import echo
import party
import run


def verify(base, jar):
    manifest = json.loads(run.read(base / "profile.json"))
    if jar:
        echo.check(manifest.get(jar.name) == run.digest(jar), "Unexpected candidate JAR")
    for participant in ("server", *party.PLAYERS):
        actual = {p.name: run.digest(p) for p in (base / participant / "mods").glob("*.jar")}
        echo.check(actual == manifest, "Mismatched game profiles")
    server = base / "server"
    log = party.session_log(server)
    plan = json.loads(run.read(base / "plan.json"))
    quests = plan["matrix"] == "quests"
    echo.check(plan["profile"] == "outing" and "OUTING_PASS quests=" + str(quests).lower() in log
               and log.count("OUTING_SITE ") == 7 and log.count("OUTING_REST ") == 2
               and "OUTING_FAIL" not in log, "Outing did not finish")
    world = server / ("absmod-party-" + base.name)
    ids = {row["name"]: str(UUID(row["uuid"])) for row in json.loads(run.read(server / "usercache.json"))}
    for index, name in enumerate(party.PLAYERS):
        earned = json.loads(run.read(world / "advancements" / (ids[name] + ".json")))
        for key in ("gentle_brush", "cat_rest", "cat_nest", "outings/first"):
            echo.check(earned["absmod:progression/" + key]["done"], f"Missing {key} for {name}")
        album = earned.get("absmod:progression/outings/album", {}).get("done")
        echo.check(bool(album) == (index == 0), f"Wrong personal goal for {name}")
        client = party.session_log(base / name)
        echo.check("OUTING_CLOSED" in client and "OUTING_FAIL" not in client and client.count("OUTING_REJOIN ") == 2
                   and client.count("OUTING_PAGE ") == 4, f"Client evidence {name}")
        for key in ("waiting", "first", "mill", "second"):
            path = base / name / "screenshots" / f"outing-{key}.png"
            echo.check(path.stat().st_size > 5000, f"Missing {name} {key}")
    party.report(base.name, f"OUTING_SAVED clients=2 cats=3 quests={quests} reconnects=2 views=8")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--compile-only", action="store_true")
    parser.add_argument("--without-quests", action="store_true", help="Skip FTB objectives during development")
    parser.add_argument("--verify", metavar="SESSION", help="Read back files from a closed run")
    parser.add_argument("--timeout", type=int, default=480)
    args = parser.parse_args()
    args.shared_chest = False
    run.TESTS = run.ROOT / "build/season19"
    root = run.TESTS / "outing"
    if args.verify:
        if not re.fullmatch(r"[0-9]{13}", args.verify):
            parser.error("Expected a local numeric session")
        verify(root / args.verify, args.jar)
        return
    base = root / str(time.time_ns() // 1_000_000)
    _, classes, resources = run.prepare("outing", base, args.jar)
    if args.compile_only:
        return
    echo.configure(base, classes, resources, args, profile="outing")
    echo.play(base, args.timeout, prefix="OUTING")
    verify(base, args.jar)


if __name__ == "__main__":
    main()
