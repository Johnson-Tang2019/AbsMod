# 下一批开发任务单

## 1.21.1 · 0.18.3 传送与挥刀

- **本轮已复测**　[两把同阶刀跨维度往返、主世界旁观、松键与重击](BLADE_FIELD.md#0183-跨维度换刀)。[研磨路线](TEMPERING.md)、[任务进度保留](FTB_1211.md)和[原画面](../art/validation/0.18/README.md)可直接复核。
- **交付接续**　以 [STATUS](STATUS.md)、[清单](RELEASE_1211.json) 和 [开发日志](DEVELOPMENT_LOG.md) 末尾为准。正式实例先前的 Windows 提示仍待处理。核对已装哈希后再决定是否仍需更新，不要并发安装。标准 0.18.0 至 0.18.2 只需更换本体。0.17.0 还需安全合并主章与两份语言表。
- **未覆盖**　自然搭门进出、真实外网、第三方玩家动作、更多光影包和真实玩家长期成长用时。未基于本机模拟测试把平衡候选改为定稿。

## 1.21.1 · 0.18.2 研磨与出刀

- **已做**　[中文指引](../art/validation/0.18/tempering-182.mp4)、[连击与战意分行](TEMPERING.md)、[七场光影与放开攻击键复查](BLADE_FIELD.md#0182-战斗状态条)、[干净构建](PORT_1211.md)。游戏与任务测试使用隔离实例。战斗与战意通道沿用 0.18.1 的版本。
- **安装恢复**　先读 [STATUS](STATUS.md) 和 [开发日志](DEVELOPMENT_LOG.md) 末尾。Windows 第一次确认针对 0.18.0，不能并发启动另一安装。实际 0.17.0 需核对任务迁移，标准 0.18.0 或 0.18.1 只换本体。用 [清单](RELEASE_1211.json) 确认正式实例后再记录已安装。
- **后续验收**　跨维度同槽换刀已于 0.18.3 单独记录。另两台机器的真实延迟、其他光影包和第三方动作叠加仍需验证。先观察玩家升阶所需时间再调整研磨的 **PROPOSED** 数值。

## 1.21.1 · 0.18.1 联机动作和升级回归

- **ORIGIN-181 / WINDUP-181**　[出刀与换装](BLADE_CHOREOGRAPHY.md)按原武器和确认编号收尾。独立专服加双端实测换不同阶、同阶不同记录、两把完全相同的未绑定刀。另测蓄势中途走近、离开 32 格再取消。结果见[实测记录](BLADE_FIELD.md#0181-换刀与中途加入)和[双端实拍](../art/validation/0.18/blade-181.mp4)。
- **CLOCK-181 / GROWTH-181**　战意提示按发出刻与本地经过的时间更新，冷却结束不显示零秒。复核 [33 次满血击破和研磨三级](FIRST_TEMPERING_FIELD.md)与[旧档、已领奖励](FTB_1211.md)。本体统一升级，0.18.0 标准任务包保留。未更改玩法数值、原图或角色存档。
- **继续前核对**　安装状态与本机复测详见[当前状态](STATUS.md)，用 [发布清单](RELEASE_1211.json) 核对实际 JAR。往后优先实际异地抖动、跨维度同槽换刀、其他光影及并用玩家动画模组。不要把固定接收延迟等同于真实广域网。

## 1.21.1 · 0.18.0 武器成长与挥刀

- **GROWTH-18 / MENU-18**　[武器研磨与升阶路线](TEMPERING.md)为可用功能。既有四职业普通九阶、暗黑八阶保留。研磨按每件武器跟踪，不把战意替代剑灵好感。4、12、30 战意的三级门槛、各技艺时长、费用与个人共用 200 刻冷却均为 **PROPOSED**。本轮未更改基础伤害、攻速、原画或剑魂归属规则。
- **PAYMENT-18 / SAVE-18**　[新手实战](FIRST_TEMPERING_FIELD.md)完成工作台合成、4 次满血击破、一级付款和第五次击破发动逐风。[真实菜单](MASTERY_FIELD.md)已验证 15 次付费、双路线的显现、召回与重开、5 个失败条件，以及弓杖 32 次锻造、双枪分线升满和重开。同队与分队专服各 4 轮，个人结算与共享任务分开。原有旧物不反推战意。
- **SWING-18 / WINDUP-18 / SWEEP-18**　[动作与握点](BLADE_CHOREOGRAPHY.md)从同一确认驱动玩家、武器和刃线。附近玩家看见抬刀与取消。原版白横扫粒子只在喵刀授权内让位于自定义刃光。[实机观察](BLADE_FIELD.md)与[光影边界](SHADER_COMPATIBILITY.md)分别记录各包、视角和场次。
- **GUIDE-18 / EXPEDITION-18**　手册 107–112。主章 192–199、FTB 任务 `56D0715C11000044` 至 `56D0715C1100004B`，目标同后缀使用 `22` 段。新版保留原 191 项和道途 31 项。安装与旧档复核见[任务升级说明](FTB_1211.md)和[当前状态](STATUS.md)。继续只开发 NeoForge 21.1.265。
- **FULL-18 / LINK-18**　在给原料的生存训练场，同一把合成初阶刀的 33 次普通击破走完研磨三级，验证经验、三次费用、战意与 15 次逐风。另在双端增加 50 和 75 毫秒单向接收延迟，验证挥刀、抬刀中断和钻石剑切换。[双端录像](../art/validation/0.18/blade-dual.mp4)
- **SUPPLY-18 / HUNT-18**　[术士实测](NATURAL_SUPPLIES.md)已完成空包备料、三份副本各 33 只自然怪、4/12/30 战意付款与关服回读。全程无发装、发料、召怪或加经验。辅助移动、选点与操作，备料阶段关闭普通刷怪，夜战恢复刷怪。
- **后续**　先检查 [STATUS](STATUS.md) 的实际交付证据。继续观察无辅助徒步采集、单体首领与连续怪群之间的差别。真实异地网络抖动、其他分辨率、其他光影包与播放器兼容性仍需实测。0.18.1 已补测同维度中途进圈和两把同款未绑定刀的远端切换。不要把结构定位与给装辅助、预设好感及过镜记录当作全程手动通关。

## 1.21.1 · 0.17.0 实战与联机历史交接

- **FIELD-02–08**　用户所选暮色森林与灾变共八场已通过自然地城、满血 AI 与个人和队伍记录复查。前四场在一个测试世界连续完成，后四场各自新建世界。辅助寻址、装备和操作的范围见[暮色记录](TWILIGHT_FIELD.md)及[灾变记录](CATACLYSM_FIELD.md)。09 和 10 缺少对应联动，保留选做，禁止自动装入 miao。
- **BALANCE-FIELD / COOP-01**　实测修正同槽武器同步、娜迦重复横扫和首领部件、弓杖互挡。对照含本地独立专服、两个客户端、满血米诺菇。普通 IV 和暗樱 IV 使用条件与场次分开，详见[四职业记录](PARTY_FIELD.md)。系数保持 PROPOSED。
- **GUIDE-17**　两种语言和手册包含队伍归属、装备、入口、破盾、补给、撤离。按[任务说明](FTB_1211.md)保留旧进度。
- **交付**　0.17.0 已安装在 1.21.1 的 miao 实例。发行包八场自然战、15 场专服对照和两项输入诊断均有存档证据。早一轮 v5 的暗樱、分队和普通对照独立统计。安装实物在旧开发世界副本重开验证，见[当前状态](STATUS.md)。
- **后续**　高延迟、真人三人以上、多人自然地城全程联机、全程徒步寻址与不提供材料的生存通关仍需单独验证。09–10 完整仪式与战斗只在隔离环境按需复测。光影和多人寻踪的历史待办仍保留。不要因连击成功而推断所有装备或其他整合包都已平衡。

## 1.21.1 · 0.16.0 历史交接

本批已完成六境寻踪、听匣和灯羽、首领数值调整、四模组十场选做远征、光影适配及配套任务。开工前核对[清单](ROADMAP_016.md)、[实际验证](STATUS.md)和[接续日志](DEVELOPMENT_LOG.md)。禁止使用香草纪元的贴图。

- GUIDE-UPDATE。发布前按[任务迁移说明](FTB_1211.md)检查当前有效编号和 158 条主章前置。不要用旧脚本覆盖正式任务。重开后检查双语表和收集数量。用户实例保留暮色和灾变两条分支。
- EXPEDITION-NATURAL。按[玩家路线](EXPEDITIONS.md)已验证四职业在暮色庭院击杀娜迦。按 miao 实际八场配置，继续手动用地图寻址、巫妖塔、米诺菇迷宫、九头蛇和灾变四场。新生魔艺与神秘学的两场仪式仅在隔离环境测试。记录外部版本、队伍记录与个人最后一击。特别检查多部件判定、转阶段以及奇美拉最后一条命。
- BALANCE-FIELD。按[首领曲线](BOSS_PRESSURE.md)对照同阶同护甲、四职业在单人和团队的消耗、通关时间与败因。先在开阔与多树篱的庭院分别复测，记录刀客追击有效时间、枪手实际射击间隔与丢失视野的时长。所有候选数值保持 PROPOSED。
- SHADER-PEERS / TRAIL-PEERS。Reimagined 和 Unbound 均已测左主手，已在本地专服验证持枪旁观、灵鹿协作、双人独立寻踪、跨维度和重连。继续检查远端挥刀、实战帧耗与射击输入确认、低帧率连招、多人听匣争同箱、已开旧箱及不同地形模组。不要因受控事件或单人截图关闭这些待办。

[0.16.0 · 寻踪、光影、附魔、外部 Boss 与四职业验收清单](ROADMAP_016.md)

## 1.21.1 · 0.15.0 六境拾珍

- LANDMARK-WORLD / LANDMARK-LOOT。六种主世界群系地标，单箱保底材料，独立抽藏品与香薰。[找箱与概率](LANDMARKS.md)
- LANDMARK-GUIDE。副手指南针，主手使用手册。FTB 主章第 163–175 项。
- ART-CATALOG / HANDOFF。接续开发前看[大纲和交接日志](DEVELOPMENT_LOG.md)、[重绘索引](TEXTURE_REPAINT.md)和[图集 UV](ART_WORKFLOW.md)。

## 1.21.1 · 0.15.0 樱境九守

- GUARDIAN-9 / GUARDIAN-RITUAL。主世界 I–IV、下界 V–VII、末地 VIII–IX。按阶提示挑战，确认祭坛材料、独立姿态、半血连招、地面预警和离场条件。见[九守攻略](GUARDIANS.md)。
- GUARDIAN-REWARD / GUARDIAN-GUIDE。参与者个人掉落、满包暂存、徽记共用冷却、九胜缩短冷却、13 页图鉴、手册第 100 页和 FTB 第 150–162 项。
- PETAL-WEAPON / PETAL-ART。TaCZ 可选联动，枪台制作与升阶、普通九阶和暗樱八阶、圆角方镜、长弹匣、举枪、开镜、检视、换弹及第三人称。见[职业路线](PETALWEAVER.md)。
- ROLE-RELAY / ROLE-GUIDE。弓手满弦、术士群体控制、刀客近战、枪手连射与换职业接力。手册第 62–66、89–99 页及 FTB 第 125–149 项。施工和验收记录见[当前状态](STATUS.md)。
- 后续平衡观察。重点记录不同阶段的无传送单人通关、不同职业的消耗、延迟对躲避和多人节奏的影响。保留现有道途支线。

## 1.21.1 · 花影剑卫

- COURT-CAST / COURT-MIGRATE。两位花庭角色使用独立实体、骨骼与图集。只接替旧花庭的固定引路人和带归属标记的临时守卫。
- COURT-DUEL / DAO-SPAR。直斩、横扫和收刀空档由服务器同步。个人初试、入道、蒲团修炼、进阶切磋、首胜赠灯构成一条路线。
- COURT-GUIDE。中英文手册第 83–88 页以及 FTB 主章第 119–124 项。详见[玩法与截图](CHERRY_GARDEN.md)及[验证边界](STATUS.md)。

## 1.21.1 · 花庭入道

- GARDEN-ORE / GARDEN-SCENT / GARDEN-TREE。樱花矿与玫瑰金矿、免耗樱花斧、六款香薰、香薰机、1/520 额外树苗与 1314 秒巨树。
- DUEL-MELEE / DAO-ENTRY。花庭执行近战规则，最后一击触发收势。引路人 RMB 的个人委托衔接原版 DaoMod 数据与打坐。
- GARDEN-GUIDE / GARDEN-SAVE。手册第 77–85 页，原有 111 项任务保留，新增十项及三章道途任务。沿用存档格式 1。详见[玩法规格](CHERRY_GARDEN.md)与[实测记录](STATUS.md)。
- 后续验证包括双人并发挑战、从零生存的任务节奏、真实时长等候巨树和已有宗门角色的迁移。

## 1.21.1 · 樱月试炼花庭

ARENA-SANCTUM 保留焰魔竞技场的入场、开阔战斗区和祭坛定位关系，用淡粉月池、花门、花溪、两朵盛开的五瓣樱花与低矮花苞替代看台和硬质围墙。设计和验收记录见[竞技场](CHERRY_ARENA.md)及[状态表](STATUS.md)。

## 1.21.1 · 北看台与东樱庭

ARENA-PAVILION、ARENA-GROVE 覆盖北侧双层观景厅、三株独立树形、旧圆窗与树冠清理。见[游览说明](CHERRY_ARENA.md)和[实测记录](STATUS.md)。

## 1.21.1 · 樱花竞技场四面看台

ARENA-GALLERIES 涵盖低饱和饰面、四向地标、0.11.0 存档迁移和手册入场指引。见[建筑与游览路线](CHERRY_ARENA.md)和[验收记录](STATUS.md)。

## 1.21.1 · 圆形现代竞技场

ARENA-ROUND 覆盖圆形台基与看台、浅色悬挑雨棚、素色樱木战斗地面、旧屋顶及角楼原址清理。见[建筑说明](CHERRY_ARENA.md)和[验收记录](STATUS.md)。

## 1.21.1 · 樱花大竞技场扩建

ARENA-EXPAND 涵盖扩大有效战场、四面楼阁回廊、0.9.0 原址迁移和实机验收。参见[建筑来源与路线](CHERRY_ARENA.md)及[验证记录](STATUS.md)。

## 1.21.1 · 樱花竞技场

ARENA-01 涵盖虚空维度、樱花门往返、防拆建、虚空救回和首领地面战。设计与验收入口见[竞技场说明](CHERRY_ARENA.md)。

## 1.21.1 · 果园、料理与花泉

ORCHARD、KITCHEN、SPRING、GUIDE 覆盖原版樱花树掉花、挂果再生、两款饮品、两款点心与主人剑灵共浴。手册第 69–74 页、FTB 八个新任务。验收记录见 [STATUS](STATUS.md)。

## 1.21.1 · 樱花三职业与旧档升级

SAVE-UPGRADE、BLOSSOM-WEAPONS、LIGHT-LANTERN、GUIDE 已接入 0.7.0。普通九阶、暗樱八阶共 34 件弓杖，手册第 62–68 页和 35 项新任务已接入。玩法与兼容边界见 [职业路线](BLOSSOM_PATHS.md)，实测见 [STATUS](STATUS.md)。

## 1.21.1 · 茶约、安置与同魂九阶

HOME-TEA、CAT-REST、TRIAL-IX、ART-DARK、GUIDE 已接入活动版本；逐项实测及验收边界见 [STATUS](STATUS.md)。普通八升九使用同魂资格、250 好感、16 紫水晶块，暗黑八阶封顶。手册第 56–61 页与六项新任务覆盖三条路线。

## 1.21.1 · 樱花家居

HOME-INTERIORS、GUIDE：展示框、发光玻璃与五款家具的实现和实测记录见 [STATUS](STATUS.md)。下一批的优先顺序、依赖和验收见[樱花家居后的开发方案](CHERRY_HOME_ROADMAP.md)。

## 1.21.1 · 玫瑰金与森罗厨房

GEAR-ALLOY／COOKERY／GEAR-PATTERN／GUIDE：新增材料、模板和装备；森罗 1.6.0 厨具按单件上釉；樱纹装备自带附魔加级。交付证据见 STATUS。

## 1.21.1 · 剑灵信物

LIFE-KEEPSAKE／GUIDE：制图台校针、终局交换、雨日赠礼接入三件玩家灵饰。手册第 42–44 页、三个原版进度及 FTB 作者章节记录获取和首次使用。测试与安装证据见 STATUS。

## 当前执行顺序

CONFIRMED：后续仅开发 Minecraft 1.21.1 NeoForge。26.x 作为历史参照保留。当前版本同步剑灵日常、饰品、游戏和茶盘，并扩展樱爪工坊、粉樱厨房与玩家灵饰。表中带旧版号的记录反映首次交付时间。


| 路线图 | 当前实现 | 未完成的验收与开发 |
| --- | --- | --- |
| PLAN-DOC-01 | 当前任务和源码证据见本表及 [STATUS](STATUS.md) | 后续交付同步更新 |
| PLAN-SPIRIT-01／02／03 | 剑灵跟随、跨维度、重登与交接恢复；普通／暗黑共鸣中断恢复 | 多玩家交接压力、死亡及异常存储验收 |
| PLAN-COMBAT-01／02 | 路线刀光、专属重击和战斗状态条已接入 | 独立重击准备动作、满层声音和完整多人视觉 |
| PLAN-UI-01 | 粉色共鸣显示材料缺量和好感差值。26.1.2 结缘铃已显示剑灵好感、耐久、下阶门槛和当日记录 | 1.21.1 已展示同魂资格，长期体验待评估 |
| PLAN-ART-01 | 1.21.1 暗黑八阶独立 64×64 贴图 | 资源包组合的外观回归 |
| PLAN-CAT-01／PLAN-HOME-01／02 | 收藏及三类组合筛选、已记录家谱、绒月猫窝、结缘铃与附近剑灵召回 | 双玩家实机交互、猫与猫窝分别卸载、长期生存体验 |
| PLAN-LIFE-01／02 | 26.1.2 樱绒梳、共享交流额度，以及奶昔茶盘与玩家之间分享 | 1.21.1 茶会按指定杯位结算，访客可取杯；实测见 STATUS |
| PLAN-UI-01／GUIDE-01 · 剑灵陪伴 | 26.1.2 十二款饰品、三种棋局、手册第 31–35 页和四项 FTB 任务 | 多人客户端中的饰品显示与棋局隔离待实测 |
| PLAN-TRIAL-01／02／03 | 1.21.1 心镜、三段招式、同魂资格与九阶共鸣 | 长期生存平衡 |
| PLAN-GUIDE-01／PORT-01／BALANCE-01 | 已交付四个构建目标和两个 FTB 配置 | 随功能继续回归，记录自然生存耗时和长期数值 |

P0 共鸣中断恢复已在隔离世界通过三处强制退出验证。猫咪收藏与安置首版已接入，测试证据见 [STATUS](STATUS.md)。待定参数继续以各专项的 TBD 为准。候选玩法给出可验证原型后再确定成品参数。

### PLAN-LIFE-02 · 奶昔茶盘

PROPOSED 首版使用公共茶盘。四个杯垫各保留一整份原奶昔物品及其组件，玩家通过点选杯垫放取和分享。茶盘采用樱花木、粉白猫爪杯垫和紫晶镶片，展示沿用原奶昔模型。剑灵分享动画和与赠礼规则的衔接仍为后续阶段。设计参考了《农夫乐事》可摆放并分享食物的机制。[Farmers Delight 官方更新记录](https://github.com/vectorwing/FarmersDelight/blob/1.21/changelog.md#030)

### 完成现有路线后的参考

“星喵 Mod”暂按 **星喵工艺（Star Meow Craft）** 理解。作者页面列出了实用手持工具、食物与装备设计，可以参考它为单件新物品提供明确日常用途的方式。Ab's Mod 的扩展接在既有猫咪、伙伴和成长系统后，独立设计配方与资源。当前记录只核对了参考来源。[作者发布页](https://www.curseforge.com/minecraft/mc-mods/star-meow-craft) · [项目仓库](https://github.com/rawchickenNEG/StarMeowCraft)

## 2026-11-19 · 共鸣界面、26.1.2 和 FTB

- CONFIRMED：共鸣使用模组自绘粉色界面，现有功能同步至 26.1.2，FTB 任务同步实际游玩步骤。26.3 开发暂停。
- 26.1.2 以本机现有 Fabric 实例为交付目标，独立构建并复用 26.2 的玩法实现和资源。[移植与任务说明](PORT_2612.md)
- 路线图 B 的 PLAN-COMBAT-01 已接入普通、暗黑普攻和重击三类表现。后续可继续 PLAN-COMBAT-02 的连击、前摇取消与冷却显示，及升阶事务中断恢复。

## 路线图 A · 剑灵交接

- 已实现同维度安全追赶、最后位置查询、跨维度跟随、重登核对及记录在案的显现、跨维度、召回中断恢复。详见 [操作与验证](IMPLEMENTATION_SPIRIT_RECOVERY.md)。
- 升阶事务的中断恢复、多人冲突压力测试和普通九阶心魔各有独立验收。
- 原有两条路线的等级、技能伤害及猫咪收藏不作为此项交接的依赖。

## 历史任务记录

以下按日期保留，当前待办以上方路线图为准。

## 2026-11-01：组合毛色与浅奶粉色（CAT-03 / GUIDE-04）

CONFIRMED：用户要求类似热带鱼的丰富组合、极罕见粉色，获取方式由开发者决定；追加指定粉色参考原版粉色美西螈，改为浅奶粉色。基线main/c2224e0，原始模型未提交目录保留。

SOURCE_PRESENT：CatCoat＋CatGenome可选字段兼容旧存档；8普通底色×8花纹×4白斑×4眼色×2重点色=2048普通组合，粉色另256。出生后保存组合和粉色状态，读取不重抽，旧猫不重画。D/d、B/b、C/cs照常遗传；额外外观特征按亲本选择并各有1/32随机机会，是明确的游戏近似。粉色是幻想变异，PROPOSED初版概率：无粉亲本1/16384、一粉1/1024、两粉1/128；无染料获取、无保底、无隐藏粉色携带。

美术：内置image_gen按美西螈奶粉色调整源图，再由C#材质烘焙器组合花纹/白斑/眼色。不是2304次单独AI绘制。4608个成年/幼猫PNG，成年2304个不同哈希；幼猫2232种不同图，部分双色白斑覆盖小尺寸斑点，成年后才区分。原六套与九阶剑图未改。资源/提示词见art/cats/diversity/ASSETS.md，样本页preview.html。

GUIDANCE：24页中英手册，粉色与组合概率可观察；4项新进度，FTB33任务。猫路线不阻挡喵刀主线。1.21.1注册2304额外变体；26.2数据注册，不把新数据文件打进旧版。

VALIDATION：26.2双端与1.21.1发布build通过；Fabric23项GameTest通过（26万余次普通配对粉色统计、概率分档、2304ID注册/唯一性、外观CODEC、三位点和实体NBT）。两版本实际进入世界检查8组成年/幼猫样本，粉色由专用夹具明确指定，不冒充自然稀有出生验收；资源重载、21–24页中文、8项毛色进度通过。1.21.1 FTB33任务、13项完成；独立服务器重新载入恢复13项，遗传/外观/家谱NBT与剑灵回归通过。发布包检查JSON、4608图、Java21字节码、排除夹具；检查成年图哈希不重复。未逐只目视验收2304组合，未做多人繁育、PCL按钮启动或长期概率/性能平衡。

记录：build/cat-diversity-{tests,client-26,client-1211,server,release-26,release-1211}.log；CAT_DIVERSITY_DELIVERY.json；art/cats/diversity/{26.2,1.21.1}/。26.2仍有本机OSHI计数器警告，1.21.1皮肤服务曾超时，不影响上述结果。

安装：两个指定_miao实例发布JAR已备份更新，SHA256核对相同；1.21.1合并33任务及本包语言键，其他章节/世界未覆盖。备份absmod-backups/20261101-174032。修改包括双版本CatCoat/CatGenome/FieldGuideItem、变体注册/资源生成、翻译/进度/FTB、验证夹具、文档和双语README。提交推送已获持续授权；此记录写入时待执行，最终见Git历史与交付回复。

## 2026-11-01：三位点猫遗传与六种新毛色（CAT-02 / GUIDE-03）

CONFIRMED：继续完善遗传、生成贴图、补齐FTB，验证后安装两个版本并提交推送。基线main/322197b；保留未提交原始模型目录。

SOURCE_PRESENT：26.2 common与1.21.1适配分支同步D/d、B/b、C/cs独立双亲遗传、完整基因型/组合概率、旧记录隐藏位点迁移。六种外观为巧克力、淡紫及海豹/蓝/巧克力/淡紫重点色；只覆盖纯黑、蓝灰、暹罗来源，其他图案保持原图并说明限制。旧猫加载不重画。保留喵刀数值、原九阶图、剑灵规则。12张PNG由内置image_gen生成后按UV打包，源图和说明在art/cats/genetics/。

GUIDANCE：中文/英文20页手册、新增4项原版进度；FTB29任务稳定ID导出，新增任务有配对方法与概率，三重隐性依赖淡紫和重点色。26.2继续使用原版进度/手册；FTB仅对1.21.1交付，不宣称26.2兼容。

VALIDATION：26.2 Fabric/NeoForge及1.21.1 NeoForge发布build全部通过；Fabric22项GameTest通过，含64000次固定种子独立位点抽样、旧格式迁移、六种真实Cat后代变体及NBT恢复。两版本实际启动客户端创建独立测试世界，显示成年/幼猫六种外观、资源重载、四新进度、17–20页手册；1.21.1 FTB29任务加载、9项自动完成。独立服务器重新载入该世界，恢复9项FTB完成记录，三重隐性幼猫基因/外观/家谱NBT测试及既有剑灵回归通过。检查所有发布包12图哈希一致、JSON可解析、20页翻译齐全、1.21.1 Java21字节码、无测试类。

证据：build/cat-gametests.log、cat-client-final-26.log、cat-client-final-1211.log、cat-server-1211.log、cat-release-26.log、cat-release-1211.log；可跟踪截图art/cats/genetics/{26.2,1.21.1}/；CAT_GENETICS_DELIVERY.json记录安装SHA256。26.2启动日志存在本机OSHI/Windows性能计数器错误，未阻止进世界与测试；不隐去此环境警告。首次构建的JDK/任务名及可选夹具API错误已修复，以最终日志为准。

安装：已备份并更新两个_miao实例的发布JAR，逐文件SHA256相符；1.21.1合并本章节和语言键，未覆盖其他章节或世界进度。备份absmod-backups/20261101-171427。未通过PCL按钮启动，游戏验收来自开发运行目录。

NOT_TESTED：Fabric图形客户端、双玩家猫繁殖、长期生存平衡、全部原版花纹新外观、温度/性连锁遗传。不存在“所有真实杂交已实现”的结论。无新增疾病或性别限制。创始携带率与图案选择是游戏近似。

改动范围：CatGenome/CatGeneticsMixin/FieldGuideItem双分支、旧版变体注册、资源/翻译/4进度、FTB导出与任务包、GameTest/可选客户端夹具、文档与双语README。提交/推送：用户已授权，本记录写入时待执行；最终状态以Git历史与交付回复为准。

## 2026-11-01：1.21.1 NeoForge 与 FTB 任务适配（PORT-01 / GUIDE-02）

CONFIRMED：继续适配1.21.1 NeoForge和FTB，验证后安装并提交推送。以本地3c07088及未提交移植代码为基线，原始模型参考目录保留。

SOURCE_PRESENT：独立1.21.1NeoForge（NeoForge21.1.265、Java21字节码）及common/src/minecraft1211版本适配源；保留ModDevGradle、九阶原图/ID、暗黑八阶、奶昔、成长/重击、剑灵切换与猫遗传。1.21.1使用旧版模型绘制API、单独客户端入口/第一三人称Mixin、透明虚化模型；Bedrock几何、逐面UV和196骨骼保留。17张虚化模型引用原图，未重画原始资产。

VALIDATION：独立build与26.2双端回归build通过；Java21 class版本、JSON、17个虚化模型和发布包排除测试类检查通过。实际启动1.21.1客户端进入世界，普通/暗黑升级、保留耐久比例与原剑身份、重击12tick前摇/单次90主目标伤害/重复及冷却拒绝、16页中文手册、剑灵显示/召回、第一人称与刀光、资源重载完成。模型fallback=false、bones=196。FTB25任务加载、中文界面、自动完成真实进度已验证；独立服务器重新载入同一测试世界，恢复10项任务完成记录，并断言猫繁殖/NBT家谱、断刃保留、显现/无敌/攻击召回、已加载合成配方。

记录：build/port-final-client.log、build/port-dedicated-server-retry.log、build/port-release-build.log、build/port-26.2-regression-build.log；截图art/compatibility/1.21.1/。修复实测发现的TieredItem覆盖阶段耐久、ServerPlayer仅允许原版书ID开页、猫繁殖Mixin描述符和进度背景资源路径。FTB开发模式实体图标缺失已补共鸣之心图标描述；未作为新角色原画。

安装：D:/Program Files/PCL2/.minecraft/versions/1.21.1-NeoForge_21.1.265_miao，原mods为空。已安装本模组、FTB Quests2101.1.37/Library2101.1.39/Teams2101.1.11/Architectury13.0.11，合并本章节和中文语言表，逐包SHA256一致。未覆盖存档或任务进度；详见PORT_1211_DELIVERY.json。

边界：这是客户端自动驱动＋独立服务器实际运行验证，尚未做1.21.1双玩家联机、全姿态/全奶昔效果/长期生存平衡或PCL按钮启动。1.21.1 Fabric未在本批范围；禁止跨版本混装JAR或倒退26.2存档。正式数值仍为PROPOSED原型。原模型再分发授权状态沿用现有NOTICE，不擅自改许可证。

## 2026-11-01：第一人称位置、倾斜与遮挡（MOTION-04）

CONFIRMED：用户明确优先第一人称刀的位置、倾斜和遮挡。静止握柄移向外侧下方并稍远离镜头，加入18度透视偏转、降低刀尖并减小静止尺寸；挥刀保留原始采样，收招随权重平滑回到新握持，左手镜像。无新增伤害或第三人称动作修改。

实际启动NeoForge进入新世界，检查一阶右手、九阶左手静止、关闭刀光挥刀、开启刀光及资源重载样本；截图 art/animation/first-person-grip/，日志 build/first-person-grip-client.log（BUILD SUCCESSFUL）。双加载器build通过（build/first-person-grip-build.log）。仅FOV65/1280×900的本地自动驱动视觉样本；未重复多人测试，非用户美术验收。侧刃瞬间过薄及其他FOV仍待打磨。

改动：BladeGrip.java、MotionVisualTest.java、本文/STATUS/CURRENT_TASK、双语README和截图。猫遗传/任务保持上一批状态；1.21.1客户端API移植与FTB实际运行仍未完成，不安装未通过验证的移植包。

## 2026-11-01：猫遗传、中文手册和任务引导（CAT-01 / GUIDE-01）

本地基线 main/29a11c8，保留未提交的原始模型参考。实现 D/d 稀释双亲遗传、父母UUID/代数持久化、黑色dd蓝灰外观、观察与配对概率。书+生鳕鱼合成16页中文手册，配套四项原版进度；FTB导出25个稳定ID任务，普通/暗黑/猫分线，不把未实现九阶Boss列为可完成任务。

验证：双加载器build及Fabric21项GameTest通过（build/cat-guide-final-validation.log），包含真实猫繁殖方法、实体NBT保存重载谱系与固定种子分布。NeoForge实际进入世界，修复新书页组件先同步后开书；中文客户端书页、进度、黑/蓝灰外观和50%预测已截图检查（build/cat-guide-chinese-client.log，art/cats/）。首次英文测试的书页未打开，不能当成功证据；修复后加入失败断言。

边界：只模拟稀释位点，图案选择是游戏近似，其他稀释纹理未新增；未验收Fabric图形客户端和猫的多人繁殖。FTB导出仍待1.21.1实际加载/完成/存档验证。1.21.1独立Java21/NeoForge21.1.265构建正在移植，不是可安装成品；禁止用26.2 JAR冒充。

用户追加要求中文与改善持刀。已切换开发客户端及两个本机实例的语言设置；保留英文翻译。第一人称缩小/下移静止握持并恢复装备过渡，第三人称保留肩部固定点、不再移植放大的MMD肩部位移；真实游戏截图在art/animation/grip-revision/，build/motion-grip-client.log通过。属于首轮修正，不代表用户已认可完整动作。

26.2实际安装实例已改名为26.2-NeoForge_26.2.0.87_miao，现有模组核对匹配。最终双端build及21项GameTest通过；已备份并安装26.2发布JAR，两端共享资源一致、测试夹具已排除，复制哈希相同。详见CAT_GUIDE_DELIVERY.json。1.21.1仍未安装。

## 2026-10-31：合成、成长、暗黑重击与原版进度（PROG-01 / PROG-02 / DARK-01 / ADV-01）

CONFIRMED：用户授权实施成长方案，并明确本次加入暗黑八阶、独立重击和原版进度引导。数值仍为可迭代 PROPOSED 原型，非最终生存平衡。

SOURCE_PRESENT：普通/暗黑保留数据的初始配方，共鸣之心与菜单，二至八阶保留身份/附魔/使用比例的升阶事务；好感每日收入账本；普通连击属性与逐阶耐久、断刃保留；暗黑八阶、可改键 G 重击（12 tick前摇、160 tick冷却、1.8倍基础伤害、普通怪12 tick眩晕及后续100 tick免疫）；中英原版进度树。心魔未实现，普通八升九仍锁定。新增共鸣之心/暗黑基础图由内置图像生成工具制作，原九阶剑图未改，暗黑八阶暂共用基础图。

VALIDATION：两端构建与 Fabric 20 项 GameTest 最近一次通过；NeoForge真实世界共鸣开关/发包升级/重放拒绝/返还通过；暗黑重击只造成一次90伤害并正确拒绝重复/冷却请求；原版进度真实授予与显示已检查。截图 `art/progression/`，日志 `build/progression-client.log`、`build/progression-final-validation.log`。实际启动 Minecraft，不将测试夹具或编译等同于全生存/多人验收。

剩余：心魔资格与Boss、完整崩溃恢复、真实双玩家同时升级、Fabric图形客户端、长期平衡、独立运行时配置、暗黑逐阶原画及专属动作。保留模型原始参考目录未提交。实现文件、边界与完整证据见 [实施记录](IMPLEMENTATION_PROGRESSION.md)。


## 2026-10-31：MOTION-03 与成长方案

新增连续挥刀前 0.75 tick 的前姿态过渡，服务端节奏和伤害不变。已启动真实 NeoForge 游戏及两个独立客户端，第二客户端经 TCP 进入同一测试世界，记录 connected=2 并保存 54 张关闭刀光的观察者截图；详见 [实际测试记录](MOTION_MULTIPLAYER_VALIDATION.md)。本机双客户端不等于公网延迟或全部姿态验收。

新增[合成、成长与数值 v2](MEOW_BLADE_PROGRESSION_PROPOSAL.md)：九阶材料/好感/耐久、保留身份的升级事务、暗黑对照与重击候选。全部新增参数为 PROPOSED，尚未改运行时配方和数值。下一批优先完善动作边缘显示与完整操作回归，再按评审后的设计接升级。


## 2026-10-31：MOTION-02

已补动作资源失败时的第一人称退出，以及界面/挖掘期间迟到确认的拦截。离线双端构建与既有共享自动检查通过；下一步游戏实测资源失败/恢复与界面中断，之后继续原有动作和多人验收。本批未启动游戏。

## 2026-09-14：真实挥刀动作初版（MOTION-01 / AUTO-05）

CONFIRMED：以 SlashBlade: Resharped `6e2a0a092fb794d7ea56fd83452869674f3ab1c7` 为可替换参考，保留本地 `78ff086` 上全部未提交工作。独立 `slashblade_baseline` 预设已导入原始 VMD/PMD 并解码为明确的 absmod_motion_v1；A3 拆成两个单次授权片段，未复制伤害/眩晕/位移回调。来源和单独许可范围见 [素材记录](../art/animation/slashblade_baseline/NOTICE.md)。

源码状态：参考动作已导入；第一人称武器位置/旋转及握持已接入；第三人称身体/手臂姿态与原持物层已接入。使用 26.2 渲染状态，不引入旧 playerAnimator。原版 swingTime 重置已从确认入口移除；沿用 attackId 去重、服务端节奏与伤害，只扩展表现时序。九阶原图、剑灵与数值保持原状。

验证：双加载器最终 build 通过（build/baseline-motion-final-build.log）；实际五片段采样、收招连续性、快照隔离与协议检查通过；Fabric 12 项 GameTest 通过（build/baseline-motion-validation.log）。实际启动 NeoForge 进入新世界，交付关闭/开启刀光、第一/第三人称、左右手、重载恢复与观察其他玩家样本的[连续截图](../art/animation/slashblade_baseline/game/preview.html)。

游戏验收仍不完整：自动视觉样本不等于真实鼠标/联网测试；其他玩家样本是本地 RemotePlayer，尚无双客户端联机验证。Fabric 客户端、全移动姿态、完整动作/刀光对齐与逐阶握持仍待检查。已有连击层数尚未接入攻速加成，快速确认测试不冒充连击系统完成。详细改动和剩余项见 [实现记录](IMPLEMENTATION_SLASHBLADE_BASELINE.md)。未提交或推送。


本轮验证完成：双加载器最终build与持续输入接续CPU检查通过（build/spirit-auto-recall-final.log）；Fabric 12项GameTest通过；实际启动NeoForge进入世界，服务端攻击意图驱动自动召回并确认原剑恢复（build/spirit-auto-recall-client.log）。该测试未模拟物理鼠标/真实客户端网络延迟；Fabric客户端和多人尚未实测。

## 2026-09-14：剑灵无敌与攻击自动收回（SPIRIT-04）

CONFIRMED：用户要求剑灵无敌，攻击自动收回。当前剑灵拒绝hurtServer伤害，包括绕过原版无敌标记的伤害；此前死亡扣罚设计不在此版本触发，不擅自删除历史设定或实现死亡惩罚。

攻击触发采用主手对应虚化剑的现有攻击输入（包括空挥，不包括挖方块）。服务端先验证包序号、槽位、维度、玩家状态、灵魂主人和有效实体，再经同一交接服务恢复原剑，之后由原有唯一攻击节奏器处理攻击。原版攻击包对虚化剑同样拦截，避免先打一次无武器伤害。虚化剑到同身份真剑的同步替换保留按住输入，其他换物/槽位仍要求松键。停止攻击不自动重新显现。

只召回同维度当前已加载的匹配剑灵；实体未加载、身份缺失或不属于玩家则不发剑、不强制加载区块。行政直接移除、跨维度、崩溃恢复和完整变形动画不属于此次伤害免疫实现。


验证完成：双加载器 build 通过（build/spirit-switch-final-build.log）；Fabric GameTest 全部11项通过（build/spirit-switch-gametest.log），包括普通右键不初始化、潜行显现/占位/交互召回、原剑数据、占槽/非主人/重复召回拒绝。NeoForge世界自动驱动切换与显示检查通过；真实鼠标网络、多玩家与Fabric客户端仍未实测。

## 2026-09-14：手动形态切换与虚化剑（SPIRIT-02）

CONFIRMED：潜行右键主手喵刀显现；潜行右键自己的剑灵召回；显现后在原槽位保留虚化剑。当前以潜行使用入口显式初始化新剑身份，已有身份缺档拒绝重新初始化。召回目标为所选主手槽位，仅接受空槽或对应身份的虚化剑，不覆盖其他物品。

SOURCE_PRESENT：共用SpiritTransformationService交接原剑，保留完整ItemStack和身份；九阶独立spectral占位物品不继承MeowBladeItem，无剑属性或连击能力。对应原剑纹理在渲染时施加40%不透明度淡粉着色，原始九张PNG不变。召回清除主人背包内同身份虚化占位并交还原剑。遗留在外部容器/掉落物中的占位仍无武器或发剑能力，也不计为实体剑副本。

保留护士酒狐模型与全部此前未提交修改。未实现自动战斗切换、渐变变身动画、跨区块远程召回或崩溃恢复闭环；不补写死亡/好感扣罚规则。本地基线78ff086；未提交或推送。详细验证见 IMPLEMENTATION_SPIRIT_SWITCH.md。


## 2026-09-14：使用用户指定护士酒狐模型（ART-02）

CONFIRMED：用户指定直接使用 art/护士酒狐女仆包。以本地 78ff086 与已有未提交修改为准；之前粉白候选外形未获确认，暂停该造型修订。

当前默认为 absmod:models/entity/nurse_wine_fox.geo.json 与 absmod:textures/entity/blade_spirit/nurse_wine_fox.png。原模型196骨骼及默认256×256贴图逐字节复制，几何/旋转/层级/逐面UV完整保留；按原包0.6比例显示。沿用Bedrock渲染路径和基础行走/看向/尾摆绑定，没有引入GeckoLib或YSM。服务端规则、剑灵身份与九阶剑图未改。

实际检查：双端 build 通过（build/nurse-fox-final-build.log），包含实际资源加载、护士骨骼绑定、姿态隔离、失败回退与恢复检查。NeoForge实际进入新测试世界，正面/侧面/背面/斜面已截图检查；资源重载前后 fallback=false、bones=196（build/nurse-fox-client.log）。测试实体为无AI静态外观样本，未验收主人跟随/行走、多实体及Fabric客户端。基础动作自动检查不能代替原包动画验收。

原包依赖的Gecko/Molang专用动作未接入；互斥表情、狐狸形态、GUI背景保留在模型中但不同时显示。来源、哈希与未确认再分发授权见 art/blade_spirit/nurse-wine-fox/NOTICE.md。未提交/推送。改动及剩余项见 [接入记录](IMPLEMENTATION_NURSE_WINE_FOX.md)。


## 2026-09-14：粉白曲面剑灵与重绘贴图（ART-02）

CONFIRMED：用户要求重绘贴图，人物不要原版方正模型。以本地 main / 8a035c5 为基线，开工前工作树干净。

本批新增原创21骨骼/2314多边面模型 blade_spirit_ethereal.geo.json、AI重绘1254×1254图集 ethereal_atlas.png；脸部、长发、裙摆、袖腿和尾巴为真实多边面曲面。Bedrock适配模块新增有限 poly_mesh 子集（索引三角/四边面），仍采用26.2模型提交路径，不依赖GeckoLib/YSM。保留旧资产/占位失败回退及服务端行为。

双加载器 build 与实际资源/法线/UV/姿态隔离/错误索引及加载恢复检查通过，日志 build/ethereal-final-build.log。浏览器正/背/斜/侧面检查（开启背面剔除）已执行，预览现在对应当前新模型。未启动Minecraft，本轮不声称游戏内光照、动画和多人验收。未提交/推送。文件清单与剩余项见 [修订记录](IMPLEMENTATION_ETHEREAL_SPIRIT.md)。


## Bedrock 渲染适配首批（2026-09-13，ART-02 / SPIRIT-CLIENT-01）

CONFIRMED：正式外观采用车万女仆 BedrockModel 同类的骨骼模型路线；不限制为原版人形＋128×64共享皮肤，不以 GeckoLib/YSM 替代。本批只改变客户端；absmod:blade_spirit、服务端身份/跟随/显现召回、伤害/好感及九阶原图保留。

SOURCE_PRESENT：独立 client-bedrock 源码适配模块、Bedrock 1.12.0 单 geometry 加载与任意父子骨骼、箱式/逐面 UV、26.2 模型提交接口；原创 10 骨骼测试模型和 128×128 PNG；行走/服务端视角驱动的转头/尾摆；缺失或损坏资源回退到旧占位模型，下次重载重新尝试。主路径不再继承 HumanoidModel。测试模型是结构验证资产，不是正式猫娘美术。

实际验证：NeoForge 首先编译通过，最终双端 build 和共享检查通过（build/bedrock-final-build.log）；CPU 检查覆盖 60 面法线/UV、层级、A/B/A 姿态交错、独立实例、错误模型/贴图回退和恢复。Fabric GameTest 服务器 10 项通过，类加载日志未见本模组 client 或 bedrock.client 类（build/bedrock-server-classload.log）。

客户端：实际启动 NeoForge，首次因项目路径单引号造成启动参数截断；已修复开发启动参数转义。重试日志确认资源加载完成及测试模型 10 骨骼成功加载（build/bedrock-client-retry.log）。只达到启动/加载检查，未进入世界观察剑灵，测试进程随后停止；不声明实体显示、真实动画、多实体或 F3+T 视觉验收通过。Fabric 客户端及 NeoForge 独立服务器本轮未运行。

main / 2e42020，保留已有未提交修改，未提交/推送。源码清单、许可证版本和剩余项见 [本批记录](IMPLEMENTATION_BEDROCK_RENDERER.md) 与 [源码依据](../client-bedrock/UPSTREAM.md)。旧预览页仍展示之前的橙模型，不是本批运行模型的证据。


## 临时切换为现成车万女仆模型（2026-09-13）

用户明确要求先使用车万女仆中的模型。当前客户端外观已切换为指定整合包内的橙（touhou_little_maid:chen），使用原配贴图，转换 29 个骨骼、304 个有效面；闭眼覆盖层暂不显示。修正 Bedrock 与当前模型的旋转方向差异，原生走路/转头继续工作；未接入车万女仆专用表情、尾巴或动作脚本。

自制粉白模型/贴图仍保留，显现/召回和存档逻辑不变。原整合包未改动。第三方来源与作者名单记录于 art/blade_spirit/BORROWED_MODEL_NOTICE.md，项目许可证未变；发布前仍需核对对应资源再分发条款。本轮未提交或推送。

检查：浏览器正背侧面预览、双加载器构建与共享检查（build/borrowed-spirit-final.log）；未启动 Minecraft，不声称客户端玩法或视觉验收完成。改动：borrowed_cat_spirit.json/png、BladeSpiritModel/Renderer、SpiritModelVerification、OBJ/预览导出脚本、双语 README 与状态记录。


## 侧视图修正（2026-09-13）

用户指出侧面诡异。本批 ART-02 调整头/躯干厚度、把悬空花饰放回太阳穴附近、后发后移，并用较平的正面五官区域避免眼睛绕到侧面。保持原图与图集。refine_spirit_model.py、模型 JSON、OBJ 和预览已更新。实际执行双加载器 build、共享几何/比例/动画检查及浏览器侧面截图检查通过；日志 build/spirit-side-validation.log，截图 build/spirit-preview-side.png。未启动 Minecraft，未提交/推送；当前仍为待打磨草模，未宣称正式美术完成。


## 最新用户要求：使用本地实际模型（2026-09-13）

已按指定整合包找到完整车万女仆模型，读取橙/三花/灵梦作比例参考，并完成 26:8 基础身高与头高、9 长度腿部的骨架修订。详见 STATUS 和 SPIRIT_PROPORTION_REFERENCES.json。下一步为游戏内动作与光照验收，不再把“没有模型文件”当作当前阻碍。


## 最新用户外观修正（2026-09-13）

CONFIRMED：上一版人物过于方正，要求参考车万女仆修改。曲面轮廓修订已接入并通过构建与浏览器检查，见 STATUS 顶部；游戏客户端验收仍待完成。


## 2026-09-13 用户指定的美术任务

CONFIRMED：按提供的粉白猫娘图制作模型并重新排布贴图。ART-02 普通模型切片已接入双端，见 STATUS 最新补充和 art/blade_spirit。待游戏内检查光照、跟随行走、穿插与多人显示；这一美术任务不改变器灵转换规则或未完成的中断恢复。


## 最新用户决定与本地执行

2026-09-12：继续开发喵娘剑灵，允许先用占位贴图，完成后提供具体美术需求，可参考车万女仆的渲染方式（CONFIRMED）。本批已完成 SPIRIT-01/02 手动闭环切片，见 [实现记录](IMPLEMENTATION_SPIRIT_PROTOTYPE.md)；下一步优先补中断恢复与客户端验收。BAL-02 的状态切片和未接入属性加成边界保持不变。


> 本地补充（2026-09-12）：输入/自动伤害、创造标签、身份存档及 Fabric 运行时检查已存在；本批继续 BAL-02 有效主命中与层数状态。属性加成尚未接入。以 [STATUS](STATUS.md) 和 [本批记录](IMPLEMENTATION_COMBO_STATE.md) 为准；下文“未实现”仅指远端快照。


> 修订：`2026-09-12.repository-progress.1` · 固定基线：`2e420203619b5d9cf0f1af7fbc5135ff8858f34f`  
> 任务状态：**READY_PROPOSED**，不是已启动/已完成的开发声明。

## 1. 本轮建议目标

先做普通喵刀“已在主手时按住攻击键连续出刀”的输入/节奏骨架；旧刀光继续复用。长按为用户明确目标，保留自定义动作间隔、具体网络协议和精确数值仍是提案。
2026-09-12 复核：远端仍为固定基线 2e42020，分支列表仅返回 main；当前没有远端新功能可以移入完成栏。本地未提交或未推送代码不可见，开工前必须核对工作树。若本地领先，应保留其实现并记录证据，不能照本表回退。

## 2. 必读与核对文件

依次读 `AGENTS.md`、`CONTRIBUTING.md`、本目录README、STATUS、CONTINUOUS_COMBAT、BALANCE和BALANCE_PROFILE。涉及长期身份时再读SPIRIT_SYSTEM。

现有入口：

```text
common/src/main/java/com/abyssredemption/absmod/item/MeowBladeStage.java
common/src/main/java/com/abyssredemption/absmod/item/MeowBladeItem.java
common/src/main/java/com/abyssredemption/absmod/command/ModCommands.java
common/src/main/java/com/abyssredemption/absmod/client/MeowSlashEffects.java
common/src/main/java/com/abyssredemption/absmod/client/SlashSwingTracker.java
26.2Fabric/src/main/java/com/abyssredemption/absmod/fabric/AbsModFabricClient.java
26.2NeoForge/src/main/java/com/abyssredemption/absmod/neoforge/AbsModNeoForgeClient.java
26.2Fabric/build.gradle
common/src/verification/java/com/abyssredemption/absmod/command/CommandVerification.java
```

实际用ModDevGradle，不重搭工程。候选22/5.0不是当前代码，当前仍7.0/-2.4。

## 3. 最小切片与检查点

### 切片A：BAL-01数据语义

设计表已存在。优先给阶段表加基础总攻速字段，并让武器/命令/说明读取同一来源。数值来自PROPOSED表，明确是测试平衡。保留ID和素材。
总伤害包含默认玩家基础值；总攻速不能直接当构造修正重复相加。`/absmod stages`若原来写死1.6须一起核对。
完成门槛：数值和tooltip/命令一致，两加载器编译；未跑游戏时保留实测TODO。

### 切片B：AUTO-01输入会话

客户端读取游戏“攻击/破坏”绑定，不硬编码鼠标编号。开始/更新/停止消息含会话与递增序号，不携带可信伤害/好感/层数。
服务端按玩家、世界、持物和可操作状态校验；界面/失焦无法直接由服务器读取，需要停止消息及超时兜底。
普通挖方块/物品使用/其他武器不被劫持。断线、换世界、切物品、死亡、旁观和输入过期终止会话。
完成门槛：能看到合法会话变化，重复/旧包不能重开或刷首刀。

### 切片C：AUTO-02唯一节奏器

按服务端游戏tick推进，保留小数余量。单击与长按同一动作预算，一tick最多一个主动作，停止和空挥不积攒多刀，低TPS不墙钟补刀。
五到六刀/秒是候选基准；稳定六刀不能无条件取整成每4tick一刀。读取含连击的属性后不要再乘一次同样加速。
每次授权建立唯一attackId；此阶段可仅调试输出，不同时执行原版攻击和自定义伤害。
完成门槛：单击、快点、松开重按不比同攻速长按更快；重复包不重复授权；数据异常安全拒绝。

## 4. 当前明确排除

不同时实现猫娘模型、好感最终阈值、进化配方、暗黑八阶、心魔、新的自动瞄准或范围伤害；不擅自改变刀光审美和资产。
AUTO-03/04没做时，不声称取消原版蓄力/高速有效命中已经完成。不得用全局无限攻速、清全局受伤时间或直接setHealth代替。
器灵处于实体形态时不能临时生成另一把剑出刀；自动召回触发仍TBD。第一批只处理已经合法装备的普通喵刀。

## 5. 后续接线

AUTO-03选择单一近战伤害入口，局部替换蓄力门槛/缩放，保留护甲/护盾/暴击条件/归属/取消事件。
AUTO-04验证目标受伤窗口、嵌套/反伤/多人/箭矢/燃烧。AUTO-05复用已有Geometry/Renderer，旧swing观察器与新attackId不能双播。
只有有效主命中才进入BAL-02叠层；六种视觉轨迹不是六段伤害。未命中可空挥但不刷Buff或共同战斗好感。

## 6. 测试与交付模板

根目录执行（属于建议执行命令，本包没有运行它们）：

```powershell
.\gradlew.bat :fabric:verifyCommands
.\gradlew.bat :fabric:build :neoforge:build
git diff --check
```

随后按CONTINUOUS_COMBAT游戏矩阵检查双端客户端/独立服务端和多人。离线调度模拟、Java检查、构建、游戏测试分开报告。

交付应写明：修改文件、实现的任务ID、仍然TODO、命令及真实结果、游戏是否启动、截图/日志位置；同步STATUS及两份README，不自动提交或推送。

## 7. 可直接给代码AI的指令

```text
以当前本地工作树为准，先读取AGENTS、CONTRIBUTING和docs/README.md。
根据docs/CURRENT_TASK.md开始最小切片：BAL-01必要前置，以及AUTO-01/AUTO-02输入/节奏骨架。
先列计划和既有实现，避免覆盖未提交改动。
保留原物品ID、奶昔、两加载器与六轨迹刀光。只操作本Mod状态，不做全局无冷却。
沿用明确标为PROPOSED的候选表，不发明未定重击、好感和Boss规则。
未接伤害/受伤窗口时明确标为调试骨架，不声称玩法完成。
按实际执行情况更新STATUS，分别记录自动检查、构建、游戏实测。
只完成最小切片，不自动提交或推送。
```

器灵并行入口仍是SPIRIT_SYSTEM第23节的身份与持久化任务，不因本单排队而被删掉或默认完成。


## 8. 本地执行后的交接记录模板 [PROPOSED]

此模板供实际编写代码的会话填写，本次没有填造结果。一次只推进一个可验收切片；不因用户说“继续”就把整个模块标为完成。

```text
记录时间：
当前分支 / HEAD：
工作树状态（是否存在未提交改动）：
任务 ID：BAL-01 / AUTO-01 / AUTO-02 / 其他已列任务
改动文件：
实现范围：
仍未接入的接口：
自动检查：命令、结果、日志位置；未运行则写 NOT_RUN
两加载器构建：命令、结果、日志位置；未运行则写 NOT_RUN
游戏验收：加载器、单机/服务器、场景、结果；未运行则写 NOT_TESTED
更新的 TODO 项及对应证据：
下一步最小任务：
是否提交 / 推送：只记录实际结果
```

验收进阶规则：
- BAL-01 的纯数据/编译结果不能证明真实攻击频率已变化。
- AUTO-01/02 的会话与节奏日志不能证明伤害已接通。
- AUTO-03/04 的实现存在但未验证时，继续保留冷却兼容与多人测试项。
- 现有六轨迹刀光不能充当上述任何服务端验收的证据。
- 不覆盖本地已有的实际测试结果；冲突时合并记录并注明不同 commit/环境。
