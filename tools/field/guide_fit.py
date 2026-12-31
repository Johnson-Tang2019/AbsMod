"""Measure actual book pages in two isolated 1.21.1 clients, or audit closed index sessions."""

import argparse
import json
from pathlib import Path
import re
from zipfile import ZipFile

import index
import run as field
from journey_layout import DUEL_IDS, GUARDIAN_PAGES, LAST_PAGE, guardian_pages, layout, viewport
from verify import check


LANGUAGES = ("zh_cn", "en_us")
BOOKS = {"handbook": LAST_PAGE, "landmarks": 15, "trips": 22, "guardians": GUARDIAN_PAGES}


def audit(log, locale, lang, last=LAST_PAGE, guardians=GUARDIAN_PAGES):
    """Read in-game Font results. Do not infer rendered widths from Python strings."""
    rows = [json.loads(line.removeprefix("INDEX_FIT ")) for line in log.splitlines()
            if line.startswith("INDEX_FIT ")]
    books = BOOKS | {"handbook": last, "guardians": guardians}
    expected = [(book, n) for book, count in books.items() for n in range(1, count + 1)]
    actual = [(row["book"], row["page"]) for row in rows]
    if actual != expected:
        offset = next((i for i, pair in enumerate(zip(actual, expected)) if pair[0] != pair[1]),
                      min(len(actual), len(expected)))
        check(False, f"{locale} missing, duplicate or reordered book page at {offset + 1}. "
                     f"Expected {expected[offset:offset+1]}, found {actual[offset:offset+1]}")
    # Pre-extract sessions only contain the book dimensions.
    if any("journalRows" in row for row in rows):
        measured = [(row["book"], row["page"]) for row in rows if "journalRows" in row]
        check(measured == [("handbook", page) for page in range(129, last + 1)],
              f"{locale} incomplete or unexpected journal extracts")
    errors = []
    for row in rows:
        book, page, value = row["book"], row["page"], row["text"]
        reason = []
        if row["errors"]:
            reason.append(row["errors"])
        if "journalRows" in row and not (book == "handbook" and page >= 129 and 1 <= row["journalRows"] <= 9):
            reason.append(f"journal rows={row['journalRows']}")
        if not 1 <= row["lines"] <= 14 or not 1 <= row["width"] <= 114:
            reason.append(f"lines={row['lines']} width={row['width']}")
        if not 1 <= row["indicator"] <= 112:
            reason.append(f"indicator={row['indicator']}")
        if book == "handbook" and lang.get(f"guide.absmod.page.{page}") != value:
            reason.append("page differs from the packaged translation")
        if book == "guardians" and 43 <= page <= 47:
            if page == 43:
                expected_title = lang["guide.absmod.duel.title"]
                expected_body = ["- " + lang["guide.absmod.duel.title." + name] for name in DUEL_IDS]
            else:
                name = DUEL_IDS[page - 44]
                expected_title = lang["guide.absmod.duel.title." + name]
                expected_body = [lang["guide.absmod.duel.tips." + name], lang["guide.absmod.duel.empty"]]
            if not value.startswith(expected_title + "\n") or any(part not in value for part in expected_body):
                reason.append("wrong or non-empty duel page in a fresh book")
        parts = re.split(r"[\r\n：:]|。|\. ", value, maxsplit=1)
        if len(parts) != 2 or not all(v.strip() for v in parts) or ".absmod." in value or "\ufffd" in value:
            reason.append("missing heading, body or translation")
        if reason:
            errors.append(f"{locale} {book}/{page} " + ", ".join(reason))
    check(not errors, "\n".join(errors))
    return {book: max(row["lines"] for row in rows if row["book"] == book) for book in books}


def verify(base, jar=None, *, compact=False, locale=None):
    package, = (base / "mods").glob("absmod-neoforge-*.jar")
    last, _ = layout(package, archived=True)
    if last < 152:
        # Legacy logs only measured selected pages. Preserve their old validation scope.
        index.verify(base, jar, archived=True)
        print("GUIDE_FIT_LEGACY", base.name, f"last={last} full_audit=unavailable", flush=True)
        return None
    log = field.read(base / "qa.log")
    actual = viewport(log, locale=locale, compact=compact)
    with ZipFile(package) as archive:
        lang = json.loads(archive.read(f"assets/absmod/lang/{actual}.json"))
    guardians = guardian_pages(package)
    maxima = audit(log, actual, lang, last, guardians)
    count = sum((BOOKS | {"handbook": last, "guardians": guardians}).values())
    index.verify(base, jar, archived=True, compact=compact)
    print("GUIDE_FIT_PASS", base.name, actual, f"pages={count}", "max_lines=" + str(maxima),
          "states=fresh", flush=True)
    return actual, field.digest(package), count


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, help="Packaged candidate, or expected JAR for an earlier run")
    parser.add_argument("--lang", choices=LANGUAGES, help="Only one language. Both run by default")
    parser.add_argument("--compact", action="store_true", help="Use and assert a 320 by 240 GUI viewport")
    parser.add_argument("--timeout", type=int, default=420, help="Maximum seconds per client")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--compile-only", action="store_true")
    mode.add_argument("--verify", nargs="+", metavar="INDEX_ID",
                      help="Review closed index runs without launching, one run or a bilingual pair")
    options = parser.parse_args()
    if options.compile_only:
        index.launch(options.jar, options.lang or LANGUAGES[0], options.compact, options.timeout, compile_only=True)
        return
    if options.verify:
        if len(options.verify) > (1 if options.lang else 2) or not all(
                re.fullmatch(r"[0-9]{13}", stamp) for stamp in options.verify):
            parser.error("Supply one index ID per language, or one ID for --lang")
        runs = [(field.ROOT / "build/season19/index" / stamp, options.lang) for stamp in options.verify]
    else:
        runs = [(None, locale) for locale in ((options.lang,) if options.lang else LANGUAGES)]
    results, errors = [], []
    for base, locale in runs:
        try:
            if base is None:
                base = index.launch(options.jar, locale, options.compact, options.timeout)
            results.append(verify(base, options.jar, compact=options.compact, locale=locale))
        except (AssertionError, OSError, SystemExit, ValueError, RuntimeError) as exc:
            errors.append(f"{base.name if base else locale} {exc}")
    if errors:
        raise SystemExit("\n".join(errors))
    if len(results) == 2:
        check(None not in results, "Cannot combine legacy sessions into a full bilingual audit")
        check({r[0] for r in results} == set(LANGUAGES) and len({r[1] for r in results}) == 1,
              "Expected both languages from the same packaged JAR")
        total = sum(count for _, _, count in results)
        print("GUIDE_FIT_BILINGUAL", results[0][1][:12], f"pages={total}", flush=True)


if __name__ == "__main__":
    main()
