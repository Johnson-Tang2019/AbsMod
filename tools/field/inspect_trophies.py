"""只读检查单人世界备份的九守待发记录。Read the two solo copies. Never open a world in Minecraft."""

from argparse import ArgumentParser
from collections import Counter
from dataclasses import dataclass
from hashlib import sha256
from pathlib import Path
from uuid import UUID
from zlib import error as CompressionError

if __package__:
    from .field_nbt import TagArray, TagList, read_player
else:
    from field_nbt import TagArray, TagList, read_player


KEY = "absmod:pending_guardian_trophies"
INBOX = "absmod:guardian_inbox"
NAMES = {
    "bell_hare_crest": "铃芽兔徽", "dew_crane_crest": "露羽鹤徽", "spring_fox_crest": "琉泉狐徽",
    "moonveil_heart": "月绮之心", "cinder_lion_crest": "炽绡狮徽", "magma_scorpion_crest": "熔晶螯徽",
    "ember_phoenix_crest": "绯焰凰徽", "astral_ray_crest": "星轨鳐徽", "eclipse_drake_crest": "镜夜龙徽",
}


@dataclass(frozen=True)
class Inventory:
    queue: tuple
    inbox: tuple
    held: tuple
    free: int


def require(ok, zh, en):
    if not ok:
        raise ValueError(zh + " / " + en)


def owner(player):
    key = player.get("UUID")
    require(isinstance(key, TagArray) and key.kind == 11 and len(key) == 16,
            "玩家编号缺失或格式异常", "Missing or invalid owner ID")
    return UUID(bytes=key)


def pending(parent, key):
    queue = parent.get(key, TagList(0, ()))
    require(isinstance(queue, TagList) and queue.element_type in (0, 8),
            key + " 不是字符串列表", "Unexpected pending trophy type")
    require(all(token in NAMES for token in queue), "有无法识别的待发奖励", "Unknown trophy ID")
    return tuple(queue)


def inspect(player, *, inbox_only=False):
    data = player.get("NeoForgeData", {})
    require(isinstance(data, dict), "NeoForgeData 类型异常", "Invalid NeoForgeData")
    inbox = pending(data, INBOX)
    queue = ()
    if not inbox_only:
        saved = data.get("PlayerPersisted", {})
        require(isinstance(saved, dict), "PlayerPersisted 类型异常", "Invalid PlayerPersisted")
        queue = pending(saved, KEY)
    inventory = player.get("Inventory")
    require(isinstance(inventory, TagList) and inventory.element_type in (0, 10),
            "无法核对背包列表", "Invalid inventory list")
    slots, held = set(), []
    for stack in inventory:
        slot = stack.get("Slot")
        require(isinstance(slot, int) and slot not in slots, "背包格缺失或重复", "Bad slot index")
        slots.add(slot)
        item = stack.get("id")
        require(isinstance(item, str) and item, "缺少物品编号", "Missing item ID")
        if item.startswith("absmod:") and item[7:] in NAMES:
            require(stack.get("count", 1) == 1, "徽记堆叠数量异常", "Stacked trophy")
            held.append((slot, item[7:]))
    return Inventory(queue, inbox, tuple(sorted(held)), 36 - len(slots.intersection(range(36))))


def fingerprint(path):
    require(path.is_file() and not path.is_symlink(), "缺少原始数据文件", "Missing original data file")
    with path.open("rb") as stream:
        value = sha256()
        for chunk in iter(lambda: stream.read(65536), b""):
            value.update(chunk)
        return value.digest()


def check_backup(folder, *, inbox_only=False):
    level = folder / "level.dat"
    before_level = fingerprint(level)
    data = read_player(level, limit=64 << 20).get("Data")
    require(isinstance(data, dict) and isinstance(data.get("Player"), dict),
            "需要带房主记录的单人世界备份", "Missing solo host in level.dat")
    host = data["Player"]
    key = owner(host)
    path = folder / "playerdata" / (str(key) + ".dat")
    before_player = fingerprint(path)
    copy = read_player(path, limit=16 << 20)
    require(owner(copy) == key, "两份记录的房主不同", "Different player ID")
    result = inspect(host, inbox_only=inbox_only)
    require(result == inspect(copy, inbox_only=inbox_only), "待发顺序、徽记格或空位数不一致", "Pending or inventory records differ")
    require(before_level == fingerprint(level) and before_player == fingerprint(path),
            "检查期间文件有变化", "Input changed while reading")
    return result


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("backup", type=Path, help="已关闭的世界备份目录，包含 level.dat 和 playerdata")
    parser.add_argument("--lang", choices=("zh_cn", "en_us"), default="zh_cn")
    parser.add_argument("--inbox-only", action="store_true",
                        help="仅查看 0.44 另存记录，不判断旧待发字段是否正常")
    args = parser.parse_args()
    zh = args.lang == "zh_cn"
    try:
        result = check_backup(args.backup, inbox_only=args.inbox_only)
    except (OSError, CompressionError, EOFError, ValueError) as error:
        print("未通过。请保留备份，暂停满包挑战，不要手动补发。" if zh else
              "Not verified. Keep the backup. Avoid full-inventory fights and manual grants.")
        print(error if type(error) is ValueError else
              ("备份文件不完整或无法读取。" if zh else "Incomplete or unreadable backup."))
        return 1
    if args.inbox_only:
        print("仅核对另存记录及背包。原待发记录未检查，总数未知。" if zh else
              "Recovery inbox and inventory only. The original queue and total are unknown.")
    else:
        print("房主两份记录的待发队列、徽记格及空位数一致。" if zh else
              "Both solo host copies agree on pending trophies, held trophy slots and free slot count.")
    print(("主背包及快捷栏空位 " if zh else "Free main and hotbar slots ") + str(result.free))
    print(("已持有 " if zh else "Held ") + str(len(result.held)))
    if not args.inbox_only:
        print(("待领取总计 " if zh else "Total pending ") + str(len(result.queue) + len(result.inbox)))
    print(("其中另存 " if zh else "In recovery inbox ") + str(len(result.inbox)))
    for item, count in Counter(result.inbox + result.queue).items():
        print("  ", NAMES[item] if zh else item, "×", count)
    if result.inbox or result.queue:
        print("生存模式腾出背包位置，每秒最多补领一件。" if zh else
              "Free inventory slots in Survival. At most one delivery per second.")
    print("仅核对这两份记录，未修改存档。" if zh else "Only these records were checked. No save was changed.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
