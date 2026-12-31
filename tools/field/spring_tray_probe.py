"""Perturb evidence in memory to check failures without altering any sealed source file."""
from spring_tray_trace import validate
from verify import check


def probes(mode, lines, trays, prior, comparators, **options):
    scenarios = [
        ("TRAY_STATE ", "credits", 100),
        ("TRAY_STATE ", "gems", 475),
        ("TRAY_STATE ", "wear", 64),
        ("TRAY_STATE ", "flowers", 0),
        ("TRAY_STATE ", "age", 4),
        ("TRAY_STATE ", "tint", "changed"),
        ("TRAY_STATE ", "crystals", -1),
        ("TRAY_STATE ", "slot", 8),
        ("TRAY_USE ", "dx", "1"),
        ("TRAY_NOTICE ", "key", "bad"),
    ]
    if comparators:
        scenarios.extend([("TRAY_SIGNAL ", "comparator", 16), ("TRAY_SIGNAL ", "direct", 16),
                          ("TRAY_STATE ", "emptyHand", "changed")])
    if mode != "resume":
        scenarios.extend([("TRAY_CRAFT ", "copper", "7"), ("TRAY_PLACE ", "x", 11)])
    if mode == "grow":
        scenarios.extend([("TRAY_CLOCK x=9 ", "hot", "false"), ("TRAY_CLOCK x=7 ", "age", 2)])
        if options.get("full_hint"):
            scenarios.extend([("TRAY_PIN ", "key", "collect"), ("TRAY_PIN ", "width", 200)])
    if mode == "resume":
        scenarios.extend([("TRAY_CLOCK x=9 ", "due", 0), ("TRAY_CAPACITY ", "empty", 2),
                          ("TRAY_RELEASE ", "elapsed", 1)])
        scheduled = prior["scheduled"]
        for delta in (-1, 1, 4):
            scenarios.append((f"TRAY_CLOCK x=9 tick={scheduled} age=3 ", "tick", scheduled + delta))
        if prior.get("ticket_required"):
            scenarios.extend([("TRAY_TICKET ", "count", 2), ("TRAY_TICKET ", "due", scheduled + 4)])
    if mode == "edges":
        scenarios.extend([("TRAY_RETURN ", "crystal", 2), ("TRAY_COLLECT ", "flowers", 8)])
    if mode == "unload":
        ticking = next(s for s in lines if s.startswith("TRAY_REJOIN ") and "ticking=true" in s)
        active = ticking.split(" a=", 1)[0]
        scenarios.extend([("TRAY_RETURN ", "crystal", 1), ("TRAY_PLAN point=replaced ", "due", 0),
                          ("TRAY_PLAN point=open ", "covered", "true"), ("TRAY_CHUNK event=load ", "a", 2),
                          ("TRAY_TRAVEL event=return ", "samples", 10), ("TRAY_DISK x=7 ", "count", 2),
                          ("TRAY_DISK x=7 ", "delay", 0), ("TRAY_ABSENT ", "loaded", "true"),
                          ("TRAY_REJOIN ", "b", 2), ("TRAY_STATE name=returned-a ", "age", 3),
                          ("TRAY_PLAN point=returned ", "deadline", 0), ("TRAY_STATE name=once-a ", "gems", 17),
                          (active, "planA", -42), (active, "planB", -42), (active, "tick", 0)])
    if mode == "replant":
        scenarios.extend([("TRAY_RETURN ", "crystal", 1), ("TRAY_PLAN point=replaced ", "due", 0),
                          ("TRAY_PLAN point=old-due ", "deadline", 0), ("TRAY_PLAN point=missed ", "covered", "false"),
                          ("TRAY_PLAN point=open ", "covered", "true"), ("TRAY_STATE name=old-due ", "age", 2)])
    for prefix, field, value in scenarios:
        position = next(i for i, s in enumerate(lines) if s.startswith(prefix))
        tokens = lines[position].split()
        edited = [f"{field}={value}" if s.startswith(field+"=") else s for s in tokens]
        check(tokens != edited, f"Unchanged control {field}")
        updated = lines.copy()
        updated[position] = " ".join(edited)
        try:
            validate(mode, updated, trays, prior, comparators, **options)
        except ValueError:
            continue
        raise AssertionError(f"Accepted altered {prefix} {field}")
    return len(scenarios)
