"""Verify upgrade archives against the sealed original and optionally restore into a new test directory."""
import hashlib
import re
import shutil
from zipfile import ZipFile

from echo_journal_save import folder
from reopen import snapshot
from verify import check, read_table
import run


def version(home, info):
    name, = [k for k in read_table(home / "profile.json") if k.startswith("absmod-neoforge-")]
    marker = home / "saves" / info["world"] / "data" / "absmod_save_version.txt"
    text = run.read(marker).splitlines()
    check(text == ["1", name.removeprefix("absmod-neoforge-").removesuffix(".jar")],
          "World marker does not match its runtime")
    return text[-1]


def extract_checked(archive, original, expected, destination=None):
    """Write only sealed paths from known local test files, never paths provided by the ZIP."""
    key = original.name + "/"
    expected_names = {key + n: n for n in expected}
    check(original.resolve() == original and snapshot(original) == expected and expected, "Source mismatch")
    with ZipFile(archive) as z:
        members = [p for p in z.infolist() if not p.is_dir()]
        check(len(members) == len(expected) and {p.filename for p in members} == expected_names.keys(),
              "Missing, duplicate or unexpected member")
        for member in members:
            name = expected_names[member.filename]
            source = original / name
            check(source.resolve() == source and source.is_relative_to(original)
                  and member.file_size == source.stat().st_size, "Not the original record")
            with z.open(member) as stream:
                check(hashlib.file_digest(stream, "sha256").hexdigest() == expected[name],
                      "Upgrade archive differs from original " + name)
        if destination is not None:
            check(destination.resolve() == destination and not destination.exists() and destination.name == original.name,
                  "Use an unused isolated world folder")
            destination.mkdir(parents=True, exist_ok=False)
            for name, relative in expected_names.items():
                path = destination / relative
                path.parent.mkdir(exist_ok=True, parents=True)
                check(path == path.resolve() and path.is_relative_to(destination), "Unexpected link")
                with z.open(name) as src, path.open("xb") as out:
                    shutil.copyfileobj(src, out)
            check(snapshot(destination) == expected, "Incomplete restored copy")
    check(snapshot(original) == expected, "Original changed during restore")


def upgrade(home, parent, previous, *, destination=None):
    """Check the copy opened with the newer game, leaving its original and backup untouched."""
    info = read_table(home / "seal.json")
    original = previous["world"]
    check(info["part"] in ("migrate", "migrate53") and info["world"] == original and info["source"] == parent.name
          and info.get("archive51", False) == (parent.parent.name == "sessions")
          and version(home, info) != version(parent, previous), "Not an upgrade of this source")
    check(snapshot(home / "saves" / original) == info["world_files"], "Migrated world changed")
    directory = home / "saves" / "absmod-upgrade-backups"
    archives = sorted(directory.glob("*.zip"))
    check(len(archives) == 1 and archives[0].resolve() == archives[0]
          and re.fullmatch(re.escape(original) + r"-[0-9a-f-]{36}\.zip", archives[0].name), "Unexpected backup set")
    archive, = archives
    receipt = run.digest(archive)
    source = parent / "saves" / original
    extract_checked(archive, source, previous["world_files"], destination)
    check(run.digest(archive) == receipt, "Backup changed")
    print("EMPTY_BACKUP", home.name, "files", len(previous["world_files"]), "sha256", receipt)
    return {"session": home.name, "sha256": receipt}


def verify_transition(current, info, parent, previous, root):
    part = info["part"]
    if part in ("migrate", "migrate53"):
        upgrade(current, parent, previous)
    elif part in ("restore", "recheck", "recheck53"):
        check(version(current, info) == version(parent, previous), "Expected a same-version reopen")
        verify_empty(current)
        if part == "restore":
            receipt = read_table(current / "origin.json")["restored"]
            migrated = folder(root, receipt["session"])
            check(receipt == upgrade(migrated, parent, previous), "Restored from a different archive")


def verify_empty(home):
    directory = home / "saves" / "absmod-upgrade-backups"
    check(not list(directory.glob("*.zip")), "Unexpected backup on the same release")
