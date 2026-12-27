"""Exact handbook and personal stamp counts for current tests and archived evidence."""

import json
import re
from zipfile import ZipFile

from verify import check


def layout(jar, *, archived=False):
    # A new release cannot pass by silently omitting the last chapter.
    pages, tabs = 146, 7
    if archived and jar.name.startswith("absmod-neoforge-0.19."):
        pages, tabs = 128, 4
    elif archived and jar.name.startswith("absmod-neoforge-0.20."):
        pages, tabs = 140, 6
    with ZipFile(jar) as archive:
        for locale in ("zh_cn", "en_us"):
            text = json.loads(archive.read(f"assets/absmod/lang/{locale}.json"))
            for prefix, numbers in (("guide.absmod.page.", range(1, pages+1)),
                                    ("journey.absmod.chapter.", range(tabs))):
                actual = {k for k in text if re.fullmatch(re.escape(prefix) + "[0-9]+", k)}
                check(actual == {prefix + str(i) for i in numbers} and all(text[k].strip() for k in actual),
                      f"Wrong {locale} {prefix} entries in {jar.name}")
    return pages, tabs
