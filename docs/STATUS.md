# Ab's Mod 当前状态、TODO 与下一批任务

## 2026-12-25 · 0.16.0 寻踪与异界远征

从 main 的 57c0d4e 接续，仅在 1.21.1 NeoForge 21.1.265 开发，标准为 Java 21。保留原有未跟踪美术资料、存档和历史目标。用户指定的香草纪元仅供模组选择与任务编排参考。**本轮未从香草纪元引入任何贴图。** 0.16.0 与 0.15.0 发布包内全部 4,920 张 PNG 的相对路径和 SHA-256 逐项相同。测试实拍来自临时世界。数值和任务编排属于 PROPOSED。

### 实现范围

- TRAIL。`common/src/minecraft1211/java` 下的 LandmarkSearch、LandmarkTrail、LandmarkJournal、LandmarkPiece 与 LandmarkStructure，以及平台端 LandmarkTrailClient、LandmarkTrailEvents 和 LandmarkTrailPayload。副手指南针打开六境，选择、换目标和停止使用受限选择包。只接受当前玩家和固定地名，服务端核对手持物并分批寻找。坐标与最近四处记录随玩家保存，指南针不被改写。生成改到植被之后，入口按真实路径偏移旋转，新增两项进度。[入口、18 处实测与复现](LANDMARKS.md)
- HARMONY。TrailEnchantments、TrailEvents、两种附魔书配方、两种附魔和四项进度。头盔配指南针找未开宝箱，靴子配提灯和藏品缓冲落地，樱纹已有加一级生效。[配方与操作](ENCHANTMENT_LINKS.md)
- EXPEDITION / GUIDE。Expedition、ExpeditionEvents、ExpeditionJournal 与 FieldGuideItem。副手地图开 11 页个人远征图鉴。外部四模组十种目标各有独立隐藏进度，生存或冒险本人最后一击。FTB 主章 191 项，第 176–177 寻踪、178–181 行旅附魔、182–191 选做远征。原有 175 个目标的进度条件、依赖目标、位置和奖励保留。修正 FTB 无法解析的 29 个编号，并按已写明的数量修复道途收集目标。详见[兼容说明](FTB_1211.md)。正文 106 页，前三种副手图鉴互不覆盖。[实机任务页](../art/validation/0.16/field/landmark-expedition-ftb.png) · [十场详细攻略](EXPEDITIONS.md)
- BALANCE。BossPressure、BladeAttackScope、BladeComboAttributes、BlossomCombat、BlossomBowItem、BlossomStaffItem。调整首领直击倍率、满弦暗箭与单目标法术恢复，保留其他目标与枪包参数。没有额外伤害回调。[17 档数值与边界](BOSS_PRESSURE.md)
- SHADER。AuthoredCube、BedrockGeometry、BedrockPolyMesh、BladeSpiritGeometry、EffectBuffers、BladeFirstPersonMixin、GuardianWarnings 与 MeowSlashRenderer。解决 Sodium 缓存临时 UV 造成的剑灵彩噪，处理 Iris 的延迟提交与双手渲染顺序。无硬性光影依赖。[实拍与限制](SHADER_COMPATIBILITY.md)

### 本轮验证

- **构建与静态**　根 build、独立 build、workshopTest 后不带参数重建成功。Gradle 的 test 为 NO-SOURCE。`tools/quests/check_trails.py` 校验 191 项、16 个新任务、10 个选做和中英文各 773 个覆盖键。`tools/check_boss_pressure.py` 对照 17 档。两组地标模板、54 条掉落与六个联合概率、14 份美术来源和 123 个可复现文件、29 页贴图目录全部检查通过。发布包不含测试夹具、外部首领模组或光影包。
- **专服**　种子 314159、-8719、20261225 共 18 处结构的入口、地标箱及通路检查通过，第一种子重启后箱内物品相同，已结算战利品表保持清空。旧错误示例包括村屋覆盖潮汐宝箱、云杉树叶封闭雪屋入口，修复后用相同种子的全新世界复测。没有改写玩家旧区块。
- **独立客户端**　中文界面和实际 FTB Quests 2101.1.37。测试角色逐处访问、开箱、分次获得六件测试藏品，检查原有 13 项与 250 经验。关闭聊天后在手册实点，确认方向、到达、换址和停止。真实合成、铁砧、听匣 12/16 格、灯羽 2/3/4 格、樱纹和进度均通过。露羽鹤对照灾厄兽，5 次刀击、4 次射箭、8 组权杖场景通过。无外部首领时识别 0/10，四款同时安装时识别 10/10。使用实际注册实体做受控死亡和归属检查，未逐场自然探索、召唤和通关。工作间、厨房、饰品、护甲、工具和 FTB 回归通过。
- **光影**　无 Iris 对照、Iris 1.8.12 与 Sodium 0.6.13 加 Complementary Reimagined 或 Unbound r5.9.3。第一与第三人称、玻璃副手、重载、预警、弓杖、剑灵与提灯已在隔离客户端检查。Reimagined 和 Unbound 左主手分别在 40 和 60 帧上限下测挥刀、重载与预警，各 5 次确认，留存 8 张原帧。Reimagined 下另验 TaCZ 实射、开镜、换弹、检视、四种接力与 17 款重载。两组光影存在未知变量警告，原有第三方标签日志另见[接续记录](DEVELOPMENT_LOG.md)。
- **双端**　同机专服与两客户端分别开 Reimagined、Unbound，观察者和射手看到的动作分别留档。8 发合计 61.60，换弹储备减少 8，旁观不计进度。近战花庭取消射击、灵鹿协作、满包重连只补发一次及撤退均通过。[实拍及首轮差异](SHADER_COMPATIBILITY.md#同机双客户端与独立服务端)
- **双人寻踪**　ArsenalPeerClient、ArsenalPeerServer 与 TrailPeerChecks 测试源集接入 `-PtrailPeerTest`。两位客户端各自选点，访客往返下界后断线重连，主测停止路线，双方目标和历史断言通过。[双人画面](LANDMARKS.md#联机寻踪)
- **远征首场**　`-PnagaTest` 开启开发用 NagaVerification，普通二阶刀弓杖铳各自在暮色森林 4.8.3287 的自然庭院击败满血娜迦。真实花池、投钻石、跨维度、地图核心、开图、三项进度均通过。定位、移动、瞄准有辅助，材料和装备由测试程序提供。[过程](EXPEDITIONS.md#在暮色庭院验证第一场) · [消耗和时长](BOSS_PRESSURE.md#娜迦庭院二阶实测)
- **待复验**　其他光影的左主手、多人远端挥刀、多人争抢同箱、不同世界生成模组组合、手动寻址、剩余九场自然实战和四职业团队通关时间仍需后续。参见[路线图](ROADMAP_016.md)。

### 0.15.0 升级复测

在独立安装副本分别模拟四个写入点抛出异常，旧 JAR、旧章和两张语言表的哈希全部恢复。正常升级时保留额外语言条目。未测试进程强杀或断电。另用正式 JAR 打开 0.15.0 九守开发世界副本，实机确认 9/9 进度、每位首领奖励各一件、终章及 FTB 记录均保留，4 章合计 222 项。[终章截图](../art/validation/0.16/field/upgraded-guardian-finale.png) · [复测路径](DEVELOPMENT_LOG.md)。未进入玩家存档。

### FTB 读取、存盘和重开

首次测试发现 FTB Quests 2101.1.37 会把行内中文写进英文表。17 个早期任务和 12 个判定项还会被随机换号，造成 31 条前置关系丢失。双语表各 483 个键已独立提供。保留有效编号，29 个无效写法按[映射](../quest-packs/ftb-1.21.1/legacy-ids.json)固定。旧实例已生成的编号由迁移工具优先保留。道途 15 个物品数量改用 FTB 的任务计数字段，沿用原说明的目标数量。未改 DaoMod 的 JAR 或修炼规则。

- 客户端实读 222 个任务、主章 158 条前置关系、15 个数量。工作间与寻踪客户端用同一套 12 个运行依赖复测成功，新增了共鸣前置和主章显示检查。中英文分别逐项核对 483 个实际显示字段。手册和 FTB 实拍见[任务迁移与验收](FTB_1211.md)。
- 已由旧版 FTB 自动改号的开发世界使用迁移工具，原 29 个本地编号全部留存。重开后 631 条完成记录、284 条目标进度和 500 条开始记录逐项相同。这些是队伍文件的记录数，并非任务总数。没有导入个人世界。

### 交付状态

**2026-12-26 · miao 已安装，正式包复测通过。** 专用实例 `1.21.1-NeoForge_21.1.265_miao` 已装 0.16.0、主章和两张合并后的语言表。0.15.0 本体及三份旧任务文件备份在实例内 `absmod-backups/20261225-202859`。备份不含玩家世界。首次载入前请另存完整世界副本。

- **FTB 写回修正已安装**　四个章节和两张语言表已更新，六个旧文件备份在实例内 `absmod-backups/20261226-185029-ftb-900678`。按 `build/trails16/installed-locales.json` 回读六份文件后再启动独立客户端，主章 158 条前置、15 项收集数量和 483 个简中显示字段全部匹配。[安装校验与恢复](DEVELOPMENT_LOG.md)
- **联动范围**　只额外加入暮色森林 4.8.3287、灾变 3.33 和 Lionfish API 3.1，保留 Curios 9.6.0。实际 13 个 JAR 与测试清单逐个核对。未安装新生魔艺、神秘学、测试光影组件或整合包内容。发布包仍可独立使用。见[依赖哈希](RELEASE_1211.json)和[交接命令](DEVELOPMENT_LOG.md)。
- **八场远征**　与玩家相同的组合在独立世界中识别 8/10。FTB 主章 182–189 对应暮色与灾变，190–191 可跳过。受控击杀和任务记录通过，除娜迦外，另外七场的完整自然实战待测。[本次手册实拍](../art/validation/0.16/field/expeditions-forest-cataclysm.png)与[中文任务页](../art/validation/0.16/field/expedition-first-zh-cn.png)、[英文任务页](../art/validation/0.16/field/expedition-first-en-us.png)均已保存，本轮共 48 张。
- **装后复测**　直接从实际安装目录复制 13 个 JAR 与 FTB 配置到独立环境，用正式包读 0.15.0 九守开发存档副本。9/9、终章、每位奖励各一件、主章 191 项、四章共 222 项均通过，客户端正常退出。未打开玩家存档或通过 PCL 启动。FTB 可选实体图标、灾变部分字幕和森罗物语两个联动标签仍有日志报错，实测边界见[接续日志](DEVELOPMENT_LOG.md)。

## 2026-12-25 · 六境拾珍、樱境九守与织霞铳 0.15.0（1.21.1 NeoForge）

本轮从 main 的 7acad2a 开始，保留原有两份未跟踪美术目录、九阶实剑原画、DaoMod 与 26.x。新内容只在活动工程。开发接续见[长期日志](DEVELOPMENT_LOG.md)，玩法见[玩家路线图](PLAYER_GUIDE.md)。九守维度与九阶对应、不同群系随机建筑、四职业分工为 CONFIRMED。伤害、节奏、掉落率、生成密度和收藏奖励数值为 PROPOSED。

### 新增与调整

- PETAL-WEAPON / PETAL-ART。common 的 Petalweaver 与 NeoForge 的 neoforge/arsenal、客户端骨架、TaCZ 配方和资源、runtime-mods.json、build.gradle。两张粉白与月紫主图，曲面枪体、圆角方镜、较大弹匣、检视与装填。新增 8 个原创音效。TaCZ 1.2.0-hotfix2 单独安装，关闭联动时保留三职业与九守。参见[四职业与实拍](PETALWEAVER.md)。
- ROLE-RELAY / ROLE-GUIDE。刀客近战、满弦单发、术士控场、枪手高频，短窗内切武器攻击同一敌怪触发个人接力。正文 62–66、89–99 页，FTB 第 125–149 项。武器命中走服务端事件。
- GUARDIAN-9 / GUARDIAN-RITUAL。common 的 boss、client/boss、徽记物品，NeoForge 注册、事件、奖励持久化与预警。按主世界四位、下界三位、末地两位配置，夜唤灵鹿、半血连招、倒计时和离场收束。各阶仪式与奖励见[九守与截图](GUARDIANS.md)。
- GUARDIAN-REWARD / GUARDIAN-COOP / GUARDIAN-GUIDE。个人参与和胜利、满包暂存、九胜缩短徽记冷却。副手樱晶打开 13 页九守图鉴，FTB 第 150–162 项。副手空着看 100 页正文，潜行打开猫咪收藏。
- LANDMARK-WORLD。common 的 landmark、FieldGuideItem、NeoForge 的 AbsModNeoForge 与 ModItems。六份 3955 结构 NBT、worldgen/structure、structure_set 与群系标签。原版结构起点、随机朝向和旋转存档，门前高差筛选与地基下延。建筑生成器、脚本与图库见[六境](LANDMARKS.md)。
- LANDMARK-LOOT / LANDMARK-GUIDE。六份 loot_table/chests/landmarks、六件原创新图、六次到访与六件收藏及总收藏进度。副手指南针打开 8 页六境图鉴。FTB 第 163–175 项。语言、描述和图鉴同步。六箱共有 54 项概率与数量规则，见[逐箱数据](LANDMARK_LOOT.md)。
- ART-CATALOG / HANDOFF。tools/art 下的装配与校验工具、art 下的原图与生成清单、[按文件重绘索引](TEXTURE_REPAINT.md)和[图集 UV 工作台](ART_WORKFLOW.md)。本批内置生成工具没有提供具体模型版本，旧素材来源按证据区分。两份 README、开发规格、安装说明、FTB 导出、AGENTS 与本日志同步。

### 已执行的自动检查和实机验证

- 构建与回归。根 build、活动工程 runClient -PworkshopTest、无测试参数的活动 build、git diff --check 和暂存检查。工坊、厨房、Curios、9 件锻造升级、33 种厨具加工、玻璃掉落及三件饰品兑换均在游戏中通过。FTB 实际载入双语、四章 206 项（175+31），原主章前 124 项结构和 ID 保留。版本语言表 686 对键及格式参数一致。
- 资源。逐文件核对正式 JAR 中的 4,920 个 PNG、4,847 种字节内容和 28 组索引。独立临时目录从 14 份原稿重导出 123 个文件，含 27 张装配 PNG，结果一致。主机记录见 tools/art/verify_sources.py 与 texture_inventory.py。哈希检查不代表逐张视觉验收。
- 战斗与多人。在 0.14.0 存档副本验证两个枪台、换物拦截、17 阶制作、68 个职业武器提示、开火与重载、重新进入保留余弹和配件。灵鹿客户端 320 生命同场记录刀、枪、弓、杖四类命中，祝福 160 刻、冷却 600 刻。独立本地服和两客户端跑过 8 发射击、竞技场拦截、旁观无奖励、半血后参战、满包重连补一件及全员离开。未模拟公网延迟。
- 九守。无 TaCZ 的专服加载 9 类实体与奖励，验证 4/3/2、跳过 21 个联动进度和两个配方，并检查 150,907 个竞技场位置。无 TaCZ 客户端完成九场。带 TaCZ 客户端按同阶普通杖完成九场脚本移位测试，含最低粒子下 18 次地面预警、个人九胜、FTB 终章、图鉴和冷却，保留 70 张截图与 1,119 帧精选片段。独立超时试验跳过前 5,958 刻后，在第 6,000 刻确认清场不重复发奖。[倒计时](../art/guardians/validation/countdown.png) · [超时](../art/guardians/validation/timeout.png)
- 六境。两个建筑生成器 --check、check_loot.py、普通世界专服种子 20261225 自然定位与开箱、保存退出和重启均通过。6 万次原版战利品抽取中藏品 20,965 次、香薰 6,003 次、二者同时出现 2,078 次。简中客户端打开六箱、点击图鉴与 FTB，13 项全部登记。收藏测试逐次提供每件样品并移走前一件，确认 250 经验，重复集齐不重复发放。地标间用测试传送移动，未验证全程生存赶路。剧情战斗、多人及无依赖测试与本轮最终包复核属于不同测试场次。
- GUARDIAN-WALK。无附魔走位通过前八守，第九场落败。保护 IV 测试第一次通关时漏拍两张常态照，修复测试端取景窗口后重新完成整轮。发布包完整通过 9 场场内按键走位、70 张截图断言及全套任务、奖励和超时检查。见[走位数据和复核步骤](DEVELOPMENT_LOG.md)。
- 安装与回读。实际发布包 SHA-256 为 `cda7a75ac5b5366c38ccef02b4100036369038cdaef2d27322ad4a36c722a4bd`。已在 1.21.1-NeoForge_21.1.265_miao 更新 Ab’s Mod、TaCZ 1.2.0-hotfix2、FTB 主章及双语文件。旧包和三份配置备份至实例内 `absmod-backups/20261225-173507`。安装后重新读取五个文件核对哈希。原有 124 项任务及原有 DaoMod 文件保留。用安装目录中的实际 JAR、依赖和任务配置启动独立客户端副本，确认九胜、终章、九件奖励和 175 项 FTB 主章，见[任务界面](../art/guardians/validation/quest-map.png)。未直接启动 PCL2 中玩家的正式世界。
- 仍需关注。Carry On 与森罗厨具的既有可选标签日志仍见缺失引用。多种子密度、极端山崖、自定义地形、多人同时开同一箱、全职业跨装备强度与公网延迟尚无完整覆盖。测试客户端、服务器所在目录均为独立副本。

## 2026-12-25 · 花影剑卫 0.14.0（1.21.1 NeoForge）

基线为本地 main 的 0ea036a。保留两份未跟踪美术目录、DaoMod 原包和历史版本。见[花庭玩法和五张客户端截图](CHERRY_GARDEN.md#客户端实拍)。

- COURT-CAST。活动 common 新增 `GardenGuide`、`TrialGuard`、`CourtRenderer`，NeoForge 注册实体、属性和客户端渲染器。两种独立实体分别为 `absmod:garden_guide` 和 `absmod:trial_guard`。由 `tools/art/garden_cast.py` 生成两份 Bedrock 1.12.0 几何和独立 160×160 图集，132 与 127 个部件。实拍检查了花簪、提灯、白狐面甲、长刀、蓄势与收势。横扫首轮出现身体转向滞后，已同步锁定方向并复拍。
- COURT-MIGRATE。仅替换花庭中旧固定 UUID 的引路人，清理带个人归属标记的旧试炼尸壳。读取 0.13.0 副本与升级后的实体区块，旧位置由一个村民变为一个引路人，UUID 未变。重开检查原修为、引路人唯一性、无重复发放、无关村民可生成和旧守卫清理。原存档没有参与测试。
- COURT-DUEL / DAO-SPAR。更新 `GardenDuel`、`GardenPath`、`DuelEvents`、`DaoCultivationMixin`。玩家完成实际蒲团修炼后可参与进阶切磋。简体中文开发客户端与真实 DaoMod 1.0.0 联动，试炼与进阶守卫均保留 AI 和全生命。测试脚本以钻石剑分别攻击四次、六次，验证守卫命中、侧移躲直斩、后撤躲横扫、背包满时保留赠灯、重复交谈防重领、再次挑战和离场清理。攻击和走位由脚本控制，部分定位使用传送。未做从零生存平衡验收。
- COURT-GUIDE。更新 `FieldGuideItem`、两种语言、三项进度、FTB 主章及配套规格。手册 88 页，主章 124 项，另有原 DaoMod 31 项。旧 121 项 ID、依赖、任务判定和奖励不变。四章实际加载 155 项，新增三项均按 FTB 队伍记录确认完成。
- 运行记录。开发客户端 `GardenVerification`、旧版副本重开、花门、心镜、首领贴地、光照与保护测试通过。未装 DaoMod 的独立服校验 150907 个模板位置，`CourtOwnershipVerification` 用两个服务器模拟身份检查各自的攻击权限与跨场伤害拦截。未作两台真实客户端联机验收。第三方厨具可选条目缺失的既有标签日志仍存在。记录在本机 `build/spring/court3.log`、`court-migration.log`、`court-reopen.log`、`court-server.log`、`court-arena.log`。
- 交付。根项目 build、活动项目工坊客户端回归及最终 build 均通过。正式包 996 个 JSON、CRC、旧资源、角色模型与图集、全部中英手册页面和测试类排除检查通过。PCL2 `1.21.1-NeoForge_21.1.265_miao` 实例的 JAR、任务主章与双语文件共四份已回读，旧版四份文件备份到实例 `absmod-backups/20261225-135938`。DaoMod 与三章道途任务的哈希保持原值。JAR SHA-256 为 `6009b11b17a8e0dc2462f5b86fa8a877f45dce97c369acdd021b4d3a6e5798e0`。未启动安装后的 PCL2 实例。

## 2026-12-25 · 花庭入道 0.13.0（1.21.1 NeoForge）

基于本地 main 的 814930d，保留未跟踪的两份美术目录与历史构建。玩法、PROPOSED 数值、DaoMod 来源和五张实拍见[花庭入道](CHERRY_GARDEN.md)。

- GARDEN-ORE / GARDEN-SCENT / GARDEN-TREE。新增活动 common 下的 `garden/`、NeoForge 的 `CherryGarden`、原版配方、战利品、矿脉配置、方块模型与像素贴图。普通樱花苗每棵额外抽取 1/520。巨樱以 26280 个世界刻为期限，成熟受阻保留树苗。樱花斧砍樱木免耗，六种花香可手持扩散或放入香薰机。
- DUEL-MELEE / DAO-ENTRY。新增 `DuelEvents`、`FinisherPayload`、`FinisherMotion` 与 DaoMod 可选 Mixin，接入玩家手臂与武器动作。个人试炼用原版村民、尸壳做引路人与守卫。RMB 是本版的引路人名字。击杀确认触发纯表现动作。修仙使用原 DaoMod 1.0.0。实测首次下座曾在上游的移除事件递归崩溃，现仅在带道途座位标记的盔甲架上延后清理，复测通过。
- GARDEN-GUIDE。更新 `FieldGuideItem`、中英文语言、两份 README、FTB 1.21.1 包、十项进度与各夹具的任务总数。保留原 111 条任务，主章增至 121 项。三章道途共 31 项，修复原 ID 自动重分配问题。手册共 85 页。根据 DaoMod 的模型 UV 补充 `src/main/compat/dao_faces.json`，在资源处理时生成 36 份 FTB 头像配置。重跑未再报告头像配置缺失。
- GARDEN-SAVE。使用 0.12.0 世界副本启动简体中文客户端，升级前 ZIP 共 80 项，CRC 读回通过，旧标记仍为 0.12.0，副本更新到 0.13.0，保留格式 1。退出重开保留巨树、香薰机余时和修为。再移除副本中本模组的入道标记，原 DaoMod 修为仍在，另起进程恢复入道资格。证据为本地 `build/spring/` 中 garden6、legacy、recovered 日志。
- 游戏测试。独立服未装 DaoMod，种子 20261125 的 59 个新生成候选区块内发现 1179 个樱花矿方块、383 个玫瑰金矿方块与天然温泉。客户端实装 DaoMod 及 FTB，读取四章 152 项。夹具在第 1112 次真实叶片战利品调用中同时取到普通和额外树苗，检查了两种矿石基础掉落、樱木与橡木耐久区别、手持和机器增益、拒绝重复添香、返瓶、骨粉无效、阻挡保护、成树、弓箭与权杖拦截、个人守卫、近战处决、满包保留奖励及单次领取。新增十个任务均由 FTB 队伍完成记录核对。实际坐蒲团修为增加 2，下座后空座清理通过。
- 回归与交付。花门、虚空救回、凋灵落地、心镜、重开返程和旋转门框夹具通过。根项目 build、活动项目 `runClient -PworkshopTest` 与最终 build 通过（工坊、饰品、33 种厨具外观与九件锻造升级）。正式包读取 989 个 JSON、CRC、既有资源保留和验证类排除检查通过。SHA-256 为 `d10c15342bb1eb98142a5277258366bf8ec818c1c202939953746575bfc75c6e`。已安装至 PCL2 的 `1.21.1-NeoForge_21.1.265_miao`，原 DaoMod JAR 单独安装。两份 JAR、四章与双语任务文件共 8 份均已回读验证。旧 JAR、原章节与原中文语言文件在实例 `absmod-backups/20261225-133305`，未打开玩家的原存档。
- 边界。测试在开发客户端及独立服执行，未启动安装后的 PCL 实例。夹具调整了测试树苗截止刻和守卫生命值并关闭守卫 AI，未原速等满 1314 秒，未验收完整生存平衡、双人并发、真实宗门老档与所有自定义技能。未逐张目测 36 个头像。森罗物语提供的 Carry On 和厨具标签仍有可选条目缺失日志，未修改第三方模组。

## 2026-11-26 · 樱月试炼花庭 0.12.0（1.21.1 NeoForge）

- ARENA-SANCTUM。依玩家确认移除看台，并采用淡粉浪漫花庭设计。核对《灾变》焰魔竞技场的八个结构模板与生成偏移，保留入场中轴、开阔战斗区及祭坛定位关系。v16 混合场景布局方案记录在 `tools/arena/moon_garden.scene.json`，`tools/arena/moon_garden.py` 分三次完成剪影、花木水面与樱林。北端的弦月立在浅池边，月尖悬星，花枝垂灯，南端为交叠的垂灯樱门，西侧为可涉入的浅溪及两处踏石。两朵五瓣樱花朝向场内，另两处为低矮花苞。浅溪有专属群系水色及疏密相间的粉花。东侧三株树整体下降七格。[花庭说明与实景](CHERRY_ARENA.md)
- ARENA-MIGRATE。保存 0.11.2 原投影，导出器将其实际占位纳入清理。旧观景建筑和环绕赛场的六层观众席清除，旧版的 996 块楼梯方块在新模板中降至 0。新场 55,984 块非空气方块，含 395 格源水，中央半径 34 格的 3,625 格素面樱木及南门、心镜坐标沿用旧版。三次几何范围检查通过，最终投影格式有效。混合景观检查得 88 分（目标 70），整栋房屋用的通用建筑检查得 69 分（目标 72）。
- ARENA-LIGHT。客户端复现了旧观景建筑拆除后的阴影，西侧露天位置（−46, 71, 11）的客户端和服务端天空光都为 0。`CherryArena.java` 将原战场半径 34 格的检查扩展到整座花庭，在每列最高表面上方采样，并将修复后的光照发给已接收该区块的玩家。
- ARENA-PLAY。使用两份已经生成 0.11.2 看台的独立存档副本。独立服比对全部 150,907 个模板位置、40 个方块状态，检查原观景厅拆除、花溪、两朵花蕊、枝下提灯及月尖垂星。简体中文客户端已实际启动，检查入场、心镜出战与受伤、首领贴地、离开战场、虚空救回、场地保护和两项 FTB 任务。重开该旧档副本后，通过个人入口返程、旋转花门和备用出生点检查。本次未组织多人同场测试。全景拍摄前，客户端已逐列确认 9,477 处最高表面上方天空光为 15。两份存档保存后回读，旧观景厅均为空气，心镜与花门原址正确，7,984 个无遮挡地面位置的天空光全为 15。花庭全景、入口、花溪、弦月、五瓣花及试炼等七张 1080×700 原始实机截图见建筑文档。
- ARENA-GUIDE。中英手册第 76 页、FTB 入场任务、双语 README、建筑与美术说明改为花门、心镜、弦月花池和踏石路线。弦月是方位标记，试炼用自己的普通八阶原剑在原心镜开启。111 项任务中仅修改入场说明。
- ARENA-DELIVERY。工坊实机回归、根项目及活动子项目构建通过。已备份并安装到指定 PCL2 1.21.1 实例，回读核对发布 JAR、FTB 章节与中文翻译。JAR SHA-256 为 `617b12649918871f716030b69e670017d5764b8dce0ae5e13e04b741a8e047ab`，原件保存在 `absmod-backups/20261126-085921`。实机测试使用开发实例和旧档副本。

## 2026-11-25 · 北侧观景厅与东樱庭 0.11.2（1.21.1 NeoForge）

- ARENA-PAVILION。截图中的北廊改成两层错落的弧形观景厅，浅石英挑檐沿看台展开，木色窗框、后衬陶面和东端遮阳格栅形成深浅。东端六级楼梯通向上层露台。三重南门、西侧锯齿顶和素面赛场沿用原几何。[路线与实景](CHERRY_ARENA.md)
- ARENA-GROVE。新投影和结构模板由 `tools/arena/pavilion_garden.py` 分场地骨架、观景厅装修和枝梢树冠三次局部修改。斜樱、双干樱和垂樱各有独立分叉路径，木质骨架分别有 65、86、74 块，共 1,027 块永久樱叶。按面相邻遍历，三株树木叶各自连通，彼此留空。全场 76,666 个非空气方块，粉色混凝土为 0，中央 3,625 格均为樱木板。三次局部范围检查与最终投影格式校验通过。
- ARENA-GUIDE。手册第 76 页、中英 README、美术说明、FTB 入场任务更新了登台路线与树形。111 个任务逐项对照旧版，仅入场任务的说明变化。保留 0.11.1 投影供导出器计算旧建筑清理范围。
- ARENA-PLAY。首轮实景检查后减薄露台栏杆、加入座席与种植槽，拉长斜樱的侧枝并加深垂樱的外缘。最终版本使用另一份已生成 0.11.1 场馆的存档副本，在简体中文客户端进入世界并保存七张原始截图。已通过花门、首领贴地、心镜战斗、虚空救回与两个 FTB 任务检查，重开后通过返程与备用出生点检查。独立服务器在另一个旧档副本逐项比对 148,790 个位置和 35 个状态，检查六级楼梯净高、三套枝干分离及整片树冠连通。两份存档回读均确认旧屋顶端和旧窗框已清除，花门、心镜在位，3,625 个露天战场位置取得完整天空光。本次未组织多人同场验收。
- ARENA-DELIVERY。工坊回归客户端、根项目与独立子项目构建通过。已安装到指定 PCL2 1.21.1 实例，发布 JAR 和两份任务文件均已回读校验。0.11.2 JAR SHA-256 为 `958f624276653a7d86d0d950e036f643e7349975fc956cd869b0f2ce6354b1f9`，旧文件备份于 `absmod-backups/20261125-235912`。

## 2026-11-25 · 樱花竞技场四面看台 0.11.1（1.21.1 NeoForge）

- ARENA-GALLERIES。圆场台基、六层看台及中央 3,625 格素面樱木地板沿用 0.11.0。新增 `tools/arena/gallery_details.py` 的饰面和建筑两次修整，更新可编辑投影与游戏结构模板。全馆 76,183 个非空气方块，粉色混凝土由上一版 3,272 块降至 0 块。南门三重拱、东侧樱庭、北侧椭圆窗折顶观景廊、西侧锯齿形玻璃采光棚分别建立轮廓。[建筑与六张实机截图](CHERRY_ARENA.md)
- ARENA-MIGRATE。保留 0.11.0 投影，导出器按各旧版的实际建筑占位清理。客户端与独立服均用已生成旧圆场的存档副本升级。独立服逐项比对 146,742 个放置位置和 27 个状态，核对四面地标、地板与场地保护。保存后读回两份区块，旧棚板（−43, 81, −17）由粉色混凝土变为空气，花门和心镜在原坐标，战场上方 3,625/3,625 格天空光均为 15。
- ARENA-PLAY。简体中文客户端实测入场、跌落救回、场地保护、飞行首领落地、心镜战斗、两个竞技场 FTB 任务、重开后的个人返程与安全落点回退。更新两种语言手册第 76 页、FTB 入场任务、中英 README、建筑与美术说明。逐项对照旧版的 111 项任务，仅入场说明变化。此次未组织多人对战。
- ARENA-DELIVERY。工坊回归客户端、根构建和活动子项目构建均通过。第二份独立的旧档升级后再次运行客户端战斗、光照与 FTB 校验并重拍俯视屋面。已把 `absmod-neoforge-0.11.1+1.21.1.jar` 和两份 FTB 文件安装到指定的 PCL2 1.21.1 实例并回读校验。发布包 SHA-256 为 `a7bb5770dd6583182a45a9f4f70b4b8b0b9e931d272ec402971c72f7b4de5b30`，旧文件备份于 `absmod-backups/20261125-221927`。

## 2026-11-25 · 圆形现代樱花竞技场 0.11.0（1.21.1 NeoForge）

- ARENA-ROUND。按用户确认的圆形、浅色屋顶、现代风格和素色中央地面重建。tools/arena/design.py、投影及原生模板现在生成直径 111 格的圆形场馆。实际建筑 111×111×27，共 75,154 个非空气方块。六层看台有分段椅背与放射状阶梯，樱粉悬挑雨棚配白色承重肋和粉色玻璃采光带，南侧为入场通道，北侧为玻璃观赛席。自动遍历确认半径 34 格内全部 3,625 格地面都是樱花木板。按俯视每列最上方方块统计，9,681 列里使用粉色或樱木材料的从 258 列增至 7,697 列（79.5%），主要为运动地板、棚面、天窗和座椅。[制作说明](CHERRY_ARENA.md)
- ARENA-MIGRATE。tools/arena/export_template.py 读入逐字节保存的 0.10.0 原投影，覆盖旧版实际占位，同时处理 0.9.0 原址和运行时花门、心镜。手册第 76 页及 FTB 入场任务改为新路线。111 个任务的前置、目标及 ID 已与上一版逐项比对。
- ARENA-LIGHT。首轮旧档实机截图显示场内有暗斑。读回存档发现露天战场上方 3,625 个位置中只有 3,276 个取得完整天空光。CherryArena 在放置后为场地覆盖的区块重算天空光源并交回原版光照系统传播。初步修正后的重复升级仍遇到异步光照残留。现于有玩家时定期检查已加载的战场列，发现异常才交回原版光照系统重新传播，完成后将受影响区段发送给正在观察的客户端并标记区块需保存。最终粉色场馆在两份独立的 0.10.0 副本连续通过，保存后回读两份存档，战场上方均为 3,625/3,625 格完整天空光。客户端实际验证传送、场地保护、虚空救回、飞行首领贴地和心镜试炼。[圆场全景](../art/cherry_arena/round-court.png) · [南门入场](../art/cherry_arena/round-entry.png) · [看台近景](../art/cherry_arena/round-stands.png)
- ARENA-VERIFY。NeoForge 21.1.265 独立服在 0.10.0 副本逐项比对 143,461 个模板位置和 24 个状态。四座旧角楼柱轴从台基到屋顶均为空气。客户端重启并重开存档，确认个人返程和失去安全门时的主世界出生点回退。旧档区块读回确认场心为樱花木板，花门及心镜在原位。工坊回归客户端通过。此次游戏验收使用简体中文开发实例；没有组织多人团战。
- ARENA-DELIVERY。根构建与 1.21.1 子项目构建通过。发布 JAR 与两份 FTB 文件已安装到指定 PCL2 1.21.1 实例，回读哈希与发布文件一致。`absmod-neoforge-0.11.0+1.21.1.jar` 的 SHA-256 为 `41166f06b14acb567f2cad743960416b37d97ca2f20f533ab2b9cd390705e45a`，旧版及任务文件已备份至实例内 `absmod-backups/20261125-215325`。

## 2026-11-25 · 樱花大竞技场 0.10.0（1.21.1 NeoForge）

- ARENA-EXPAND。参照《灾变》焰魔竞技场的上下层与《暮色森林》娜迦庭院的围墙、绿篱端柱，重做 tools/arena/design.py、可编辑投影及 1.21.1 原生模板。投影 113×113×38，100,802 个非空气方块，中心地面保持平整。新增五层看台、南门楼、北侧双檐正殿、东西鼓台与观景亭、四角灯楼和带绿篱的回廊。[布局与参照原档](CHERRY_ARENA.md)
- ARENA-MIGRATE。CherryArena 和 MirrorEchoEntity 将固定场战斗范围扩大至半径 34 格。心镜仍在原址。导出器把旧版建筑范围内需清除的空气显式写入模板，南出口移至 z=47，出生台移至 z=38。服务端在已生成竞技场的 0.9.0 存档中逐格核对 127,212 个位置、39 个方块状态和整个战斗圆的地面及净空。保存后从区块文件读回，旧门和北亭屋脊均为空气，心镜保留，新出口为樱花门。
- ARENA-GUIDE。中英手册第 60、76 页、FTB 心镜和竞技场任务已同步。111 个任务的 ID、前置、任务目标、奖励与位置逐项对照旧版一致。
- ARENA-PLAY。简体中文客户端使用 0.9.0 旧世界的独立副本，真实点亮并穿过花门，验证凋灵入场、凋灵及末影龙贴地、34 格边界对凋灵生效、玩家拆建和爆炸保护、虚空救回。普通八阶剑开启心镜，近身横斩实际扣血，退到距场心 22 格时挑战继续，退到 37 格后结束。读取 FTB 章节并检查已有两项任务完成状态。首轮实机看图后，补上北殿花纹屏、角楼灯窗和 84 处屋角整瓦，对最终版重新拍摄[全景](../art/cherry_arena/grand-court.png)、[入场](../art/cherry_arena/grand-entry.png)和[东侧看台](../art/cherry_arena/grand-gallery.png)。本轮未组织多人团战或加载第三方首领。
- ARENA-RETURN。重启客户端并重开同一个存档，确认人在竞技场，穿过新版南门成功回到个人来时门。随后重新点亮转向的省角门，确认失去安全落脚点时返回主世界出生点。工坊回归客户端通过厨房、工具、护甲、饰品、FTB 和桌游检查。
- ARENA-DELIVERY。最终独立服在 0.9.0 副本返回 `ARENA_DEDICATED_TEMPLATE_PASS cells=127212 palette=39`。根构建及 1.21.1 子项目构建通过。校验发布 JAR 的模板内容、旧资源保留及测试夹具排除，安装至指定 1.21.1 PCL2 实例，回读 JAR 与两份 FTB 文件哈希一致。JAR SHA-256 为 `249d059cbdbf3cf9b595e44a0eb019bd7595cd703eedecf0d5fbf1b7091baa6f`，实例内旧文件备份在 `absmod-backups/20261125-210941`。游戏验收使用隔离开发实例中的旧档副本。

## 2026-11-25 · 樱花竞技场 0.9.0（1.21.1 NeoForge）

- ARENA-ART。使用 Minecraft Litematica Architect v16 的阶段骨架、审批、逐层细化和有边界的局部修整。六视图确认南门、北亭、两侧看台和中央净空。初稿通用建筑评分 69/72，改进北亭台阶屋面、木衬层和场心铺装后最终为 74/72，二进制验证 VALID。设计脚本与投影在 tools/arena、art/cherry_arena；1.21.1 加载原生结构模板。[实机俯视](../art/cherry_arena/cherry-arena-court.png) · [出生台视角](../art/cherry_arena/cherry-arena-entry.png)
- ARENA-WORLD。CherryArena、CherryPortalBlock、ArenaEvents 和维度资源接入空地层维度、两轴樱花门、按玩家保存的回程位置、场内出生台与虚空救回。ArenaChunkMixin、ArenaLevelMixin 与平台事件拦截拆建、爆炸和方块掉落。北侧心镜复用既有八阶原剑资格。首领在服务端实体 tick 前后被限制于地面战区。
- ARENA-TEST。中文客户端打开 0.8.0 世界副本并实际触发花门和跨维度。验证拆框熄灭、四个远端区块全空、场内玩家拆除被拒、原始方块读写保护、TNT 爆炸、落下救回、凋灵穿门及受伤、AI 启用的末影龙和凋灵落地，持绑定八阶原剑开启心魔后，地面横斩实际扣血。另起客户端进程在场内重登，走南门回原门，再验证另一朝向、缺边拒绝、可省四角、目的地缺少落脚地时回主世界出生点。两项新 FTB 任务在世界内完成。证据为 arena-verified 与 arena-verified-return。
- ARENA-SERVER。独立 NeoForge 服务器按 1.21.1 注册表回读模板的 27 个调色板条目，逐一比对实际维度中 12,338 个建筑方块及其状态，并核验场外虚空。证据为 arena-server 中的 ARENA_DEDICATED_TEMPLATE_PASS。常规 Boss 标签和实体自带服务端血条的识别路径已实现，外部模组的专有飞行阶段、自定义血条以及真实双客户端同场仍待对应实例验证。
- GUIDE。中英文手册新增 75–76 页，原版进度和 1.21.1 FTB 章节新增「花门启程」「踏入樱花竞技场」，原 109 项任务与既有 ID 保留，共 111 项。[建门、对战和返回说明](CHERRY_ARENA.md)
- 交付。工坊和玫瑰金客户端回归通过，根项目、活动子项目构建与正式包资源检查通过。安装至指定 PCL 1.21.1 实例后回读校验 JAR 和两份 FTB 配置。JAR SHA-256 为 ae655fbe8016231811524dbcc17cbaad57d6a12a65d62e766dfbb1b4d581fc8e。旧包及配置保存在该实例 absmod-backups/20261125-200254。游戏实测使用独立的测试世界副本。

## 2026-11-25 · 1.21.1 樱花果园、料理与温泉 0.8.0

- ORCHARD。CherryLeafFruitingMixin 与 HangingCherriesBlock 让原版樱花叶在合适的位置挂果。额外掉花由 NeoForge 掉落修饰器处理。天然果枝和用香樱花种下的果枝共用四期生长与右键采收，采后可再长。成熟露樱桃的方块表面与物品取自同一套浅粉贴图。
- KITCHEN。CherryOrchard、BlossomDrinkItem 与四份料理配方加入淡粉蜜茶、玫瑰粉果饮、樱花团子和春樱果挞。游戏客户端从实际加载的六种物品模型取图，并绘制四个年龄对应的方块模型。[游戏内配色与果期](../art/cherry_orchard/orchard-pink-kitchen.png)
- SPRING。BlossomSpringFeature 生成樱花树林浅泉，BlossomSpringBlock 支持家用樱泉石。入浴获得生命恢复 I、抗性提升 I。BladeSpiritEntity、BladeAffection 和 BladeGrowthStore 按剑魂及主世界日历记录连续同泡奖励。旧记录缺少共浴字段时从未领取开始。首版时长、掉率与好感数值见[果园规格](CHERRY_ORCHARD.md)。
- GUIDE。观察手册第 69–74 页、原版进度和 1.21.1 FTB 章节同步。原有 101 项任务保留，新加 8 项，涵盖采花、采果、制作四种料理、入浴及与自己的剑灵同泡。
- 中文客户端实测。0.7.0 世界副本在集成服升级，归档中的 35 个文件共 11,074,576 字节，与启动前原件逐项相同。OrchardVerification 通过真实掉落表、配方管理器、方块及物品交互验证掉花与树苗共存，剪刀、精准采集和放置叶除外，挂果、骨粉、采后再生、食用与返瓶均通过。测试直接推进随机刻。检查了干岸、断开的对角水、离水中断、连续同泡、两项状态和八个新增 FTB 任务的完成记录。另起游戏进程读回未熟果枝及共浴记录，同日重泡不重复领取，次日可再得 1 点。证据为 orchard-accepted、orchard-pink-reopen、orchard-pink。
- 天然生成实测。SpringGenerationVerification 启动 NeoForge 独立服，在种子 20261125 的普通主世界检查到樱花树林天然樱泉石（-2591，110，3114）及完整九格水源；客户端打开该服世界副本拍摄池面、蒸汽与花岸。此批尚未统计多种子的密度和自然等待采收时长。[自然温泉实景](../art/cherry_orchard/natural-blossom-spring.png)
- 交付。原工坊客户端回归通过（ROSE_WORKSHOP_CLIENT_PASS、ROSE_ALLOY_CLIENT_PASS）。根项目和活动子项目正式构建通过，发布包已验 CRC、资源清单和测试类排除。已安装至指定 PCL 1.21.1 实例，JAR 及两份 FTB 配置的副本哈希均已回读确认。JAR 的 SHA-256 为 9d0e4108273cd8c7c8e07e146ee953ff674172636c87f142663d182fe732ac2d，旧 JAR 和任务配置位于该实例 absmod-backups/20261125-191633。本轮 Minecraft 运行验收使用独立开发实例。

## 2026-11-23 · 1.21.1 樱花职业、随身提灯与存档升级 0.7.0

- SAVE-UPGRADE。WorldUpgradeMixin 在同一份已上锁的世界首次读模组数据、原版恢复或首次写入元数据前保护原档。WorldUpgradeBackup 完整归档包括两个 level.dat、维度、区域、玩家、模组数据与 FTB 队伍，并逐项回读校验。WorldUpgrade 在取得注册表后校验旧剑魂、交接、成长和猫咪账本，再原子写入格式／发行版本。CatLifeStore 会保留不可读原件并拒绝重复索引。旧记录无需重建或重新绑定。
- 旧档实测。复制 0.6.0 实际生成的中文集成服存档。升级档案的 34 个常规文件（5,330,587 字节，排除会话锁）与启动前副本逐个相同，包括 level.dat_old。重开后同一把普通九阶剑的身份、命名、耐久、附魔、250 好感与镜试炼保留，另一把八阶剑仍未通关，两只猫的独立回窝记录可读。原 FTB completed 表的 135 条时间戳全部相同。损坏猫账本和未来格式均触发拒绝，修正后能重试，同版重开保留一份备份。普通开档、实测数据与世界 ZIP 的保证范围见[升级与恢复](BLOSSOM_PATHS.md)。
- BLOSSOM-WEAPONS。BlossomBowItem、BlossomStaffItem 与 34 个配方接入两职业普通九阶和暗樱八阶。客户端使用 34 张独立静态图及 51 张拉弓帧。实际客户端验证所有升级配方、属性继承、普通箭与穿透箭命中、两种法术和墙体遮挡，检查 85 个烘焙模型。35 项新进度和对应 FTB 项在给测试角色系列物品后全部完成。再启一个游戏进程，35 件新物品在容器中保留，FTB 再次读回。[游戏内武器总览](../art/blossom_vocations/in-game-weapons.png)
- LIGHT-LANTERN。CherryLanternLighting 向客户端方块光照引擎提供移动光源，Curios 腰间与副手共用同一灯模。原版光照及 Iris 1.8.12、Sodium 0.6.13、MakeUp Ultra Fast 9.6a 下均进入世界，覆测跨维度、移动、装备切换与区块光照更新。中心 14、三格外 11，服务端同格为空气且方块亮度为 0。独立服与两名真实客户端验证同格重叠、另一名玩家腰佩、分开六格、断线熄灯。[关闭](../art/blossom_lantern/makeup-unlit.png) · [副手](../art/blossom_lantern/makeup-offhand.png) · [腰佩](../art/blossom_lantern/makeup-worn.png)
- GUIDE。FieldGuideItem、两份语言表、原版进度和 1.21.1 FTB 章节同步。观察手册 68 页，FTB 共 101 项。四条武器路线逐阶段给出设备、材料顺序和操作。首版伤害、耐久与材料经济记为 PROPOSED；长期生存平衡和其他光影包待验。
- 验证与交付。独立客户端旧档开服、二次重登、原工坊客户端与无 Curios 的独立服务器均已运行。证据包括 ways-accepted、ways-reopen、ways-workshop、ways-standalone 的本地构建日志和 LANTERN_PEERS_PASS。根项目及活动子项目正式构建成功，JAR 保留 0.6.0 的原有游戏资源，已排除验证类。已安装至指定 PCL 1.21.1 实例，JAR 的 SHA-256 为 `b28cc92d50d77bac0b84dc7b09747e0df357e2c30412286cf1adf56146c9361a`，旧 JAR 和任务配置位于该实例 `absmod-backups/20261123-205630`。游戏测试使用独立实例。

## 2026-11-20 · 1.21.1 茶约、猫窝与心镜 0.6.0

- HOME-TEA。矮桌顶面可安装原奶昔茶盘，沿用四个独立杯位。结缘铃先选剑灵再点杯，剑灵寻路、转向主人、举杯后才结算。访客可在结算前拿走饮品。喝完返一个空桶并复用每日交流额度。主要改动为 TeaTableBlock、MilkshakeTrayBlock、SpiritTea、BladeSpiritEntity 与 BedrockSpiritModel。
- CAT-REST。CatHomeGoal 在绒月猫窝或樱爪绒垫上触发趴卧，CatLifeStore 按主人和猫保存最近回窝记录，旧档缺少此字段时从空记录开始。手册家谱首行可以选择自家猫，铃铛显示附近姿态和历史记录。另有樱木抓柱，可用铃引导近处的醒猫互动。
- TRIAL-IX。HeartMirrorBlock 与 MirrorEchoEntity 只允许主人持普通八阶实体原剑挑战。横斩预告、定点重落、收势窗口依次轮换。胜利写入剑魂交接日志，BladeSoulRecord 旧记录默认未通过。现有共鸣事务检查同魂资格、250 好感和 16 紫水晶块，沿用原剑命名、附魔、耐久比例与身份迁移。心魔 100 生命、横斩 5、重落 7 伤害属于 PROPOSED 首版数值。
- ART-DARK／GUIDE。暗黑八阶各有生成并打包的独立刀图。手册共 61 页，FTB Quests 2101.1.37 共 66 项；原有 60 项任务与任务条件 ID 保留，普通八阶的后续说明已更新。26.x 任务导出维持原版内容。
- 客户端实测。简体中文生存测试世界实际完成六个新增进度及 FTB 任务。脚本提供器材、已绑定的八阶剑、250 好感及先前章节进度。取杯取消、喝完仅返一桶、拆桌返还桌盘和余下三杯、两只猫分别趴窝均经过检查。以现有喵刀瞄准／授权伤害入口击败心魔；共鸣中换入未通关的另一把剑会被拒绝，16 个材料保留。用原剑确认后重复点击被拒绝，九阶剑的名字、附魔、耐久比例和剑魂一致。另起一个客户端进程重登同一存档，验证一把九阶剑、另一把未通关的八阶剑与两份回窝记录。
- 独立服实测。两个独立 Java 客户端使用不同开发身份经本机 TCP 加入 NeoForge 专用服。服务端脚本用两份在线玩家对象驱动交互；测试只允许一面镜同时承接一个挑战，且只接受参战者的致命一击。访客在茶约中取杯无重复结算；猫与窝分别卸载，搬窝后同一只猫可绑定新绒垫；击杀后立即断开参战客户端，重新连接后资格只在胜者原剑上。首轮证据为 home-play6.log、home-reload.log 与独立服的 HOME_PEERS_PASS 标记。
- 最终复验。中文客户端实际用工作台配方管理器组装心镜、樱爪绒垫与樱木抓柱，检查同款饮品在举杯前被替换会取消、本次邀请中召回仍可取得余杯，六个新增 FTB 任务再次完成。重新打开相同存档复核通过。双客户端独立服额外验证了战败时只掉落一把未获资格的原剑、拾回后重新挑战、同一面镜的并发邀请、致命一击后断线再登录。完整窗口标记为 `HOME_FINALE_GAME_PASS`、`HOME_FINALE_RELOAD_PASS`、`HOME_PEERS_PASS`。本机记录为 `build/home-accepted.log`、`build/home-accepted-reload.log` 及 `1.21.1NeoForge/build/home-peers/server/session.log`。
- 构建与安装。1.21.1 NeoForge 以及归档 26.2 Fabric、NeoForge 均构建成功。正式 JAR 验证无测试类、八张暗黑图分别打包，中文／英文资源与 66 项任务引用齐全。已备份并安装到 `1.21.1-NeoForge_21.1.265_miao`，备份目录为 `absmod-backups/20261120-181148`。已安装 JAR 的 SHA-256 为 `84e6b1b2e571f8bacefbe1802744f9568d575e046bd5c4291829efc98407baf5`，安装时合并既有中文语言项并保留其他章节与存档。游戏验证使用独立开发实例。
- 长期自然生存升到八阶的耗时、试炼难度调优与公网延迟下的手动操作仍待玩家体验。26.x为归档构建。图像证据见[茶约](../art/cherry_home/spirit-tea.png)、[回窝](../art/cherry_home/resting-cats.png)、[心镜](../art/cherry_home/mirror-sweep.png)、[九阶共鸣](../art/cherry_home/final-resonance.png)、[暗黑八阶刀图](../art/cherry_home/dark-blades.png)。


## 2026-11-20 · 1.21.1 樱花家居 0.5.0

- HOME-INTERIORS：`CherryInteriors`、`PinkDisplayFrame`、`CherryFloorLampBlock`、`CherryFurnitureBlock` 和 `CherryCabinetBlock` 接入八项生存配方。粉色细边框中心镂空，沿用物品、地图与旋转交互。粉色发光玻璃及玻璃板亮度为 12。两格高落地灯的灯罩亮度为 15，台灯亮度为 12。低茶桌、高花架与 27 格收纳柜使用独立几何。樱花灯纸由原创新图缩成 32×32 材质。
- GUIDE：观察手册增至 55 页，FTB Quests 2101.1.37 现含 60 项。逐项核对 0.4.0 的 56 条任务内容和 ID 均相同。四个新任务在同一个中文生存测试世界实际完成。双语 README、资源、FTB 导出及旧验证入口的当前计数已同步。
- 客户端：`runClient -PinteriorsTest` 实际合成八件物品，检查方块光、窗格连接与含水、花盆、柜子开启及物品读写、拆柜掉落、空框与放剑后的外观、贴顶放地图、旋转、展品与框分别取回。落地灯测试了两半切换、摆放空间不足、从上下两端分别拆除只掉一盏。模型与四项 FTB 结果均通过；最初发现的茶桌配方冲突已通过加入粉红色花簇解决。日志 `build/interiors-client-final.log`。[房间实拍](../art/cherry_interiors/room.png) · [展示框近景](../art/cherry_interiors/frames.png)
- 独立服务器：无 FTB、森罗、Curios 或农夫乐事时八项配方加载通过。正式 1.21.1 与历史 26.2 Fabric／NeoForge 回归构建通过。见 `build/interiors-standalone.log` 和 `build/interiors-release.log`。本轮未做双客户端并发操作及整服重启后的实地复查。
- 交付：已备份并安装至指定 1.21.1 PCL2 实例，JAR 和两份 FTB 文件逐一复核 SHA-256。正式 JAR 为 `e77948a2e5948f14912c8fab7575042f6dee07b7889f6d8a2431be2d634d6608`；备份目录 `absmod-backups/20261120-170344`。本轮游戏实测使用独立世界，未打开个人存档。[后续开发方案](CHERRY_HOME_ROADMAP.md)

## 2026-11-20 · 1.21.1 樱纹加护、玫瑰金与森罗厨房 0.4.0

- GEAR-PATTERN：已有四件樱纹铁工具与四件樱纹盔甲自动提高各项已有附魔的生效等级，已有存档的装备也按同一规则读取。 `RosePatternEnchantments` 负责附魔查询和悬浮说明，铁砧与砂轮继续使用物品保存的基础等级。游戏中效率 V 的樱纹镐得到 VI 的采掘效率加成 37，保护 IV 的胸甲按 V 贡献 5 点保护。已检查显示 VI、砂轮去除附魔、空装备和普通钻石镐。
- GEAR-ALLOY：`RoseGold`、`RoseUpgradeRecipe`、材料标签及配方加入玫瑰金锭、储存块、模板、五件工具武器与四件护甲。隔离生存世界合成两锭合金、首张模板和复制模板，逐件通过锻造菜单实际消耗材料，检查命名、磨损、原附魔与维修材料。玫瑰金镐采下玻璃，砂轮处理后仍自带精准采集 I；时运底材升级与砂轮处理后的时运书铁砧操作均被拒绝。
- COOKERY：`CookeryFinish`、森罗联动事件、方块状态与渲染适配和 `resourcepacks/rose_cookery` 提供 33 种浅粉物品形态、25 种放置形态。森罗 1.6.0 原物品 ID 保留。实际验证全部 33 种锻造结果和手持模型、各方块物品的放置模型。八个工作站实际摆放并检查颜色状态；炉灶点火、汤锅盖放回取下、菜刀切鳕鱼、饮尽还杯、桌上倒茶、混色茶杯拦截、拆除掉落与选取方块均已检查。[游戏内实拍](../art/rose_workshop/rose-cookery-world.png) · [原创装备图集](../art/rose_workshop/rose-gold-equipment.png)
- GUIDE：双语观察手册第 45–51 页、五项原版进度与 FTB 章节同步。加载 FTB Quests 2101.1.37 的中文客户端已从一阶喵刀走完前置条件，五项新增任务均获得完成状态。章节共 56 项，对照 0.3.0，原有 51 项任务和子任务 ID、前置关系保留。
- 验收环境为 1.21.1 NeoForge 21.1.265 的独立中文测试世界，客户端日志为 `build/alloy-client-final.log`。本轮未逐一烹调上游所有菜谱，未进行双人联机或长期生存平衡测试。
- 独立服务端在未安装森罗、农夫乐事和 Curios 时启动，玫瑰金锻造配方可用、森罗上釉配方缺席。记录见 `build/alloy-standalone.log`。正式构建和历史 26.2 Fabric／NeoForge 回归通过，见 `build/alloy-release.log`；发布包已检查排除实测类。
- 已备份并安装到指定 1.21.1 PCL2 实例。0.4.0 JAR 的 SHA-256 为 `7affb4200dc8b7d0c90cbbfd5219da045badcdb02f1e426d4c3332a7a2c17209`。森罗物语 1.6.0、FTB 章节与合并后的中文键均已核对复制哈希。上版备份目录为 `absmod-backups/20261120-161713`。本轮游戏实测使用开发客户端，未打开个人存档。

## 2026-11-20 · 1.21.1 剑灵信物 0.3.0

- LIFE-KEEPSAKE：`SpiritKeepsake`、`RoseCharms`、`BladeAffection` 与 `SpiritGameMenu` 接入三种交换。制图台检查剑魂所有者和阶位；棋局仅在完成时收兔子脚；雨天收瓶共用剑灵原有的每日鳕鱼赠礼。三件分别用于寻找主人伙伴、落地拾物与接雨。Curios 对应栏或单独游玩时的副手激活效果。
- ART：50 张已有 PNG 的粉色部分调浅，包含 29 张厨房方块材质、17 张工坊物品图、两张护甲穿戴层及粉色奶昔、共鸣之心的 1.21.1 专用图。对照上版 PNG，尺寸及逐像素透明度全部一致，455872 个着色像素发生变化。三件新图标各为 32×32。[贴图预览](../art/rose_workshop/blush-keepsakes.png) · [游戏内展示框](../art/rose_workshop/blush-keepsakes-world.png)
- GUIDE：中英文观察手册增至 44 页，新增 3 个首次成功使用的原版进度。`tools/quests/export_quests.py` 导出 51 项 FTB 任务；对比旧章节，原有 48 条任务的全部字段相同。
- 实机自动化：`runClient -PworkshopTest` 在中文生存测试世界加载 NeoForge 21.1.265、Curios 9.6.0、FTB Quests 2101.1.37 及农夫乐事 1.3.4。用已绑定的一阶和三阶测试剑验证门槛、消耗及剑魂和耐久；实际完成对局、每日赠礼与接水，验证重复赠礼、伙伴指引、两种落差、拾取延时和他人保留的掉落物。三项进度及三项 FTB 任务均完成。客户端模型解析和展示框截图通过。日志 `build/blush-client-final.log`。
- 独立服务端：`runServer -PstandaloneTest` 在无 Curios、无农夫乐事的环境，通过测试玩家验证副手寻伴针和原有戒指。日志 `build/blush-standalone.log`。本轮未做双人联机和长期生存平衡验收。
- 交付：根目录正式构建通过，JAR 已排除实测类；历史 26.2 Fabric、NeoForge 构建回归通过。已备份并安装至指定的 1.21.1 PCL2 实例，正式 JAR 的 SHA-256 为 `64646bec94dc8c11d38f2add993648aee080e17842b99b7609576d613c0ec4c5`，任务章节与中文任务文本复制后均已核对。备份目录 `absmod-backups/20261120-132301`。实测使用独立测试世界；本次未打开玩家的 PCL2 存档。

## 2026-11-20 · 1.21.1 樱爪工坊 0.2.0

- CONFIRMED（PORT-1211／LIFE／GEAR／GUIDE）：后续仅开发 1.21.1 NeoForge。根目录默认构建与启动指向该版本。旧 26.x 目录保留为历史实现。
- 实现位于 `common/src/minecraft1211/java` 与 `1.21.1NeoForge`：剑灵当日记录、樱绒梳、按剑魂保存的十二款饰品、三种棋局、四杯奶昔茶盘与头骨骼挂饰已移植。爪印晶由主手实体喵刀、副手紫水晶在锻造台刻制。七件粉色玩家灵饰、四把铁级工具、全套樱纹甲和八件依赖农夫乐事的粉樱厨具共用这一生存入口。刀光叠加爪印尾迹，沿用原攻击确认及结算。玩家饰品与剑灵衣柜各自独立。
- 资源与指南：七款灵饰、一枚爪印晶、八件工具护甲使用生成图集分切出的图标。农夫乐事 1.3.4 原模型与交互为厨房联动提供基础，MIT 许可随包。Curios 9.6.0 提供七个佩戴栏。两种语言手册更新至 41 页。1.21.1 FTB 从 37 项扩展到 48 项，旧任务 ID 保留。
- 实际客户端：隔离中文世界使用真实实体喵刀刻印，检查原剑耐久及消耗、粉樱工具锻造保留磨损、四件护甲共 15 防御、七种佩戴效果、粉刀切肉、炉灶点火、煎锅接收食材、厨锅番茄酱与菜单持续打开、茶盘放杯、剑灵梳理与饰品。五子棋走子由客户端发包，同一世界三种棋局分别完成并重开。任务章节实际载入 48 项。工作台客户端记录为 `build/rose-workshop-client-final.log`。[饰品图标](../art/rose_workshop/charm-lineup.png) · [厨房](../art/rose_workshop/kitchen.png) · [穿戴](../art/rose_workshop/equipment.png) · [厨锅](../art/rose_workshop/cooking.png) · [五子棋](../art/rose_workshop/gomoku.png)
- 独立的原有客户端回归检查了升阶、手册、FTB（48 项中本流程完成 9 项）、显现召回、挥刀和资源重载，见 `build/rose-progression-client.log` 和 [刀光实拍](../art/rose_workshop/blade-trail.png)。无 Curios、无农夫乐事的独立服务器实际启动并检查了副手灵饰、可选厨具及配方缺席，见 `build/rose-standalone.log`。
- 正式构建与安装：根目录默认 build 成功，历史 26.2 Fabric／NeoForge 使用 `-ParchivedTargets` 编译与共享检查通过。发布 JAR 共 17,609,676 字节，排除了测试类和第三方模组。已安装至指定 1.21.1 PCL 实例，核对 JAR、两份 FTB 文件以及两项可选依赖的 SHA-256。JAR 为 `925b38b6310a77a037147bb4a1104dca5e7228b7bc28008a99e8c6df882d29e9`，备份 `absmod-backups/20261120-124346`。实际游戏截图来自开发客户端；PCL 实例完成文件安装验证。
- 仍待验证：双玩家联机、全套长期生存平衡与每款厨具的所有外部配方和自动化组合。参考仅用于物品用途与可选接口：[Artifacts](https://github.com/ochotonida/artifacts) · [Farmer’s Delight](https://github.com/vectorwing/FarmersDelight/tree/1.21)。


## 2026-11-20 · 26.1.2 奶昔茶盘

基线 `main/3484e55`。PLAN-LIFE-02、PLAN-GUIDE-01、PLAN-PORT-01。`MilkshakeTrayBlock` 和 `MilkshakeTrayBlockEntity` 处理四个独立杯垫、保存原瓶组件和打破掉落。`MilkshakeTrayRenderer` 只读取收到的方块实体状态，摆放现有的四种奶昔模型。首版公共取用。新增樱花木茶盘模型、方块和方块实体注册、配方、掉落以及「奶昔茶会」原版进度。观察手册第 36–37 页和双语 README 同步。FTB 增至 43 项，原 42 项章内定义逐项一致。见 [26.1.2 指南](PORT_2612.md)。

实机：26.1.2 Fabric 中文客户端在隔离世界通过正常方块交互放置茶盘，分别放入四款奶昔，空手取回一杯，验证杯位同步、原版进度和 FTB 任务完成。退出后确认世界区块文件记录茶盘和三种剩余奶昔。见 `build/milkshake-tray-client-final.log` 和 `26.1.2Fabric/run/screenshots/port2612-milkshake-tray-{full,shared}.png`。双客户端同时取物与重新进世界读回尚未实测，剑灵分享动画仍为后续阶段。

构建与交付：26.1.2 发布包和全部 29 项服务端 GameTest 通过。新测试覆盖配方、同杯垫重复操作、两位测试玩家转交、带名称奶昔的序列化以及打破掉落。26.2 双加载器和 1.21.1 兼容构建通过，各包的茶盘资源和版本边界已核对。26.1.2 Fabric 0.19.2 本机实例已更新 JAR 与两份 FTB 文件并逐件校验 SHA-256，旧文件备份在 `absmod-backups/20261120-003711`。见 `build/milkshake-tray-{2612-final,26-final,1211}.log` 和 `build/milkshake-tray-delivery.json`。

## 2026-11-19 · 26.1.2 十二款饰品与三种陪伴游戏

基线 `main/3bbae87`。PLAN-UI-01、PLAN-GUIDE-01、PLAN-PORT-01。以车万女仆 1.5.3 本体的 12 项饰品绑定与 3 种棋局为数量基准。`SpiritAdornment` 增加十款独立的可合成头饰。`CatJournalViews` 为十二款饰品提供三页切换，并新增三棋种入口。`SpiritLineGame` 处理井字棋和五子棋，`SpiritReversi` 处理翻子、跳过和终局。`SpiritGameMenu` 同步棋盘和合法落点，`SpiritGameScreen` 支持三种布局与重开。来源口径和规则见 [剑灵规格](SPIRIT_SYSTEM.md)。

Minecraft 实测：26.1.2 Fabric 中文客户端进入隔离单人世界。翻阅三页，佩戴樱花、月纹、猫爪和莓果发夹，核对数量及莓果发夹在召回再显现时的显示，退出后检查世界文件中保存了佩戴选择。三种棋局均通过鼠标完成并重开，确认各对应的 FTB 任务完成。截图与日志见 `26.1.2Fabric/run/screenshots/port2612-spirit-*.png` 和 `build/spirit-companions-client-final.log`。多人联机、重新登录和其余八款饰品逐款目视尚待实测。

构建：26.1.2 发布构建和全部 27 项服务端 GameTest 通过，包含实际配方解析与组装全部十二款、两种新棋局结算与棋局隔离。26.2 Fabric／NeoForge 和 1.21.1 兼容构建通过，逐包核对新模型、物品、配方、进度与语言。观察手册更新至第 35 页，FTB 增至 42 项，原 40 项章内定义逐项相同。见 `build/spirit-companions-2612-release.log`、`build/spirit-companions-26.log` 和 `build/spirit-companions-1211.log`。

交付：26.1.2 Fabric 0.19.2 实例已更新 JAR、FTB 章节和中文说明，逐件核对 SHA-256。旧文件备份到该实例的 `absmod-backups/20261119-234815`。实测客户端使用构建环境的 Fabric Loader 0.19.5。安装记录见 `build/spirit-companions-delivery.json`。

## 2026-11-19 · 26.1.2 剑灵饰品与井字棋

基线 `main/61691d1`。PLAN-UI-01、PLAN-GUIDE-01 与 PLAN-PORT-01。结缘铃的剑灵详情新增饰品与棋局入口。`SpiritWardrobe` 按灵魂 UUID 保存可重复佩戴的樱花发夹和月牙发夹，`BladeSpiritEntity` 同步选择，Bedrock 头骨骼带动饰品渲染。`SpiritGameMenu` 管理每场独立的井字棋，`SpiritGameScreen` 显示棋盘、结果和重开按钮。注册、原创发夹模型、两款配方、原版进度与中英说明一并接入。见 [剑灵规格](SPIRIT_SYSTEM.md) 和 [26.1.2 指南](PORT_2612.md)。

实机：启动 26.1.2 Fabric 中文客户端并进入隔离世界。通过结缘铃佩戴樱花、切换月牙，核对饰品数量、召回后重新显现的外观和世界存档中的饰品选择。实点棋盘完成一局并重开，确认两项 FTB 任务完成。手册第 31–32 页同步操作，FTB 从 38 项增至 40 项，原 38 项定义逐项比对一致。见 `build/spirit-leisure-2612-client.log` 和 `26.1.2Fabric/run/screenshots/port2612-spirit-{wardrobe,board,adornment}.png`。两款发夹在测试中由夹具提供，生存实作配方、退出重登与多玩家客户端尚未实测。

构建与安装：26.1.2 发布包与 25 项服务端 GameTest 通过，含重复落子、结束后落子和饰品权限测试。26.2 双加载器、1.21.1 兼容构建通过，并核对发布包资源与相应版本边界。26.1.2 Fabric 0.19.2 本机实例已更新 JAR、FTB 章节和中文说明，三份均核对 SHA-256。旧版备份于该实例的 `absmod-backups/20261119-225023`。见 `build/spirit-leisure-2612-release.log`、`build/spirit-leisure-final-26.log`、`build/spirit-leisure-final-1211.log` 与 `build/spirit-leisure-2612-delivery.json`。


## 2026-11-19 · 26.1.2 樱绒梳

基线 `main/5678e2f`。PLAN-LIFE-01、PLAN-GUIDE-01 与 PLAN-PORT-01。新增可反复使用的樱绒梳、候选配方、原创猫爪模型和简中／英文说明。自己驯服的猫会转头并使用它自己的呼噜音色，剑灵低头、耳尾摆动并在超过 4 格时复位。剑灵梳理复用每日普通交流额度，已记录后仍可触发动作。详见 [猫咪玩法](CAT_GENETICS.md)。

主要改动：`GentleBrushItem`、`BladeSpiritEntity` 与客户端渲染状态、Bedrock 模型姿态、`CatGeneticsMixin`、`BladeAffection` 和注册。观察手册新增第 30 页，26.1.2 FTB 增加「梳梳毛，理理发」，共 38 项，原 37 项的编号、依赖和完成条件与原导出一致。

验证：在 26.1.2 Fabric 的隔离客户端为剑灵梳理，核对当日记录、动作同步、正常结束和移出范围后的复位。达到日上限后再次梳理有动作且好感不叠加。实测猫咪交互、遗传与坐姿指令、FTB 新任务完成和梳子材质。证据见 `build/gentle-brush-2612-client-final.log`。他人及超出距离的请求在服务端 GameTest 中被拒绝。多人客户端尚待实测。

构建与安装：26.1.2 发布构建和全部 24 项服务端 GameTest 通过。26.2 双加载器与 1.21.1 兼容构建通过。26.1.2 本机实例的 JAR、章节和中文说明已更新并校验 SHA-256。旧文件备份于 `absmod-backups/20261119-215620`，见 `build/gentle-brush-2612-delivery.json`。构建日志见 `build/gentle-brush-2612-release-final.log`、`build/gentle-brush-build-26-final.log` 和 `build/gentle-brush-build-1211.log`。

## 2026-11-19 · 26.1.2 剑灵关系与当日互动

基线 `main/1ee67cc`。PLAN-UI-01、PLAN-GUIDE-01 与 PLAN-PORT-01。结缘铃伙伴详情显示当前路线和阶段、好感、原剑耐久、下一阶好感门槛和差值、当日交流与生鳕鱼赠礼、活跃同行与战斗额度。刷新重新读取服务端的原账本和灵魂记录。日历按主世界时钟结算，时间倒退沿用当前账本。手册新增第 29 页，26.1.2 的 FTB 好感任务补操作指引。

源码：`CatJournalViews`、`CatLife`、`BladeAffection`、`BladeGrowthStore`、`FieldGuideItem`、双语资源和 FTB 导出。次阶好感直接读取共鸣门槛，普通八阶显示试炼提示，暗黑八阶显示路线封顶。奖励与现有数值沿用当前规则。

实机：26.1.2 Fabric 在隔离客户端打开已显现剑灵详情，验证原剑耐久 1500/1561。完成一次交流与一次赠礼后刷新，好感由 0 到 3，二阶差值由 10 到 7，两个当日记录更新。重复赠礼保留剩余鳕鱼，单独刷新未改写灵魂记录，FTB 好感任务完成。证据见 `build/spirit-activity-2612-final.log`。NeoForge 运行时与多玩家详情查看不在本轮实机验收范围。

验证与交付：26.1.2 发布构建和 24 项 Fabric GameTest 通过，含账本查询权限、重复赠礼和时间倒退。共享代码通过 26.2 双加载器构建及 1.21.1 资源回归构建。本机仅更新 26.1.2 Fabric 0.19.2 的 JAR 和 FTB 好感任务中文说明。原文件备份于 `absmod-backups/20261119-210410`，SHA-256 见 `build/spirit-activity-2612-delivery.json`。构建日志见 `build/spirit-activity-2612-release.log` 和 `build/spirit-activity-build-*.log`。

## 2026-11-19 · 猫咪收藏、家谱与安置

基线：\`main/b8f6fe4\`。任务：PLAN-CAT-01、PLAN-HOME-01／02、PLAN-GUIDE-01、PLAN-PORT-01。观察手册新增独立收藏界面。可按毛色、花纹、眼色组合筛选或只看自家猫，逐个打开已观察的亲本与后代。绒月猫窝、结缘铃、休息与呼唤寻路、伙伴详情及现有召回服务已接入。猫窝和铃的材料与交互为首版原型，详见 [猫咪玩法](CAT_GENETICS.md)。

源码与资源：两个 API 分支的 \`CatLifeStore\`、\`CatLife\`、\`CatHomeGoal\`、\`CatJournalMenu\` 和客户端界面，\`CatNestBlock\` 与 \`BondBellItem\`，各加载器注册、原创模型、配方、掉落、双语说明与进度。手册第 25–28 页和 1.21.1／26.1.2 FTB 同步增加四项目标。导出比对确认各 33 项既有任务 ID、触发条件与依赖一致，新编号为正；两版各 37 项。

实机：26.2 与 1.21.1 NeoForge 在隔离存档打开收藏，点击黑色滤项，沿家谱查看已记录亲属与未知亲本。实测放置、选猫、绑定、走进窝后坐下、铃铛步行呼唤、剑灵召回同一把原剑，重开后核对收藏、家谱、铃铛选择和窝的关联，拆窝后原猫仍在。1.21.1 原版与 FTB 四个新增目标均完成。26.1.2 Fabric 实际点击收藏滤项，检查 FTB 新收藏任务完成。证据见 \`build/cat-life-client-*-final.log\` 与 \`build/cat-life-ftb-2612-final.log\`。

构建：26.2 双加载器、26.1.2 Fabric、1.21.1 NeoForge。两版 Fabric 服务端各 24 项 GameTest，包括多猫分别绑定、拒绝旁人控制、重分配与拆除清理。证据见 \`build/cat-life-release-*.log\`。多人客户端、独立区块卸载顺序、长期生存平衡及个体头像待验收或实现。

本机交付：26.2 NeoForge、1.21.1 NeoForge 与 26.1.2 Fabric 已更新并核对 SHA-256。两个 FTB 实例同步章节与中文说明。旧文件备份位于各实例的 `absmod-backups/20261119-201917`，逐文件记录见 `build/cat-life-delivery.json`。

## 2026-11-19 · 共鸣升阶中断恢复

基线 `main/d8485ab`。对应 PLAN-SPIRIT-03、PLAN-DOC-01、PLAN-GUIDE-01 和 PLAN-PORT-01。两个共享源码分支的 `ResonanceEscrow`、`ResonancePlayerStorageMixin`、`ResonanceMenu` 和 `SpiritTransferJournal` 将原剑、材料、光标和待结算状态与背包一起保存。共鸣之心入口与两加载器的登录事件会核对中断。背包满时留在工坊，腾空后重开取回。同步双语 README、手册第 12 页和两版现有 FTB 共鸣任务。两版各 33 个任务的 ID 和条件保持一致。

实际客户端：26.2 与 1.21.1 NeoForge 分别在各自的隔离世界启动四次，依次测试确认前、原剑和结算凭据落盘后、灵魂升阶档案落盘后强制退出。普通与暗黑二阶恢复时核对原剑数量、余料、原版进度、名称、附魔、耐久损耗、主人、好感和版本。满背包保留光标物品，重复核对只返还一次。26.1.2 Fabric 在单独世界实际点击共鸣按钮，核对原剑身份、重复确认和 FTB 普通二阶完成。日志 `build/resonance-crash-*.log` 与 `build/resonance-recovery-2612-client.log`。

构建：26.2 NeoForge／Fabric、26.1.2 Fabric 与 1.21.1 NeoForge；两版 Fabric 各通过 23 项服务端 GameTest。见 `build/resonance-recovery-final-*.log`。测试夹具只在指定开发参数下启用。

本机安装：26.2 NeoForge、1.21.1 NeoForge 与 26.1.2 Fabric 均已替换 JAR 并校验 SHA-256。1.21.1 和 26.1.2 同步各自 FTB 任务与中文说明，26.2 继续用原版进度和手册。各实例旧文件保存在 `absmod-backups/20261119-190946`，逐文件记录见 `build/resonance-recovery-delivery.json`。

尚待实测：双玩家同时操作、玩家死亡途中恢复、整机断电或管理员回滚不同时点存档。共鸣进阶规则和数值继续沿用现行规格。下一项是猫咪收藏与安置，26.3 仍暂停。

## 2026-11-19 · 战斗反馈与共鸣缺项

基线 `main/42c8ae1`。本批推进 PLAN-COMBAT-02、PLAN-UI-01 的共鸣部分及配套 PLAN-DOC-01／PLAN-GUIDE-01／PLAN-PORT-01。用 [当前任务表](CURRENT_TASK.md) 记录所有路线的实现、验收和待定项。星喵工艺已定位作者发布页与项目仓库，作为现有路线完成后的参考。

战斗：两个 API 分支增加 `BladeCombatStatusPayload` 和 `BladeCombatHud`，只同步本玩家的实际连击、重击准备与冷却。客户端按手持刀和槽位显示并提供独立显隐键。NeoForge 通道版本为 5。Fabric 26.1.2 使用对应 HUD 注入点。原攻击节奏、数值、阈值及动作包保持原有行为。

共鸣：`ResonanceMenu` 的预览材料提示分别显示投入和缺量，`ResonanceScreen` 显示好感差值和当前升阶限制。手册第 3、9 页、双语 README 和两版 FTB 落实操作说明，两版各 33 个任务的 ID、依赖与触发条件已逐项核对。

客户端验证：26.2、1.21.1 NeoForge 在隔离测试世界确认暗黑就绪、前摇、冷却和普通有效主命中后显示 1 层。重击仍一次结算 90 点伤害。共鸣测试确认 8/10 好感及 4 铜锭缺量，再补足材料验证升级、重复确认和关闭返还。26.1.2 Fabric 实测共鸣、FTB 普通二阶进度和暗黑状态同步。证据见 `build/combat-hud-{26,1211,2612}-client-final.log` 及 [连击与冷却截图](../art/animation/combat-status/)。

发布构建：26.2 两加载器、1.21.1 NeoForge 和 26.1.2 Fabric 通过。两版 Fabric 各通过 23 项服务端 GameTest，26.2 的独立验证也通过状态包编解码和连击衰减边界。日志为 `build/combat-hud-release-26.log` 的 GameTest 段，以及 `build/combat-hud-release-{26-final,1211,2612}.log`。

已安装三个本机实例，并逐文件核对 SHA-256。两个有 FTB 的实例同步本模组任务和翻译。各实例备份位于 `absmod-backups/20261119-180225`，完整校验记录见 `build/combat-hud-delivery.json`。实机测试使用独立开发世界。

仍需完成：共鸣强制中断对账、多人联机压力、伙伴每日互动状态、猫咪收藏和安置、暗黑关键阶原画、同魂心魔试炼及九阶生存入口。显隐键和细分中断提示另有实机交互验收。26.3 暂停。

## 2026-11-19 · 粉色共鸣、战斗辨识度与 26.1.2

本批沿用本地 `main/1e89ffa`。CONFIRMED：共鸣改为粉色模组界面，现有功能移植 26.1.2，游玩线路同步 FTB。选择本机已有的 26.1.2 Fabric 实例。26.3 开发暂停。

源码已接入独立 `absmod:resonance` 菜单和屏幕，分别展示原剑、投入材料、预览、所需材料及好感。确认按钮使用标准容器按钮同步，服务端保留门槛校验、每次打开最多升一阶、只读预览及关闭返还。普通与暗黑阶段数值、九阶原图和剑灵交接行为沿用。PLAN-COMBAT-01 的暗黑普攻改为短紫弧，重击增加专属下劈、命中环和结果提示。详见 [成长实现](IMPLEMENTATION_PROGRESSION.md) 和 [战斗规范](CONTINUOUS_COMBAT.md)。

26.1.2 复用现有 Fabric 玩法及资源，独立适配第一人称持物、活动界面访问、HUD 和世界渲染事件。两版 FTB 各 33 项，加入粉色界面操作和暗黑重击说明。1.21.1 沿用原 SNBT 和 ID，26.1.2 使用对应 JSON5、中文翻译和确定性正数 ID。[26.1.2 安装与依赖](PORT_2612.md)

验证：四个目标构建通过。26.1.2 Fabric 和 26.2 Fabric 各通过 23 项实际 GameTest，涵盖战斗、升阶、剑灵及遗传。26.2／1.21.1 实际启动独立 NeoForge 测试世界，确认两个路线可升阶、重复确认不再扣除材料、退出返还；现有八阶暗黑重击一次造成 90 点主伤害。26.1.2 实际启动 Fabric 并点击粉色按钮，确认二阶、耐久、身份、材料与原剑返还，FTB Quests 26.1.2.10 加载 33 项和 67 条中文键，并自动完成普通二阶任务。1.21.1 FTB 加载 33 项，测试途中有 7 项完成。截图见 [共鸣前后](../art/progression/resonance-custom/) 和 [暗黑挥刀](../art/animation/combat-styles/)。

对应日志：`build/resonance-release-{26,1211}.log`、`build/resonance-client-{26,1211}.log`、`build/port-2612-client-confirmed.log` 和 `build/port-2612-gametests-final.log`。测试使用开发实例和一次性世界。26.1.2 开发运行使用 Fabric Loader 0.19.5，本机 PCL 实例为 0.19.2。PCL 整包启动、多玩家共鸣压力及升阶事务的强制退出恢复另待验收。

安装已更新 26.1.2 Fabric、26.2 NeoForge 和 1.21.1 NeoForge 三个本机实例，并验证已复制文件的 SHA-256。26.1.2 安装正式 FTB 依赖，同时备份旧 Fabric API。1.21.1 合并本模组的中文任务键。备份目录为各实例的 `absmod-backups/20261119-172636`，逐文件记录见 `build/resonance-delivery.json`。

## 2026-11-19 · 剑灵跨维度与中断交接

PLAN-SPIRIT-02、PLAN-SPIRIT-03（剑灵交接）、PLAN-GUIDE-01、PLAN-PORT-01。基线 `main/0c2cecd`。现有未跟踪美术参考保留。换维度和重登后可在安全地面等待剑灵。客户端用虚化剑查询最后位置或重试自己尚未结束的交接。放入原交接槽前会先核对占用与原剑副本。实现方案、旧记录兼容及范围见 [剑灵恢复](IMPLEMENTATION_SPIRIT_RECOVERY.md)。

源码：两个版本的 `SpiritCompanionTravel`、`SpiritTransferJournal`、`SpiritTransformationService`、`BladeSoulStore`、`SpiritCarrier`、`BladeSoulRecord` 和 `BladeSpiritEntity`。三目标分别注册共享服务器轮询，1.21.1 另适配集成主机库存保存。双语 README、手册第 10 页和 FTB 显现任务同步。33 个任务 ID、条件与依赖保持原样。

验证：26.2 Fabric／NeoForge 和 1.21.1 NeoForge 发布构建通过，23 项 Fabric GameTest 通过。发布 JAR 检查排除夹具、包含双语定位与恢复文案。日志为 `build/spirit-transfer-release-26.log` 和 `build/spirit-transfer-release-1211.log`。

实机：用两个 NeoForge 客户端分别启动独立简体中文测试世界。先验证目的地受阻会保留旧载体，开放地面后跨维度跟上，再构造五个中断点并强制以 86 退出。重开同一世界验证另一维度剑灵重新加载后跟上、更新的交接日志覆盖旧 SavedData、显现与跨维度中断恢复、召回前后断点、占槽保留及腾槽后恢复。六把测试剑逐一核对名字、附魔、耐久、主人和好感，每个魂仅检出一把可用剑。重复调用未增加物品。1.21.1 两阶段实际载入 33 项 FTB。日志 `build/spirit-transfer-{26,1211}-{prepare,recover}-final.log`。准备阶段故意以非零退出，判据为 `SPIRIT_TRANSFER_HALT_READY`，重开阶段为 `SPIRIT_TRANSFER_RESTART_PASS` 和构建成功。

未验收真实双玩家联机、整机断电、硬盘损坏、管理员或外部模组改写存档后的冲突。共鸣升阶事务的强制中断恢复属于后续范围，普通八升九继续等待同魂心魔。测试从开发客户端启动，安装目录的玩家世界未用于注入中断。

安装：两个 PCL 实例已备份并更新，1.21.1 同步对应 FTB 章节及中文键。备份目录为各实例的 `absmod-backups/20261119-133308`。发布和已安装 JAR 的 SHA-256 一致：

- `26.2-NeoForge_26.2.0.87_miao` · `f71f4fe2ce264e599603634fc57cdbccb8033197a989a1b15eddaa9e31711988`
- `1.21.1-NeoForge_21.1.265_miao` · `6fe26c75a7b3393f115167b3041a858692f4cb737014e72ce96198f90809cbf6`

## 2026-11-19 · 剑灵安全追赶阶段记录

| 模块 | 已接入 | 下一步 |
| --- | --- | --- |
| 版本与引导 | 26.2 Fabric／NeoForge，1.21.1 NeoForge。24 页手册，1.21.1 可选 33 项 FTB 任务 | 按各版本验证受影响场景 |
| 剑灵 | 无敌、潜行显现、攻击与手动召回。已接入同维度安全追赶和最后位置查询 | 跨维度自动行为、重登自动对账、中断交接 |
| 普通／暗黑 | 普通一阶总攻速 1.6，连击属性已接入，普通生存可至八阶。暗黑八阶封顶并有独立重击 | 仍待心魔与同魂资格，普通八升九锁定。分路线动作及特效待做 |
| 猫咪 | 2048 个普通组合和 256 个粉色组合，遗传、家谱数据、观察与预测已接入 | 收藏管理、猫窝、结缘铃 |

本批 PLAN-SPIRIT-01、PLAN-SPIRIT-02 部分、PLAN-DOC-01、PLAN-GUIDE-01、PLAN-PORT-01。基线 `main/b6bf86b`，两处未跟踪美术原件保留。修改双版本 BladeSpiritEntity、SpiritCarrier、SpiritTransformationService、SpiritInteraction、SpectralBladeItem，及双语翻译、手册、原有 FTB 显现任务说明、双语 README 和独立测试夹具。

当前实现与实际游戏日志见 [安全跟随与失联找回](IMPLEMENTATION_SPIRIT_RECOVERY.md)。已启动两个 NeoForge 客户端，并验证安全追赶、区块卸载／重载、原剑完整交还与重复拒绝。Fabric GameTest 23 项通过。自动跨维度、重登对账、强制关服、真实双玩家尚未验收。以下按日期保留历史记录，其中早期未实现列表反映当时状态。

发布构建：`build/spirit-recovery-build-26.log` 和 `build/spirit-recovery-build-1211.log` 通过，含旧载体字段缺省和坐标写盘重读检查。发布 JAR 包含双语定位文案，排除测试夹具。核对 33 项 FTB 任务的章节、任务 ID 和依赖，没有变化。

两个 PCL 实例均已更新，旧 JAR 及 1.21.1 同名任务和语言文件备份于各实例下 `absmod-backups/20261119-125724`。复制后的 JAR SHA-256 为：

- `26.2-NeoForge_26.2.0.87_miao` · `1e27410c208651d76e0e110c3ec6ca17540ba317ec85c9310a398afee21261b2`
- `1.21.1-NeoForge_21.1.265_miao` · `aa5cad52998e9244eddb68cb3b96748c3aaaf3864d70a9827f89dc1574bd8c65`

游戏实测使用开发客户端的独立新世界。更新安装时只替换本模组 JAR、既有 FTB 章节与其语言键。

## 历史实现与验收记录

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

交付状态：本批已完成本地 Git 提交。HTTPS 推送连续出现 Connection was reset；当前已核对远端 main 仍为 fb84ffc，尚未确认推送成功。此前本地 75f74c3 也随本批等待推送。最终远端结果以交付回复为准。

CONFIRMED：用户授权实施成长方案，并明确本次加入暗黑八阶、独立重击和原版进度引导。数值仍为可迭代 PROPOSED 原型，非最终生存平衡。

SOURCE_PRESENT：普通/暗黑保留数据的初始配方，共鸣之心与菜单，二至八阶保留身份/附魔/使用比例的升阶事务；好感每日收入账本；普通连击属性与逐阶耐久、断刃保留；暗黑八阶、可改键 G 重击（12 tick前摇、160 tick冷却、1.8倍基础伤害、普通怪12 tick眩晕及后续100 tick免疫）；中英原版进度树。心魔未实现，普通八升九仍锁定。新增共鸣之心/暗黑基础图由内置图像生成工具制作，原九阶剑图未改，暗黑八阶暂共用基础图。

VALIDATION：两端构建与 Fabric 20 项 GameTest 最近一次通过；NeoForge真实世界共鸣开关/发包升级/重放拒绝/返还通过；暗黑重击只造成一次90伤害并正确拒绝重复/冷却请求；原版进度真实授予与显示已检查。截图 `art/progression/`，日志 `build/progression-client.log`、`build/progression-final-validation.log`。实际启动 Minecraft，不将测试夹具或编译等同于全生存/多人验收。

剩余：心魔资格与Boss、完整崩溃恢复、真实双玩家同时升级、Fabric图形客户端、长期平衡、独立运行时配置、暗黑逐阶原画及专属动作。保留模型原始参考目录未提交。实现文件、边界与完整证据见 [实施记录](IMPLEMENTATION_PROGRESSION.md)。


## 2026-10-31：MOTION-03 与成长方案

实际检查：双端 build 与共享验证通过，Fabric 12 项 GameTest 通过（build/motion-peers-validation.log），两端正式 JAR 均排除联机测试入口。Minecraft 主机和观察者已正常退出。

新增连续挥刀前 0.75 tick 的前姿态过渡，服务端节奏和伤害不变。已启动真实 NeoForge 游戏及两个独立客户端，第二客户端经 TCP 进入同一测试世界，记录 connected=2 并保存 54 张关闭刀光的观察者截图；详见 [实际测试记录](MOTION_MULTIPLAYER_VALIDATION.md)。本机双客户端不等于公网延迟或全部姿态验收。

新增[合成、成长与数值 v2](MEOW_BLADE_PROGRESSION_PROPOSAL.md)：九阶材料/好感/耐久、保留身份的升级事务、暗黑对照与重击候选。全部新增参数为 PROPOSED，尚未改运行时配方和数值。下一批优先完善动作边缘显示与完整操作回归，再按评审后的设计接升级。


## 2026-10-31：动作退出边界（MOTION-02）

修复 BladeMotionPlayer / BladeFirstPersonMixin：资源预设加载失败时不接管第一人称；打开界面、缺少交互控制器或挖掘期间拒绝本地迟到确认，并在渲染采样时再次检查。远端玩家不受本地界面限制。服务器攻击及伤害逻辑未变。

本次离线双端 build 与既有共享自动检查通过，日志 build/motion-boundary-build.log；未启动 Minecraft，不能视为游戏验收通过。保留原有动作、多人及逐阶握持验收待办。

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


## 最新修订：依据本地女仆模型校准比例（2026-09-13）

ART-02：按用户提供的整合包路径，实际读取 tlm_custom_pack 内橙、豪德寺三花、博丽灵梦的模型 JSON，测量基础骨骼。三者主体头高 8、头下 18、总高 26（不含帽子/猫耳/外层）；本模组此前总高 32、腿长 12，确有过于修长问题。

已将剑灵调至基础总高 26 / 头高 8（3.25 头身），腿长 9 / 腿宽 3，手臂长 8；头/身体原点 Y=6，髋 Y=15，脚底保持 Y=24。裙摆和头发同步缩短、定位。保留曲面造型与粉白原图/图集；未复制外部模型或改动整合包。具体来源路径、SHA-256、测量范围和验证见 [实测记录](SPIRIT_PROPORTION_REFERENCES.json)。这些是模型实现尺寸，不是角色年龄或最终游戏身高设定。

改动：refine_spirit_model.py、模型 JSON、OBJ/preview、export_spirit_model.py 的预览取景、SpiritModelVerification 的比例/动画后关节检查、双语 README 与本批记录。实际执行双加载器 build、几何/法线/UV/动画重置及比例检查、共享资源一致性、浏览器正背斜侧检查，均通过。未启动 Minecraft，真实光照/走动/多人仍待验收。main/2e42020，已有未提交工作保留；未提交或推送。


## 最新外观修订：减少方盒轮廓（2026-09-13）

ART-02：用户否定上一版方正外观，要求参考车万女仆修改。已将头部改为收下颌的环状曲面，头发改弯曲收尖发束，身体收腰，袖口/腿部圆化，裙摆改环绕钟形曲面，尾巴改连续弯管，花瓣圆化。1768 四边面；原图、图集和旧模型备份均保留。独立骨骼与动画继续使用共享渲染器。

参考范围：核对车万女仆公开仓库支持可替换模型的架构；本轮具体模型文件读取失败（API 403），未复制其模型或贴图，不声称精确复刻其拓扑。主要修正是本模组原创几何。

变更：BladeSpiritGeometry 新增曲面 quad 载入、blade_spirit.json、refine_spirit_model.py、export_spirit_model.py、OBJ/预览、SpiritModelVerification、双语 README 与规范补充。双加载器 build、几何/UV/法线/动画重置、共享资源一致性和浏览器正背斜侧视觉检查通过，见 [证据](SPIRIT_CURVED_VALIDATION.json)。未启动 Minecraft，光照与实际走动穿插仍待游戏内验收；仍 main/2e42020，未提交或推送。


## 最新美术实现：参考图建模（2026-09-13）

ART-02 普通路线外观切片：按用户提供的粉白猫娘参考图制作 33 个立体部件（198 四边面），包括分层长发、尖猫耳、花饰/水晶、外扩裙摆和五段弯尾；新图集经 AI 编辑重新排布，再用逐面 UV 接入。参考原图原样保存在 art/blade_spirit/reference.png，旧占位及九阶刀图保留。

模型源 JSON、OBJ/MTL 和可旋转预览已交付；[模型说明](../art/blade_spirit/README.md)、[验证记录](SPIRIT_MODEL_VALIDATION.json)。实际执行双加载器 build、共享检查、33 部件几何/UV/法线/动画重置检查，以及浏览器正面/背面/斜侧视图检查，均通过。未启动 Minecraft 客户端或服务器；游戏内光照、动作穿插和多人外观仍未验收。

当前仍 main / 2e42020，保留全部已有未提交工作。本次变更：BladeSpiritModel/Renderer、新增 BladeSpiritGeometry、模型 JSON/图集、SpiritModelVerification/CommandVerification、art/blade_spirit 交付物、tools/art/export_spirit_model.py、双语 README 和相关文档。未提交或推送。角色正式身高/年龄、暗黑模型和变形动画未擅自定稿。


## 最新本地补充：喵娘剑灵（2026-09-12）

SPIRIT-01 / SPIRIT-02 **部分实现**：粉白猫耳尾巴占位实体、主人/灵魂保存、节流跟随、管理员手动显现/指定空槽召回、原剑完整副本、形态/revision/operationId 记录及失败拒绝。详见[实现记录与变更文件](IMPLEMENTATION_SPIRIT_PROTOTYPE.md)、[美术需求](SPIRIT_ART_REQUIREMENTS.md)。

本地仍为 main/2e42020，有大量已有未提交工作，均保留。双加载器构建、共享检查、Schema 1/2 文件保存重读、Fabric 9 项模组测试 + 1 项框架测试通过，证据见 [SPIRIT_VALIDATION.json](SPIRIT_VALIDATION.json)。本次只启动 Fabric GameTest 服务器，未启动客户端或 NeoForge 服务器；视觉、真实跟随与中断恢复未验收。未提交/推送。

SPIRIT-03/04 死亡结算与自动召回未实现；中断/旧档恢复尚未闭环，不能称完整器灵系统。正式美术可稍后提供，现有喵刀原图无需重画。BAL-02 层数状态已完成但增伤/攻速加成仍待接入；下文对应记录保留。


## 当前本地工作树（2026-09-12，BAL-02 状态切片）

本地 main/HEAD 为 2e42020，源码未提交。新导入文档包只核对远端，不能覆盖本地实现事实；下方远端快照原文保留。

- BAL-01：九阶候选属性已实现。AUTO-01～05：输入会话、唯一节奏器、局部满强度/受伤窗口、服务端刀光确认已接线。CREATIVE-01 专属标签、SOUL-01/02 身份存储原型保留。
- BAL-02（部分实现）：新增有效主命中结果、服务端层数、5～20 阶段上限、重复/旧动作拒绝、65 tick 首次衰减、同刀松键保层、换持物/身份/槽位/世界及死亡/断线清理；inspect 与日志可查。
- BAL-02 尚未接入增伤/攻速修饰或客户端 HUD。本次不将状态计数称作完整连击加成。
- 本批变更：BladeComboState、BladeAttackScope、BladeAttackExecutor、BladeCombatServer、LivingDamageMixin、MeowBladeStage、CombatVerification、BladeCombatGameTests、中英文 README 与进度文档。
- 实际验证：双加载器构建、共享逻辑测试与 Fabric 测试世界通过；新增生命/吸收命中确认测试，8 项模组测试加 1 项框架测试，共 9 项通过。状态测试覆盖去重、上限、衰减、切换。详细结果见 [本批记录](IMPLEMENTATION_COMBO_STATE.md)。
- 本次启动了 Fabric GameTest 服务器并正常结束；未启动客户端或 NeoForge 服务器，真实输入/网络、盾牌、多人及嵌套反伤兼容仍待完整验收。现有贴图足够，本批不需要新图。

下一步：按旧层数结算接入局部增伤及唯一临时攻速加成，补换刀清理/外部修饰器/真实玩家集成测试。未提交或推送。

## 以下为导入包的远端快照


> 文档修订：`2026-09-12.repository-progress.1`  
> 核对日期：2026-09-12 · main：`2e420203619b5d9cf0f1af7fbc5135ff8858f34f`  
> **结论：与 2026-09-10 文档包相比，远端 main 新增提交 0 个、变化文件 0 个。** 本轮重新核对远端引用、比较结果、分支列表、阶段表与物品类，并刷新任务交接记录；没有编写游戏代码。  
> 本地未推送代码不可见，不能据本文件判断用户电脑没有新进展。

## 1. 状态词典

`SOURCE_PRESENT` = 已存在实现源码；`REPORTED_PASS` = 仓库描述过去通过，非本轮复跑；`NOT_IMPLEMENTED` = 在核对的远端入口/源码未见该功能；`NOT_TESTED` = 未取得对应运行验证；`PROPOSED` = 设计提案；`TBD` = 用户规则未决定。
下文已完成勾选仅用于实现/文档工作本身。“需求已确认”用单独文字记录，不拿它冒充代码完成。

## 2. 当前基线

MC 26.2 / Java25 / mod0.1.0；NeoForge26.2.0.77 + ModDevGradle2.0.146；Fabric Loader0.19.5 / API0.159.0+26.2 / Loom1.17.20；Gradle9.5.1。实际只有`:neoforge`和`:fabric`两个加载器子工程，common是共享源码目录。

最新提交：`2e42020`，粉白刀光与六种视觉轨迹；其父提交为`80cc5c2` wrapper修复。更早已有四种奶昔和普通九阶资源。
证据：[REPOSITORY_AUDIT.md](REPOSITORY_AUDIT.md)。本轮 branches 查询仅返回 main；固定提交的 docs/ 请求仍返回 404。本包没有推送到 GitHub，也没有访问 D:\Ab'sMod；此处仅报告远端进度。

本轮重读 MeowBladeStage.java：九阶仍全部为 7.0F，尚无阶段攻速字段；MeowBladeItem.java 仍传入 -2.4F。其他已存在功能沿用 2026-09-10 对同一固定提交的源码核对，不冒充本轮逐文件重读。

## 3. 功能状态矩阵

| 模块 | 已存在内容 | 未完成/未验收 | 证据 |
| --- | --- | --- | --- |
| 构建工程 | 两加载器入口、统一root wrapper、共享源码/资源配置 | 本轮未跑构建，尚无多MC版本实现 | R01-R03/R14 |
| 普通九阶 | Item/Stage、固定ID、两端注册、创造栏、资源和命令 | 参数仍7.0/1.6；升级/连击未落地 | R05-R07/R12/R13 |
| 奶昔 | 四种饮品、六配方和测试命令，注册已核对 | 饮用、传送、剩余物和配方书实测待定 | R05/R12/R13/R15 |
| 刀光 | 原版挥手观察、六种轨迹、左右镜像、总量/距离和暂停清理、两端客户端钩子 | GPU/多人视觉；按真实attackId去重联动；不是新手臂动画 | R05/R08-R11/R16 |
| 长按连斩 | 用户需求与详细设计文档 | 输入包、服务端节奏、取消蓄力、局部受伤窗口和实测均未完成 | 当前入口无相应实现 |
| 数值/连击 | 普通9阶/暗黑8阶候选表与离线历史报告 | Java表接入、连击状态、提速、衰减与真实DPS | R06/R07 + BALANCE |
| 暗黑路线 | 粉紫/8阶/下界合金起源/重击眩晕设计 | 暗黑注册、资源、重击触发与实现 | 已核对注册列表无暗黑 |
| 器灵与好感 | 粉白/粉紫猫娘、双形态与升级好感需求及档案提案 | 身份存储、实体、跟随、转换、死亡回剑、好感 | 无对应已核对注册/实现 |
| 成长/心魔 | 普通8升9需好感与心魔；暗黑8封顶 | 配方、升级、Boss、通关归属及存档 | 文档需求，不是实现 |
| 正式模型 | 已有九张2D剑图与程序化刀光 | 真正3D刀/UV、猫娘模型/动画和动画库选型 | R05 + ART_GUIDE |

### 3.1 已存在代码的维护清单

- [x] 保留普通一阶`absmod:meow_blade`及二至九阶ID。
- [x] 两加载器喵刀/奶昔注册和各自客户端刀光入口均已有源码。
- [x] `MeowSlashEffects`与`SlashSwingTracker`已实现视觉检测、序列与清理。
- [x] 自动检查入口已存在并接入Fabric check任务。
- [ ] 本轮复跑两加载器构建与Java自动检查。
- [ ] 两端单机/独立服务器/多人实际运行验收。
- [ ] 把本包文档合并到仓库，并按需合并AGENTS片段。

## 4. 推荐下一批：长按输入与服务端出刀节奏

**任务状态：READY_PROPOSED，尚无证据表明开发已经开始。** 此排序依据用户最近明确提出的长按需求，不表示强制暂停器灵支线。
范围与步骤详见[CURRENT_TASK.md](CURRENT_TASK.md)。先确认本地分支/未提交改动，再选最小切片。

| ID | 当前状态 | 下一步与完成条件 |
| --- | --- | --- |
| BAL-01 | NOT_IMPLEMENTED | 阶段数据加入明确的总攻速语义；候选伤害/攻速可用于原型；同步命令和tooltip，不重加玩家基础值 |
| AUTO-01 | NOT_IMPLEMENTED | 现有攻击绑定、按住/松开会话、失焦/界面/使用物品/换手等停止、超时/序号校验 |
| AUTO-02 | NOT_IMPLEMENTED | 单击与长按共用服务端动作预算，唯一attackId，小数进度、重按不送首刀、低TPS不补刀 |
| AUTO-03 | NOT_IMPLEMENTED | 只有授权喵刀攻击局部替换原版蓄力/折扣，不能全局满蓄力或只隐藏HUD |
| AUTO-04 | NOT_IMPLEMENTED | 局部受伤窗口/归属/护盾/取消事件/多人兼容验证，不使用直接setHealth |
| AUTO-05 | PARTIAL_VISUAL_ONLY | 复用现有六轨迹刀光；将新授权/预测/旧swing事件去重；当前只有视觉底座 |
| AUTO-06 | NOT_TESTED | 两加载器单人/多人、高低TPS与FPS、范围和输入边界、真实命中统计 |
| BAL-02 | NOT_IMPLEMENTED | 有效主命中叠层、旧层数算本刀、超时衰减、切换/断线清临时值 |
| BAL-03 | NOT_TESTED | 5→6目标节奏与真实命中分开验证；不是面板/刀光计数 |
| BAL-04 | PARTIAL_VISUAL_ONLY | 已要求长按与既有刀光集成，对应AUTO系列；不再重复开发一套 |
| BAL-05 | NOT_TESTED | 对小怪/Boss、盔甲、重击未来收益和耐久成本调平衡 |

第一批可以只交付AUTO-01/02的测试骨架和BAL-01前置，但未接伤害前不能声称“取消冷却已完成”。不把所有器灵/Boss/暗黑/网络/渲染一次写完。

## 5. 器灵支线保留，第一批仍是身份与存储

- [ ] SOUL-01 `BladeSoulRecord/Store`、服务端UUID初始化、字段权威来源、读写与缺失档案处理。
- [ ] SOUL-02 ItemStack引用、升阶迁移接口、不覆盖新阶属性、重复身份检测。
- [ ] SPIRIT-01 占位猫娘实体、主人关系、跟随、保存与加载。
- [ ] SPIRIT-02 唯一转换服务、operationId/revision、空槽/满背包保护、恢复状态。
- [ ] SPIRIT-03 死亡只结算一次、好感/耐久入口、回剑交付；卸载不是死亡。
- [ ] AFF-01 长期好感服务/来源/调试查询，与临时连击分离。
- [ ] AFF-02 相处/互动/共同战斗收益和升级门槛接入，未定数值不默认为0。
- [ ] SPIRIT-04 自动战斗召回/脱战恢复及正式动画，须先决定触发规则。

自动攻击原型不应为此创建第二套永久器灵UUID。当前没有soulId时只做保守的短期攻击会话，持物变动不明确就清会话，不把相同item ID视为同一把武器。

## 6. 后续功能队列

- [ ] DARK-01 暗黑1～8注册、独立参数/名称/资源，不改变普通ID。
- [ ] DARK-02 重击输入、倍率、眩晕对象/时长/递减规则定案与实现。
- [ ] PROG-01 两路线初始与分阶升级、数据迁移、材料/好感门槛。
- [ ] BOSS-01 心魔形态/技能/场地/多人归属定案。
- [ ] BOSS-02 心魔实体与普通8→9服务端解锁，不能只靠客户端标记。
- [ ] ART-01 九张当前原画与游戏显示验收，最终2D/3D/UV方案。
- [ ] ART-02 普通粉白/暗黑粉紫器灵模型、共享骨骼/阶段层与动画。
- [ ] RELEASE-01 版本、依赖、许可/第三方来源、双端运行回归；不默认改许可证。

旧女仆双人床是早期功能方向，未形成当前工程实现规格，保留在后续想法池，不插队替换当前喵刀任务。

## 7. 尚需用户决定的规则

好感范围/各阶门槛/收益/死亡扣值；器灵生命/免疫、回剑位置、零耐久处理、主人死亡/跨维度、多器灵、自动回手触发；暗黑重击触发/倍率/眩晕；升级材料与存档迁移策略；Boss与PvP。
各阶基础数值已有可测试草案，不再写“完全没有设计值”，但不能伪称已逐项确认或实测平衡。

## 8. 验证与证据日志

| 项目 | 状态 |
| --- | --- |
| 远端 main、compare、分支列表、docs/ | 2026-09-12 重新查询；无新增主线提交 |
| 阶段表 / 物品类 | 本轮重新读取，仍是占位属性 |
| 其他源码与 Java 检查源码 | 沿用 2026-09-10 同一提交证据，本轮未重新执行 |
| 双端构建 | 最新提交/README称历史通过；本轮未跑 |
| Actions 运行 | 2026-09-10 查询为 0 条；本轮未重查，不是当前 CI 结论 |
| combined-status | 2026-09-10 查询为空；本轮未重查，不当作 CI 通过 |
| 新的文档/JSON/公式检查 | 见PACKAGE_VALIDATION.json |
| 连斩输入参考模型旧报告 | 历史保留，本轮未复跑 |
| Minecraft/专用服务器/GPU/真实DPS | 本轮均未运行 |

## 9. 本轮修订记录

### 2026-09-12

- 重新确认 main = 2e42020；compare 返回 identical / ahead_by=0 / files=[]。
- 本轮分支列表只返回 main；未取得任何本地未提交进度。
- 重读阶段和物品类，没有把 BALANCE_PROFILE 的设计数值误认为游戏已接入。
- 长按、冷却替换、实际连击、暗黑、器灵与升级等 TODO 状态不变；下一批仍为 BAL-01 + AUTO-01/AUTO-02。
- CURRENT_TASK 增加可填写的交接记录模板，将“方案完成、源码完成、构建通过、运行验收”分开。
- 核对资料来源与日期，重做当前包的文件、链接和数值一致性检查；历史模拟报告保持原字节。
- 无新需求，不改变九阶/八阶数值、粉白/粉紫、器灵和心魔设定；不提交代码或文档到远端。

### 历史：2026-09-10

2026-09-10：main仍为2e42020；读取实际插件、模块、两端注册/客户端入口和自动检查代码。合并CONTINUOUS_COMBAT与COMBAT_INPUT；将战斗下一批和器灵支线分开；旧设计/故事/数值保留，测试状态按证据细分；没有把文档完成当成功能完成。
历史长按/器灵/平衡细节保留在各专项，文件改名映射见COMBAT_INPUT.md，包级更新见DOCUMENT_CHANGELOG.md。
