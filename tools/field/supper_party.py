"""Check dinner ownership and a reconnect at one spring using two private clients. Read only with --verify."""

import argparse
import json
from pathlib import Path
import re
import shutil
import time

import party
import run
from echo_party import SIDES, monitor
from ore_mining import java_tools
from verify import check

ROOT = run.ROOT
BASE = ROOT / 'build/season53/supper-pair'
RC = ROOT / 'build/season53/rc1'


def folder(session):
    check(re.fullmatch('[0-9]{13}', session), 'Expected a 13-digit session')
    base = BASE / session
    check(base.resolve() == base, 'Linked location')
    return base


def prepare(base, args):
    """Keep the fixture snapshot and mixin sources beside each record, separate from the game mod."""
    module = run.MOD
    fixture = base / 'fixture'
    source = module / 'src/supperpartyfield'
    check(source.is_dir() and not base.exists(), 'Expected fresh session and fixture')
    shutil.copytree(source, fixture / 'src/supperpartyfield')
    helpers = Path('java/test/local/absfield')
    for name in ('PondDelay.java', 'PondParty.java'):
        shutil.copy2(module / 'src/pondpartyfield' / helpers / name, fixture / 'src/supperpartyfield' / helpers / name)
    shutil.copy2(module / 'runtime-mods.json', fixture)
    mixins = Path('src/heavyinputfield/java/test/local/absfield/mixin')
    (fixture / mixins).mkdir(parents=True)
    for name in ('LocalCursorMixin.java', 'HiddenWindowMixin.java'):
        shutil.copy2(module / mixins / name, fixture / mixins)
    previous = run.TESTS
    try:
        run.MOD, run.TESTS = fixture, BASE
        _, classes, resources = run.prepare('supperparty', base, args.jar, private_window=True,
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
    parser.add_argument('--jar', type=Path, default=RC / 'absmod-neoforge-0.53.0+1.21.1.jar')
    parser.add_argument('--quests', type=Path, default=RC / 'config/ftbquests/quests')
    parser.add_argument('--mods', type=Path, default=ROOT / 'build/season49/prepared-profile/mods')
    parser.add_argument('--timeout', type=int, default=620)
    args = parser.parse_args()
    if args.verify:
        from supper_party_check import verify
        for session in args.verify:
            verify(folder(session))
        return
    if not args.jar.is_file() or not args.quests.is_dir():
        parser.error("Supply a built JAR and its matching four quest chapters")
    java_tools()
    base = folder(str(time.time_ns() // 1_000_000))
    classes, resources = prepare(base, args)
    if args.compile_only:
        print('NET_COMPILED', base.name, flush=True)
        return
    args.matrix, args.profile, args.separate, args.unbound_sync = 'pair', 'supperparty', False, 'off'
    party.setup(base, classes, resources, args)
    manifests = {}
    for name in SIDES:
        path = base / name / 'launch.args'
        run.write(path, '-Dstdout.encoding=UTF-8\n-Dstderr.encoding=UTF-8\n' + run.read(path))
        quests = base / name / 'config/ftbquests/quests'
        manifests[name] = {p.relative_to(quests).as_posix(): run.digest(p) for p in sorted(quests.rglob('*.snbt'))}
    run.write(base / 'quest-inputs.json', json.dumps(manifests, indent=2) + '\n')
    monitor(base, args.timeout)
    from supper_party_check import verify
    verify(base, archive=True)


if __name__ == '__main__':
    main()
