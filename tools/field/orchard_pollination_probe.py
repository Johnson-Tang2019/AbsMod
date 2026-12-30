"""Replay a verified field transcript with individual, in-memory counterexamples."""
import argparse
from copy import deepcopy

import run
from orchard_pollination import folder
from orchard_pollination_check import verify
from orchard_pollination_review import transcript
from verify import check, read_table


def probe(base):
    report = verify(base)
    cfg = read_table(base / "pollination.json")
    lines = run.read(base / "qa.log").splitlines()
    rejected = []

    def reject(label, change):
        altered, log = deepcopy(report), list(lines)
        change(altered, log)
        try:
            transcript(log, cfg, altered)
        except ValueError:
            rejected.append(label)
        else:
            raise ValueError(f"Accepted {label}")

    reject("missing_step", lambda r, _: r["steps"].pop())
    reject("reordered", lambda r, _: r["steps"].reverse())
    reject("missing_photo", lambda r, _: r["screenshots"].popitem())
    reject("extra_click", lambda r, log: log.append(next(s for s in log if s.startswith("POLLEN_CLICK "))))
    reject("wrong_slot", lambda r, _: r["steps"][0].update(slot="7"))
    reject("unexpected_wear", lambda r, _: r["steps"][0].update(wear="2"))
    reject("wrong_credit", lambda r, _: r["steps"][0].update(personal="15"))
    reject("inventory", lambda r, _: r["steps"][0].update(fruit="12"))
    reject("missing_meal", lambda r, _: r["steps"][0].update(meal="13"))
    reject("ticks", lambda r, _: r["steps"][0].update(start=r["steps"][0]["tick"]))
    reject("garden", lambda r, _: r["final"].update(garden="7777"))
    for key in ("NOTICE", "DROP", "HIT", "GROW", "SHAPE"):
        relevant = [s for s in lines if s.startswith(f"POLLEN_{key} ")]
        if relevant:
            reject("missing_" + key, lambda r, log: log.remove(relevant[-1]))
    print("POLLEN_REJECT", base.name, len(rejected), ",".join(rejected))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("session", nargs="+")
    for stamp in parser.parse_args().session:
        probe(folder(stamp))
