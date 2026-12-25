"""Repack the original 0.15 artwork and TaCZ data in isolation and compare all outputs."""
from hashlib import sha256
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
from tempfile import TemporaryDirectory

ROOT = Path(__file__).resolve().parents[2]
PACKERS = ['PackPetalSprites.java', 'PackGuardianCrests.java', 'PackLandmarkKeepsakes.java']
FOLDERS = ['moonveil_hart', 'petalweaver', 'guardians', 'wild_guardians', 'astral_guardians', 'landmarks']


def main():
    java_home = os.environ.get("JAVA_HOME")
    java = str(Path(java_home) / 'bin/java') if java_home else 'java'
    count = 0
    with TemporaryDirectory(prefix="absmod-verify-") as folder:
        out = Path(folder)
        for group in FOLDERS:
            for manifest in (ROOT / 'art' / group).glob('*sources.json'):
                data = json.loads(manifest.read_text('utf-8-sig'))
                for art in data.get('atlases', data.get('images', [data])):
                    path = Path(art['file'])
                    if len(path.parts) == 1:
                        path = manifest.parent.relative_to(ROOT) / path
                    if sha256((ROOT / path).read_bytes()).hexdigest() != art['sha256']:
                        raise ValueError(f'Artwork changed: {path}')
                    if path.parts[0] == 'art':
                        (out / path).parent.mkdir(parents=True, exist_ok=True)
                        shutil.copyfile(ROOT / path, out / path)
                    count += 1
        tools = out / 'tools/art'
        tools.mkdir(parents=True)
        for name in [*PACKERS, 'blossom_arsenal.py']:
            shutil.copyfile(ROOT / 'tools/art' / name, tools / name)
        for name in PACKERS:
            subprocess.run([java, str(tools / name)], cwd=out, check=True)
        subprocess.run([sys.executable, '-B', str(tools / 'blossom_arsenal.py')], cwd=out, check=True)
        files = [p.relative_to(out) for p in (out / '1.21.1NeoForge').rglob('*') if p.is_file()]
        mismatches = [str(p) for p in files if not (ROOT / p).is_file()
                      or (out / p).read_bytes() != (ROOT / p).read_bytes()]
        if not files or mismatches:
            raise ValueError(f'Unexpected outputs: {mismatches}')
        print(f'Artwork sources checked: {count}. Reproducible files: {len(files)} '
              f'including {sum(p.suffix == ".png" for p in files)} PNGs.')


if __name__ == '__main__':
    main()
