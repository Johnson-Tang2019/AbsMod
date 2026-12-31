"""Confirm the untouched geode snapshot, post-mining terrain, recipes, inventory, FTB and crop timing."""
import gzip
import io
import zlib
from collections import Counter

from field_nbt import read_player
from review import closed_files
from spring_tray_check import TRAY, GEM
from tray_session import check_player, read_session, screenshots, seal
from verify import check, read_table, records


def point(value):
    x, y, z = (int(n) for n in value.split(","))
    return x, y, z


def chunk(world, at):
    x, _, z = at
    path = world / "region" / f"r.{x//512}.{z//512}.mca"
    with path.open("rb") as stream:
        stream.seek(4*((x//16)%32 + (z//16)%32*32))
        location = int.from_bytes(stream.read(4),"big")
        offset, span = divmod(location,256)
        check(offset >= 2 and span, "Missing requested terrain")
        stream.seek(offset*4096)
        size = int.from_bytes(stream.read(4),"big")
        check(1 < size <= span*4096-4 and stream.read(1) == b"\x02", "Unexpected region container")
        inflater = zlib.decompressobj()
        contents = inflater.decompress(stream.read(size-1), 8<<20)
        check(inflater.eof and not inflater.unused_data, "Bad region compression")
    return path, read_player(io.BytesIO(gzip.compress(contents)), 8<<20)


def state(data, pos):
    x,y,z = pos
    check((x//16,z//16) == (data["xPos"],data["zPos"]), "Wrong chunk")
    section, = [s["block_states"] for s in data["sections"] if s["Y"] == y//16]
    palette = section["palette"]
    if len(palette)==1:
        return palette[0]
    width = max(4,(len(palette)-1).bit_length())
    offset, slot = divmod((y%16)*256+(z%16)*16+x%16,64//width)
    word = int.from_bytes(section["data"][8*offset:8*offset+8],"big")
    return palette[(word>>(slot*width)) & ((1<<width)-1)]


def geology(data, pos):
    x,y,z = pos
    counts = Counter()
    for p in range(max(x-7,x//16*16),min(x+8,(x//16+1)*16)):
        for q in range(max(z-7,z//16*16),min(z+8,(z//16+1)*16)):
            for h in range(y-7,y+8):
                counts[state(data,(p,h,q))["Name"]] += 1
    return {kind: counts.get("minecraft:"+kind,0) for kind in
            ("amethyst_cluster","budding_amethyst","amethyst_block","calcite","smooth_basalt")}


def verify(home, archive=False, *, sounding=None):
    cfg, world, lines = read_session(home, "wild", candidate=sounding)
    final_count = 9 if sounding else 7

    def one(k):
        row, = records(lines,"WILD_"+k)
        return row
    first, raw, pickup, passed = (one(k) for k in ("START","NATURAL","PICKUP","PASS"))
    level, primary, ftb, progress, stats = closed_files(world)
    data = read_player(level,64<<20)["Data"]
    gen = data["WorldGenSettings"]
    generator = gen["dimensions"]["minecraft:overworld"]["generator"]
    check(gen["seed"] == int(first["seed"]) == 18744 and gen["generate_features"] and not gen["bonus_chest"]
          and data["GameType"] == data["Difficulty"] == data["allowCommands"] == 0
          and generator["type"] == "minecraft:noise" and generator["settings"] == "minecraft:overworld"
          and first["mode"] == "survival" and first["empty"] == "true", "Not a fresh normal survival world")
    at, support = point(raw["cluster"]), point(raw["support"])
    pre = read_player(home/"geode.nbt",8<<20)
    rock = geology(pre,at)
    print("NATURAL_CAVITY",at,rock)
    check(pre["Status"] == "minecraft:full" and all(rock.values())
          and state(pre,at)["Name"] == "minecraft:amethyst_cluster"
          and state(pre,at)["Properties"]["facing"] == raw["facing"]
          and state(pre,support)["Name"] == "minecraft:budding_amethyst"
          and sum(abs(a-b) for a,b in zip(at,support)) == 1, "Missing natural geode layers or attached cluster")
    offsets = dict(up=(0,1,0), down=(0,-1,0), north=(0,0,-1), south=(0,0,1), west=(-1,0,0), east=(1,0,0))
    check(tuple(a-b for a,b in zip(at,support)) == offsets[raw["facing"]]
          and state(pre,at)["Properties"]["waterlogged"] == "false" and pre["LastUpdate"] == int(raw["tick"]),
          "Wrong support, water or pre-mining snapshot time")
    mine_file, mine = chunk(world,at)
    check(state(mine,support)["Name"] == "minecraft:budding_amethyst" and
          state(mine,at)["Name"] in ("minecraft:air","minecraft:cave_air","minecraft:small_amethyst_bud"),
          "Cluster or original support mismatch")
    attack, soil = records(lines,"WILD_ATTACK")
    drop = one("DROP")
    check(attack["at"] == raw["cluster"] and attack["tool"] == "minecraft:iron_pickaxe" and attack["gems"] == "0"
          and pickup["wear"] == "1" and drop["count"] == pickup["gems"] == "4"
          and int(raw["tick"]) < int(attack["tick"]) < int(drop["tick"]) < int(pickup["tick"]),
          "Wrong first harvest or order")
    check(sum((p-q)**2 for p,q in zip(point(drop["at"]),at)) <= 3, "Drop away from the mined cluster")
    check(records(lines, "WILD_MOVE")[0]["feet"] == raw["feet"], "Missing assisted travel to the cave")
    recipes = ["minecraft:crafting_table","minecraft:campfire","absmod:blossom_spring_stone",TRAY]
    crafts = records(lines, "WILD_CRAFT")
    check([r["product"] for r in crafts] == recipes and int(pickup["tick"]) < int(crafts[0]["tick"]),
          "Missing handcrafted station or tray")
    x,y,z = point(one("CAMP")["pool"])
    camp_file, camp = chunk(world,(x,y,z))
    tray = (x,y+1,z-1)
    check(soil["at"] == f"{x},{y-1},{z}" and soil["tool"] == "minecraft:air" and soil["gems"] == "4",
          "Unexpected ground work")
    check(state(camp,(x+2,y,z+1))["Name"] == recipes[0] and state(camp,(x,y-1,z))["Name"] == recipes[2]
          and state(camp,(x,y,z))["Name"] == "minecraft:water" and state(camp,(x,y,z))["Properties"]["level"] == "0"
          and state(camp,tray)["Name"] == TRAY and state(camp,tray)["Properties"]["age"] == "0"
          and all(state(camp,(x+dx,y,z+dz))["Name"]=="minecraft:cherry_planks"
                  for dx,dz in ((1,0),(-1,0),(0,1),(0,-1))), "Missing actual heated pool")
    placements = records(lines,"WILD_PLACE")
    ordered = [(recipes[0],(x+2,y,z+1)), (recipes[2],(x,y-1,z)),
               *(("minecraft:cherry_planks",(x+dx,y,z+dz)) for dx,dz in ((0,-1),(-1,0),(1,0),(0,1))),
               ("minecraft:water",(x,y,z)), (TRAY,tray)]
    check([(r["block"],point(r["at"])) for r in placements] == ordered, "Wrong station, pool or tray placement")
    clocks = records(lines,"WILD_CLOCK")
    harvests = records(lines,"WILD_CROP")
    check([int(r["age"]) for r in clocks] == [0,1,2,3,0]
          and [int(r["age"]) for r in harvests] == [1,2,3,0]
          and [int(r["gems"]) for r in harvests] == [3,3,3,final_count], "Unexpected crop sequence")
    due = int(harvests[0]["first"])
    seed = due-900
    check(seed <= int(clocks[1]["tick"]) <= seed+1 and int(clocks[1]["tick"])+int(clocks[1]["remaining"])==due
          and int(clocks[2]["tick"])==due and int(clocks[2]["remaining"])==900
          and int(clocks[3]["tick"])==due+900 < int(clocks[4]["tick"]),
          "Wrong growth boundaries")
    check(all(int(r["first"])==due for r in harvests) and int(harvests[0]["tick"])<due
          and int(harvests[1]["tick"])+int(harvests[1]["remaining"]) == due+900,
          "Timer evidence not matched")
    actions = ("signal", "closer", "part", "part", "part", "night", "bed", "ripe", "seed",
               "wrong", "note", "note", "chime", "harvest") if sounding else ("seed", "harvest")
    check(records(lines,"WILD_NOTICE") == [dict(key=k,overlay="true") for k in actions],
          "Wrong feedback")
    check(int(placements[-1]["tick"]) < seed < int(harvests[0]["tick"])
          and int(harvests[-1]["tick"]) < data["Time"] and all(
              int(r["elapsed"]) == int(r["tick"])-int(first["tick"]) for r in harvests),
          "Wrong field time")
    stamps = {"seed", "harvest", "chime"} if sounding else {"seed", "harvest"}
    uid, bag = check_player(data, primary, ftb, progress, passed["owner"], stamps)
    expected = {GEM:final_count, "minecraft:bucket":1, "minecraft:iron_pickaxe":1, "minecraft:dirt":1}
    if sounding:
        expected.update({"minecraft:stick":1, "minecraft:copper_ingot":1, "minecraft:brush":1})
    check({row["id"]:row["count"] for row in bag} == expected
          and len(bag)==len(expected) and next(s for s in bag if s["id"]=="minecraft:iron_pickaxe")
          ["components"]["minecraft:damage"]==1, "Unexpected leftovers, tool or materials")
    inventory_stats = read_table(stats)["stats"]
    check(inventory_stats["minecraft:used"].get("minecraft:iron_pickaxe")==1
          and inventory_stats["minecraft:used"].get("minecraft:water_bucket")==1
          and inventory_stats["minecraft:used"].get("minecraft:cherry_planks")==4
          and all(inventory_stats["minecraft:used"].get(k) == 1 for k in (recipes[0],recipes[2],TRAY)),
          "Wrong tool, water or building usage")
    check(inventory_stats["minecraft:mined"]=={"minecraft:amethyst_cluster":1,"minecraft:grass_block":1}
          and inventory_stats["minecraft:picked_up"][GEM]==4
          and all(inventory_stats["minecraft:crafted"].get(k)==1 for k in recipes), "Missing live mining or crafting")
    sequence = [s["name"] for s in records(lines, "WILD_FRAME")]
    images = screenshots(home, sorted(sequence) if sounding else sequence)
    check(len(images) == int(passed["frames"]) == (29 if sounding else 11), "Screen evidence incomplete")
    files = [home/n for n in ("input.json","profile.json","qa.log","launch.args","geode.nbt")]
    files.extend([level,primary,ftb,progress,stats,mine_file,camp_file,*images])
    report = dict(cfg, owner=str(uid), geometry=rock, first=first, site=raw, pickup=pickup, crafts=crafts,
                  moves=records(lines,"WILD_MOVE"), drop=drop, pool=one("CAMP"), blocks=records(lines,"WILD_PLACE"),
                  attacks=[attack,soil], natural=clocks, crops=harvests, seed_tick=seed, time=data["Time"], bag=bag)
    if sounding:
        from sounding_check import inspect
        report["sounding"] = inspect(home, cfg, lines, sequence, ftb, progress, bag, tray, data["Player"])
    seal(home, "sounding-result.json" if sounding else "wild-result.json", report, files, archive)
    print("WILD_VERIFIED",home.name,"from",at,"to",tray,"seed",seed,"first",due,"ripe",due+900)
    return report
