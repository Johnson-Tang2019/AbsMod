"""Negative controls on in-memory copies of a successful duet's logs. Never start a client."""
import re
import sys

from supper_party import folder
from supper_party_check import A, B, SIDES, timeline, audit_network, check


def review(base):
    lines = {s: (base / s / "session.log").read_text(encoding="utf8", errors="replace").splitlines() for s in SIDES}
    timeline(lines)
    audit_network(lines)
    controls = [
        ("SUPPER_STATE step=BORROW player=" + B, "personal", "1"),
        ("SUPPER_STATE step=CONTROL_TEA player=" + B, "shared", "11"),
        ("SUPPER_STATE step=CONTROL_TEA player=" + B, "bottles", "0"),
        ("SUPPER_STATE step=CONTROL_TEA player=" + B, "pairs", "1"),
        ("SUPPER_STATE step=CONTROL_TEA player=" + A, "seconds", "300"),
        ("SUPPER_STATE step=BOTH_EAT player=" + A, "status", "none"),
        ("SUPPER_STATE step=REJOIN player=" + A, "status", "drink"),
        ("SUPPER_STATE step=REJOIN player=" + B, "seconds", "120"),
        ("SUPPER_STATE step=BOTH_DRINK player=" + A, "fire", "1200"),
        ("SUPPER_STATE step=BOTH_DRINK player=" + B, "fire", "0"),
        ("SUPPER_STATE step=END player=" + B, "pairs", "0"),
        ("SUPPER_STATE step=END player=" + A, "bottles", "2"),
        ("SUPPER_HANDOFF ", "count", "2"),
        ("SUPPER_SAMPLE step=BOTH_EAT", "player", B),
        ("SUPPER_PRESS step=SERVE_A", "valid", "false"),
        ("SUPPER_USE step=BORROW", "valid", "false"),
        ("SUPPER_ROLL step=CAST_B", "player", A),
        ("NET_STATS player=" + B, "minUs", "50000"),
    ]
    for label, key, wrong in controls:
        logs = {s: list(values) for s, values in lines.items()}
        rows = logs["server"]
        i = next(i for i, r in enumerate(rows) if r.startswith(label))
        changed = re.sub(rf"\b{key}=\S+", f"{key}={wrong}", rows[i])
        check(changed != rows[i], "Bad negative control " + label + key)
        rows[i] = changed
        try:
            audit_network(logs)
            timeline(logs)
        except ValueError:
            continue
        raise AssertionError("Unexpected acceptance " + label + key)
    print("SUPPER_NEGATIVE_CONTROLS", base.name, len(controls))


if __name__ == "__main__":
    for session in sys.argv[1:]:
        review(folder(session))
