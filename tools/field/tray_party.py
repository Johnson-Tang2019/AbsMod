"""Run a private two-client tray test with delayed inbound play traffic. Read only with --verify."""

import argparse
import json
from pathlib import Path
import re
import shutil
import sys
import time

ROOT = next(p for p in Path(__file__).resolve().parents if (p / 'tools/field/run.py').is_file())
sys.path.insert(0, str(ROOT / 'tools/field'))
import party
import run
from echo_party import SIDES, monitor
from ore_mining import java_tools
from verify import check

BASE = ROOT / 'build/season51/network/records'
RC = ROOT / 'build/season51/rc1'


def folder(session):
    check(re.fullmatch('[0-9]{13}', session), 'Expected a 13-digit session')
    base = BASE / session
    check(base.resolve() == base, 'Linked location')
    return base


def prepare(base, args):
    """Keep the fixture snapshot and mixin sources beside each record, separate from the game mod."""
    module = run.MOD
    fixture = base / 'fixture'
    source = Path(__file__).resolve().parents[2] / '1.21.1NeoForge/src/traypartyfield'
    check(source.is_dir() and not base.exists(), 'Expected fresh session and fixture')
    shutil.copytree(source, fixture / 'src/traypartyfield')
    shutil.copy2(module / 'runtime-mods.json', fixture)
    mixins = Path('src/heavyinputfield/java/test/local/absfield/mixin')
    (fixture / mixins).mkdir(parents=True)
    for name in ('LocalCursorMixin.java', 'HiddenWindowMixin.java'):
        shutil.copy2(module / mixins / name, fixture / mixins)
    previous = run.TESTS
    try:
        run.MOD, run.TESTS = fixture, BASE
        _, classes, resources = run.prepare('trayparty', base, args.jar, private_window=True,
                                            mods_from=args.mods, quests_from=args.quests)
    finally:
        run.MOD, run.TESTS = module, previous
    return classes, resources


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument('--verify', nargs='+')
    mode.add_argument('--run', action='store_true')
    mode.add_argument('--compile-only', action='store_true')
    parser.add_argument('--jar', type=Path, default=RC / 'absmod-neoforge-0.51.0+1.21.1.jar')
    parser.add_argument('--quests', type=Path, default=RC / 'config/ftbquests/quests')
    parser.add_argument('--mods', type=Path, default=ROOT / 'build/season49/prepared-profile/mods')
    parser.add_argument('--timeout', type=int, default=620)
    parser.add_argument('--fixed-delay', action='store_true', help='Only the 100 ms delay, no shared release instant')
    args = parser.parse_args()
    if args.verify:
        from tray_party_check import verify
        for session in args.verify:
            verify(folder(session))
        return
    java_tools()
    base = folder(str(time.time_ns() // 1_000_000))
    classes, resources = prepare(base, args)
    if args.compile_only:
        print('NET_COMPILED', base.name, flush=True)
        return
    args.matrix, args.profile, args.separate, args.unbound_sync = 'pair', 'trayparty', False, 'off'
    party.setup(base, classes, resources, args)
    manifests = {}
    for name in SIDES:
        path = base / name / 'launch.args'
        override = '-Dabsfield.fixedDelay=true\n' if args.fixed_delay else ''
        run.write(path, override + '-Dstdout.encoding=UTF-8\n-Dstderr.encoding=UTF-8\n' + run.read(path))
        quests = base / name / 'config/ftbquests/quests'
        manifests[name] = {p.relative_to(quests).as_posix(): run.digest(p) for p in sorted(quests.rglob('*.snbt'))}
    run.write(base / 'quest-inputs.json', json.dumps(manifests, indent=2) + '\n')
    monitor(base, args.timeout)
    from tray_party_check import verify
    verify(base, archive=True)


if __name__ == '__main__':
    main()
