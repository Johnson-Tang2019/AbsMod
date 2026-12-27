"""Opt-in 1.21.1 loopback blade tests. Use local development shader files, never a launcher profile."""

import argparse
from collections import Counter
import json
import os
from pathlib import Path
import re
import shutil
import socket
import subprocess
import tempfile
import time

import run
from shader_profile import PROFILES, active_pack, configure, shaders_enabled, verify as verify_shader

BASE = run.ROOT / "build/forge18"
# run.prepare enforces its test sandbox. Select this test series for the current Python process.
run.TESTS = BASE
DUELIST, VIEWER = "PetalBlade", "PetalView"
SCENES = ["START", "POSE", "FLOW", "FAST", "DARK", "HEAVY", "COVER", "SWAP"]


def stage(base, name, mode, plan, classes, resources):
    folder = base / name
    folder.mkdir()
    server = name == "server"
    side = "server" if server else "client"
    for sub in ("config", "mods"):
        shutil.copytree(base / sub, folder / sub)
    if server:
        eula = run.MOD / "build/standalone-test/eula.txt"
        if "eula=true" not in run.read(eula).splitlines():
            raise ValueError("Missing local development server acceptance")
        shutil.copy2(eula, folder / "eula.txt")
        run.write(folder / "server.properties",
                  f"server-ip=127.0.0.1\nserver-port={plan['port']}\nmax-players={len(plan['profiles'])}\n"
                  "online-mode=false\nenforce-secure-profile=false\nenable-query=false\nenable-rcon=false\n"
                  "pvp=false\ndifficulty=easy\nspawn-protection=0\nview-distance=4\nsimulation-distance=4\n"
                  "level-type=minecraft:flat\ngenerate-structures=false\nlevel-seed=314159\nmax-tick-time=180000\n"
                  f"level-name=absmod-blade-{base.name}\n")
    else:
        configure(folder, mode)
        # A clean Curios installation also opens its menu on G. Keep the blade binding intact.
        keys = "" if plan["defaultKeys"] else "key_key.curios.open.desc:key.keyboard.f8\n"
        run.write(folder / "options.txt", "version:3955\nonboardAccessibility:false\n" + keys
                  + f"lang:{plan.get('lang', 'zh_cn')}\nenableVsync:false\npauseOnLostFocus:false\n"
                  "skipMultiplayerWarning:true\nfullscreen:false\nsoundCategory_master:0.0\n"
                  f"graphicsMode:1\nrenderDistance:5\nguiScale:{3 if plan.get('compact') else 2}\nmaxFps:{plan['fps']}\n")
    vm = run.read(run.MD / f"{side}RunVmArgs.txt").splitlines()
    vm = [s for s in vm if "-Dabsmod." not in s and "-Dfml.modFolders=" not in s]
    libs = run.read(run.MD / f"{side}LegacyClasspath.txt").splitlines()
    if any("classes/java/main" in s.replace("\\", "/") for s in libs):
        raise ValueError("Refusing shared dev classes")
    libs += [str(run.MD / "artifacts/neoforge-21.1.265.jar"), str(classes), str(resources)]
    heap = 2048 if server else (3328 if len(plan["profiles"]) == 2 else 4096)
    vm += ["-Xms256m", f"-Xmx{heap}m", "-XX:ActiveProcessorCount=4", "-Dfile.encoding=UTF-8",
           "-Duser.language=zh", "-Duser.country=CN",
           f"-Dabsfield.releaseCheck={str(plan.get('releaseCheck', False)).lower()}",
           f"-Dabsmod.hudCheck={str(plan.get('hudCheck', False)).lower()}",
           f"-Dabsmod.windupEdge={str(plan.get('windupEdge', False)).lower()}",
           f"-Dabsmod.edgeSwap={str(plan.get('edge', False)).lower()}",
           f"-Dabsmod.freshSwap={str(plan.get('fresh', False)).lower()}",
           f"-Dabsmod.swapTest={str(bool(plan.get('replacement'))).lower()}",
           f"-Dabsfield.delay={plan.get('oneWayMillis', 0)}",
           f"-Dabsfield.port={plan['port']}", f"-Dabsfield.session={base.name}",
           f"-Dabsfield.pair={str(len(plan['profiles']) == 2).lower()}",
           f"-Dabsfield.legacy={str(plan['legacy']).lower()}", f"-Dabsfield.pack={active_pack(mode)}",
           f"-Dabsfield.viewer={str(name == VIEWER).lower()}",
           f"-Dabsfield.heavyFirst={str(plan['heavyFirst'] and name == DUELIST).lower()}",
           f"-Dabsfield.windupCheck={str(plan['windupCheck']).lower()}",
           f"-Dabsfield.sweepCheck={str(plan['sweepCheck']).lower()}",
           run.quote(f"-Dfml.modFolders=absfield%%{classes};absfield%%{resources}"),
           "-cp", run.quote(os.pathsep.join(libs))]
    program = run.read(run.MD / f"{side}RunProgramArgs.txt").split("# User Supplied Program Arguments")[0]
    width, height = (960, 720) if plan.get("compact") else (1080, 660)
    tail = ["--nogui"] if server else ["--username", name, "--width", str(width), "--height", str(height)]
    run.write(folder / "launch.args", "\n".join([*vm, program, *tail, ""]))


def log(base, name):
    return (base / name / "session.log").read_text("utf8", errors="replace")


def require(condition, message):
    if not condition:
        raise ValueError(message)


def check_capture(file):
    with file.open("rb") as image:
        header = image.read(24)
        image.seek(-12, 2)
        tail = image.read()
    require(header.startswith(b"\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR")
            and tail == b"\0\0\0\0IEND\xaeB\x60\x82", f"Incomplete image {file}")
    return [int.from_bytes(header[pos:pos + 4], "big") for pos in (16, 20)]


def report_sequence(name, frames, label, first, last):
    """Describe actual captures, independently of combat and packet validation."""
    sequence = []
    for scene, file, _, _, pose, ms in frames:
        if scene == label:
            tick = int(Path(file).stem.rsplit("-", 1)[1])
            if first <= tick <= last:
                sequence.append((tick, pose == "true", int(ms)))
    missing = sorted(set(range(first, last + 1)) - {tick for tick, _, _ in sequence})
    longest = max((b[2] - a[2] for a, b in zip(sequence, sequence[1:])), default=None)
    active = [tick for tick, pose, _ in sequence if pose]
    print(f"BLADE_{label}_FRAMES", name, "captured", len(sequence), "missing", missing,
          "max_gap_ms", longest, "active_ticks", active, flush=True)


def validate_windup(client, name, release_check):
    """Require real pre-impact captures and a shorter, cancelled windup with no swing."""
    viewer = str(name == VIEWER).lower()
    for scene in ("HEAVY", "INTERRUPT"):
        logged = re.findall(fr"(?m)^BLADE_WINDUP {scene} from=(\d+) through=(\d+) viewer={viewer} privateLeaks=0$", client)
        require(len(logged) == 1, f"Missing windup or leaked cooldown on {name} in {scene}")
        before, ack, after = client.partition(f"BLADE_ACK {scene} ")
        require(bool(ack) == (scene == "HEAVY"), f"Unexpected impact state on {name} in {scene}")
        raised = [int(tick) for tick in re.findall(
            fr"(?m)^BLADE_FRAME {scene} name=\d+-\w+-(\d+)\.png .+?pose=true ", before)]
        require(len(raised) >= 2 and tuple(map(int, logged[0])) == (raised[0], raised[-1]),
                f"No matching windup captures on {name} in {scene}")
        if scene == "HEAVY":
            require("style=HEAVY_IMPACT " in after.splitlines()[0], f"Missing heavy hit on {name}")
        else:
            require(raised[-1] < 20 and raised[-1] - raised[0] < 10, f"Late cancellation on {name}")
            if name == DUELIST:
                use = re.findall(r"(?m)^BLADE_USE tick=(\d+) down=(true|false) pending=(\d+)$", client)
                press = max(12, raised[0] + 1) if release_check else 12
                require(press <= 14 and len(use) == 2 and int(use[0][2]) > 0
                        and [(int(t), d) for t, d, _ in use] == [(press, "true"), (press + 3, "false")],
                        f"Missing interruption input on the raised blade at {press}")
        print("BLADE_PREVIEW", name, scene, "raised", raised, "impact", bool(ack), flush=True)


def validate_hud(client, plan, frames, dimensions):
    """Link visible owner states to the actual first and third person screenshots."""
    rows = re.findall(r"(?m)^BLADE_HUD (\w+) tick=(\d+) width=(\d+) height=(\d+) slot=(-?\d+) "
                      r"stacks=(\d+) windup=(\d+) cooldown=(\d+)$", client)
    needed = {"START", "FLOW", "HEAVY", "INTERRUPT", "VANILLA"}
    captures = [(s, int(Path(f).stem.rsplit("-", 1)[1])) for s, f, *_ in frames if s in needed]
    require([(row[0], int(row[1])) for row in rows] == captures, "HUD samples do not match screenshot ticks")
    compact = plan.get("compact", False)
    scale = 3 if compact else 2
    expected = [960, 720] if compact else [1080, 660]
    require(dimensions == expected and all([int(r[2]) * scale, int(r[3]) * scale] == expected for r in rows),
            "Wrong HUD viewport")
    groups = {s: [list(map(int, row[1:])) for row in rows if row[0] == s] for s in needed}
    for scene, maximum in (("START", 3), ("FLOW", 20)):
        samples = groups[scene]
        require(max(r[4] for r in samples) == maximum and all(r[5:] == [0, 0] for r in samples)
                and all(r[3] == 0 for r in samples if r[4]), f"Missing combo feedback in {scene}")
    for scene in ("HEAVY", "INTERRUPT"):
        samples = groups[scene]
        preparation = [r for r in samples if r[5]]
        require(len(preparation) >= 2 and all(r[3] == 0 and r[4] == 0 and 0 < r[5] <= 12 for r in preparation)
                and preparation[0][5] > preparation[-1][5], f"Missing or static windup in {scene}")
        require(any(r[0] > preparation[-1][0] and r[5] == 0 and 0 < r[6] <= 8 for r in samples),
                f"Missing cooldown in {scene}")
    require(all(r[3:] == [-1, 0, 0, 0] for r in groups["VANILLA"]), "Blade state visible on a diamond sword")
    print("BLADE_HUD_PASS", plan["lang"], dimensions, len(rows), "combo=3+20 windup=2 vanilla=clear", flush=True)
    return groups


def check_release(server, viewer, frames):
    """Correlate the post-combat inspect command with actual damage and player input transitions."""
    visible = []
    if viewer is not None:
        visible = re.findall(r"(?m)^BLADE_OBSERVER (\w+) tick=(\d+) gui=true private=0$", viewer)
        require(visible and [(s, int(t)) for s, t in visible] ==
                [(s, int(Path(f).stem.rsplit("-", 1)[1])) for s, f, *_ in frames], "Unexpected observer GUI state")
    for scene in ("START", "FLOW"):
        rows = re.findall(fr"(?m)^BLADE_INPUT {scene} tick=(\d+) tracing=true, held=(true|false), "
                          r"epoch=(\d+), sequence=(\d+), .*?authorized=(\d+), lastAttackId=(\S+), "
                          r"automaticDamage=true$", server)
        require(rows and len(rows) == server.count(f"BLADE_INPUT {scene} "), f"Missing input telemetry for {scene}")
        ticks = [int(row[0]) for row in rows]
        active = [i for i, row in enumerate(rows) if row[1] == "true"]
        require(ticks == list(range(ticks[0], ticks[-1] + 1)) and active and
                active == list(range(active[0], active[-1] + 1)), f"Input gap during {scene}")
        start, stop = active[0], active[-1] + 1
        require(start > 0 and len(rows) - stop >= 20 and
                int(rows[stop][3]) > int(rows[stop - 1][3]) and len({r[2] for r in rows[start:]}) == 1,
                f"{scene} did not end with an explicit stop on the held epoch")
        hit_ticks = [int(t) for t in re.findall(fr"(?m)^BLADE_HIT {scene} tick=(\d+) ", server)]
        issued = [int(row[4]) for row in rows]
        changes = [i for i in range(1, len(rows)) if issued[i] != issued[i - 1]]
        require(hit_ticks and [ticks[i] for i in changes] == hit_ticks and set(changes).issubset(active) and
                all(issued[i] == issued[i - 1] + 1 for i in changes) and
                len({rows[i][5] for i in changes}) == len(hit_ticks) and len({r[5] for r in rows[stop-1:]}) == 1,
                f"Authorization or hit outside the recorded hold in {scene}")
        print("BLADE_INPUT_PASS", scene, "held", ticks[start], "stop", ticks[stop], "hits", len(hit_ticks),
              "last_hit", hit_ticks[-1], "stopped_ticks", len(rows) - stop, "observer", len(visible), flush=True)


def check_hud_pixels(root, clients):
    """Read the real opaque meter line from each PNG independently of the state trace."""
    from PIL import Image

    owner = clients[DUELIST]
    rows = {(scene, tick): data for scene, samples in owner["hud"].items() for tick, *data in samples}
    track, combo, dim, charge, cool = [bytes.fromhex(rgb) for rgb in
                                      ("70526c", "ffa4c9", "d6bdd0", "e4acff", "c9b2e7")]
    colors = {track, combo, dim, charge, cool}
    width, height = next(iter(rows.values()))[:2]
    counts = Counter()
    positions = set()
    for name, result in clients.items():
        for scene, filename, *_ in result["frames"]:
            if scene not in owner["hud"]:
                continue
            file = root / name / "screenshots" / filename
            visible = False
            if name == DUELIST:
                tick = int(file.stem.rsplit("-", 1)[1])
                _, _, slot, stacks, windup, seconds = rows[scene, tick]
                visible = slot >= 0 and (scene in ("HEAVY", "INTERRUPT") or stacks > 0)
            with Image.open(file) as image:
                scale = image.width // width
                require(image.size == (width * scale, height * scale), f"Unexpected scale in {file}")
                pixels = image.load()
                x = 11 * scale
                lines = []
                for y in range(0, image.height // 2, scale):
                    if bytes(pixels[x, y][:3]) not in colors:
                        continue
                    stripe = []
                    for column in range(x, image.width, scale):
                        sample = bytes(pixels[column, y][:3])
                        if sample not in colors:
                            break
                        stripe.append(sample)
                    if len(stripe) >= 94:
                        lines.append((y, stripe))
            require(len(lines) == int(visible), f"Expected visible={visible}, saw {len(lines)} meters in {file}")
            if not visible:
                counts["viewer" if name == VIEWER else "hidden"] += 1
                continue
            y, stripe = lines[0]
            positions.add(y // scale)
            if stacks:
                kind, fraction, valid = "combo", stacks / (5 if scene == "START" else 20), (combo, dim)
            elif windup:
                kind, fraction, valid = "windup", 1 - windup / 12, (charge,)
            elif seconds:
                kind, fraction, valid = "cooldown", 1 - seconds / 8, (cool,)
            else:
                kind, fraction, valid = "ready", 1, (charge,)
            filled = len(stripe) - stripe.count(track)
            require(abs(filled - len(stripe) * fraction) <= .501 and any(
                stripe == [color] * filled + [track] * (len(stripe) - filled) for color in valid),
                f"{file} shows {filled}/{len(stripe)}, expected {kind} at {fraction}")
            counts[kind] += 1
    require(len(positions) == 1 and all(counts[k] for k in ("combo", "windup", "cooldown", "ready", "hidden")),
            f"Incomplete or moving HUD in {root.name} {positions} {counts}")
    print("BLADE_PIXEL_PASS", root.name, "logical_y", positions.pop(), "frames", sum(counts.values()), dict(counts))


def validate_windup_edge(server, owner, observer):
    """Check a mid-charge join and cancellation past the usual 32-block radius."""
    crossing = re.findall(r"(?m)^BLADE_WINDUP_EDGE INTERRUPT event=(ENTER|EXIT) tick=(\d+) remaining=(\d+) "
                          r"before=([\d.]+) after=([\d.]+) tracking=true visible=true$", server)
    require([x[0] for x in crossing] == ["ENTER", "EXIT"], "Missing charge boundary crossings")
    enter, leave = crossing
    require(33 <= float(enter[3]) <= 35 and 0 < float(enter[4]) < 32 and 0 < float(leave[3]) < 32
            and 33 <= float(leave[4]) <= 35 and int(enter[2]) > int(leave[2]) > 0,
            "Invalid distances or no time left during the test")
    private = re.findall(r"(?m)^BLADE_WINDUP_OWNER INTERRUPT tick=(\d+) remaining=(\d+)$", owner)
    require(len(private) == 1 and private[0][1] == enter[2], "Charge entry did not match the owner")
    events = re.findall(r"(?m)^BLADE_WINDUP_REMOTE INTERRUPT index=(\d+) tick=(\d+) source=(\d+) "
                        r"remaining=(\d+) distance=([\d.]+) pose=(true|false)$", observer)
    require([x[0] for x in events] == ["1", "2"], "Missing or duplicate charge events")
    start, stop = events
    require(start[3] == leave[2] and 0 < float(start[4]) < 32 and start[5] == "true"
            and stop[3] == "0" and 33 <= float(stop[4]) <= 35 and stop[5] == "false",
            "Observer did not receive the remaining windup and the remote cancellation")
    require(int(enter[1]) <= int(start[2]) <= int(leave[1]) <= int(stop[2])
            and int(stop[2]) > int(start[2]), "Charge notifications do not match the server order")
    tail = re.findall(r"(?m)^BLADE_WINDUP_TAIL INTERRUPT frames=(\d+) wrongFrames=0$", observer)
    require(len(tail) == 1 and int(tail[0]) > 0, "No clean renders after cancellation")
    result = {"entered": [list(row) for row in crossing], "owner": list(private[0]),
              "observer": [list(row) for row in events], "cleanFrames": int(tail[0])}
    print("BLADE_WINDUP_EDGE_CHECK", result, flush=True)
    return result


def validate_sweeps(server):
    for scene in ("START", "HEAVY", "VANILLA"):
        sweeps = re.findall(fr"(?m)^BLADE_SWEEP {scene} tick=(\d+) strength=1\.0 vanilla=true sweeping=true$", server)
        secondary = re.findall(fr"(?m)^BLADE_SECONDARY {scene} tick=(\d+) amount=([\d.]+)", server)
        hits = re.findall(fr"(?m)^BLADE_HIT {scene} tick=(\d+)", server)
        summary = re.findall(fr"(?m)^BLADE_SPLASH {scene} fullSweeps=(\d+) hits=(\d+) healthLoss=([\d.]+)", server)
        require(sweeps and secondary and len(summary) == 1, f"Missing full sweep {scene}")
        count, events, loss = summary[0]
        require(int(count) == len(sweeps) and int(events) == len(secondary)
                and abs(sum(float(n) for _, n in secondary) - float(loss)) < .001
                and all(t in hits for t, _ in secondary), f"Invalid secondary damage in {scene}")
        if scene == "VANILLA":
            require(len(sweeps) == len(secondary) == 1 and float(loss) == 1, "Missing vanilla control")
        print("BLADE_SPLASH_CHECK", scene, count, "full", events, "secondary hits", loss, "loss", flush=True)


def check_delay(text, plan, peers, scenes):
    """Verify order and measurements at each end, separately from client game-time offsets."""
    expected = plan.get("oneWayMillis", 0)
    records = re.findall(r"(?m)^BLADE_DELAY (\w+) peer=(\w+) ms=(\d+) delivered=(\d+) "
                         r"minUs=(\d+) meanUs=(\d+) maxUs=(\d+)$", text)
    require(len(records) == (len(scenes) * len(peers) if expected else 0), "Missing delay reports")
    if not expected:
        return {}
    result = {}
    for peer in peers:
        rows = [row for row in records if row[1] == peer]
        require([row[0] for row in rows] == scenes, f"Wrong delayed peer or scene for {peer}")
        prior = 0
        for scene, _, configured, count, low, mean, high in rows:
            require(int(configured) == expected and int(count) > prior
                    and (expected - 1) * 1000 <= int(low) <= int(mean) <= int(high),
                    f"Invalid delay sample for {peer} at {scene}")
            prior = int(count)
        result[peer] = dict(zip(("packets", "minUs", "meanUs", "maxUs"), map(int, rows[-1][3:])))
        print("BLADE_LATENCY_CHECK", peer, expected, result[peer], flush=True)
    return result


def verify_fresh(client, viewer, action, baseline):
    rows = re.findall(fr"(?m)^BLADE_FRESH_FRAME viewer={viewer} id={action} index=(\d+) tick=(\d+) "
                      r"released=(\w+) pose=(\w+)$", client)
    require(rows and [int(r[0]) for r in rows] == list(range(1, len(rows) + 1)), "Fresh swap frame loss")
    releases = re.findall(fr"(?m)^BLADE_FRESH_RELEASE viewer={viewer} id={action} tick=(\d+) "
                          r"frames=(\d+) pose=(\w+)$", client)
    if baseline:
        require(not releases and all(row[2] == "false" for row in rows), "Unexpected baseline release")
    else:
        release, = releases
        at = int(release[1])
        require(release[2] == "false" and at < len(rows), "Missing release or subsequent frames")
        require(all((i >= at) == (row[2] == "true") and (i < at or row[3] == "false")
                    for i, row in enumerate(rows)), "Pose on replacement after release")
        print("BLADE_FRESH_CHECK", viewer, "release", release[0], "before", at, "after", len(rows) - at)


def validate_replacements(server, client, name, scenes, actions, baseline):
    """Both inputs must arrive. Only the original weapon may accept each motion."""
    viewer = str(name == VIEWER).lower()
    result = {}
    require(len(actions) == len(scenes) * 2, "Need two real authorizations per scene")
    for i, scene in enumerate(scenes):
        fresh = scene == "FRESH_SWAP"
        rank = "0" if fresh else "1"
        setup, = re.findall(fr"(?m)^BLADE_REPLACEMENT {scene} fromStage=1 toStage=(\d+) fromRank={rank} "
                            r"toRank=(\d+) fromId=(\S+) toId=(\S+)$", server)
        if fresh:
            require(setup == ("1", "0", "null", "null"), "Fresh swords have an identity")
            verify_fresh(client, viewer, actions[2*i + 1], baseline)
        else:
            require(setup[:2] == (("9", "3") if i == 0 else ("1", "1")) and setup[2] != setup[3], "Wrong pair")
        rows = re.findall(fr"(?m)^BLADE_SWAP_ACK {scene} viewer={viewer} index=(\d+) id=(\S+) tick=(\d+) "
                          r"slot=(-?\d+) stage=(\d+) rank=(\d+) history=(\S+) swapped=(\w+) sampled=(\w+)$", client)
        require([r[0] for r in rows] == ["1", "2"] and [r[1] for r in rows] == actions[2*i:2*i+2],
                f"Different attacks in {scene} on {name}")
        require(rows[0][7:] == ("false", "true"), "Missing positive control")
        for row in rows:
            different = row[7] == "true"
            expected = (setup[0], setup[1], setup[3]) if different else ("1", rank, setup[2])
            require(row[4:7] == expected and int(row[3]) == (-1 if name == VIEWER else int(different)),
                    f"Wrong weapon on {name} in {scene}")
            require(different or row[8] == "true", "A valid attack was lost")
        probe, = re.findall(fr"(?m)^BLADE_SWAP_PROBE {scene} viewer={viewer} switchTick=(\d+) received=2 "
                             r"late=(\d+) wrongAck=(\d+) afterFrames=(\d+) wrongFrames=(\d+)$", client)
        tick, late, wrong, frames, lingering = map(int, probe)
        if fresh and baseline and name == VIEWER:
            require(tick == frames == 0, "Unobservable swap should not receive a timestamp")
        else:
            require(frames > 0 and tick > 0, "No frames after change")
        require(late == int(rows[1][7] == "true")
                and wrong == late * int(rows[1][8] == "true"), "Inconsistent probe")
        if name == DUELIST:
            require(late == 1 and int(rows[0][2]) < tick <= int(rows[1][2]), "Need a late packet after slot change")
        if baseline and name == DUELIST:
            require(wrong == 1 and lingering > 0, f"Did not reproduce the old behavior in {scene}")
        else:
            require(wrong == lingering == 0, f"Motion accepted on a replacement in {scene} on {name}")
        result[scene] = {"late": late, "wrong": wrong, "switch": tick, "after": frames, "wrongFrames": lingering}
        print("BLADE_REPLACEMENT_CHECK", name, scene, result[scene], flush=True)
    return result


def validate(base, plan):
    scenes = SCENES + (["INTERRUPT"] if plan.get("windupCheck") else [])
    if plan.get("sweepCheck"):
        scenes.append("VANILLA")
    replacement = plan.get("replacement")
    if replacement:
        scenes = ["STAGE_SWAP", "HISTORY_SWAP"] + (["FRESH_SWAP"] if plan.get("fresh") else [])
    manifest = json.loads(run.read(base / "profile.json"))
    verify_shader(base / "server", "plain", manifest, "")
    server = log(base, "server")
    trace = re.findall(r"AbsMod blade attack .*?attackId=(\S+).*?primaryHit=(true|false)", server)
    ids = [uuid for uuid, _ in trace]
    require(ids and len(set(ids)) == len(ids), "Server trace missing or duplicate")
    require("BLADE_SERVER_PASS " in server and "BLADE_FAIL " not in server, "Server did not pass")
    if plan.get("edge"):
        edge, = re.findall(r"(?m)^BLADE_EDGE FRESH_SWAP id=(\S+) tick=\d+ slot=0 before=([\d.]+) "
                           r"after=([\d.]+) tracking=true visible=true$", server)
        require(edge[0] == ids[-1] and float(edge[1]) <= 32 and 33 <= float(edge[2]) <= 35,
                "Unverified observer crossing")
        print("BLADE_EDGE_CHECK", edge, flush=True)
    rows = re.findall(r"(?m)^BLADE_RESULT (\w+) hits=(\d+) healthLoss=([\d.]+) wear=(\d+).*", server)
    require([row[0] for row in rows] == scenes, "Missing scenes")
    if plan.get("windupCheck"):
        require(("INTERRUPT", "0", "0.0", "0") in rows, "Interrupted heavy changed health or durability")
    if plan.get("sweepCheck"):
        require(rows[-1] == ("VANILLA", "1", "7.0", "1"), "Wrong diamond sword strength or wear")
        validate_sweeps(server)
    require(sum(int(row[1]) for row in rows if row[0] != "VANILLA")
            == sum(hit == "true" for _, hit in trace), "Mismatched primary hits")
    for scene, hits, loss, wear in rows:
        hit_events = re.findall(fr"(?m)^BLADE_HIT {scene} tick=(\d+) count=\d+ amount=([\d.]+)", server)
        require(len(hit_events) == int(hits) == int(wear), f"Damage events or wear mismatch in {scene}")
        require(abs(sum(float(amount) for _, amount in hit_events) - float(loss)) < .001, f"Health mismatch in {scene}")
    landed = re.findall(r"AbsMod blade attack .*? tick=(\d+) .*?primaryHit=true", server)
    require(landed == re.findall(r"(?m)^BLADE_HIT (?!VANILLA )\w+ tick=(\d+)", server), "Damage tick mismatch")
    print("BLADE_SUMMARY", base.name, "authorizations", len(ids), "scenes", rows, flush=True)
    summary = {"server": [list(row) for row in rows], "actions": ids, "clients": {}}
    if plan.get("windupEdge"):
        summary["windupEdge"] = validate_windup_edge(server, log(base, DUELIST), log(base, VIEWER))
    summary["delay"] = {"server": check_delay(server, plan, plan["profiles"], scenes)}
    for name, mode in plan["profiles"].items():
        client = log(base, name)
        summary["delay"][name] = check_delay(client, plan, [name], scenes)
        pack = active_pack(mode)
        require("BLADE_FAIL " not in client and (replacement or "BLADE_RELOADED FAST" in client), f"Client failed {name}")
        require(re.findall(r"(?m)^BLADE_VIEW_PASS (\w+)", client) == scenes, f"Missing client scenes on {name}")
        require(re.findall(r"(?m)^BLADE_ACK \w+ id=(\S+)", client) == ids, f"Missing or duplicate swing {name}")
        timing = re.findall(r"(?m)^BLADE_ACK \w+ .*?delta=(-?\d+).*?sampled=(true|false)(?: armed=(true|false))?", client)
        require(len(timing) == len(ids), f"Missing first sample data on {name}")
        offsets = dict(Counter(delta for delta, _, _ in timing))
        unsampled = sum(sample == "false" for _, sample, _ in timing)
        swapped = sum(armed == "false" for _, _, armed in timing) if all(row[2] for row in timing) else None
        require(client.count(" pack=" + pack + " hand=") == len(scenes) * 2, "Pipeline checks")
        verify_shader(base / name, mode, manifest, client)
        if not plan["legacy"] and not replacement:
            require(swapped is not None and all((sample == "true") == (armed == "true") for _, sample, armed in timing),
                    f"Incorrect first pose on confirmation for {name}")
            modes = re.findall(r"(?m)^BLADE_VISUALS (\w+) conservative=(true|false) reduced=(true|false)", client)
            active = str(shaders_enabled(mode)).lower()
            require(modes == [(scene, active, str(i >= scenes.index("FAST")).lower())
                              for i, scene in enumerate(scenes) for _ in range(2)], f"Wrong visual modes on {name}")
        frames = re.findall(r"(?m)^BLADE_FRAME (\w+) name=(\S+) sequence=(\d+) frame=(\d+) pose=(\w+) millis=(\d+)", client)
        if plan.get("windupCheck"):
            validate_windup(client, name, plan.get("releaseCheck"))
        if plan.get("sweepCheck"):
            counts = re.findall(r"(?m)^BLADE_PARTICLES (\w+) packets=(\d+) spawned=(\d+) overlays=(\d+)", client)
            require(counts == [(scene, str(int(scene == "VANILLA")), str(int(scene == "VANILLA")),
                                str(int(name == DUELIST and scene in ("HEAVY", "INTERRUPT"))))
                               for scene in scenes], f"Sweep particle or overlay mismatch on {name}")
            spawned = re.findall(r"(?m)^BLADE_SWEEP_PARTICLE (\w+) tick=(\d+) count=(\d+)", client)
            require(len(spawned) == 1 and spawned[0][0] == "VANILLA" and (name == VIEWER or int(spawned[0][1]) >= 6),
                    f"Unexpected white sweep timing on {name}")
            results = re.findall(r"(?m)^BLADE_OVERLAY (\w+) key=(\S+) pending=0 cooldown=[1-9]\d*$", client)
            require(results == ([("HEAVY", "combat.absmod.heavy_hit"),
                                 ("INTERRUPT", "combat.absmod.heavy_cancelled.interrupted")]
                                if name == DUELIST else []), f"Out-of-sync result on {name}")
            print("BLADE_SWEEP_CHECK", name, counts[-1], results, flush=True)
        if name == DUELIST and "heavyFirst" in plan:
            first = str(plan["heavyFirst"]).lower()
            detached = str(not plan["heavyFirst"]).lower()
            recorded = re.findall(r"(?m)^BLADE_HEAVY_CAMERA tick=(\d+) first=(\w+) detached=(\w+) hud=(\w+)", client)
            expected = [(str(int(Path(file).stem.rsplit("-", 1)[1])), first, detached, first)
                        for scene, file, *_ in frames if scene == "HEAVY"]
            require(recorded == expected, "Heavy camera or HUD differs from the requested view")
            print("BLADE_HEAVY_VIEW", name, "first", first, "hud", first, "checked", len(recorded), flush=True)
        if plan.get("swapCheck"):
            swap = re.findall(r"(?m)^BLADE_SWAP tick=(\d+) armed=(\w+) pose=(\w+)$", client)
            samples = [(str(int(Path(file).stem.rsplit("-", 1)[1])), pose)
                       for scene, file, _, _, pose, _ in frames if scene == "SWAP"]
            require([(t, pose) for t, _, pose in swap] == samples, f"Swap frame log mismatch on {name}")
            states = [armed for _, armed, _ in swap]
            require("true" in states and "false" in states and states == sorted(states, reverse=True)
                    and any(pose == "true" for _, _, pose in swap)
                    and all(armed == "true" or pose == "false" for _, armed, pose in swap),
                    f"Wrong switch or a blade pose on the diamond sword on {name}")
            boundary = swap[states.index("false")][0]
            print("BLADE_SWAP_CHECK", name, "firstVanilla", boundary, "checks", len(swap), flush=True)
        files = [base / name / "screenshots" / row[1] for row in frames]
        require(len(set(files)) == len(files) and {row[0] for row in frames} == set(scenes), "Missing image sequence")
        dimensions = check_capture(files[0])
        require(all(check_capture(f) == dimensions for f in files), f"Inconsistent resolution on {name}")
        require(all(int(b[3]) > int(a[3]) for a, b in zip(frames, frames[1:])), "Duplicate rendered frame")
        summary["clients"][name] = {"pack": pack, "frames": [list(frame) for frame in frames], "resolution": dimensions,
                                    "offsets": offsets, "unsampled": unsampled, "swapped": swapped}
        print("BLADE_FRAMES", name, pack, len(files), "matched", len(ids), dimensions,
              "offsets", offsets, "unsampled", unsampled, "already_swapped", swapped, flush=True)
        if plan.get("hudCheck") and name == DUELIST:
            summary["clients"][name]["hud"] = validate_hud(client, plan, frames, dimensions)
        if plan.get("swapCheck"):
            summary["clients"][name]["swap"] = [list(row) for row in swap]
        if replacement:
            require(all(int(row[1]) == 0 for row in rows), "Swap attacks should miss")
            summary["clients"][name]["replacement"] = validate_replacements(
                server, client, name, scenes, ids, replacement == "baseline")
            continue
        report_sequence(name, frames, "FLOW", 71, 106)
        report_sequence(name, frames, "HEAVY", 5, 37)
        if plan.get("windupCheck"):
            report_sequence(name, frames, "INTERRUPT", 5, 37)
    if plan.get("releaseCheck"):
        if VIEWER in plan["profiles"]:
            check_release(server, log(base, VIEWER), summary["clients"][VIEWER]["frames"])
        else:
            check_release(server, None, ())
    return summary


def monitor(base, plan, timeout, validate_run=validate):
    handles, procs, streams, partial = [], {}, {}, {}

    def start(name):
        folder = base / name
        output = (folder / "session.log").open("w", encoding="utf-8")
        handles.append(output)
        procs[name] = subprocess.Popen([str(run.JAVA), "@launch.args"], cwd=folder, stdout=output,
                                       stderr=subprocess.STDOUT, stdin=subprocess.PIPE if name == "server" else subprocess.DEVNULL,
                                       creationflags=subprocess.CREATE_NO_WINDOW if run.WINDOWS else 0)
        streams[name] = (folder / "session.log").open(encoding="utf8", errors="replace")
        print("BLADE_LAUNCH", base.name, name, flush=True)

    begin = time.monotonic()
    passed = False
    try:
        start("server")
        while not passed:
            if time.monotonic() - begin > timeout:
                raise TimeoutError(base)
            for name, stream in list(streams.items()):
                for raw in stream:
                    raw = partial.pop(name, "") + raw
                    if not raw.endswith("\n"):
                        partial[name] = raw
                        continue
                    line = raw.strip()
                    if name == "server" and "Done (" in line and DUELIST not in procs:
                        for side in plan["profiles"]:
                            start(side)
                    if line.startswith(("BLADE_SETUP ", "BLADE_RESULT ", "BLADE_VIEW_PASS ", "BLADE_RELOADED ",
                                        "BLADE_BUFFERS ", "BLADE_SERVER_PASS ", "BLADE_FAIL ")) or any(
                            marker in line for marker in ("Using shaderpack:", "Shaders are disabled because")):
                        print(name, line[:340], flush=True)
                    if "BLADE_FAIL " in line or "[minecraft/Options]: Failed to load options" in line:
                        raise RuntimeError(f"{name} failure, inspect {base}")
                    if name == "server" and line.startswith("BLADE_SERVER_PASS "):
                        passed = True
            if not passed:
                for name, proc in procs.items():
                    if proc.poll() is not None:
                        raise RuntimeError(f"{name} ended {proc.returncode}, inspect {base}")
            time.sleep(.25)
    finally:
        server = procs.get("server")
        if not passed and server and server.poll() is None:
            try:
                server.stdin.write(b"stop\n")
                server.stdin.flush()
            except OSError:
                pass
        for proc in procs.values():
            try:
                proc.wait(timeout=25)
            except subprocess.TimeoutExpired:
                proc.terminate()
                proc.wait(timeout=15)
        for handle in [*streams.values(), *handles]:
            handle.close()
    codes = {name: p.returncode for name, p in procs.items()}
    if any(codes.values()):
        raise RuntimeError(f"Abnormal shutdown {codes}")
    result = validate_run(base, plan)
    result["exits"] = codes
    run.write(base / "summary.json", json.dumps(result, indent=2) + "\n")
    print("BLADE_FINISHED", base.name, codes, flush=True)


def wire_check(release):
    if release is None:
        release = run.MOD / "build/libs" / json.loads(run.read(run.ROOT / "docs/RELEASE_1211.json"))["file"]
    reader = run.MOD / "src/bladefield/checks/BladeWireCheck.java"
    libs = run.read(run.MD / "clientLegacyClasspath.txt").splitlines()
    libs += [str(run.MD / "artifacts/neoforge-21.1.265.jar"), str(release.resolve(strict=True))]
    BASE.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="wire-", dir=BASE) as scratch:
        subprocess.run([str(run.JAVA), "-Xmx300m", "-XX:ActiveProcessorCount=2", "-cp", os.pathsep.join(libs),
                        str(reader)], cwd=scratch, check=True, timeout=60)


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("profile", nargs="?", choices=PROFILES, default="plain")
    cli.add_argument("--viewer", choices=PROFILES)
    cli.add_argument("--fps", type=int, default=60, choices=[30, 40, 60, 90, 120])
    cli.add_argument("--timeout", type=int, default=600)
    cli.add_argument("--jar", type=Path)
    cli.add_argument("--wire", action="store_true", help="Check play codecs and HUD timer, then exit")
    cli.add_argument("--compile-only", action="store_true")
    cli.add_argument("--default-keys", action="store_true", help="Reproduce the clean Curios / G key setup")
    cli.add_argument("--heavy-first", action="store_true", help="Show the heavy strike in first person with the HUD")
    cli.add_argument("--hud-check", action="store_true", help="Show combat state on combo and first-person charge captures")
    cli.add_argument("--release-check", action="store_true",
                     help="Inspect every server hold tick. With --viewer also verify that private HUD data stays hidden.")
    cli.add_argument("--compact", action="store_true", help="Use a 320 by 240 logical viewport")
    cli.add_argument("--lang", choices=["zh_cn", "en_us"], help="Game language for both clients (default zh_cn)")
    cli.add_argument("--windup-edge", action="store_true", help="Enter during a charge and leave before cancellation")
    cli.add_argument("--windup-check", action="store_true", help="Require windup poses and play the interruption scene")
    cli.add_argument("--sweep-check", action="store_true", help="Include windup, overlay and vanilla sweep controls")
    cli.add_argument("--one-way-ms", type=int, default=0, choices=[0, 25, 50, 65, 75, 100],
                     help="Delay incoming gameplay packets by this many ms at each loopback endpoint")
    cli.add_argument("--edge", action="store_true", help="Move the viewer just outside the 32-block start radius")
    cli.add_argument("--fresh", action="store_true", help="Also switch between two identical, unmarked swords")
    cli.add_argument("--replacement", choices=["baseline", "check"],
                     help="Isolate late swaps with a second client and a 75 to 100 ms per-direction delay")
    cli.add_argument("--verify", metavar="ID")
    cli.add_argument("--pixels", action="store_true", help="Compare recorded HUD and PNG bars with --verify (Pillow)")
    opts = cli.parse_args()
    if opts.pixels and (not opts.verify or opts.wire):
        cli.error("--pixels requires a --verify session recorded with --hud-check")
    if opts.wire:
        wire_check(opts.jar)
        return
    parent = BASE / "blade"
    if opts.verify:
        if not re.fullmatch("[0-9]{13}", opts.verify):
            cli.error("Invalid session")
        root = parent / opts.verify
        plan = json.loads(run.read(root / "plan.json"))
        for requested, key in ((opts.release_check, "releaseCheck"), (opts.hud_check or opts.pixels, "hudCheck"),
                               (opts.compact, "compact")):
            require(not requested or plan.get(key), f"Session was not recorded with {key}")
        require(not opts.lang or opts.lang == plan.get("lang", "zh_cn"), "Session language differs")
        previous = json.loads(run.read(root / "summary.json"))
        require(previous["exits"] == {name: 0 for name in ["server", *plan["profiles"]]}, "Abnormal exit status")
        current = validate(root, plan)
        require(all(current[key] == previous[key] for key in ("server", "actions")), "Changed server trace")
        if plan.get("hudCheck"):
            require(previous["clients"][DUELIST]["hud"] == current["clients"][DUELIST]["hud"],
                    "Changed HUD snapshots")
        if opts.pixels:
            check_hud_pixels(root, current["clients"])
        if plan.get("windupEdge"):
            require(previous["windupEdge"] == current["windupEdge"], "Changed windup boundary observations")
        if plan.get("oneWayMillis"):
            require(previous["delay"] == current["delay"], "Changed delay measurements")
        for name in plan["profiles"]:
            if plan.get("replacement"):
                require(previous["clients"][name]["replacement"] == current["clients"][name]["replacement"],
                        f"Replacement evidence changed on {name}")
            if plan.get("swapCheck"):
                require(previous["clients"][name]["swap"] == current["clients"][name]["swap"], f"Swap changed on {name}")
            require(all(current["clients"][name][key] == previous["clients"][name][key] for key in ("pack", "frames")),
                    f"Changed frame log for {name}")
        return
    if not opts.lang:
        opts.lang = "zh_cn"
    if opts.release_check:
        if opts.windup_edge or opts.replacement:
            cli.error("--release-check requires the standard test range")
        opts.hud_check = True
    if opts.hud_check:
        if opts.replacement:
            cli.error("--hud-check requires the standard combo, impact and cancellation scenes")
        opts.heavy_first = True
        opts.sweep_check = True
    if opts.windup_edge:
        if opts.profile != "plain" or opts.viewer != "plain" or opts.one_way_ms or opts.replacement:
            cli.error("--windup-edge requires two plain clients, no delay and no replacement scenes")
        opts.windup_check = True
    if opts.edge:
        opts.fresh = True
    if opts.fresh and not opts.replacement:
        cli.error("--fresh requires --replacement")
    if opts.replacement and (not opts.viewer or opts.one_way_ms < 75 or opts.sweep_check or opts.windup_check):
        cli.error("Use a viewer, at least 75 ms, and no other special scenes for replacements")
    base = parent / str(time.time_ns() // 1_000_000)
    _, classes, resources = run.prepare("blade", base, opts.jar)
    if opts.compile_only:
        return
    profiles = {DUELIST: opts.profile}
    if opts.viewer:
        profiles[VIEWER] = opts.viewer
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        port = s.getsockname()[1]
    release = next((base / "mods").glob("absmod-neoforge-*.jar"))
    plan = {"profiles": profiles, "port": port, "fps": opts.fps, "legacy": "-0.17." in release.name,
            "defaultKeys": opts.default_keys, "heavyFirst": opts.heavy_first, "oneWayMillis": opts.one_way_ms,
            "fresh": opts.fresh, "edge": opts.edge, "swapCheck": not opts.replacement,
            "hudCheck": opts.hud_check, "lang": opts.lang, "compact": opts.compact,
            "releaseCheck": opts.release_check,
            "windupEdge": opts.windup_edge,
            "replacement": opts.replacement,
            "windupCheck": opts.windup_check or opts.sweep_check, "sweepCheck": opts.sweep_check}
    run.write(base / "plan.json", json.dumps(plan, indent=2) + "\n")
    stage(base, "server", "plain", plan, classes, resources)
    for name, mode in profiles.items():
        stage(base, name, mode, plan, classes, resources)
    monitor(base, plan, opts.timeout)


if __name__ == "__main__":
    main()
