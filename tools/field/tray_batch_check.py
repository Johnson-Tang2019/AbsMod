"""Cross-check live observations against two independent on-disk region snapshots and timing samples."""
import csv
from math import ceil
from statistics import mean

from field_nbt import read_player
from review import closed_files
from spring_tray_check import TRAY, first_chunk
from tray_session import DIGEST, check_player, read_session, screenshots, seal
from verify import check, records


def distribution(rows, field):
    data = sorted(r[field] / 1_000_000 for r in rows if r[field] > 0)
    return dict(mean=round(mean(data), 3), p50=round(data[ceil(len(data)*.5)-1], 3),
                p95=round(data[ceil(len(data)*.95)-1], 3), p99=round(data[ceil(len(data)*.99)-1], 3),
                maximum=round(max(data), 3), peak=max(rows, key=lambda r: r[field])["tick"],
                over={str(limit): sum(x > limit for x in data) for limit in (50, 100, 250, 500, 1000)})


def performance(path, first, check_tick, finish):
    with path.open(encoding="utf8", newline="") as source:
        rows = [{k: int(v) for k,v in row.items()} for row in csv.DictReader(source)]
    check([r["tick"] for r in rows] == list(range(rows[0]["tick"], finish + 1)), "Missing sample")
    check(all(r["pre_to_post_ns"] > 0 and r["probe_ns"] > 0 for r in rows), "Clock problem")
    sections = {"all": rows, "away": [r for r in rows if r["segment"] == 1],
                "return": [r for r in rows if first-20 <= r["tick"] <= first+60],
                "steady": [r for r in rows if first+60 < r["tick"] < check_tick-20],
                "second": [r for r in rows if check_tick-20 <= r["tick"] <= check_tick+60]}
    results = {}
    for name, section in sections.items():
        results[name] = dict(start=section[0]["tick"], end=section[-1]["tick"], samples=len(section),
                             **{key: distribution(section, key) for key in ("pre_to_post_ns", "post_gap_ns", "probe_ns")})
    results["detail"] = [r for r in rows if r["tick"] in (first, first+1, check_tick-1, check_tick)]
    return results


def region(path, seed_times, trigger, control, after):
    chunk = first_chunk(path)
    stamp = chunk["LastUpdate"]
    state, = [s["block_states"] for s in chunk["sections"] if s["Y"] == 6]
    palette, words = state["palette"], state["data"]
    bits = max(4, (len(palette)-1).bit_length())
    def lookup(x,y,z):
        offset, shift = divmod((y%16)*256 + z*16 + x, 64//bits)
        word = int.from_bytes(words[8*offset:8*offset+8], "big")
        return palette[(word >> (shift*bits)) & ((1<<bits)-1)]
    timers = {(e["x"],e["y"],e["z"]): e["Deadline"] for e in chunk["block_entities"]
              if e["id"] == "absmod:garden_timer"}
    ticks = [t for t in chunk["block_ticks"] if t["i"] == TRAY]
    queue = {(e["x"],e["y"],e["z"]): stamp + e["t"] for e in ticks}
    check(len(timers) == 48 and len(queue) == len(ticks) == (12 if after else 48), "Queue count")
    for i in range(48):
        x, z, covered = 2+i%12, 2+3*(i//12), i%4 == 0
        pos = (x,100,z)
        top = lookup(x,101,z)
        block = lookup(*pos)
        age = (2 if covered else 3) if after else 1
        deadline = (trigger + (1800 if covered else 900)) if after else seed_times[i//12]+900
        check(block["Name"] == TRAY and block["Properties"]["age"] == str(age)
              and block["Properties"]["notes"] == "0" and block["Properties"]["tinted"] == "false"
              and top["Name"] == ("minecraft:calcite" if covered and not after else "minecraft:air")
              and timers[pos] == deadline and queue.get(pos) == (None if age == 3 else deadline),
              "Unexpected tray " + str(pos))
    button = lookup(14,100,14)
    other = [t for t in chunk["block_ticks"] if t["i"] == "minecraft:stone_button"]
    check(button["Name"] == "minecraft:stone_button" and button["Properties"]["powered"] == str(not after).lower(),
          "Unexpected control block")
    if after:
        check(not other, "Unrelated schedule persisted after release")
    else:
        check(len(other) == 1 and (other[0]["x"], other[0]["y"], other[0]["z"]) == (14,100,14)
              and stamp + other[0]["t"] == control, "Unrelated schedule missing")
    return stamp


def verify(home, archive=False):
    _, world, lines = read_session(home, "batch")

    def one(name):
        row, = records(lines, "BATCH_"+name)
        return row
    start = int(one("START")["tick"])
    seeds = records(lines, "BATCH_SEED")
    times = [start+30+15*i for i in range(4)]
    check(seeds == [dict(row=str(i),tick=str(t),due=str(t+900),count="12",left=str(36-i*12))
                    for i,t in enumerate(times)], "Incorrect batch or debit")
    control = int(one("BUTTON")["due"])
    check(control == start+85+520 and one("LEAVE")["scheduled"] == "48", "Wrong schedules before leaving")
    unload = int(one("UNLOAD")["tick"])
    travel = one("RETURN")
    check(unload <= int(travel["first"]) < control and int(travel["samples"]) == int(travel["last"])-int(travel["first"])+1
          and int(travel["tick"]) == int(travel["last"]) == times[-1]+1820, "Interrupted absence")
    check(records(lines, "BATCH_ABSENT") == [dict(tick=str(t), resident="false")
          for t in [control, *(n+900 for n in times), times[-1]+1800]], "Failed to leave crops and button unloaded")
    active = one("ACTIVE")
    first, load = int(active["tick"]), int(one("LOAD")["tick"])
    check(int(travel["tick"]) <= load <= first and active["planned"] == "48", "Wrong first active state")
    # LastUpdate can be earlier than the unload event. Only the region's relative tick is authoritative.
    before, after = home/"unloaded.mca", world/"region/r.0.0.mca"
    frozen = region(before,times,None,control,False)
    check(start+85 <= frozen <= unload and int(active["savedDelay"]) == control-unload
          and int(active["button"]) == first-1+control-frozen,
          "Vanilla control was rescheduled")
    check(one("RELEASE") == dict(tick=active["button"], powered="false", pending="0"), "Wrong button release")
    observations = records(lines, "BATCH_STEP")
    trigger = next(int(r["tick"]) for r in observations if r["delta"] == "0")
    check(first <= trigger <= first+1 and int(active["firstAge"]) == (1 if trigger > first else 2)
          and active["earliest"] == active["latest"]
          == str(trigger if trigger > first else trigger+900), "Crops resumed too early, late or unevenly")
    expected = []
    for delta in ([-1] if trigger == first+1 else []) + [0,40,899,900,970]:
        tick = trigger + delta
        counts = (48,0,0,48) if delta < 0 else (12,36,0,48) if delta < 900 else (0,12,36,12)
        expected.append(dict(tick=str(tick),delta=str(delta),seeds=str(counts[0]),buds=str(counts[1]),
                             ripe=str(counts[2]),plans=str(counts[3]),drops="0",
                             button=active["button"] if tick < int(active["button"]) else "0"))
    end = trigger + 970
    check(observations == expected and one("AIR") == dict(tick=str(trigger+40), count="12"),
          "Unexpected growth, cover or unrelated schedule")
    check(one("FINAL") == dict(tick=str(end), samples=str(end-first+1), inspections=str((end-first+1)*48),
                               drops="0",plans="12"), "Not every active tick examined")
    stamp = region(after,times,trigger,control,True)
    checkpoint = one("PASS")
    level, primary, ftb, progress, stats = closed_files(world)
    data = read_player(level,64<<20)["Data"]
    check(stamp <= data["Time"] and data["Time"] >= end and data["GameRules"]["spawnChunkRadius"] == "0", "Wrong saved world")
    uid, bag = check_player(data, primary, ftb, progress, checkpoint["owner"], {"seed"})
    check(not bag, "Expected empty inventory")
    pictures = screenshots(home, ["01-crops", "02-resumed", "03-mature"])
    check(checkpoint["images"] == "3", "Missing screenshot")
    perf = performance(home/"ticks.csv",first,trigger+900,end)
    evidence = [home/k for k in ("profile.json","launch.args","input.json","ticks.csv","qa.log")]
    evidence.extend([before,after,level,primary,ftb,progress,stats,*pictures])
    report = dict(id=home.name, sha256=DIGEST, owner=str(uid), batches=seeds, travel=travel, unloaded=unload,
                  load=load, first=first, trigger=trigger, second=trigger+900, button=int(active["button"]),
                  button_original=control, frozen=frozen, delay=control-frozen,
                  steps=observations, final=one("FINAL"), world=data["Time"],
                  chunk=stamp, samples=perf)
    seal(home, "result.json", report, evidence, archive)
    print("BATCH_VERIFIED", home.name, report["final"], "trigger", trigger, "control", active["button"])
    return report
