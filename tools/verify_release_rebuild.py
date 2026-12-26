"""Compare a release JAR and its independent rebuild without extracting either.

Usage: python -B tools/verify_release_rebuild.py reference.jar rebuilt.jar [--all]
Exit 0 requires byte-identical archives. Exit 1 reports differences and exit 2
means an input could not be verified. CRLF detection is diagnostic only.
"""

import argparse
from collections import Counter
import hashlib
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile
from zlib import error as DeflateError


def compare_bytes(left, right):
    """Read both complete files even after the first mismatching block."""
    hashes = hashlib.sha256(), hashlib.sha256()
    identical = True
    while True:
        a, b = left.read(1 << 20), right.read(1 << 20)
        if not a and not b:
            break
        hashes[0].update(a)
        hashes[1].update(b)
        if a != b:
            identical = False
    return identical, hashes[0].hexdigest(), hashes[1].hexdigest()


def entries(archive):
    """Retain directory entries and every occurrence of repeated member names."""
    result = {}
    seen = Counter()
    for entry in archive.infolist():
        seen[entry.filename] += 1
        result[entry.filename, seen[entry.filename]] = entry
    return result


def crlf_only(a, b):
    if a.replace(b"\r\n", b"\n") != b.replace(b"\r\n", b"\n"):
        return False
    try:
        text = a.decode("utf-8")
    except UnicodeDecodeError:
        return False
    return all(ch >= " " or ch in "\t\r\n\f" for ch in text)


def metadata(entry):
    # Offsets, CRCs and lengths naturally change when earlier content changes.
    return (entry.date_time, entry.compress_type, entry.flag_bits, entry.comment,
            entry.extra, entry.create_system, entry.create_version, entry.extract_version,
            entry.internal_attr, entry.external_attr)


def compare_entries(left, right):
    a, b = entries(left), entries(right)
    crlf, other, packaging = [], [], []
    common = a.keys() & b.keys()
    if left.comment != right.comment:
        packaging.append("archive comment")
    if [key for key in a if key in common] != [key for key in b if key in common]:
        packaging.append("central directory order")
    if sorted(common, key=lambda k: a[k].header_offset) != sorted(common, key=lambda k: b[k].header_offset):
        packaging.append("local entry order")

    # Read by ZipInfo instead of name to validate each occurrence and its CRC.
    for key in sorted(a.keys() | b.keys()):
        name, occurrence = key
        if occurrence > 1:
            name += f" [occurrence {occurrence}]"
        x = left.read(a[key]) if key in a else None
        y = right.read(b[key]) if key in b else None
        if x is None:
            other.append(f"added {name}")
        elif y is None:
            other.append(f"missing {name}")
        else:
            if x != y:
                (crlf if crlf_only(x, y) else other).append(name)
            if metadata(a[key]) != metadata(b[key]) or (x == y and a[key].compress_size != b[key].compress_size):
                packaging.append(name)
    print(f"entries={len(a)}/{len(b)} names_and_order_equal={list(a) == list(b)}")
    return crlf, other, packaging


def verify(reference, rebuilt, show_all=False):
    with reference.open("rb") as left, rebuilt.open("rb") as right:
        identical, first, second = compare_bytes(left, right)
        print(f"reference sha256={first} {reference}")
        print(f"rebuilt   sha256={second} {rebuilt}")
        with ZipFile(left) as original, ZipFile(right) as candidate:
            crlf, other, packaging = compare_entries(original, candidate)
    if identical and first == second and not (crlf or other or packaging):
        print("PASS byte-identical JARs")
        return 0
    if not (crlf or other or packaging):
        packaging.append("ZIP encoding or compression differs despite identical entries")
    print(f"FAIL byte mismatch CRLF={len(crlf)} OTHER_CONTENT={len(other)} ZIP_METADATA={len(packaging)}")
    for category, details in (("CRLF", crlf), ("OTHER_CONTENT", other), ("ZIP_METADATA", packaging)):
        for detail in details if show_all else details[:8]:
            print(f"  {category} {detail}")
        if not show_all and len(details) > 8:
            print(f"  {len(details) - 8} more {category} differences (use --all)")
    return 1


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("reference", type=Path)
    parser.add_argument("rebuilt", type=Path)
    parser.add_argument("--all", action="store_true", help="List every difference in each category")
    args = parser.parse_args()
    try:
        return verify(args.reference, args.rebuilt, args.all)
    except (OSError, BadZipFile, DeflateError, RuntimeError, ValueError, EOFError) as exc:
        print(f"ERROR unable to verify JARs: {exc}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
