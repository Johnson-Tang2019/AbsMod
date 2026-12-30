"""Verify native region palettes, both player saves, actual item flow and team progress on disk."""
import gzip
import io
import zlib
from uuid import UUID

from PIL import Image

from field_nbt import read_player
from orchard_pollination import save
from orchard_pollination_review import models, progress, transcript
import run
from verify import check, profile, read_table, records


def branches(world, legacy):
    with (world / "region/r.0.0.mca").open("rb") as stream:
        offset, pages = int.from_bytes(stream.read(3), "big"), stream.read(1)[0]
        check(offset >= 2 and pages > 0, "Invalid chunk zero")
        stream.seek(offset*4096)
        size = int.from_bytes(stream.read(4), "big")
        check(1 < size <= pages*4096 - 4 and stream.read(1) == b"\x02", "Need a local zlib chunk")
        inflater = zlib.decompressobj()
        raw = inflater.decompress(stream.read(size-1), 8 << 20)
        check(inflater.eof and not inflater.unused_data, "Bad stored chunk")
    chunk = read_player(io.BytesIO(gzip.compress(raw)), 8 << 20)
    check(chunk["xPos"] == chunk["zPos"] == 0, "Incorrect chunk")
    blocks, = [s["block_states"] for s in chunk["sections"] if s["Y"] == 6]
    palette, values = blocks["palette"], blocks["data"]
    width = max(4, (len(palette)-1).bit_length())
    def block(x, y):
        offset, slot = divmod((y%16)*256 + 8*16 + x, 64//width)
        word = int.from_bytes(values[8*offset:8*offset+8], "big")
        return palette[(word >> (width*slot)) & ((1 << width)-1)]
    result = []
    for x in (6,7,9,10):
        check(block(x,102)["Name"] == "minecraft:cherry_leaves", "Lost support")
        value = block(x,101)
        if value["Name"] == "minecraft:air":
            result.append("x")
            continue
        check(value["Name"] == "absmod:hanging_cherries", "Different branch")
        props = value["Properties"]
        check(("pollinated" not in props) == legacy and props.get("pollinated","false") in ("true","false"),
              f"Wrong saved property {value}")
        result.append(str(int(props["age"]) + 4 * (props.get("pollinated") == "true")))
    return "".join(result)


def verify(base):
    cfg = read_table(base / "pollination.json")
    mode = cfg["mode"]
    profile(base, None)
    check(run.digest(base / "mods" / cfg["file"]) == cfg["sha256"], "Changed JAR")
    log = run.read(base / "qa.log")
    lines = log.splitlines()
    start, = records(lines,"POLLEN_INIT")
    final, = records(lines,"POLLEN_RESULT")
    end, = records(lines,"POLLEN_PASS")
    check("All dimensions are saved" in log and "POLLEN_FAIL " not in log and mode.upper() == end["mode"],
          "Incomplete game")
    owner = UUID(end["owner"])
    world = base / "saves" / cfg["world"]
    models(base / "mods" / cfg["file"], lines, mode == "legacy")
    progress(base, cfg, owner, start, final)
    check(branches(world, mode == "legacy") == final["garden"], "Different fruit states on disk")
    if mode == "legacy":
        check(start["garden"] == "xxxx" and final["garden"] == "0123" and final["flowers"] == "4"
              and final["meal"] == "26" and final["wear"] == "0", "Legacy crop")
    for p in (read_player(world / "playerdata" / f"{owner}.dat"),
              read_player(world / "level.dat", 64 << 20)["Data"]["Player"]):
        check(p["UUID"] == owner.bytes and p["playerGameType"] == 0, "Wrong player")
        items = {item["Slot"]: item for item in p["Inventory"]}
        for slot, key, field in ((1,"absmod:fragrant_cherry_blossom","flowers"),(3,"minecraft:bone_meal","meal")):
            check(items[slot]["id"] == key and items[slot]["count"] == int(final[field]), "Wrong material")
        check(items[2]["id"] == "minecraft:brush" and items[2].get("components",{}).get("minecraft:damage",0)
              == int(final["wear"]), "Wrong brush")
        check(sum(s["count"] for s in items.values() if s["id"] == "absmod:dew_cherries") == int(final["fruit"]),
              "Missing fruit")
    report = dict(mode=mode, sha256=cfg["sha256"], owner=str(owner), start=start, final=final,
                  steps=records(lines,"POLLEN_STEP"))
    shots = sorted((base / "screenshots").glob("orchard-*.png"))
    check(len(shots) == int(end["images"]), "Missing images")
    report["screenshots"] = {path.name: run.digest(path) for path in shots}
    transcript(lines, cfg, report)
    for shot in shots:
        with Image.open(shot) as image:
            check(image.size == (960,720), "Wrong image size")
            image.verify()
    out = base / "observations.json"
    if out.exists():
        check(read_table(out) == report, "Stored observations differ")
    else:
        save(out, report)
    print("POLLEN_VERIFIED", mode, base.name, final)
    return report
