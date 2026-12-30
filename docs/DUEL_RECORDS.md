# 四项独战技巧的个人记录

Minecraft 1.21.1 NeoForge · 0.47 · **PROPOSED**。本文记录个人数据格式、旧档升级和离线测试。实际招式由本场守卫的观察器判定，个人成绩仍需[独战资格](SOLO_REVIEW.md)。组队任务的勾选、旧战报和过去的击破次数都不会补填成绩。

## 计时与读取

| 键 | 守卫 | 职业 |
| --- | --- | --- |
| `hart_return` | 月绮灵鹿 | 喵刀 |
| `fox_reload` | 琉泉狐 | 织霞铳 |
| `hare_draw` | 铃芽灵兔 | 樱花弓 |
| `wing_cast` | 露羽鹤 | 樱花权杖 |

在服务端线程调用 `DuelRecords.readable(player, technique)`。若返回 `false`，显示「记录暂不可读」并保留原数据。若可读，调用 `DuelRecords.snapshot(player, technique)` 查看该玩家的不可变 `Summary(wins, best, last)`。仅当 `wins > 0` 时显示用时。第一次与最快时间可以同时为 **0 刻**。没有记录和不可读时的快照都为 `(0, 0, 0)`，不要只看时间判断是否达成。

- 胜场累计。达到 `2147483647` 后不再增加，最近和最佳用时继续更新。
- 时间按游戏刻保存。正常速度下 20 刻约一秒。存档允许从 0 至整场上限 6000 刻，含两个端点。每项技巧的具体时间窗由当场逻辑检查，日后调整窗口不会自行抹掉旧成绩。
- 每场符合条件的独胜只由结算方调用一次包内 `DuelRecords.record(player, technique, ticks)`，成功返回更新后的结果，失败返回 `null`。存储层无物品、进度、消息或任务操作。结算方须校验本人、在场、资格和去重。读取不修改玩家记录，不依赖 TaCZ。

## 存档保护

个人路径为 `NeoForgeData → PlayerPersisted → absmod:duel_techniques`。此表的 `schema` 必须是值为 1 的 NBT 整数，四个技巧子表按需创建。下例为首次同刻完成的弓手记录。

```snbt
{
  schema: 1,
  hare_draw: { wins: 1, best: 0, last: 0 }
}
```

- 旧档没有整张表时可直接读取。没有个人记录的旧玩家在首次有效独胜时开始记，打开手册不会建立该表。NeoForge 的 `getPersistentData()` 可按需分配空容器，存储层读取不会写入 `PlayerPersisted` 或任何技巧字段。
- `PlayerPersisted`、整表或目标行类型错误时拒绝写入。已有整表缺版本、版本不是整数 1、空白或未来版本均保留原样。合法表内的未知字段、未知技巧、旧独战记录和额外资料均保留。损坏的一行不阻止其余健康行使用。
- 已有行必须有三个确切的 NBT 整数。要求 `wins ≥ 1` 且 `0 ≤ best ≤ last ≤ 6000`。只有一胜时两项时间必须相同。不将其他数字类型、文本或缺失值强转成整数。
- 每次只读取传入玩家的实体数据，不按昵称归并。无全局成绩缓存，不记实体、坐标、玩家名、武器或逐场历史。重生、移档和回退沿用原有[个人记录与备份规则](SOLO_HANDOFF.md)。遇异常先完整备份，不要只删除一个字段或用另一份玩家档覆盖。

## 开发者验证

在已准备好 Java 21 和 1.21.1 开发依赖的仓库根目录执行。PowerShell 示例将长类路径交给参数文件，不启动客户端。

```powershell
$module = '1.21.1NeoForge'
$package = 'com/abyssredemption/absmod/boss'
$src = (Resolve-Path "common/src/minecraft1211/java/$package/DuelRecords.java").Path
$test = (Resolve-Path "$module/src/duelchecks/java/$package/DuelRecordsCheck.java").Path
$work = (New-Item -ItemType Directory -Force -Path 'build/duel-record-checks').FullName
$paths = @($work, (Resolve-Path "$module/build/moddev/artifacts/neoforge-21.1.265.jar").Path)
$paths += Get-Content -Encoding UTF8 "$module/build/moddev/clientLegacyClasspath.txt"
$cp = ($paths -join ';').Replace('\','/')
[IO.File]::WriteAllText("$work/deps.args", ('-classpath "' + $cp + '"'), [Text.UTF8Encoding]::new($false))
Push-Location -LiteralPath $work
try {
    javac --release 21 -encoding UTF-8 -proc:none -Xlint:all -d . '@deps.args' $src $test
    if ($LASTEXITCODE) { throw 'Compilation failed' }
    java -ea '@deps.args' com.abyssredemption.absmod.boss.DuelRecordsCheck
    if ($LASTEXITCODE) { throw 'Check failed' }
} finally { Pop-Location }
```

可在最后的类名之后再传入若干**关服旧档副本**中 `playerdata/*.dat` 的绝对文件名。检查器读取压缩的玩家文件，在内存副本上模拟首次登记，用 Minecraft 二进制 NBT 写入内存再读回，去掉新增表后比较旧数据，并核对原文件字节未变。默认不需要旧存档。

**已执行的离线检查** · Java 21、NeoForge 21.1.265 依赖，独立联编存储源码及测试。输出 `DUEL_RECORDS_OK protected=132 techniques=4 durations=24004 archives=6`。

- 132 组异常路径、错误标签、缺字段、非法关系、未知技巧和版本拒写，每组两次尝试，前后编码一致。另测空档、合法扩展、时间越界、次数饱和、并列、旧快照、坏行隔离、同名不同 UUID 的两份内存数据。
- 四项各遍历 0 到 6000 刻，合计 24004 次写入与读回，穿插二进制往返。没有以攻击时间推导其他玩家的成绩。
- 只读[0.45 喵刀](HOMECOMING_FIELD.md) `1798545269533`、[0.45 远程](HOMECOMING_RANGED_FIELD.md) `1798542324397`、[0.46 中阶](MIDRANKS_FIELD.md) `1798589634771` 及[0.46 开营](FIRST_CAMP_FIELD.md)的 `1798588996732`、`1798589298182`、`1798589953155`。前三份已有独战表，后三份没有。六份原档字节均未改变。
- 这是存储层测试，没有启动游戏。未在本项验证实际招式、召唤或多人物理客户端、重登重生、独服、授予进度、FTB 补亮和界面文字。
