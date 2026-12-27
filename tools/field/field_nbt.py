"""Bounded reader for Java Edition compressed NBT. Preserve list and array types, including empty lists."""

import gzip
import io


class TagList(list):
    def __init__(self, element_type, elements):
        self.element_type = element_type
        super().__init__(elements)


class TagArray(bytes):
    def __new__(cls, kind, contents):
        result = super().__new__(cls, contents)
        result.kind = kind
        return result


def check(condition, description):
    if not condition:
        raise ValueError(description)


def read_player(path, limit=4 << 20):
    """Read one complete NBT file. No tag is written, repaired or converted in place."""
    with gzip.open(path, "rb") as stream:
        raw = stream.read(limit + 1)
    check(len(raw) <= limit, "File exceeds the uncompressed read limit")
    source = io.BytesIO(raw)
    remaining = 1_000_000

    def take(count):
        check(0 <= count <= len(raw), "Bad data length")
        data = source.read(count)
        check(len(data) == count, "Truncated data")
        return data

    def number(size):
        return int.from_bytes(take(size), "big", signed=True)

    def text():
        # Java's modified UTF-8 encodes NUL as two bytes and permits surrogate code units.
        contents = take(int.from_bytes(take(2), "big"))
        return contents.replace(b"\xc0\x80", b"\0").decode("utf-8", "surrogatepass")

    def tag(kind, depth):
        nonlocal remaining
        remaining -= 1
        check(depth < 64 and remaining >= 0, "Unexpected NBT depth or item count")
        if 1 <= kind <= 4:
            return number(1 << (kind - 1))
        if kind in (5, 6):
            return take(4 << (kind - 5))
        if kind in (7, 11, 12):
            return TagArray(kind, take(number(4) * {7: 1, 11: 4, 12: 8}[kind]))
        if kind == 8:
            return text()
        if kind == 9:
            subtype, size = number(1), number(4)
            check(0 <= size <= min(remaining, len(raw)), "Bad list length")
            check(1 <= subtype <= 12 or (subtype == 0 and size == 0), "Bad list type")
            return TagList(subtype, (tag(subtype, depth + 1) for _ in range(size)))
        check(kind == 10, "Unknown NBT kind")
        value = {}
        while subtype := number(1):
            name = text()
            check(name not in value, "Duplicate NBT key")
            value[name] = tag(subtype, depth + 1)
        return value

    check(number(1) == 10 and text() == "", "Bad NBT header")
    result = tag(10, 0)
    check(source.tell() == len(raw), "Trailing data")
    return result
