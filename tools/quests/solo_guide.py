"""Export one offline, bilingual solo guide from the release JAR and the matching FTB pack."""

from argparse import ArgumentParser
from base64 import b64encode
from graphlib import TopologicalSorter
from hashlib import sha256
import json
from pathlib import Path
import sys
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools"))
from field.guide_links import expected_entries
from quests.prepare_update import MAIN, QUESTS, check, read_table


LANGS = ("zh_cn", "en_us")
STOPS = (1, 2, 63, 64, 89, 10, 107, 129, 167, 173, 179, 197, 203, 185, 191, 209, 215, 221, 147, 148)
RELEASE = ROOT / "docs" / "RELEASE_1211.json"


def collect(jar):
    release = json.loads(RELEASE.read_bytes())
    check(sha256(jar.read_bytes()).hexdigest() == release["sha256"], "The selected JAR differs from RELEASE_1211")
    with ZipFile(jar) as archive:
        languages = [json.loads(archive.read(f"assets/absmod/lang/{locale}.json")) for locale in LANGS]
        emblem = b64encode(archive.read("assets/absmod/textures/item/dawn_opal.png")).decode("ascii")
    pages = []
    for page in range(1, 227):
        titles, paragraphs = [], []
        for lang in languages:
            title, *body = lang[f"guide.absmod.page.{page}"].splitlines()
            if not body:
                # Eighteen original pages are a single paragraph with no separate title.
                body = [title]
                title = ("手册第 " + str(page) + " 页" if not titles else "Guide page " + str(page))
            check(title and any(body), f"Incomplete page {page}")
            titles.append(title)
            paragraphs.append(body)
        pages.append(dict(id=f"p{page}", page=page, title=titles, body=paragraphs, links=[]))
    tables = [read_table(QUESTS / "lang" / f"{locale}.snbt") for locale in LANGS]
    assignments = {"56D0715C110000" + suffix: (page, "absmod:progression/" + name)
                   for name, page, suffix in expected_entries()}
    chapters = []
    records = {}
    for path in sorted((QUESTS / "chapters").glob("*.snbt"), key=lambda p: (p.name != MAIN, p.name)):
        chapter = read_table(path)
        number = len(chapters)
        chapters.append([t["chapter." + chapter["id"] + ".title"] for t in tables])
        for quest in chapter["quests"]:
            key = quest["id"]
            uid = "q" + key
            check(uid not in records, "Duplicate quest " + key)
            title = [t[f"quest.{key}.title"] for t in tables]
            body = [t[f"quest.{key}.quest_desc"] for t in tables]
            check(all(title) and all(isinstance(lines, list) and any(lines) for lines in body), "Empty text " + key)
            links = ["q" + ref for ref in quest.get("dependencies", [])]
            record = dict(id=uid, title=title, body=body, chapter=number, deps=links, following=[])
            if key in assignments:
                page, advancement = assignments[key]
                check(quest["tasks"][0].get("advancement") == advancement, "Wrong destination " + key)
                record["guide"] = "p" + str(page)
                pages[page - 1]["links"].append(uid)
            records[uid] = record
    for record in records.values():
        for dep in record["deps"]:
            records[dep]["following"].append(record["id"])
    graph = {uid: row["deps"] for uid, row in records.items()}
    check(len(list(TopologicalSorter(graph).static_order())) == len(records) == 350, "Unexpected quest count")
    check(sum(len(links) for links in graph.values()) == 219, "Unexpected dependency count")
    check(sum(len(page["links"]) for page in pages) == len(assignments) == 120, "Missing personal stamp")
    check(sum(row["chapter"] == 0 for row in records.values()) == release["main_quests"], "Wrong main chapter")
    return dict(version=release["version"], hash=release["sha256"], chapters=chapters, pages=pages,
                stops=["p" + str(n) for n in STOPS], quests=list(records.values())), emblem


def render(jar):
    data, emblem = collect(jar)
    template = Path(__file__).with_suffix(".html").read_text(encoding="utf-8")
    text = json.dumps(data, ensure_ascii=False, separators=(",", ":")).replace("<", "\\u003c")
    check(template.count("@@DATA@@") == template.count("@@EMBLEM@@") == 1, "Unexpected template")
    return template.replace("@@EMBLEM@@", emblem).replace("@@DATA@@", text).encode("utf-8")


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--output", type=Path)
    parser.add_argument("--verify", action="store_true", help="Compare to the existing file without updating it")
    args = parser.parse_args()
    release = json.loads(RELEASE.read_bytes())
    jar = args.jar or ROOT / "1.21.1NeoForge/build/libs" / release["file"]
    target = args.output or ROOT / "build" / f"solo-guide-{release['version']}.html"
    expected = render(jar)
    if not args.verify:
        target.parent.mkdir(exist_ok=True, parents=True)
        with target.open("xb") as stream:
            stream.write(expected)
    check(expected == target.read_bytes(), "Offline guide is out of date")
    print("SOLO_GUIDE_OK", target, "languages=2 pages=226 quests=350 edges=219 links=120",
          sha256(expected).hexdigest())


if __name__ == "__main__":
    main()
