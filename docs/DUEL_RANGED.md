# 弓与杖的两场独战技巧

适用于 Minecraft 1.21.1 NeoForge，0.47。**PROPOSED** 单人条件。挑战只观察原有守卫和武器动作。普通一阶即可，零研磨可做。开打前备好[祭坛和祭品](GUARDIANS.md)。本场按照[独战规则](SOLO_REVIEW.md)亲自召唤并独自获胜，才会把第一次成功的动作写入[个人记录](DUEL_RECORDS.md)。

**本次只支持主手普通樱花弓和樱花权杖。** 副手和暗樱武器仍保持原来的战斗、战意与其他练习规则。预警开始前切到对应武器，保持同一个主手快捷栏和同一件原武器，直到动作成功。换同型武器再切回也会中断。错过这招可等下一次相同预警再试。

## 弓手 · 铃芽灵兔 · `hare_draw`

1. 尝试在兔子近身震圈出现时站在圈里。这个圈半径 3.25 格。跳跃落点的小圈不算。若预警开始时在外，需趁震圈还在时进圈再退。
2. 赶在近震落招前退到圈外。边线仍算圈内。可以提前拉弓，等实际落招再松弦。
3. 落招后第 0 至 40 刻内，用刚才那把弓满弦射出，**同一支箭还要在第 40 刻结束前实际打掉生命**。第 40 刻也算。正常每秒 20 刻时有约两秒，给箭留出飞行时间。全程待在圈外、落招前的在途箭、短拉、换弓、只射出没命中都不算。
4. 成绩是近震落招至首次合格命中的游戏刻数。觉醒后下一次跳跃预警可能在第 37 刻开始，至第 40 刻的机会仍保留。

## 术士 · 露羽鹤 · `wing_cast`

1. 等鹤展开两翼夹线。预警还在时先踏入任一侧着色的翼带。两条长带之间的空白与外侧远处都不是翼带。横冲和觉醒后转向的第二次扫击不算。
2. 从翼带内退到鹤正前的空隙。以前方锁定轴为准，脚下向前的距离须大于 0 且不超过 3 格，向任一侧偏离中线不足 1.2 格。最稳的位置是正前约 2 格。
3. 在这条空隙内用原杖直击鹤，确实扣掉生命。落招时仍须站在这段空隙。一直守中线、从鹤背后打、只在空隙外施法、溅射或提前退远都不算。
4. 成绩从本次双翼预警开始算到首次合格直击。落招检查通过后才确认，用时不包含等待落招的余刻。

若此次伤害触发半血转阶段，未完成的机会作废。等觉醒结束后再试。已完整成功的动作不会被后来一次失败覆盖。临时状态不写档，战斗中断后不能续记。没有新增攻击、补伤、额外耐久消耗或客户端上报成绩。

## 服务端接线

`boss.DuelRanged` 为每场战斗的每位观察对象独立保存临时状态。当前只由召唤者的独战结算使用。预警读取服务端冻结的 `GuardianZone`，不会从客户端粒子颜色猜测位置。调用约定如下。

| 调用 | 服务器时机 |
| --- | --- |
| `warning(GuardianTechnique)` | `BlossomGuardian.beginMove` 完成 `telegraph` 后。核对首领和真实招式，保留原件、槽位与已存在的武器身份 |
| `tick()` | 每次首领战斗更新前。切换、离场等还可由路由主动调用 `interrupt()` |
| `impact(GuardianTechnique)` | 对应 `impact` 的实际落招，在清空预警前检查脚位。兔开始 40 刻计时，鹤确认先前的直击 |
| `fired(ItemStack, Projectile)` | `MasteryCombat.fired` 已经确认射手与原件后。新弓允许首次松弦时才写入身份。只记录落招后确认的满弦箭实体 |
| `hurt(DamageSource, float, ItemStack)` | `actuallyHurt` 扣血后、改变觉醒标记前，用原先的生命值和本次直接施法作用域提供的原杖。新杖允许没有战意编号 |
| `cue()` | 返回个人动作建议 `hare_exit`、`hare_fire`、`wing_enter`、`wing_aim`、`wing_hold` 或无提示 |
| `id()`、`ticks()` | 成功后由外层独胜结算读出。尚未成功时刻数为 −1，0 刻是有效成绩 |

## 离线检查

在项目根目录使用 Java 21 和现有 1.21.1 NeoForge 开发依赖。将 `$jar` 指向含原守卫类的本地发行包。检查运行的是本次编译的判定源码，类路径中该目录排在发行包之前。

```powershell
$jar = 'build/season46/rc4/absmod-neoforge-0.46.0+1.21.1.jar'
$module = '1.21.1NeoForge'
$package = 'com/abyssredemption/absmod/boss'
$src = (Resolve-Path "common/src/minecraft1211/java/$package/DuelRanged.java").Path
$test = (Resolve-Path "$module/src/duelchecks/java/$package/DuelRangedCheck.java").Path
$work = (New-Item -ItemType Directory -Force -Path 'build/duel-ranged-checks').FullName
$paths = @($work, (Resolve-Path $jar).Path, (Resolve-Path "$module/build/moddev/artifacts/neoforge-21.1.265.jar").Path)
$paths += Get-Content -Encoding UTF8 "$module/build/moddev/clientLegacyClasspath.txt"
$cp = ($paths -join ';').Replace('\','/')
[IO.File]::WriteAllText("$work/deps.args", ('-classpath "' + $cp + '"'), [Text.UTF8Encoding]::new($false))
Push-Location -LiteralPath $work
try {
    javac --release 21 -encoding UTF-8 -proc:none -Xlint:all -d . '@deps.args' $src $test
    if ($LASTEXITCODE) { throw 'Compilation failed' }
    java -ea '@deps.args' com.abyssredemption.absmod.boss.DuelRangedCheck
    if ($LASTEXITCODE) { throw 'Check failed' }
} finally { Pop-Location }
```

已运行 `DUEL_RANGED_OK releaseHitPairs=861 wingRotations=720`。使用实际服务端圈和翼带几何，武器和弹体用独立对象代替。检查了所有 0 至 40 刻的合法发射与命中组合，360 个朝向的左右翼，恰好站边界、站远、只站空隙、落招离开、反向第二扫、过早/过晚、同刻先松弦、换槽和同值不同对象等反例。该检查没有启动游戏，不能证明实机挂钩、联网、视觉提示、半血打断、独胜存档或 FTB 实测已经通过。
