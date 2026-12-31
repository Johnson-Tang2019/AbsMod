"""Prepare or recheck a three-way 1.21.1 FTB upgrade without writing to an instance or a world."""

from argparse import ArgumentParser
from collections import Counter
from hashlib import sha256
from itertools import chain
import json
from pathlib import Path
import re
import stat

if __package__:
    from .prepare_update import ALIASES, MAIN, QUESTS, check, comparable, localized, plan, read_table, remap, retire_alloy_gate
else:
    from prepare_update import ALIASES, MAIN, QUESTS, check, comparable, localized, plan, read_table, remap, retire_alloy_gate


LOCALES = ("zh_cn", "en_us")
DAO_CHAPTERS = ("cultivation_basics.snbt", "realms.snbt", "sects.snbt")
MISSING = object()


def checked_ids(keys, source):
    """Match the 16-digit object codes written by FTB, regardless of hex case."""
    result = []
    for key in keys:
        check(isinstance(key, str) and re.fullmatch(r"[0-7][0-9a-fA-F]{15}", key) and int(key, 16) > 1,
              f"Missing or unsupported FTB object ID in {source}")
        result.append(key.upper())
    return result


def objects(chapter):
    """Return owned IDs, never item IDs, labels, or dependency references."""
    result = [chapter["id"]]
    for quest in chapter["quests"]:
        result.append(quest["id"])
        for section in ("tasks", "rewards"):
            result.extend(obj["id"] for obj in quest.get(section, []))
    result.extend(link["id"] for link in chapter.get("quest_links", []))
    return checked_ids(result, chapter.get("filename", "chapter"))


def definitions(folder):
    """Enumerate the same top-level SNBT definitions for collision checks and review hashes."""
    groups = folder / "chapter_groups.snbt"
    if groups.exists():
        yield groups, "chapter_groups"
    for name, field in (("chapters", "quests"), ("reward_tables", "rewards")):
        directory = folder / name
        if directory.exists():
            check(directory.is_dir(), f"Expected an FTB directory at {directory}")
            for path in sorted(directory.iterdir()):
                if path.name.endswith(".snbt"):
                    yield path, field


def external_objects(installed):
    """Read chapter groups, reward tables and their weighted rewards from FTB Quests 2101.1.37."""
    def entries(path, field):
        check(path.is_file(), f"Expected an FTB file at {path}")
        data = read_table(path)
        rows = data.get(field) if isinstance(data, dict) else None
        check(isinstance(rows, list) and all(isinstance(row, dict) for row in rows),
              f"Expected a list of {field} in {path}. Review manually")
        # Only a table owns a top-level ID. Item IDs and group/table references are not definitions.
        keys = [data.get("id")] if field == "rewards" else []
        keys.extend(row.get("id") for row in rows)
        return checked_ids(keys, path)

    for path, field in definitions(installed):
        if field == "quests":
            if path.name != MAIN:
                yield from objects(read_table(path))
        else:
            yield from entries(path, field)


def dao_descriptions(installed, baseline):
    """Opt in only when the same three unmodified Dao chapters are present on all sides."""
    keys = set()
    for name in DAO_CHAPTERS:
        relative = Path("chapters") / name
        chapter = read_table(QUESTS / relative)
        expected = comparable(chapter)
        for folder in (installed, baseline):
            path = folder / relative
            check(path.is_file(), f"Missing Dao chapter {path}")
            check(comparable(read_table(path)) == expected,
                  f"Dao chapter differs from the export. Review {path} manually")
        keys.update(f"quest.{row['id']}.quest_desc" for row in chapter["quests"])
    check(len(keys) == 31, "Expected exactly 31 Dao descriptions. Review the export manually")
    return keys


def owned(table, chapter, descriptions=()):
    """Main chapter titles and descriptions, plus explicitly selected Dao descriptions only."""
    required = {f"chapter.{chapter['id']}.title", *descriptions}
    for quest in chapter["quests"]:
        required.update(f"quest.{quest['id']}.{suffix}" for suffix in ("title", "quest_desc"))
    check(required <= table.keys(), f"Missing reference keys {sorted(required - table.keys())[:3]}")
    for key in descriptions:
        value = table[key]
        check(isinstance(value, list) and any(isinstance(line, str) and line.strip() for line in value),
              f"Empty or incompatible Dao description {key}")
    return {key: table[key] for key in table if key in required}


def merge_table(original, local, update):
    """Never undo local edits, create missing old fields, or overwrite an unrelated chapter."""
    for table in (original, local, update):
        check(isinstance(table, dict), "Expected a language table")
    check(original.keys() <= update.keys(), "Retired keys require manual review")
    for val in chain(original.values(), local.values(), update.values()):
        check(isinstance(val, str) or isinstance(val, list) and all(isinstance(line, str) for line in val),
              "Unsupported language value. Review the original file manually")
    merged = dict(local)
    counts = Counter()
    conflicts = []
    for key, incoming in update.items():
        old, existing = original.get(key, MISSING), local.get(key, MISSING)
        if existing == incoming:
            counts["current"] += 1
        elif existing == old:
            merged[key] = incoming
            counts["added" if old is MISSING else "updated"] += 1
        elif incoming == old and existing is not MISSING:
            counts["custom"] += 1
        else:
            conflicts.append(key)
    counts["unmanaged"] = len(local.keys() - update.keys())
    return merged, dict(counts), conflicts


def _paths(installed, baseline, output):
    installed, baseline, output = (Path(p).resolve() for p in (installed, baseline, output))
    check(installed != baseline, "A separate untouched baseline is required")
    for folder in (installed, baseline, QUESTS.resolve()):
        check(folder != output and folder not in output.parents, "Choose an output outside all inputs")
    return installed, baseline, output


def _inventory(folder):
    files = [path for path, _ in definitions(folder)]
    files.extend(folder / "lang" / (locale + ".snbt") for locale in LOCALES)
    hashes = {}
    for path in files:
        check(path.is_file(), f"Expected an FTB file at {path}")
        hashes[path.relative_to(folder).as_posix()] = sha256(path.read_bytes()).hexdigest()
    return hashes


def _sources(installed, baseline):
    return {"installed": _inventory(installed), "baseline": _inventory(baseline), "export": _inventory(QUESTS)}


def _check_sources(installed, baseline, report):
    current = _sources(installed, baseline)
    check(all(report["sha256"][name] == hashes for name, hashes in current.items()),
          "FTB inputs changed during review. Start again.")


def _encode(data):
    return (json.dumps(data, indent=2, ensure_ascii=False, allow_nan=False) + "\n").encode("utf-8")


def _review(installed, baseline, include_dao):
    """Compute the four expected files from trusted inputs only, without writing anything."""
    sources = _sources(installed, baseline)
    current = read_table(installed / "chapters" / MAIN)
    original = read_table(baseline / "chapters" / MAIN)
    chapter, retained = plan(current)
    expected = remap(remap(original, ALIASES), retained)
    check(comparable(expected) == comparable(remap(current, ALIASES)),
          "Local chapter differs from the reference. Review quest IDs, rewards and dependencies manually")
    prefix = {**chapter, "quests": chapter["quests"][:len(expected["quests"])]}
    check(comparable(retire_alloy_gate(expected)) == comparable(prefix), "The baseline is not an unchanged chapter prefix")
    ids = objects(chapter)
    ids.extend(external_objects(installed))
    duplicates = [key for key, amount in Counter(ids).items() if amount > 1]
    check(not duplicates, "FTB object ID collision " + ", ".join(duplicates[:5]))
    canonical = read_table(QUESTS / "chapters" / MAIN)
    descriptions = dao_descriptions(installed, baseline) if include_dao else ()
    tables = {}
    report = {"before": len(current["quests"]), "after": len(chapter["quests"]),
              "local_ids": retained, "languages": {}}
    if include_dao:
        report["dao_descriptions"] = len(descriptions)
    conflicts = []
    for locale in LOCALES:
        relative = Path("lang") / (locale + ".snbt")
        previous = owned(read_table(baseline / relative), original, descriptions)
        reference = localized(localized(previous, ALIASES), retained)
        additions = localized(owned(read_table(QUESTS / relative), canonical, descriptions), retained)
        live = read_table(installed / relative)
        # Noncanonical, unloaded exports can still have old translation IDs.
        # Never leave an alias behind, shadow a translation, or reassign someone else's key.
        fields = owned(live, current, descriptions)
        check(fields.keys() == reference.keys(),
              f"{locale} contains legacy translations. Resolve the alias keys manually")
        for key, value in fields.items():
            valid = (isinstance(value, str) and value.strip() if key.endswith(".title") else
                     isinstance(value, list) and any(isinstance(line, str) and line.strip() for line in value))
            check(valid, f"Empty or incompatible {locale} translation {key}")
        tables[locale], counts, keys = merge_table(reference, live, additions)
        report["languages"][locale] = counts
        conflicts.extend(locale + " " + key for key in keys)
    check(not conflicts, "Conflicting translations, no files written\n" + "\n".join(conflicts))

    payloads = {Path("chapters") / MAIN: chapter}
    payloads.update({Path("lang") / (locale + ".snbt"): table for locale, table in tables.items()})
    report["sha256"] = {**sources, "output": {
        path.as_posix(): sha256(_encode(data)).hexdigest() for path, data in payloads.items()}}
    payloads[Path("review.json")] = report
    return report, payloads


def prepare(installed, baseline, output, *, include_dao=False):
    installed, baseline, output = _paths(installed, baseline, output)
    check(not output.exists(), "Output must be new")
    report, payloads = _review(installed, baseline, include_dao)
    _check_sources(installed, baseline, report)
    # Write the report last, after all three review files have passed read-back.
    output.mkdir(parents=True, exist_ok=False)
    for relative, data in payloads.items():
        file = output / relative
        file.parent.mkdir(parents=True, exist_ok=True)
        content = _encode(data)
        with file.open("xb") as stream:
            stream.write(content)
        check(file.read_bytes() == content and read_table(file) == data, "Failed read-back " + str(relative))
    return report


def _review_path(path, *, directory):
    try:
        state = path.lstat()
    except FileNotFoundError as error:
        raise ValueError(f"Missing review path: {path}. Prepare a fresh review.") from error
    mode_ok = stat.S_ISDIR(state.st_mode) if directory else stat.S_ISREG(state.st_mode) and state.st_nlink == 1
    reparse = getattr(state, "st_file_attributes", 0) & getattr(stat, "FILE_ATTRIBUTE_REPARSE_POINT", 0)
    check(mode_ok and not reparse, f"Unexpected review path or link: {path}")
    return state


def recheck(installed, baseline, output, *, include_dao=False):
    """Replay the original merge in memory. Never interpret paths from a supplied review."""
    _review_path(Path(output), directory=True)
    installed, baseline, output = _paths(installed, baseline, output)
    report, payloads = _review(installed, baseline, include_dao)
    for relative, data in payloads.items():
        file = output / relative
        _review_path(file.parent, directory=True)
        state = _review_path(file, directory=False)
        expected = _encode(data)
        check(state.st_size == len(expected) and file.read_bytes() == expected,
              f"Review mismatch: {relative}. Prepare a fresh review with the same options.")
    _check_sources(installed, baseline, report)
    return report


if __name__ == "__main__":
    cli = ArgumentParser(description=__doc__)
    cli.add_argument("installed", type=Path, help="Existing config/ftbquests/quests directory")
    cli.add_argument("baseline", type=Path, help="Untouched matching old export, including chapters/ and lang/")
    cli.add_argument("output", type=Path, help="Review directory outside all inputs")
    cli.add_argument("--recheck", action="store_true",
                     help="Verify the four existing review files against the same inputs and options without writing")
    cli.add_argument("--include-dao", action="store_true",
                     help="Also merge the 31 quest descriptions for unchanged Dao chapters")
    args = cli.parse_args()
    try:
        action = recheck if args.recheck else prepare
        report = action(args.installed, args.baseline, args.output, include_dao=args.include_dao)
    except (OSError, KeyError, TypeError, ValueError, AttributeError) as error:
        cli.error(str(error))
    print(json.dumps(report, indent=2))
    print("Review SHA-256", sha256(_encode(report)).hexdigest())
    if args.recheck:
        print("Review verified against current inputs. No files written.")
    else:
        print("Prepared a review copy only. No installation or saved progress was changed.")
