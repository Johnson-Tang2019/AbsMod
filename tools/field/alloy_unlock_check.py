"""Read and compare the sealed sources, saved FTB team data, player NBT and live observations."""

import json
from zipfile import ZipFile

from alloy_unlock import ALLOY, BLADE, ORE, OWNER, PAW, TASK, TRIGGER, graph, snapshot, source
from field_nbt import read_player
import reopen
import run
from verify import check, read_table


def read_state(world):
    data = read_player(world / "playerdata" / f"{OWNER}.dat")
    embedded = read_player(world / "level.dat", 32 << 20)["Data"]["Player"]
    fields = ("Inventory", "XpLevel", "XpTotal", "XpP", "playerGameType")
    player = {key: data[key] for key in fields}
    check(player == {key: embedded[key] for key in fields} and player["playerGameType"] == 0, "Survival NBT mismatch")
    adv = read_table(world / "advancements" / f"{OWNER}.json")
    team, = reopen.team(world).values()
    check(team["uuid"] == OWNER.replace("-", ""), "Changed team owner")
    ingots = sum(i["count"] for i in data["Inventory"] if i["id"] == "absmod:rose_gold_ingot")
    return {"ingots": ingots, "player": player, "team": team, "members": reopen.snapshot(world / "ftbteams"),
            "earned": {k: v for k, v in adv.items() if isinstance(v, dict) and v.get("done")},
            "progress": {k: v for k, v in adv.items() if k.startswith("absmod:progression/")}}


def compare(mode, before, after):
    check(all(after["earned"].get(key) == value for key, value in before["earned"].items()),
          "A previous personal advancement or its original criteria changed")
    for key in ("player", "members", "progress"):
        check(before[key] == after[key], f"Changed {key} in {mode}")
    old, new = before["team"], after["team"].copy()
    if mode in ("stock", "spent"):
        for section in ("task_progress", "started", "completed"):
            keys = {TASK} if section == "task_progress" else {ALLOY, TASK}
            check(new[section].keys() - old[section].keys() == keys, f"Unexpected new {section}")
            check(all(new[section][key] > 0 for key in keys), f"Empty credit in {section}")
            new[section] = {k: v for k, v in new[section].items() if k not in keys}
    check(new == old, "Existing task, timestamp, reward or team changed")


def advancement(profile):
    file, = (profile / "mods").glob("absmod-neoforge-*.jar")
    with ZipFile(file) as jar:
        return json.loads(jar.read("data/absmod/advancement/progression/rose_alloy.json"))


def verify(base):
    info = read_table(base / "alloy.json")
    mode, legacy = info["case"], info["case"] == "legacy"
    mods = {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}
    check(mods == read_table(base / "profile.json") and mods[info["file"]] == info["sha256"], "Profile changed")
    old = graph(base / "reference" / reopen.EXPORT.relative_to(run.ROOT), True)
    check(graph(base / reopen.QUESTS, legacy) == (old if legacy else {**old, ALLOY: []}),
          "Unexpected live dependency changes")
    definition = advancement(base)
    check(definition["parent"] == "absmod:progression/root" and definition["criteria"] == {
        "acquire": {"trigger": "minecraft:inventory_changed",
                    "conditions": {"items": [{"items": "absmod:rose_gold_ingot"}]}}}, "Wrong trigger")
    src = source(mode, info["prior"])
    world = base / "saves" / info["name"]
    state = read_state(world)
    team = state["team"]
    check(state["progress"][TRIGGER]["done"] and state["ingots"] == info["ingots"], "Unexpected personal progress")
    check((ALLOY in team["completed"]) == (not legacy) and (TASK in team["completed"]) == (not legacy)
          and team["task_progress"].get(TASK, 0) == int(not legacy), "Unexpected FTB status")
    if mode != "completed":
        check(ORE in team["completed"] and not {PAW, BLADE}.intersection(team["completed"]), "Unexpected quest gates")
        check(not any(state["progress"].get("absmod:progression/" + k, {}).get("done")
                      for k in ("paw_crystal", "normal_stage_1")), "Blade or paw obtained")
    log = run.read(base / "qa.log")
    stamp = team["completed"].get(ALLOY, 0)
    check(f"FIELD_PASS alloy mode={mode} world={world.name}" in log and "FIELD_FAIL" not in log
          and "All dimensions are saved" in log and (base / "screenshots/alloy.png").stat().st_size > 1000,
          "Missing passed client or saved world")
    check(f"ALLOY_CLIENT done={str(not legacy).lower()} " in log
          and f"pickups=0 smelts={int(mode == 'fresh')} team={OWNER} timestamp={stamp}" in log,
          "Client or server disagrees with save")
    if mode == "fresh":
        check(all(token in log for token in ("ALLOY_MINED ", "ALLOY_FURNACE ", "ALLOY_TAKEN "))
              and state["ingots"] == 1 and set(state["progress"]) == {TRIGGER, "absmod:progression/rose_vein"},
              "Missing independent mining and furnace evidence")
    if mode in ("legacy", "stock", "spent"):
        check(state["ingots"] == (0 if mode == "spent" else 3), "Wrong source inventory")
        staff, = [s for s in state["player"]["Inventory"] if s["id"] == "absmod:blossom_staff"]
        if mode == "spent":
            check(staff["components"]["absmod:weapon_mastery"]["rank"] == 3, "Missing original staff")
    if mode == "completed":
        check(stamp > 0 and len(team["claimed_rewards"]) > 0, "Expected prior credit and claim")
    counts = [len(team[key]) for key in ("task_progress", "started", "completed", "claimed_rewards")]
    if src:
        check(snapshot(src) == read_table(base / "source.json"), "Original verification source changed")
        if mode != "reopen":
            original = src.parents[1]
            check(graph(original / reopen.QUESTS, True) == old, "Wrong legacy source graph")
            check(advancement(original) == {**definition, "parent": "absmod:progression/paw_crystal"},
                  "Unexpected changes beyond personal display parent")
        before = read_state(src)
        compare(mode, before, state)
    print("ALLOY_VERIFIED", base.name, mode, info["sha256"][:12], "ingots=" + str(state["ingots"]),
          "timestamp=" + str(stamp), "records=" + "/".join(map(str, counts)), flush=True)
