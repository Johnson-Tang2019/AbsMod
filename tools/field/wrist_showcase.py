"""Record both hands, ten isolated light cuts and a heavy impact in one new 1.21.1 single-player profile."""

import argparse
import json
import math
from pathlib import Path
import re
import statistics
import time
from uuid import UUID
from zipfile import ZipFile

import run
import shader_profile as shaders
from ore_mining import java_tools
from verify import check

BASE = run.ROOT / "build/forge18/wrist-showcase"
HANDS = ("right", "left")
ROLLS = (-10, 170, -61, 138, 45)
CUTS = [f"{arm}-{number}" for arm in HANDS for number in range(1, 6)] + ["heavy-left"]
SHOTS = CUTS[:5] + ["vanilla-right"] + CUTS[5:10] + ["vanilla-left", CUTS[-1]]
EPS = .0002


def load(path):
    return json.loads(run.read(path))


def folder(identifier):
    check(re.fullmatch("[0-9]{13}", identifier), "Expected a local wrist take ID")
    path = BASE / identifier
    check(path.resolve() == path, "Linked test folder")
    return path


def rows(lines, kind):
    return [dict(part.split("=", 1) for part in line.split()[1:]) for line in lines if line.startswith("WRIST_" + kind + " ")]


def vector(row, name):
    point = tuple(float(n) for n in row[name].split(","))
    check(len(point) == 3 and all(map(math.isfinite, point)), f"Invalid {name} in {row['name']}")
    return point


def delta(row):
    return math.dist(vector(row, "tip"), vector(row, "raw"))


def tagged_files(base, save, player):
    """Bind the measurements to the exact isolated launcher, observer and closed world."""
    files = [base / name for name in ("profile.json", "wrist.json", "qa.log", "launch.args", "compile.args")]
    files += [save / "level.dat", save / "playerdata" / (player + ".dat")]
    for root in ("classes", "resources"):
        nested = sorted(p for p in (base / root).rglob("*") if p.is_file())
        check(nested, "Missing observation files under " + root)
        files.extend(nested)
    check(all(p.resolve() == p and p.is_file() for p in files), "Changed or linked field files")
    return {f.relative_to(base).as_posix(): run.digest(f) for f in files}


def screen(row, field):
    """Estimate screen movement in half-viewport units under the standard 70 degree hand projection."""
    x, y, z = vector(row, field)
    # Vanilla passes the hand matrix in world coordinates at yaw zero, pitch four. Iris may supply
    # the view-space matrix directly. Verify the chosen basis against the resting hardpoint below.
    if z > 0:
        c, s = math.cos(math.radians(4)), math.sin(math.radians(4))
        x, y, z = -x, c * y + s * z, s * y - c * z
    check(z < 0, "Point is behind the viewer " + row["name"])
    half = -z * math.tan(math.radians(35))
    return (x / (half * 1280 / 720), y / half)


def pixels(row, field):
    x, y = screen(row, field)
    return x * 640, y * 360


def angle(row):
    x, y = pixels(row, "tip")
    a, b = pixels(row, "grip")
    return math.degrees(math.atan2(y - b, x - a))


def compare_opening(idle, first, second):
    check(math.dist(vector(first, "tip"), vector(second, "prior")) < EPS,
          "Missing immediate second draw " + first["name"])
    check(abs(float(second["clock"]) - float(first["clock"]) - float(second["gap"])) < EPS,
          "Non-adjacent render samples " + first["name"])
    origin = screen(first, "prior")
    a, b = screen(first, "tip"), screen(second, "tip")
    raw_a, raw_b = screen(first, "raw"), screen(second, "raw")
    actual = (math.dist(origin, a), math.dist(a, b))
    direct = (math.dist(origin, raw_a), math.dist(raw_a, raw_b))
    before, now, after = angle(idle), angle(first), angle(second)
    initial = pixels(first, "prior")
    current, following = pixels(first, "tip"), pixels(second, "tip")
    raw_first, raw_second = pixels(first, "raw"), pixels(second, "raw")
    return dict(first_step=actual[0], second_step=actual[1], peak=max(actual),
                direct_first=direct[0], direct_second=direct[1], direct_peak=max(direct),
                tip_px=math.dist(initial, current), following_px=math.dist(current, following),
                direct_px=math.dist(initial, raw_first), direct_following_px=math.dist(raw_first, raw_second),
                idle_angle=before, first_angle=now, second_angle=after,
                turn_deg=abs(math.remainder(now - before, 360)), following_deg=abs(math.remainder(after - now, 360)),
                first_gap_ticks=float(first["gap"]), second_gap_ticks=float(second["gap"]),
                interval_ms=(int(second["nanos"]) - int(first["nanos"])) / 1e6)


def inspect_shot(name, pictures, ack, joined):
    check([r["name"] for r in pictures] == [f"{name}-{i:03}" for i in range(len(pictures))], f"Frame order {name}")
    hand = "LEFT" if "left" in name else "RIGHT"
    check(pictures and all(r["arm"] == hand for r in pictures), "Wrong hand " + name)
    if name.startswith("vanilla"):
        check(len(pictures) == 1 and pictures[0]["state"] == "sword" and pictures[0]["draws"] == "0",
              "Vanilla sword passed through the custom renderer")
        return {"first": 0}
    check(all(r["draws"] == "1" for r in pictures), "Missing or duplicate main hand " + name)
    idle = [r for r in pictures if r["state"] == "idle"]
    cuts = [r for r in pictures if r["state"] == "cut"]
    check(len(idle) >= 3 and all(float(r["weight"]) == 0 and delta(r) < EPS for r in idle),
          "Unsettled pre-roll " + name)
    # The test stand has a stationary camera. Reject a wrong basis, arbitrary yaw or unintended lowering.
    grip = pixels(idle[-1], "grip")
    check(abs(grip[0] - (143.3 if hand == "RIGHT" else -143.3)) < 1 and abs(grip[1] + 168.3) < 1,
          "Unexpected camera or unsettled idle grip " + name + " " + str(grip))
    sign = math.copysign(1, vector(idle[-1], "grip")[2])
    check(all(vector(r, field)[2] * sign > 0 for r in pictures for field in ("tip", "grip", "raw", "prior")),
          "Hand crossed the projection plane " + name)
    check(len(cuts) >= 2 and pictures[-len(cuts):] == cuts, "No continuous attack segment " + name)
    first = cuts[0]
    strike = float(ack["strike"])
    roll = -64 if name == "heavy-left" else ROLLS[int(name[-1]) - 1]
    check(0 <= float(first["age"]) < strike and float(first["roll"]) == roll and float(first["weight"]) > 0,
          f"No real first cut frame {name}: {first}")
    check(all(float(r["age"]) >= float(prev["age"]) - EPS for prev, r in zip(cuts, cuts[1:])),
          "Render clock reversed " + name)
    check(any(strike * .5 <= float(r["age"]) < strike + 1 and float(r["home"]) < EPS for r in cuts),
          "No contact frame " + name)
    if name == "heavy-left":
        check(sum(int(r["windup"]) > 0 and float(r["weight"]) > 0 for r in pictures) >= 2, "No heavy anticipation")
    else:
        check(any(strike + 2.65 < float(r["age"]) < strike + 7 and 0 < float(r["home"]) < 1 for r in cuts),
              "Missing individual recovery " + name)
    check(float(cuts[-1]["age"]) >= strike + 8 and float(cuts[-1]["home"]) > .999,
          "Not back at carry " + name)
    for row in pictures:
        vector(row, "grip")
        check(math.isfinite(float(row["gap"])) and math.isfinite(float(row["clock"])), "Invalid hand clock")
        if row["state"] == "cut":
            check(abs(float(row["clock"]) - int(ack["client"]) + float(ack["catchUp"]) - float(row["age"])) < EPS,
                  "Wrong attack age " + row["name"])
        if not joined or name == "heavy-left" or float(row["age"]) >= strike * .5 + EPS:
            check(delta(row) < EPS, f"Unexpected extra hand displacement {row['name']}")
    check(math.dist(vector(idle[-1], "tip"), vector(cuts[-1], "tip")) < .03,
          "Visible tip did not return to idle " + name)
    check(max(math.dist(vector(idle[-1], "tip"), vector(r, "tip")) for r in cuts) > .28, "Static blade " + name)
    jump = math.dist(vector(first, "prior"), vector(first, "tip"))
    direct = math.dist(vector(first, "prior"), vector(first, "raw"))
    check(abs(jump - float(first["jump"])) < EPS and abs(direct - float(first["direct"])) < EPS,
          "Inconsistent opening measurement " + name)
    return {"first": len(pictures) - len(cuts), "age": float(first["age"]), "jump": float(first["jump"]),
            "raw_jump": float(first["direct"]), "difference": delta(first), "roll": roll,
            "strike": strike, "eligible": name != "heavy-left" and 0 <= float(first["gap"]) <= 1.25
            and strike / 2 - float(first["age"]) >= .125,
            "returned": cuts[-1]["name"], **compare_opening(idle[-1], first, cuts[1])}


def verify(base, jar, renderer, replay):
    from PIL import Image

    with ZipFile(jar) as data:
        joined = "com/abyssredemption/absmod/client/animation/WristTrack.class" in data.namelist()
    manifest = load(base / "profile.json")
    digest = run.digest(jar)
    packaged, = (base / "mods").glob("absmod-neoforge-*.jar")
    check(packaged.resolve() == packaged and packaged.name == jar.name
          and manifest.get(jar.name) == digest == run.digest(packaged), "Candidate and client JAR differ")
    profile = {"renderer": renderer, "jar": jar.name, "sha256": digest}
    stained = "-Dabsmod.wristStained=true" in run.read(base / "launch.args").splitlines()
    if stained:
        profile["offhand"] = "pink_stained_glass"
    check(load(base / "wrist.json") == profile, "Wrong replay profile")
    log = run.read(base / "qa.log")
    check("WRIST_FAIL" not in log and "WRIST_PASS " in log, "No successful wrist take")
    shaders.verify(base, renderer, manifest, log)
    lines = log.splitlines()
    check(rows(lines, "ARTIFACT") == [dict(world="absmod-wrist-" + base.name, jar=jar.name, sha256=digest)],
          "Wrong loaded JAR or substituted client log")
    check(rows(lines, "PIPELINE") == [dict(pack=shaders.active_pack(renderer),
          enabled=str(shaders.shaders_enabled(renderer)).lower(), hand=arm) for arm in ("RIGHT", "LEFT", "LEFT")],
          "Shader fallback or wrong hand")
    setup, = rows(lines, "SETUP")
    save = base / "saves" / ("absmod-wrist-" + base.name)
    evidence = tagged_files(base, save, str(UUID(setup["owner"])))
    check(setup["health"] == "800" and setup["assisted"] == "true" and setup["offhand"] == profile.get("offhand", "glass")
          and setup["temper"] == "1",
          "Changed range conditions")
    passes = rows(lines, "HAND_PASS")
    check([r["shot"] for r in passes] == SHOTS, "Missing render observer checks")
    for row in passes:
        vanilla = row["shot"].startswith("vanilla")
        glass = "minecraft:" + setup["offhand"]
        off_arm = "RIGHT" if "left" in row["shot"] else "LEFT"
        check(row["output"] == f"{glass}/FIRST_PERSON_{off_arm}_HAND/true",
              "Expected the same offhand in the final submission " + row["shot"])
        check(int(row["hand_events"]) >= 1 and int(row["matches"]) == 2 and int(row["after"]) >= 2
              and int(row["draws"]) == int(not vanilla) and int(row["vanilla"]) == int(vanilla),
              "Missing input or output hand pass " + row["shot"])
    acks, hits, photos = rows(lines, "ACK"), rows(lines, "HIT"), rows(lines, "FRAME")
    end, = rows(lines, "PASS")
    check(int(end["photos"]) == len(photos) and int(end["acks"]) == len(acks) == len(hits) == 11,
          "Damage, image or confirmation count")
    check([a["shot"] for a in acks] == CUTS and len({UUID(a["id"]) for a in acks}) == 11, "Wrong attack order")
    for i, (ack, hit) in enumerate(zip(acks, hits), 1):
        check(int(ack["n"]) == int(hit["n"]) == i and ack["server"] == hit["tick"]
              and ack["slot"] == hit["slot"] == ("2" if i == 11 else "0") and float(hit["damage"]) > 0
              and ack["style"] == ("HEAVY_IMPACT" if i == 11 else "NORMAL"), f"Unauthorized loss {i}")
    total, = rows(lines, "TOTAL")
    check(int(total["hits"]) == 11 and abs(sum(float(h["damage"]) for h in hits) - float(total["loss"])) < .005
          and abs(float(total["damage"]) - float(total["loss"])) < .005, "Actual target health disagrees with damage")
    check(all(int(b["nanos"]) > int(a["nanos"]) and int(b["tick"]) >= int(a["tick"])
              for a, b in zip(photos, photos[1:])), "Nonchronological pictures")
    keys = [r["name"].rsplit("-", 1)[0] for r in photos]
    check(list(dict.fromkeys(keys)) == SHOTS and all(SHOTS.index(a) <= SHOTS.index(b) for a, b in zip(keys, keys[1:])),
          "Wrong take order")
    directory = base / "screenshots"
    check({p.stem for p in directory.glob("*.png")} == {r["name"] for r in photos}, "Wrong PNG inventory")
    for row in photos:
        path = directory / (row["name"] + ".png")
        check(path.resolve() == path and not path.is_symlink(), "Linked screenshot " + row["name"])
        with Image.open(path) as image:
            check(image.format == "PNG" and image.size == (1280, 720), "Unexpected picture format " + row["name"])
            image.verify()
        row["sha256"] = run.digest(path)
    segments = {}
    for name in SHOTS:
        frames = [r for key, r in zip(keys, photos) if key == name]
        ack = next((a for a in acks if a["shot"] == name), None)
        meta = inspect_shot(name, frames, ack, joined)
        if ack:
            check(len({r["sha256"] for r in frames}) >= 6, "Insufficient picture variation " + name)
        segments[name] = dict(meta, frames=frames)
    openings = []
    for hand in HANDS:
        hand_cuts = [segments[f"{hand}-{i}"] for i in range(1, 6)]
        usable = [r for r in hand_cuts if r["eligible"] and r["raw_jump"] > .01]
        openings.extend(usable)
        check(len(usable) >= 3, f"Too few usable first frames on {hand}")
        if joined:
            check(sum(r["difference"] > EPS for r in usable) >= 3, "No visible join on " + hand)
            check(statistics.median(r["jump"] for r in usable) < statistics.median(r["raw_jump"] for r in usable),
                  "No reduction in median first-frame tip movement on " + hand)
        print("WRIST_HAND", hand, "eligible", len(usable), "first", [round(r["jump"], 4) for r in hand_cuts],
              "same_frame_without_join", [round(r["raw_jump"], 4) for r in hand_cuts])
    metrics = {key: statistics.mean(r[key] for r in openings)
               for key in ("first_step", "second_step", "peak", "direct_first", "direct_second", "direct_peak")}
    print("WRIST_OPENING half_viewport_units", {key: round(value, 5) for key, value in metrics.items()})
    kinematics = {key: statistics.median(r[key] for r in openings) for key in
                  ("tip_px", "following_px", "direct_px", "direct_following_px", "turn_deg", "following_deg",
                   "first_gap_ticks", "second_gap_ticks", "interval_ms")}
    print("WRIST_MEDIANS estimated_projection", {key: round(value, 3) for key, value in kinematics.items()})
    if joined:
        check(metrics["first_step"] < metrics["direct_first"] and metrics["peak"] < metrics["direct_peak"],
              "Examine the first two rendered frames. The largest step may have moved to the second frame.")
    deps = {name: value for name, value in manifest.items() if name != jar.name}
    proof = dict(id=base.name, renderer=renderer, joined=joined, jar=jar.name, sha256=digest,
                 acks=acks, hits=hits, shots=segments, opening=metrics, medians=kinematics, eligible=len(openings),
                 dependencies=deps, evidence=evidence, setup=setup)
    index = base / "take.json"
    if replay:
        check(load(index) == proof, "Frame, measurement or manifest changed")
    else:
        check(not index.exists(), "Existing take index")
        run.write(index, json.dumps(proof, indent=2) + "\n")
    print("WRIST_SHOWCASE_OK", base.name, renderer, "joined", joined, "photos", len(photos), "hits", len(hits),
          "eligible", len(openings), "sha256", digest)
    return proof


def review(base, takes):
    """Render a local contact viewer from original screenshot paths. Never edit the captured PNGs."""
    entries = []
    for take in takes:
        shots = {}
        for key, shot in take["shots"].items():
            shots[key] = {"first": shot["first"], "frames": [
                {k: f[k] for k in ("name", "age", "tick", "state")} for f in shot["frames"]]}
        entries.append(dict(id=take["id"], renderer=take["renderer"], jar=take["jar"],
                            sha256=take["sha256"], shots=shots))
    template = """<!doctype html><html lang="zh-CN"><meta charset="utf-8"><title>第一人称喵刀实拍</title>
<style>body{margin:16px;background:#201b23;color:#fff2fa;font:16px 'Microsoft YaHei',sans-serif}
button,select{font:inherit;color:inherit;background:#473548;border:1px solid #c68eaf;padding:5px 11px;border-radius:7px}
main{display:flex;gap:12px}section{flex:1;min-width:0}img{width:100%;height:auto}small{color:#f2bad9}
p{margin:10px 0}h2{font-size:18px}input{width:min(60vw,680px);accent-color:#f69bc7}</style>
<h2>第一人称喵刀实拍</h2>
<select id="choice"></select> <button id="first">出刀首帧</button>
<button id="back">← 上一帧</button> <button id="next">下一帧 →</button>
<p><input type="range" id="seek"></p><main></main>
<p><small>以首次收到挥刀确认后录到的首帧对齐。各次试验的帧间隔不同，请对照游戏刻与动作年龄。点击原图可放大。</small></p>
<script>
const takes=DATA;const select=document.querySelector('#choice'),seek=document.querySelector('#seek');
for(const k of Object.keys(takes[0].shots))select.add(new Option(k.replace('vanilla','钻石剑').replace('heavy','重击').replace('right','右手').replace('left','左手'),k));
const parts=takes.map(t=>{let box=document.createElement('section');document.querySelector('main').append(box);
box.innerHTML='<p></p><a target="_blank"><img></a><p></p>';box.firstChild.textContent=t.jar+' · '+t.renderer+' · '+t.id+' · '+t.sha256.slice(0,12);
box.firstChild.title='SHA-256 '+t.sha256;return box});
function paint(){takes.forEach((t,i)=>{const shot=t.shots[select.value],index=shot.first+Number(seek.value),f=shot.frames[index],box=parts[i];
box.children[1].hidden=!f;box.lastChild.textContent=f?f.name+'　游戏刻 '+f.tick+'　'+(f.age<0?'未出刀':'动作 '+Number(f.age).toFixed(2)+' 刻'):'这次没有对应帧';
if(f){let path='../'+t.id+'/screenshots/'+f.name+'.png';box.children[1].href=path;box.querySelector('img').src=path}})}
function reset(){const group=takes.map(t=>t.shots[select.value]);seek.min=-Math.max(...group.map(s=>s.first));seek.max=Math.max(...group.map(s=>s.frames.length-s.first-1));seek.value=0;paint()}
function step(d){seek.value=Number(seek.value)+d;paint()}
document.querySelector('#first').onclick=reset;document.querySelector('#back').onclick=()=>step(-1);
document.querySelector('#next').onclick=()=>step(1);select.onchange=reset;seek.oninput=paint;
document.onkeydown=e=>{if(['ArrowLeft','ArrowRight'].includes(e.key)){e.preventDefault();step(e.key==='ArrowLeft'?-1:1)}};reset()
</script></html>"""
    run.write(base / "review.html", template.replace("DATA", json.dumps(entries).replace("<", "\\u003c")))
    print("WRIST_REVIEW", base / "review.html")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("renderer", choices=tuple(shaders.PROFILES))
    parser.add_argument("--jar", type=Path, required=True)
    parser.add_argument("--compare", help="Existing pre-join wrist take with the same renderer")
    parser.add_argument("--baseline-jar", type=Path, help="Optional external old JAR to match the saved baseline byte for byte")
    parser.add_argument("--timeout", type=int, default=360)
    parser.add_argument("--stained", action="store_true", help="Equip translucent pink stained glass in the off hand")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--compile-only", action="store_true")
    mode.add_argument("--verify")
    args = parser.parse_args()
    check(not args.baseline_jar or args.compare, "--baseline-jar requires --compare")
    digest = run.digest(args.jar)
    with ZipFile(args.jar) as jar:
        jar.getinfo("com/abyssredemption/absmod/client/BladeCalibrationScreen.class")
        joined = "com/abyssredemption/absmod/client/animation/WristTrack.class" in jar.namelist()
        check(not any("test/local/absfield" in name or "wristshowcase.mixins" in name for name in jar.namelist()),
              "Test hooks in game JAR")
    baseline = None
    if args.compare:
        check(joined and not args.compile_only, "Pair a joined candidate with a pre-join baseline")
        old = folder(args.compare)
        check((old / "take.json").is_file(), "No recorded baseline. Omit --compare for a standalone check.")
        old_jar, = (old / "mods").glob("absmod-neoforge-*.jar")
        baseline = verify(old, args.baseline_jar or old_jar, args.renderer, True)
        check(not baseline["joined"] and baseline["sha256"] != digest, "Expected a different pre-join JAR")
    if args.verify:
        base = folder(args.verify)
    else:
        java_tools()
        run.TESTS = BASE
        base = folder(str(time.time_ns() // 1_000_000))
        check(not base.exists(), "Expected a fresh wrist take")
        print("WRIST_OUTPUT", base, flush=True)
        lib, classes, cfg = run.prepare("wristshowcase", base, args.jar)
        descriptor = cfg / "META-INF/neoforge.mods.toml"
        run.write(descriptor, run.read(descriptor) + '\n[[mixins]]\nconfig="wristshowcase.mixins.json"\n')
        run.write(cfg / "wristshowcase.mixins.json", json.dumps(dict(required=True, minVersion="0.8",
                  package="test.local.absfield.mixins", compatibilityLevel="JAVA_21",
                  client=["WristObserver"], injectors={"defaultRequire": 1})) + "\n")
        shaders.configure(base, args.renderer)
        if args.compile_only:
            print("WRIST_COMPILED", args.renderer)
            return
        check(load(base / "profile.json").get(args.jar.name) == digest, "JAR changed during preparation")
        profile = dict(renderer=args.renderer, jar=args.jar.name, sha256=digest)
        if args.stained:
            profile["offhand"] = "pink_stained_glass"
        run.write(base / "wrist.json", json.dumps(profile) + "\n")
        run.write(base / "options.txt", run.read(base / "options.txt") + "guiScale:3\nbobView:false\n")
        properties = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
                      "-Dmixin.debug.export=true", "-Dmixin.debug.export.filter=net.minecraft.client.renderer.ItemInHandRenderer",
                      "-Dabsmod.wristWorld=absmod-wrist-" + base.name,
                      "-Dabsmod.wristJarHash=" + digest,
                      "-Dabsmod.wristPack=" + shaders.active_pack(args.renderer)]
        if args.stained:
            properties.append("-Dabsmod.wristStained=true")
        code, log = run.launch_client(base, lib, classes, cfg, properties, args.timeout)
        for line in log.splitlines():
            if line.startswith("WRIST_") and not line.startswith("WRIST_FRAME "):
                print(line, flush=True)
        check(code == 0 and "WRIST_PASS" in log, f"Inspect {base / 'qa.log'}")
    current = verify(base, args.jar, args.renderer, bool(args.verify))
    check(not args.stained or current["setup"]["offhand"] == "pink_stained_glass", "Expected stained glass")
    takes = [current]
    if baseline:
        check(current["setup"]["offhand"] == baseline["setup"]["offhand"], "Different offhand blocks")
        check(current["dependencies"] == baseline["dependencies"], "Non-rendering dependencies changed between takes")
        check(current["id"] != baseline["id"] and current["setup"]["dummy"] != baseline["setup"]["dummy"],
              "Separate new worlds required")
        check([v["damage"] for v in baseline["hits"]] == [v["damage"] for v in current["hits"]],
              "The damage series changed between runs")
        takes.insert(0, baseline)
        pair = [dict(id=t["id"], jar=t["jar"], sha256=t["sha256"], renderer=t["renderer"],
                     take=run.digest(folder(t["id"]) / "take.json"), opening=t["opening"], medians=t["medians"]) for t in takes]
        record = base / ("comparison-" + baseline["id"] + ".json")
        if record.exists():
            check(load(record) == pair, "The paired evidence changed")
        else:
            run.write(record, json.dumps(pair, indent=2) + "\n")
        print("WRIST_COMPARED", record)
    else:
        print("WRIST_STANDALONE", base.name, "No cross-build comparison. Direct values use the same frame without joining.")
    if not args.verify or args.compare:
        review(base, takes)


if __name__ == "__main__":
    main()
