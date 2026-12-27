# 九守职业战报

[查看实战分项和旧档](GUARDIAN_ROLES_FIELD.md) · [原图](../art/validation/0.43/README.md) · [玩家路线](PLAY_043.md)

Minecraft 1.21.1 NeoForge · 0.43。主手观察手册，副手樱晶，站立对空气右键。点「独战复盘」，从第 24 页选一位首领，再点「职业战报」。战报只查本人击败这一位首领的最近一次独胜。重新开书刷新。

| 首领顺序 | 复盘 | 职业战报 |
| --- | --- | --- |
| 主世界 I–IV | 25–28 | 34–37 |
| 下界 V–VII | 29–31 | 38–40 |
| 末地 VIII–IX | 32–33 | 41–42 |

点「本场复盘」回到原战绩，点「复盘」回第 24 页换首领。原行前页、攻略页、个人印记和奖励保留。普通手册的第 147–152 页有挑战步骤。没有 TaCZ 时照常使用刀、弓、杖和原版武器。

## 怎么读

第一次可在主世界用樱花木板做祭坛中央，准备一枚樱晶和一根胡萝卜。检查[行前清单](BOSS_PREFLIGHT.md)和[召唤要求](GUARDIANS.md)。自己召唤并在 32 格内独自取胜。可先用弓，等灵兔连跳后换喵刀近战，再对比战报中的生命点数和百分比。其他人造成过有效血损、撤离、死亡或战斗中断，都沿用[原独胜规则](SOLO_REVIEW.md)。失败和组队胜利保留上次独胜战报。

- **喵刀**看真实授权的主击，普通、暗黑均可。**樱花弓**按箭离弦时带的弓识别，包括短弦。发箭后换手不会把伤害转给新武器。**权杖**只认对首领的直击标记。
- **织霞铳**要求真实 TaCZ 弹体、对应枪械 ID、射手和原枪的发射凭据。一弹的普通与穿甲部分各加实际扣掉的生命，合并到同一栏。职业战报不显示弹数或攻击次数。旧复盘「命中」仍按有效扣血事件计数，不能用来推算耗弹量。
- **其他**包括原版武器、没有对应主击凭据的横扫、溅射和无法确认来源的有效血损。主手恰巧拿着一种职业武器，不会让别的攻击冒领其伤害。
- 只看首领实际减少的生命。护甲减免、半血转阶段截断、免伤和最后一击溢出不会虚增。各栏点数各自保留一位小数，极小的正数可能显示为 `<0.1`。例如实战总计 96.0 点，五栏分别显示 48.0、5.0、27.5、9.6、6.0，相加会得到 96.1。多出的 0.1 仅来自显示取整。占比使用未舍入的血损按最大余数分配至 0.1%，五栏合计 100.0%。小额占比可显示为 0.0%。未使用的职业仍列出。不能据此直接比较职业平衡或每秒输出。
- 旧版本只有胜场、时间等统计，无法还原每一击。没有完整证据时该页只给说明。下一次有效独胜刷新该首领，不追溯旧胜场，不补发进度。每位首领仅保留最近一次，互相独立。

## 数据与兼容

`GuardianEncounter.actuallyHurt` 在原父类调用前后观察同一条生命线，原有 `SoloAttempt` 仍是唯一的独战资格来源。没有新增伤害事件监听、子弹、攻击或战意结算。只读 `BladeAttackScope`、`BossPressure`、原弓快照和 `MasteryCombat.boundProjectile`。可选的 `PetalGuns.register` 只向公共层提供弹体类型与枪械 ID 的判断，未装枪械模组时默认不匹配。旧的枪械战报可以继续读。

`GuardianReviews.record` 已核准并保存原独战行后，才保存职业分项。服务端 `GuardianRoleReviews.snapshot(player, guardian)` 返回不可变的 `GuardianDamage` 或空值。只读打开图鉴不会新建战报。使用原版书跳转，沿用同一本手册的服务端刷新流程。

`PlayerPersisted → absmod:guardian_roles → 首领注册名` 中每行含整数 `v=1`、原独胜行的 `wins/best/last/hits/losses/clean` 六个整数以及五个双精度字段 `blade/bow/staff/gun/other`。不保存队友、逐击日志、武器内容、位置或弹体。读时必须匹配原独胜行，并且血损合计匹配这位首领的原始满生命。未知格式、字段残缺、负数、溢出、非有限值或额外字段不展示、不覆盖。

0.22 以来的独胜表继续使用原键、六个整数和同一计分规则。首次独胜才创建缺少的行。现有行缺字段、数字类型错误、空白、自相矛盾，或玩家与首领记录层级无法识别时，保留原数据，不把它当作首次独胜。有效旧行的额外字段也会保留。只有职业分项格式未知时，原独胜表仍可单独更新。

如果新一次独胜出现血线不连续、嵌套伤害、首领回血、第三方改动满血、观测数量对不上或胜场数已饱和，原复盘照常按旧规则结算，旧的有效分项作废，避免误认为来自新一场。未识别的数据保留原样。旧档重开、旧图鉴和其他模组改动应分别核验。

## 开发检查

Java 21 离线检查位于 `1.21.1NeoForge/src/rolereviewchecks/java/com/abyssredemption/absmod/boss/`。以下在已生成 1.21.1 开发类路径和本版主类的项目根目录运行。无需进入游戏。

```powershell
$module = '1.21.1NeoForge'
$base = 'com/abyssredemption/absmod/boss'
$check = "$module/src/rolereviewchecks/java/$base"
$out = "$module/build/role-checks"
$cp = @("$module/build/classes/java/main", "$module/build/moddev/artifacts/neoforge-21.1.265.jar")
$cp += Get-Content "$module/build/moddev/clientLegacyClasspath.txt"
$path = $cp -join [IO.Path]::PathSeparator
javac -proc:none --release 21 -encoding UTF-8 -d $out -cp $path "$check/GuardianDamageCheck.java" "$check/GuardianRoleRowsCheck.java"
java -cp "$out;$path" com.abyssredemption.absmod.boss.GuardianDamageCheck
java -cp "$out;$path" com.abyssredemption.absmod.boss.GuardianRoleRowsCheck
```

独立联编覆盖八个生产类。`GuardianDamageCheck` 以生产 `SoloAttempt` 和 `GuardianDamage` 检查 57,825 组九守血量、职业组合、半血与分段，并核对中断、重入和混战失效。`GuardianRoleRowsCheck` 用生产写入路径检查内存中按 0.22 格式准备的旧行、30 种异常旧数据和 34 种异常职业分项，并核对两位首领隔离、额外字段保留、再胜替换和异常新场不显示旧分项。字宽估算使用原版 ASCII 字图，汉字按 9 像素估算。34–42 页含换手与穿甲说明的候选版中英文各约 13 行。上述检查不包含实际客户端、枪械联动、世界存档或双语实拍。
