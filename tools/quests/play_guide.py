"""Bundle the offline guide and a local tour of checked-in game captures."""

from argparse import ArgumentParser
from hashlib import sha256
from html.parser import HTMLParser
import json
from pathlib import Path
import re
import sys
from zipfile import ZIP_DEFLATED, ZIP_STORED, ZipFile, ZipInfo

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
from tools.quests.solo_guide import RELEASE, ROOT, check, collect, render_collected


ART = ROOT / "art/validation"
TEMPLATE = Path(__file__).with_suffix(".html")
HARVEST_TEMPLATE = TEMPLATE.with_name("harvest_guide.html")
BOND_TEMPLATE = TEMPLATE.with_name("bond_planner.html")
HOME = "Start-Here.html"
HARVEST = "Harvest.html"
BOND = "Bond.html"


class LocalLinks(HTMLParser):
    """Read actual navigation and media attributes, including single-quoted values."""

    def __init__(self):
        super().__init__()
        self.targets = []

    def handle_starttag(self, tag, attrs):
        for name, value in attrs:
            if name in ("href", "src", "poster"):
                check(value, f"Missing {name} on {tag}")
                self.targets.append((tag, name, value))
            check(name not in ("srcset", "action", "formaction"), f"Unsupported local asset list or form on {tag}")


def linked_page(page, data, guide, *companions):
    """Resolve local pages and check handbook destinations before reading any media."""
    version = data["version"].split("+")[0]
    page = page.replace("@@SOLO@@", guide).replace("@@VERSION@@", version)
    destinations = {row["id"] for row in data["pages"] + data["quests"]}
    files = set()
    parser = LocalLinks()
    parser.feed(page)
    parser.close()
    links = []
    for tag, field, link in parser.targets:
        links.append(link)
        if link in companions:
            check((tag, field) == ("a", "href"), "Expected a navigation link to " + link)
            continue
        document, _, anchor = link.partition("#")
        if document == guide:
            check((tag, field) == ("a", "href"), "Expected a handbook link to " + link)
            check(not anchor or anchor in destinations, "Missing guide entry " + link)
        else:
            check(re.fullmatch(r"media/[0-9]+\.[0-9]+/(?:[a-z][a-z0-9_-]*/)?[\w-][\w.-]*\.(?:png|mp4)", link), "Unexpected media " + link)
            files.add(link)
    check(len(links) >= 2 and "@@" not in page, "Incomplete tour")
    return page, sorted(files), links


def tour(page, data, guide):
    page, files, _ = linked_page(page, data, guide, HARVEST, BOND)
    sections = re.findall(r"<button[^>]*>([^<]+)</button>", page)
    categories = re.findall(r'<article data-tag="([^"]+)">', page)
    check(sections and set(sections[1:]) == set(categories) and categories, "Check the filter buttons")
    return page, files


def harvest(page, data, guide):
    page, files, links = linked_page(page, data, guide, HOME)
    check(HOME in links and guide + "#p233" in links, "Missing the tour or planting instructions")
    return page, files


def bond(page, data, guide):
    page, files, links = linked_page(page, data, guide, HOME)
    required = {HOME, guide + "#p11", guide + "#q6B3C47D1AA6174D9"}
    check(not files and required.issubset(links), "Missing the tour or blade affection entries")
    return page


def bundle(jar):
    data, emblem = collect(jar)
    guide = "AbsMod-" + data["version"].split("+")[0] + "-Solo.html"
    page, paths = tour(TEMPLATE.read_text(encoding="utf-8"), data, guide)
    for name in (HARVEST, BOND):
        check(f'href="{name}"' in page, "Missing planner " + name)
    planner, extra = harvest(HARVEST_TEMPLATE.read_text(encoding="utf-8"), data, guide)
    affection = bond(BOND_TEMPLATE.read_text(encoding="utf-8"), data, guide)
    entries = {HOME: page.encode("utf-8"), guide: render_collected(data, emblem),
               HARVEST: planner.encode("utf-8"), BOND: affection.encode("utf-8")}
    for name in sorted(set(paths).union(extra)):
        path = (ART / name.removeprefix("media/")).resolve()
        check(path.is_relative_to(ART.resolve()) and path.is_file(), "Missing local capture " + name)
        blob = path.read_bytes()
        if name.endswith(".png"):
            check(blob.startswith(b"\x89PNG\r\n\x1a\n"), "Invalid screenshot " + name)
        else:
            check(blob[4:8] == b"ftyp" and b"soun" not in blob, "Expected silent game capture " + name)
        entries[name] = blob
    sums = "".join(f"{sha256(blob).hexdigest()}  {name}\n" for name, blob in sorted(entries.items()))
    entries["SHA256SUMS.txt"] = sums.encode("utf-8")
    return entries


def package(path, entries, verify):
    if not verify:
        path.parent.mkdir(exist_ok=True, parents=True)
        with ZipFile(path, "x") as archive:
            for name, blob in entries.items():
                info = ZipInfo(name)
                info.compress_type = ZIP_STORED if name.startswith("media/") else ZIP_DEFLATED
                archive.writestr(info, blob)
    with ZipFile(path) as archive:
        check(sorted(archive.namelist()) == sorted(entries), "Unexpected archive contents")
        for name, blob in entries.items():
            check(archive.read(name) == blob, "Outdated file " + name)


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--output", type=Path)
    parser.add_argument("--verify", action="store_true", help="Verify the existing bundle without modifying it")
    args = parser.parse_args()
    release = json.loads(RELEASE.read_bytes())
    jar = args.jar or ROOT / "1.21.1NeoForge/build/libs" / release["file"]
    version = release["version"].split("+")[0]
    path = args.output or ROOT / "build" / f"AbsMod-{version}-Play-Guide.zip"
    entries = bundle(jar)
    package(path, entries, args.verify)
    print("PLAY_GUIDE_OK", path, len(entries), sha256(path.read_bytes()).hexdigest())


if __name__ == "__main__":
    main()
