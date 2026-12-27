# 0.18.3 → 0.43.0 单人流程接续表

## 0.43 · 独胜职业分项

`GuardianRoleReviews.snapshot(player, guardian)` 只读本人最新一次有效独胜，返回可缺省的不可变结果。`absmod:guardian_roles` 与原六字段独胜记录并列，按首领核对每一行，旧场无明细保留空态。原独胜判据和多人扩展边界不变。不要把多人击杀、任务队伍、战意归属或伤害监听当成新的独胜判定。[数据格式](GUARDIAN_ROLES.md) · [待领奖励边界](GUARDIAN_RETRY.md)

## 0.35 · 旧地标与独战

见[藏卷数据字段](TREASURE_HUNT.md)和[旧档复测](TREASURE_FIELD.md)。保留 `PlayerPersisted/absmod:treasure_hunt`、个人成就和同一时间点的 FTB 资料。退出后临时战斗凭据失效，已验矿的线索仍可重新开战。开发任务备份在 `build/season31/workshop-base-35`。

## 0.33 · 花下野餐和冻结计时

见[野餐双启动记录](PICNIC_FIELD.md)。原版暂停刻与玩家刻可以分离，听锋和步法只用本地世界时间估算展示，服务端仍决定冷却和奖励。测试保留真实菜单截图、游戏归档和任务进度快照。开发实例更新前备份位置为 `build/season31/workshop-base-33`。野餐册使用 `JournalPanel`，其他结缘铃页仍按原流程渲染。

## 0.32 · 听锋与行旅手记

读[单人测试记录](LISTENING_GUARD_FIELD.md)再做回归。多人尚不共享格挡或答锋。新手册末页取自 `JourneyLog.LAST_GUIDE_PAGE`，六条组成一签。更新时须同时检查完整签名、短名、双语页码、FTB 文案与第三组箭头。打开手册按 Ctrl+J 只读，进度从副手纸张入口读取。

只维护 Minecraft 1.21.1 NeoForge。先读[当前状态](STATUS.md)、[当前任务](CURRENT_TASK.md)与[玩家速查](PLAY_030.md)。玩法类以 [common](../common/src/minecraft1211/java/com/abyssredemption/absmod/) 为根，平台桥以 [NeoForge](../1.21.1NeoForge/src/main/java/com/abyssredemption/absmod/neoforge/) 为根。

## 从一把刀到一次校刀

| 阶段与入口 | 数据归属和调用入口 | 回归重点 |
| --- | --- | --- |
| 0.18.3 [首次研磨](FIRST_TEMPERING_FIELD.md) | `growth.WeaponMastery.COMPONENT` 跟随原武器，`MasteryCombat.Claim.commit` 结算击破。4 战意后潜行用共鸣之心，`TemperingMenu` 收 4 碎片、2 花簇和 1 级经验。 | 战意保留。换刀、换手和飞行中的箭须辨认原件。研磨与共鸣升阶独立。 |
| 0.19 [手册配纸](COMMISSIONS.md) | `commission.CommissionLedger` 按玩家保存 `absmod_commissions`。`spirit.TeaKeepsakes`、`cat.CatOutings` 各记个人茶笺、远足。`growth.UpgradePlan` 仅预览。 | 同队同单各扣自己的材料。旧选择不能重付。茶会与战斗各用原有结算。 |
| 0.20–21 [寻矿](ORE_SURVEY.md)、[归营](SURVEY_TREKS.md)、[演武](BLADE_PRACTICE.md) | `survey.WaypointLedger` 和 `SurveyTrek` 按人分维度保存营地和回声。`combat.BladePractice`、`PracticeCourse` 管当场刀数与收势。 | 手放矿不计天然采样。练习不加战意，中断后须先松键。 |
| 0.22 [九守独战](SOLO_REVIEW.md) | `boss.SoloAttempt` 判定当局，`GuardianReviews` 存 `absmod:guardian_reviews`。手册配樱晶，图鉴 14 页核对、24 页复盘。 | 旧胜场保留。本人召唤且独自造成有效伤害才累计新独战。 |
| 0.23–25 [随行](JOURNEY_HINTS.md)、[巡猎](LANTERN_PATROL.md)、[备料](SUPPLY_PLAN.md) | `commission.JourneyPins` 记 `absmod:journey_pin`，`growth.SupplyPlan` 记 `absmod:supply_plan`。`survey.LanternPatrol` 记 `absmod:lantern_patrols`。 | 一人一目标、一张清单，左上随行优先。归针配镜或灯可共用同一点，移营清本界未交的勘探与巡猎。 |
| 0.26–27 [刃色](BLADE_COLORS.md)、[复试](TECHNIQUE_RECORDS.md) | `growth.BladeColors` 保存本人偏好。`combat.TechniqueTrials` 判断技巧，`TechniqueRecords` 记个人成绩。 | 三色须本人调谐。旧四试不补成绩。同界 180 秒接力只存本轮，换维、退出、重生中止。刀弓杖即可。 |
| 0.28–29 [路线](READING_ROUTES.md)、[看配方](RECIPE_VIEW.md) | `client.GuideRouteScreen` 保留 48 步。`GuideRecipeCards` 读当前同步配方，`GuideRecipeScreen` 核对本人已学状态。`GuideNotes` 仅写本机 `config/absmod-guide.json`。 | Ctrl+R 选欧泊正文读 130 页，T 读 167 页，C 只看有配方的步骤。收藏、配方发现和任务各自独立。 |
| 0.30 [野外校刀](FIELD_TEMPER.md) | `survey.FieldTemper` 按在线玩家管理 6000 刻。手册配镜开练，再挖本界天然矿，用研磨 I 以上武器取得战意击破。 | 双方距矿点水平 ≤32、高差 ≤16。回首次矿点 4 格内，主手同一原件、副手镜，落地同格潜行 20 刻。中断重开须重新采样。 |

## 多人预留与存档边界

- [个人足迹](JOURNEY_EVENTS.md)由 `commission.JourneyLog.PAGES` 从本人原版进度读取，11 签 × 6 项。FTB 可共享任务勾选，不能据此写个人印记、发物品或补成绩。定义缺失显示不可用。
- `journey.JourneyMilestoneBridge` 在服务端将刚完成的名单项发布为 `JourneyMilestoneEvent`。`api.journey.JourneyMilestone` 只带玩家 UUID、维度、进度 ID、世界刻。事件不可取消、不重登补发。撤销后重获可再触发，订阅者勿当一次性发奖凭据。
- `survey.LanternPatrol.snapshot` 读当前维度，`LanternPatrol.book` 读指定维度。`combat.TechniqueRecords.snapshot` 读本人成绩。`journey.JourneyPinBridge` 绑定两本图鉴的单人回包，并按人刷新随行或备料。
- `survey.FieldTemper.snapshot` 只读当前参试者。`growth.FieldTemperBridge` 将 `FieldTemper.bindUpdates` 的快照只发本人，空快照清提示。扩展联机时保留按人隔离，勿拿客户端 HUD 反写服务端。
- 个人账本与偏好在玩家 `Player.PERSISTED_NBT_TAG`，进度由原版保存。`spirit.WorldUpgrade` 检查 `data/absmod_save_version.txt`，旧世界升级前由 `WorldUpgradeBackup` 在世界同级 `absmod-upgrade-backups/` 留校验归档。损坏、未来格式或降级被拒绝时先停服保留现场。
- `WorldUpgrade.finish` 检查剑魂、好感、猫咪三个世界账本和 `data/absmod_spirit_transfers/` 后才写版本标记。[原剑恢复](IMPLEMENTATION_SPIRIT_RECOVERY.md)走 `SpiritTransferJournal`，共鸣托管走 `ResonanceEscrow`。勿单删标记、账本或玩家文件。回退时用配套版本与完整世界副本，另保留原 JAR 及 [FTB 定义与双语表](FTB_1211.md)。

## 最小回归选择

脚本在 [tools/field](../tools/field/)，用隔离世界，传 `--jar <候选包>`。下列是选测建议，各链接只代表对应版本与场次的范围。

| 触碰范围 | 入口与证据 |
| --- | --- |
| 战意、训练、原件 | `first_steps.py`、`practice.py plain --continuous`、`drill_reset.py`，见[中断测试](DRILL_RESET.md) |
| 个人与队伍 | `commission.py`、`board_party.py`，见[两人同队与重开](BOARD_PARTY.md)。多人单独跑，单机无法证明两人隔离。 |
| 地形、出行 | `vein_route.py`、`patrol.py --journal`。另用 `ores.py --seed 20420 --radius 2` 后接同包的 `trek_natural.py --survey <调查编号>`，见[天然采样](TREK_NATURAL.md)和[巡猎](PATROL_FIELD.md) |
| 手册与表现 | `reading_routes.py --compact`、`guide_recipe.py --compact`、`pin.py --compact`，见[配方实测](GUIDE_RECIPE_FIELD.md)。再换 `--lang en_us`。 |
| 三职与校刀 | `technique.py --encore --without-guns`、`field_temper.py`，见[校刀实测](FIELD_TEMPER_FIELD.md)。用 `trek_natural.py --survey <调查编号> --calibrate` 追加同一块天然欧泊的双线测试。预置敌人和武器不能代替自然刷怪和生存研磨。 |

## 开发与验收并行

本轮按 1.21.1 NeoForge 拆开工作，验收端持有指定版本、JAR 摘要和原始任务表。原表摘要变化时需要复跑受影响的任务面板，即使 JAR 没变。

| 角色 | 可以修改 | 提交给集成人的证据 |
| --- | --- | --- |
| 玩法开发 | 本轮分配的 common 逻辑与平台桥 | 触发条件、状态归属、重登行为、旧档读法 |
| 界面与内容开发 | 本轮分配的界面、翻译、手册或任务源 | 入口、原任务 ID 保留情况、材料和双语文案 |
| 独立验收 | 测试入口、一次性世界和验证记录 | 场次、输入版本、实际按键、失败首帧、预置条件与未测项 |
| 主工作区集成 | 审阅差异，合入、构建、安装及推送 | 清洁重建对照、备份与实例读回结果、远端提交核对 |

并行客户端各自用单独游戏目录，先复制再启动。只读发行包可共享，不共享可写存档或 FTB 队伍进度。校刀改动可分别运行 `field_temper.py --clock-check --hud-check --arrow-check` 与 `field_temper.py --clock-check --lang en_us`。独立验收报告失败时，保留原世界和日志，开发修复后另开场次复测。主工作区集中处理同一份版本清单与交付记录。

## 0.31 · 步法与个人足迹翻组

`growth.MineralSteps` 读取本人三界校刀印记，保留 `absmod:mineral_step` 选择与 `absmod:mineral_step_ready` 截止刻。`StepPursuit` 只管理本次追击，`MasteryCombat.Claim.commit` 保持唯一战意来源。菜单通过手册配副手砺锉打开。`client.JourneyPages` 每组六签，`StepHints` 引导本人。详见[玩法](MINERAL_STEPS.md)与[实际验收](MINERAL_STEP_FIELD.md)。升级时带上新注册菜单、六枚进度和双语提示。重开要在服务器登录刻取样，不能只查画面出现时剩几秒。
