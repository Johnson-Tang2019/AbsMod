"""Run a fresh, loopback-only party field trial with two genuine clients and a dedicated server."""

import argparse
import json
import os
from pathlib import Path
import re
import shutil
import socket
from statistics import median
import subprocess
import time

import run


PLAYERS = ('PetalAlpha', 'PetalBeta')
MATRIX = ('blade+bow,staff+gun,blade,bow,staff,gun,blade+gun,bow+staff,blade+staff,bow+gun,'
          'blade+blade,bow+bow,staff+staff,gun+gun')
HEAPS = (2304, 2944, 2944)


def report(label, line):
    print(f'[{label}] {line}', flush=True)


def session_log(directory):
    # Third-party mods sometimes mix system-encoded messages with UTF-8. All test markers are ASCII.
    return (directory / 'session.log').read_text(encoding='utf-8', errors='replace')


def refresh_error(fighter, hold):
    if not hold.get('duplicateObserved'):
        return 'No duplicate of the fifth-hit stack reached the client'
    continued = hold['sixthHitEpoch'] == hold['fifthHitEpoch']
    if fighter['syncMode'] == 'replace':
        if hold['guardedActions'] or fighter['guardedHits'] or continued:
            return 'A replaced blade inherited the old authorization'
    elif not hold['guardedActions'] or not fighter['guardedHits'] or not continued:
        return 'The unchanged blade stopped after an inventory resend'
    return None


def summarize(session):
    base = run.TESTS / 'party' / session
    if not re.fullmatch('[0-9]+', session):
        raise ValueError('Expected a local trial number')
    manifest = json.loads(run.read(base / 'profile.json'))
    release = next(name for name in manifest if name.startswith('absmod-neoforge-'))
    log = session_log(base / 'server').splitlines()
    passed = any(s.startswith('PARTY_PASS ') for s in log)
    report(session, f'{release} {manifest[release]} server_pass={passed}')
    for line in log:
        if line.startswith('PARTY_FAIL '):
            report(session, line)
    if not (base / 'rounds.json').is_file():
        report(session, 'No completed rounds')
        return
    report(session, 'cost=net spent, hits=unique damaging projectiles or melee impacts, '
           'gap=median shot/use spacing in ticks, no_post=events, win=no_post at invulnerability > 10')
    for row in json.loads(run.read(base / 'rounds.json')):
        def flags(key):
            return ''.join('Y' if value else '-' for value in row[key])

        report(session, f"{row['round']} {row['match']} {row['ticks']}t {row['elapsedMillis']}ms "
               f"{row['killer']} personal={flags('personal')} ftb={flags('ftb')}")
        for fighter in row['fighters']:
            events = fighter['impacts']
            schedule = fighter['shots'] or fighter['uses']
            gap = median(b - a for a, b in zip(schedule, schedule[1:])) if len(schedule) > 1 else '-'
            hits = (len({e['directId'] for e in events if e['loss'] > 0}) if fighter['role'] in ('bow', 'gun')
                    else fighter['damageEvents'])
            print(f"  {fighter.get('weaponId', fighter['role'])} damage={fighter['damage']:.2f} hp={fighter['health']:.2f} "
                  f"cost={fighter['spent']} actions={len(schedule)} hits={hits} gap={gap} "
                  f"no_post={fighter['rejectedEvents']} win={fighter['rejectedInWindow']} "
                  f"ray={fighter['onRay']} empty={fighter['emptyMagazine']} reloads={fighter['reloads']}")
            if 'hold' in fighter:
                print('    hold', fighter['hold'])
            if fighter.get('syncTick', -1) >= 0:
                print('    refresh', fighter['syncMode'], 'guarded hits', fighter['guardedHits'],
                      'sixth hit', fighter['uses'][5] - fighter['syncTick'], 'ticks after refresh')
                if 'hold' in fighter:
                    print('    refresh verification', refresh_error(fighter, fighter['hold']) or 'passed')
            if fighter['role'] == 'gun' and len(schedule) > 30:
                print('    #30 to #31', schedule[30] - schedule[29], 'ticks, events relative to the last shot:',
                      {key: [tick - schedule[29] for tick in fighter.get(key, [])]
                       for key in ('reloadRequests', 'feeds', 'finishes')})
            if fighter['role'] == 'bow' and events and 'darkDraw' in events[0]:
                print('    full/dark, raw -> incoming -> HP', [
                    (e['fullDraw'], e['darkDraw'], e['raw'], e['incoming'], round(e['loss'], 2)) for e in events])


def verify_holds(base, rounds):
    """Match client key and stack observations to actual server damage, only after safe shutdown."""
    records = {}
    failures = []
    pattern = re.compile(r'PARTY_HOLD round=(\d+) ticks=(\d+) syncedStacks=(\d+) keyUpTicks=(\d+)(?: bound=(true|false))?')
    for player in PLAYERS:
        for match in pattern.finditer(session_log(base / player)):
            index, ticks, synced, released = map(int, match.groups()[:4])
            records[index, player] = dict(ticks=ticks, syncedStacks=synced, keyUpTicks=released)
            if match.group(5) is not None:
                records[index, player]['bound'] = match.group(5) == 'true'
    for row in rounds:
        for f in row['fighters']:
            if f['role'] not in ('blade', 'unbound'):
                continue
            hold = records.get((row['round'], f['name']))
            expected_up = 0
            if f.get('syncTick', -1) >= 0:
                log = session_log(base / f['name'])
                if f['guardedHits'] == 0:
                    expected_up = 2
                    if 'event=release worn=5' not in log or 'event=press' not in log:
                        raise ValueError('Missing controlled re-press after the fifth hit')
                if hold:
                    hold['duplicateObserved'] = 'event=duplicate' in log
                    # Align command-probe ticks to actual item wear. The first two swings can miss on approach.
                    trace = re.findall(r'AbsMod blade attack .*?tick=(\d+) .*?epoch=(\d+) .*?primaryHit=(true|false)',
                                       session_log(base / 'server'))
                    landed = [(int(t), int(e)) for t, e, hit in trace if hit == 'true']
                    if len(landed) < 6:
                        raise ValueError('Insufficient server-side authorization evidence')
                    sync = landed[4][0] + f['syncTick'] - f['uses'][4]
                    protected = sum(sync < int(t) <= sync + 35 for t, _, _ in trace)
                    hold['guardedActions'] = protected
                    hold['sixthHitEpoch'] = landed[5][1]
                    hold['fifthHitEpoch'] = landed[4][1]
                    failure = refresh_error(f, hold)
                    if failure:
                        failures.append(failure)
                    report(base.name, f"PARTY_REFRESH mode={f['syncMode']} actions={protected} "
                           f"hits={f['guardedHits']} epochs={landed[4][1]}/{landed[5][1]} "
                           f"duplicate={hold['duplicateObserved']}")
            if not hold or hold['keyUpTicks'] != expected_up:
                raise ValueError(f"Interrupted client hold in round {row['round']} for {f['name']}: {hold}")
            if 'bound' in hold and hold['bound'] != (f['role'] == 'blade'):
                raise ValueError(f"Unexpected soul state in round {row['round']}: {hold}")
            if len(row['fighters']) == 1 and (not hold['syncedStacks'] or f['damageEvents'] < 2):
                raise ValueError(f"No sustained solo damage across a slot synchronization in round {row['round']}")
            f['hold'] = hold
    run.write(base / 'rounds.json', json.dumps(rounds, indent=2) + '\n')
    if failures:
        raise RuntimeError(', '.join(failures))


def game_args(directory, name, heap, port, classes, resources, args):
    side = 'server' if name == 'server' else 'client'
    vm = run.read(run.MD / f'{side}RunVmArgs.txt').splitlines()
    vm = [s for s in vm if '-Dabsmod.' not in s and '-Dfml.modFolders=' not in s]
    libs = run.read(run.MD / f'{side}LegacyClasspath.txt').splitlines()
    if any('classes/java/main' in s.replace('\\', '/') for s in libs):
        raise ValueError('Shared dev classes on runtime classpath')
    libs += [str(run.MD / 'artifacts/neoforge-21.1.265.jar'), str(classes), str(resources)]
    vm += [
        '-Xms256m', f'-Xmx{heap}m', '-XX:ActiveProcessorCount=3', '-Dfile.encoding=UTF-8',
        '-Duser.language=zh', '-Duser.country=CN',
        f'-Dabsfield.port={port}', f'-Dabsfield.session={directory.parent.name}',
        f'-Dabsfield.matrix={args.matrix}', f'-Dabsfield.separate={str(args.separate).lower()}',
        f'-Dabsfield.profile={args.profile}', f'-Dabsfield.unboundSync={args.unbound_sync}',
        run.quote(f'-Dfml.modFolders=absfield%%{classes};absfield%%{resources}'),
        '-cp', run.quote(os.pathsep.join(libs)),
    ]
    program = run.read(run.MD / f'{side}RunProgramArgs.txt').split('# User Supplied Program Arguments')[0]
    tail = ['--nogui'] if side == 'server' else ['--username', name, '--width', '920', '--height', '556']
    run.write(directory / 'launch.args', '\n'.join([*vm, program, *tail, '']))


def setup(base, classes, resources, args):
    # Use only an existing acceptance from this project's isolated server environment.
    accepted = run.MOD / 'build/standalone-test/eula.txt'
    if 'eula=true' not in run.read(accepted).splitlines():
        raise ValueError('No existing development server EULA acceptance')
    if sum(HEAPS) > 9 * 1024:
        raise ValueError('Party heap allowance exceeded')
    with socket.socket() as s:
        s.bind(('127.0.0.1', 0))
        port = s.getsockname()[1]
    for name, cap in zip(('server', *PLAYERS), HEAPS):
        directory = base / name
        directory.mkdir()
        for subdir in ('config', 'mods'):
            shutil.copytree(base / subdir, directory / subdir)
        game_args(directory, name, cap, port, classes, resources, args)
        if name != 'server':
            run.write(directory / 'options.txt',
                      'lang:zh_cn\nenableVsync:false\npauseOnLostFocus:false\nskipMultiplayerWarning:true\n'
                      'graphicsMode:0\nrenderDistance:3\nmaxFps:48\nguiScale:2\n'
                      'fullscreen:false\nsoundCategory_master:0.0\nrenderClouds:false\n')
            continue
        shutil.copy2(accepted, directory / 'eula.txt')
        run.write(directory / 'server.properties',
                  f'server-ip=127.0.0.1\nserver-port={port}\nmax-players=2\nenable-query=false\nenable-rcon=false\n'
                  'online-mode=false\nenforce-secure-profile=false\nspawn-protection=0\nview-distance=3\n'
                  'simulation-distance=3\ndifficulty=easy\npvp=false\nlevel-type=minecraft:flat\n'
                  'level-seed=314159\ngenerate-structures=false\nmax-tick-time=180000\n'
                  f'level-name=absmod-party-{base.name}\n')
    report(base.name, f'LOOPBACK 127.0.0.1:{port} heap={sum(HEAPS)}MiB profile={args.profile} matrix={args.matrix}')
    run.write(base / 'plan.json', json.dumps(dict(matrix=args.matrix, separate=args.separate, profile=args.profile, port=port,
                                                 sync=args.unbound_sync, heaps=HEAPS, timeout=args.timeout), indent=2) + '\n')


def launch(base, side, handles):
    cwd = base / side
    output = (cwd / 'session.log').open('w', encoding='utf-8')
    handles.append(output)
    return subprocess.Popen([str(run.JAVA), '@launch.args'], cwd=cwd, stdout=output,
                            stderr=subprocess.STDOUT, stdin=subprocess.PIPE if side == 'server' else subprocess.DEVNULL,
                            creationflags=subprocess.CREATE_NO_WINDOW if run.WINDOWS else 0)


def monitor(base, args):
    handles = []
    procs = {}
    streams = {}
    pending = {}
    rounds = []
    ready = passed = False
    start = time.monotonic()
    beta_at = None

    def start_one(side):
        report(side, 'launch')
        procs[side] = launch(base, side, handles)
        streams[side] = (base / side / 'session.log').open(encoding='utf-8', errors='replace')

    try:
        start_one('server')
        while not passed:
            if time.monotonic() - start > args.timeout:
                raise TimeoutError(f'Trial timed out. See {base}')
            if beta_at is not None and time.monotonic() > beta_at:
                start_one(PLAYERS[1])
                beta_at = None
            for name, stream in list(streams.items()):
                for raw in stream:
                    raw = pending.pop(name, '') + raw
                    if not raw.endswith('\n'):
                        pending[name] = raw
                        continue
                    line = raw.strip()
                    if name == 'server' and 'Done (' in line and not ready:
                        ready = True
                        start_one(PLAYERS[0])
                        beta_at = time.monotonic() + 3
                    if line.startswith('PARTY_LOSS ') and name == 'server':
                        loss = json.loads(line.split(' ', 1)[1])
                        run.write(base / 'failed-round.json', json.dumps(loss, indent=2) + '\n')
                    if 'PARTY_RESULT ' in line and name == 'server':
                        row = json.loads(line.split('PARTY_RESULT ', 1)[1])
                        rounds.append(row)
                        run.write(base / 'rounds.json', json.dumps(rounds, indent=2) + '\n')
                        report(base.name, f"{row['round']} {row['match']} ticks={row['ticks']} "
                               f"winner={row['killer']} loss={[round(p['damage'], 2) for p in row['fighters']]}")
                    elif re.search(r'\bPARTY_(CONNECTED|TEAM|START|PASS|FAIL|DISCONNECT|HOLD|RELOAD|SYNC)\b', line):
                        report(name, line[:520])
                    if name == 'server' and 'PARTY_PASS ' in line:
                        passed = True
                    if 'PARTY_FAIL ' in line:
                        raise RuntimeError(f'{name} {line}')
            if not passed:
                for name, proc in procs.items():
                    if proc.poll() is not None:
                        raise RuntimeError(f'{name} exited {proc.returncode}, inspect {base / name / "session.log"}')
            time.sleep(.45)
        if len(rounds) != len(args.matrix.split(',')):
            raise RuntimeError(f'Missing results in {base}')
    finally:
        server = procs.get('server')
        if server and server.poll() is None and not passed:
            try:
                server.stdin.write(b'stop\n')
                server.stdin.flush()
            except OSError:
                pass
        for proc in procs.values():
            try:
                proc.wait(timeout=25)
            except subprocess.TimeoutExpired:
                proc.terminate()
                proc.wait(timeout=20)
        for handle in [*handles, *streams.values()]:
            handle.close()
    if len(procs) != 3 or any(p.returncode for p in procs.values()):
        raise RuntimeError(f'Abnormal shutdown {[p.returncode for p in procs.values()]}, inspect {base}')
    verify_holds(base, rounds)
    report(base.name, f'PARTY_FINISHED sessions={len(rounds)} exits={[p.returncode for p in procs.values()]}')


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('--jar', type=Path)
    cli.add_argument('--matrix', default=MATRIX)
    cli.add_argument('--profile', choices=('ordinary4', 'dark4'), default='ordinary4')
    cli.add_argument('--unbound-sync', choices=('off', 'resend', 'replace'), default='off',
                     help='Probe a single unbound blade after the fifth hit')
    cli.add_argument('--separate', action='store_true', help='Keep individual FTB teams')
    cli.add_argument('--timeout', type=int, default=760)
    cli.add_argument('--compile-only', action='store_true')
    cli.add_argument('--summarize', metavar='SESSION', help='Read results only, without running Java')
    args = cli.parse_args()
    if args.summarize:
        summarize(args.summarize)
        return
    if not all(re.fullmatch(r'(blade|unbound|bow|staff|gun)(\+(blade|unbound|bow|staff|gun))?', item)
               for item in args.matrix.split(',')):
        cli.error('Expected comma-separated solo or two-player roles')
    if args.profile == 'dark4' and 'unbound' in args.matrix:
        cli.error('The unbound recipe always produces the ordinary first blade')
    if args.unbound_sync != 'off' and args.matrix != 'unbound':
        cli.error('Refresh probes require --matrix unbound')
    base = run.TESTS / 'party' / str(time.time_ns() // 1_000_000)
    _, classes, resources = run.prepare('party', base, args.jar)
    if not args.compile_only:
        setup(base, classes, resources, args)
        monitor(base, args)


if __name__ == '__main__':
    main()
