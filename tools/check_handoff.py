"""Read-only comparison of the recorded Ab's Mod release, PCL instance, quests and Git."""
import argparse
from hashlib import sha256
import json
from pathlib import Path
import subprocess
import sys
from zipfile import ZipFile

if __package__:
    from .quests.prepare_update import comparable, localized, plan, read_table
else:
    from quests.prepare_update import comparable, localized, plan, read_table

ROOT = Path(__file__).resolve().parents[1]
PORT = ROOT / "1.21.1NeoForge"
RELEASE = ROOT / "docs/RELEASE_1211.json"
QUESTS = Path("config/ftbquests/quests")
EXPORT = ROOT / "quest-packs/ftb-1.21.1" / QUESTS


def check(ok, message):
    if not ok:
        raise ValueError(message)


def digest(path):
    with path.open("rb") as stream:
        value = sha256()
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            value.update(block)
        return value.hexdigest()


def git(*args):
    return subprocess.check_output(["git", *args], cwd=ROOT, timeout=45).decode().strip()


def verify_quests(folder, expected):
    chapter = "absmod_progression.snbt"
    local = {}
    for source in sorted((EXPORT / "chapters").glob("*.snbt")):
        target = folder / "chapters" / source.name
        actual = read_table(target)
        if source.name == chapter:
            exported, local = plan(actual)
            check(len(exported["quests"]) == expected, "Unexpected quest count in export")
        else:
            exported = read_table(source)
        check(comparable(actual) == comparable(exported), f"Chapter differs: {target}")
    for locale in ["en_us", "zh_cn"]:
        name = Path("lang") / (locale + ".snbt")
        installed = read_table(folder / name)
        for key, value in localized(read_table(EXPORT / name), local).items():
            check(installed.get(key) == value, f"Quest text differs: {locale} {key}")
    print(f"FTB chapters and both translation tables match. Preserved local IDs: {len(local)}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--instance", type=Path, help="Check an installed instance instead of the build directory")
    parser.add_argument("--remote", action="store_true", help="Also compare HEAD with origin/main")
    args = parser.parse_args()
    recorded = json.loads(RELEASE.read_bytes())
    folder = args.instance / "mods" if args.instance else PORT / "build/libs"
    path = folder / recorded["file"]
    check(digest(path) == recorded["sha256"], f"Recorded JAR digest differs: {path}")
    with ZipFile(path) as archive:
        names = archive.namelist()
        check(len(names) == len(set(names)), "Duplicate archive entries")
        check(not any(n.startswith("test/local/absfield/") or "Verification" in n or "TrailChecks" in n
                      or "LandmarkClient.class" in n for n in names), "Test classes in release")
        check(sum(n.endswith(".png") for n in names) == recorded["png_count"], "Unexpected PNG count")
        check(sum(n.startswith("data/absmod/structure/landmarks/") and n.endswith(".nbt")
                  for n in names) == recorded["landmarks"], "Unexpected structure count")
    print("Release matches:", path.name, recorded["sha256"])
    if args.instance:
        check(list(folder.glob("absmod-neoforge-*.jar")) == [path], "Duplicate mod JAR")
        for dependency in json.loads((PORT / "runtime-mods.json").read_bytes()) + recorded["local_dependencies"]:
            check(digest(folder / dependency["file"]) == dependency["sha256"],
                  "Changed dependency: " + dependency["file"])
        print("Installed integration dependencies match the recorded profile.")
        verify_quests(args.instance / QUESTS, recorded["main_quests"])
    if args.remote:
        local = git("rev-parse", "HEAD")
        remote = git("ls-remote", "--exit-code", "origin", "refs/heads/main").split()[0]
        check(local == remote, f"HEAD {local} differs from origin/main {remote}")
        print("origin/main matches:", local)
    status = git("status", "--short", "--untracked-files=normal")
    print("Worktree entries (preserve local changes):", len(status.splitlines()))
    if status:
        print(status[:900])
    print("HANDOFF_CHECK_PASS")


if __name__ == "__main__":
    try:
        main()
    except (OSError, KeyError, ValueError, TypeError, subprocess.SubprocessError) as error:
        print(f"Check failed: {error}", file=sys.stderr)
        sys.exit(1)
