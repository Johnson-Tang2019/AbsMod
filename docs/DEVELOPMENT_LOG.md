# Ab's Mod 长期开发大纲与接续日志

[0.16.0 · 寻踪、光影、附魔、外部 Boss 与四职业验收清单](ROADMAP_016.md)

## 恢复入口 · 0.16.0

**miao 已安装 0.16.0、暮色森林、灾变和 Lionfish API。** 已按安装目录实物复测旧开发存档，见本页末尾。下方命令可核对本体、联动依赖、任务和远端。

开新会话时先看本段，再按日期读最后一条结果。玩家用[路线图](PLAYER_GUIDE.md)，美术看[逐张清单](TEXTURE_REPAINT.md)和[重绘流程](ART_WORKFLOW.md)。发布文件的 SHA-256 存在 [RELEASE_1211.json](RELEASE_1211.json)。不要因一次对话压缩重建项目、重跑全部录像或退回此前远端基线。

在仓库根目录运行下方只读命令。只对本机指定实例和当前发布记录有效。

```powershell
python -B -X utf8 tools/check_handoff.py --instance "D:/Program Files/PCL2/.minecraft/versions/1.21.1-NeoForge_21.1.265_miao" --remote
```

- 显示 HANDOFF_CHECK_PASS 表明安装包、联动依赖、任务章节及中英文条目与记录相符，且 HEAD 等于 origin/main。另读输出中的工作树变化，保留未提交内容。这个命令不启动游戏，不验证具体存档的进度。
- 只检查本地构建产物时移去两个参数。仅网络失败时移去 --remote，单独重试 `git ls-remote origin refs/heads/main`。远端变化先核对提交关系，不强推。
- 校验失败时先确认哪个文件与预期不同。用户自己更新的模组和任务配置需要留存。将来的发布更新 RELEASE_1211.json、版本号和已测依赖，再按需补测。请以账号显示为准，无法由该命令读取订阅额度。

## 每次恢复先读

1. 在 D:\Ab'sMod 执行 `git status --short --branch`、`git log -1 --oneline`、`git diff --stat`。以实际工作树为准，保留本地修改。当前轮出发点为 main 的 57c0d4e。两个未跟踪目录 `art/blade_spirit/model-options/` 与 `art/护士酒狐女仆包/` 属于原有资料，不自动提交。
2. 读 AGENTS.md、CONTRIBUTING.md、[文档目录](README.md)、[实际证据](STATUS.md)、[工作单](CURRENT_TASK.md)及相关专项规格。用户明确决定标 CONFIRMED，数值试行标 PROPOSED，待定项保持 TBD。先查代码和日志，勿用设计稿倒推验收。
3. 仅开发 Minecraft 1.21.1 NeoForge 21.1.265。公共逻辑在 `common/src/minecraft1211/java`，平台事件、版本资源和集成测试在 `1.21.1NeoForge`。旧 26.x 保留原状。JDK 25 编译，Java 21 运行。路径含单引号，PowerShell 优先相对路径和 -LiteralPath。
4. 每个功能及时补本页、STATUS、手册、FTB、中英 README。命名和代码注释用英文。每个里程碑写出已改范围、可复现命令、实际结果、剩余一步。构建、游戏内、多人、真实安装分开记。额度不足先保存证据和工作树，避免重复跑已留证且未受影响的长测试。

## 长期路线

|阶段|玩家能做什么|不应破坏的边界|
|---|---|---|
|基础与成长|奶昔、普通九阶与暗黑八阶、持续攻击、重击、显现召回|保留物品 ID、原画、原剑唯一性及跨维度恢复。视觉事件不结算伤害。|
|家园|猫咪毛色遗传与收藏、猫窝、饰品、工坊、厨房、玫瑰金与樱纹、家具|老档身份、数据和任务 ID 保持。合成和可选模组联动分开查。|
|樱花生态|果园、温泉、香薰、矿石、巨树、提灯、弓与权杖|观察自然掉落、成熟时间、光影和存档兼容时注意区分客户端与服务端。|
|花庭|传送门、虚空决斗场、引路人和试炼守卫、DaoMod 入口|0.14.0 迁移只认固定身份。近期不扩展修仙线。|
|0.15.0 战斗|刀近战、弓高伤、杖控场、枪高频，四职业接力，九阶九守|[职业与枪械](PETALWEAVER.md)、[九守](GUARDIANS.md)。奖励独立、机关与伤害由服务器裁定。|
|0.15.0 探索|主世界六种群系地标、宝藏、收藏与首领入门|新生成区块探索，旧建筑和旧箱子不扫描改写。概率和密度先作为试行值。|
|0.16.0 寻踪与远征|指南针寻踪、听匣与灯羽、四职业首领数值、光影和选做远征|[八场路线](EXPEDITIONS.md#暮色森林和灾变八场路线)适用于当前玩家配置。另两场仅在四款联动共存时验证过。|

## 2026-12-25 · 第一次交接点

- PETAL-WEAPON / ROLE-RELAY。已接入 TaCZ 1.2.0-hotfix2 可选枪台、升级、动作及粉白长枪。先查 `art/petalweaver/sources.json`。方镜、长弹匣、柔和线条，排除用户明确拒绝的参考图，不增加五瓣花图案。实机枪台和换物防护、17 阶与 68 条四职业提示见 `build/spring/a15-film2.log`、`a15-reopen3.log`。短弓和满弦、直接命中和穿透、实弹与显示读数分别核算。
- GUARDIAN-9。4 主世界、3 下界、2 末地。客户端 `build/spring/guardians-ranked.log` 在 0.14.0 副本上验证九场，包含脚本移位。另起 `guardians-footwork.log` 检验场内真实按键走位，结果单独记。无 TaCZ 看 `guardians-vanilla-client.log` 和 `guardians-bare-server.log`。半血、6000 刻超时、同一招式命中去重、最低粒子设置下的地面预警和九胜冷却都是回归点。
- GUARDIAN-COOP。两独立客户端与本机专服，`build/court15/peers-hart4.log` 和 `1.21.1NeoForge/build/arsenal-peers/*/session.log` 记录 8 发命中、旁观不领、后加入有效、满包下线重连只领一次、离场撤退。仅覆盖指定场景。录像位于本地 `build/court15/{petalweaver,moonveil,guardians}.mp4`，精选帧见 art 下同主题 validation，集锦不等同全程无剪辑。
- LANDMARK-WORLD / LANDMARK-LOOT / LANDMARK-GUIDE。并行拆成茶亭水磨观星台、雪屋日晷潮汐拱门、战利品三组。主线负责放置、六件藏品、客户端、任务和集成验收。合同为 Java 1.21.1 结构 NBT 数据版本 3955，南向 +Z，局部 y=0 承重，1 地板，2 脚位。每座一只未开箱，LootTable 交给原版首次生成内容。保底首领材料，藏品独立 35%，香薰独立 10%，同时出现 3.5%。此条为接入前约定，验收结果见下文。
- ART-CATALOG。按最终包枚举资源并标注图源、图层和可替换入口。后续生成用用户指定的 GPT Image 2，实际调用若不提供模型版本，记录可查证来源，不冒称版本。不得将既有手工、脚本或外部贴图误写成大模型图。

## 发布顺序和节省额度的复核办法

- 使用 `$env:JAVA_HOME="C:/Program Files/Java/jdk-25"` 和根目录 `.\gradlew.bat --gradle-user-home .gradle-user-home --offline`。先 build，再 `-p 1.21.1NeoForge runClient -PworkshopTest`，最后 `-p 1.21.1NeoForge build` 排除测试类。若仓库移机先按 CONTRIBUTING 准备依赖，缺缓存时取消 offline。临时 build 日志不是源码依赖。
- 生产包只装到 `D:/Program Files/PCL2/.minecraft/versions/1.21.1-NeoForge_21.1.265_miao`。备份旧 JAR 和会覆盖的 FTB 文件，核对 SHA-256。保留无关模组、任务进度和存档。原 0.14.0 包 SHA-256 为 `6009b11b17a8e0dc2462f5b86fa8a877f45dce97c369acdd021b4d3a6e5798e0`。故障回退时不要用旧版本直接打开含新内容的正式世界。
- 自动提交推送已获授权。仅暂存本轮明确文件，执行 `git diff --check`、`git diff --cached --check`、`git diff --cached --stat`，推送后比对 `git rev-parse HEAD` 和 `git ls-remote origin refs/heads/main`。
- 重置后优先于新增功能的检查为版本号、工作树、发布记录、安装哈希和远端 HEAD。已一致即可跳过重复打包、长录像与重装。若未完成，只从最后一个失败检查继续。延后项为新增美术方案、多种子大样本密度调参和公网延迟平衡测试。账户使用量需以用户界面显示为准。

## 2026-12-25 · 自然生成与发布候选

- LANDMARK-WORLD。六座建筑采用三座花园组、三座边境组并行制作，均已做 NBT 回读和寻路检查。首次专服生成发现斜坡可能高出入口，追加门外一格采样与泥土承重。第二个新世界 `landfall` 使用种子 20261225。六座实际中心、箱位、候选间距、打开方式与 60,000 次抽样明细在 [LANDMARKS](LANDMARKS.md)。
- LANDMARK-LOOT。保底的祭坛与副手祭品已按九守配置核对。单箱生成一次，重登用同一物品总数比对。6 份表各 10,000 次实测，藏品 34.94%、香薰 10.01%、双出 3.46%。水车、观星仪作为装饰。不要在老区块内扫描补建，不要给库存设二次刷新。
- LANDMARK-GUIDE。独立服生成的世界复制到简中客户端时，首次打开会出现实验性世界提示。测试只对 `absmod-landmarks-数字` 副本处理该提示。首次外景受树叶遮挡，加载区块过早还会拍到悬空方块。新增双角度、等地形加载和独立近景检查。含 `LANDMARK_CLIENT_PASS` 才算完成，单看 Gradle 成功可能只是关闭了窗口。最终日志为本机 `build/spring/landmark-{landfall,landfall-reopen,photos4}.log`。
- ART-CATALOG。每组素材记录实际使用路径、同名覆盖、外框、透明度与 RGB 色样。4920 个 PNG 路径通过 JAR 比对，28 组共 4847 个不同 SHA-256。14 份生成原稿重打包 123 个文件结果一致。核对了主文档与清单中 5822 个本地链接。当新 PNG 在源目录存在而索引没有时，先刷新活动工程 processResources。
- GUARDIAN-WALK。第一次无附魔下界合金走位打过前八场，第八场最低 1.282 生命，第九场镜夜龙击败角色。另用保护 IV 全套重跑，未更改生产伤害。完整发布包从第一场起连续通关，最后一场 682 刻、32 次施法、移动 114.77 格。最初截图断言因实体同步错过第 16–19 刻，缺少兔和螯的常态照，整轮验收仍判失败。保留原检查，改为在客户端看到常态实体且无预警时补拍。实机录像 `build/court15/drake.mp4` 为这场 706 帧实拍，固定 20 帧/秒编码，不含原声。测试场地与职业装备是预先布置的，走位按客户端键位驱动，场次之间会传送。
- RELEASE。根构建、中文工坊、无测试参数构建均成功。正式 JAR 共 6664 个条目，无重名和测试入口。Windows 首次拒绝创建 Program Files 下的备份目录。经系统 UAC 正常授权完成，仅备份旧 JAR、主章和两份语言表，写入新 JAR、TaCZ、主章和两份语言表。实际备份位于指定实例的 `absmod-backups/20261225-173507`。已验旧包和 5 个写入文件 SHA-256。没有改存档、任务队伍进度或无关模组。

## 2026-12-25 · 发布复核与收尾

使用安装目录中的实际模组和 FTB 文件建立独立测试副本。客户端加载 4 章 206 项，重开核准个人九胜、终章、九件奖励和主章 175 项。另一轮完整发布包走位从无新战绩的 0.14.0 副本开始，通过九场实战、70 张验证截图、九张常态照、九胜后 480 刻冷却及 6000 刻超时。下表取自通过复测的独立客户端。生命单位为游戏生命值，1 心等于 2 点。施法次数由权杖耐久变化统计。保护 IV 使这轮容错高于无附魔的首轮。不要据此宣称全职业数值已经平衡。

|阶|实战刻数|移动格数|最大单步|施法次数|最低生命|
|---|---:|---:|---:|---:|---:|
|1|288|57.03|0.333|12|20.00|
|2|362|71.49|0.220|16|20.00|
|3|490|65.41|0.219|22|20.00|
|4|596|106.80|0.220|27|20.00|
|5|666|122.74|0.220|30|20.00|
|6|652|87.93|0.334|30|20.00|
|7|694|100.90|0.220|32|20.00|
|8|743|123.02|0.284|34|20.00|
|9|682|106.00|0.398|32|18.43|

本机实测证据在 `build/court15/isolated-walk-1798191125/qa.log` 与 `build/court15/isolated-live-1798191316/qa.log`，第九场复测保留 709 帧。本机 build 目录可被清理，游戏实拍已分别纳入 [六境](LANDMARKS.md)、[九守](GUARDIANS.md) 和 [职业](PETALWEAVER.md)。发布核对记录见 [STATUS](STATUS.md)。

**下次接续**　先跑本页开头的一条命令。成功且只有已知两处美术资料未跟踪时，本轮无需重复安装、录制或提交。若推送遇到中断，先比较 HEAD 与 origin/main 的实际哈希，确认未同步后再推送当前分支。可选的后续工作为更多种子的入口与密度检查、不同职业及装备的生存平衡和多人高延迟测试，均不属于已通过的验收范围。

## 2026-12-25 · 0.16.0 六境寻踪开工

从 57c0d4e 接续，安装、依赖、FTB、GitHub 和两处未跟踪原稿均已核对。上批仅验证一种种子。优先复查错位入口、地基与箱子通路。LANDMARK-TRAIL 拟在手册中提供生存可用的分批寻路、方向距离与改选，保留指南针用途。参数为 PROPOSED。沿用现有指南针与书本界面，不改原画、战斗数值或修仙。

## 2026-12-25 · 0.16.0 开发、复测与交接

**本轮范围**　在 57c0d4e 上接续。开工时核对 0.15.0 的实际安装、模组依赖、旧 FTB 章和远端。开工后用户追加光影、联动附魔、外部首领、职业数值和 FTB 引导，见[需求与边界](ROADMAP_016.md)。主线负责六境、FTB 和集成，三个并行分支分别查光影、附魔与外部联动，职业调整和发布以合并后的 1.21.1 工程为准。26.x、DaoMod、历史原画、两处未跟踪资料均保留。

### 从故障到修复

1. **TRAIL**　以主世界六种结构的实际模板入口为准。旧生成顺序会让村屋盖住潮汐拱门的箱子，也会让云杉树叶堵住雪屋入口。把村庄候选避让距离从 2 调到 6 区块，改在植被装饰后放置。老地图不重铺。寻踪使用个人记录、分批候选、异步存盘检查，固定枚举包只传选择。服务器按玩家轮换，单刻共用最多 96 候选和约 2 毫秒软预算，超时 1,200 刻。已完成的手册点击、改选、停止和抵达详见[六境](LANDMARKS.md)。
2. **SHADER**　先对照屏幕，第一轮因隐藏界面连手也隐藏，后续保留双手。Iris 的延迟缓冲和双手分次提交分别处理。再对照 Reimagined 场次 04 和无光影 05，定位剑灵花屏来自 Sodium 缓存的临时 1×1 面片。按原逐面 UV 提交后用 06、07、08、09 对照近景、夜间灯光、玻璃副手和预警。[实拍和复现步骤](SHADER_COMPATIBILITY.md)保留光影包版本及未知变量警告。第三方标签 carryon:block_blacklist、kaleidoscope_cookery:cookery_mod_items 的日志单列跟踪，未作为本模组通过条件。
3. **HARMONY / EXPEDITION**　听匣检查仍有六境战利品表的箱子，灯羽要求副手真持灯，藏品可借用。外部首领用实体注册 ID 识别，缺少模组不影响主线。单人记录以生存或冒险玩家造成的致命伤为准，和 FTB 队伍进度分开。[附魔](ENCHANTMENT_LINKS.md)与[十场攻略](EXPEDITIONS.md)列出物品、结构、步骤、故障排查与验证界线。
4. **BALANCE / GUIDE**　单独处理九守及十种外部目标，保留普通怪、成长和射速。普通线刀伤害连击每层按 1% 折算，暗弓满弦提升 12%，术士根据单目标命中缩短恢复期，枪手保留 TaCZ 频率、射程和装填。见[17 档试算](BOSS_PRESSURE.md)。双语手册扩充至 106 页，FTB 追加 2 项寻踪、4 项行旅附魔与 10 项选做远征，保留旧主章 175 项的任务标识、任务条件、依赖、奖励和坐标。31 项道途未改。

### 验证索引

本机临时日志位于 `build/trails16/`，清理 build 后可能消失。仓库保留[游戏原帧](../art/validation/0.16/)、复测代码与[汇总](STATUS.md)。

| 文件或检查 | 结果与边界 |
| --- | --- |
| survey-brook、survey-ice | 旧版异常样本。不要只看 Gradle 退出码，检查游戏日志中的结构、入口和箱子断言。 |
| survey-lake、survey-frost、survey-wood、survey-lake-reopen | 314159、-8719、20261225 每种子六处通过，共 18 处。首个种子重启后六处箱位、已结算状态和箱内物品保持。 |
| field-plain18 | 进世界访问并开六箱。另分次发给测试角色六件藏品验证收藏，不声称从六个箱子自然抽齐。13 项旧任务与 250 点经验回归通过。 |
| field-plain16、field-boss17 | 无外部模组和四款共存两种情况。关闭聊天仍可点寻踪，入口示例为 -270, 66, 852。停止、换目标、两书、四次铁砧、有效等级、箱子边界、灯羽、个人进度与 FTB 通过。露羽鹤和灾厄兽对照，刀 5 次、箭 4 次、杖 8 组。远征识别分别为 0/10 与 10/10，后者使用受控实体死亡事件。 |
| shader-prism6、shader-plain7、shader-prism8、shader-unbound9 | 真实光影与原版对照，检查 SHADER_BLADE_PASS、SHADER_ROLES_PASS 和画面。 |
| shader-prism-left10、release-left10 | 左主手，Reimagined，游戏写回帧率上限 40。5 次确认与职业灯光断言通过。已查看起手、横斩、收招、第三人称、弓、重载和预警帧。无夹具重建后 JAR 哈希保持。 |
| shader-unbound-left11、release-unbound11 | 左主手，Unbound，60 帧上限。早期 Unbound 帧未捕捉到暗黑刀光和预警重叠。改为连续取帧后第 5 和 8 刻均可见，单人画面复核通过。 |
| rifle-prism3 | 开镜、变倍、检视、换弹、重载、实射及四种接力。第一轮受实验性世界确认阻断，第二轮测试按键相邻两刻导致漏触发。修正夹具后刀首击 7，枪靶扣约 38.50，17 款重载成功。 |
| peers2、release-peers2 | 双光影联机首轮服务端 4 发低于预定下限，保留断言延长测试输入。复测服务端 8 发均命中，合计 61.60，旁观、近战场禁枪、灵鹿中途加入与满包重连通过。见[双端实拍](SHADER_COMPATIBILITY.md#同机双客户端与独立服务端)。 |
| trailpeers、release-trailpeers | 独立服，两个客户端选择不同地标，访客往返下界并重连后保持原有入口和历史，主测停止只取消自己一条路线。TRAIL_PEERS_PASS 通过。 |
| root、workshop、final-no-flags | 根构建成功。实机工作间、樱纹饰品和玫瑰金厨房三条通过。夹具外另构建发布 JAR 并查入包内容。Gradle test 为 NO-SOURCE。 |
| tools/quests/check_trails.py、tools/check_boss_pressure.py | 191 项主章、106 页、两种语言各 773 个覆盖键、17 档数值。与 0.15.0 比较 4,920 张 PNG 的路径和逐张 SHA-256 全部相同。 |
| tools/landmarks 与 tools/art | 六套模板、54 个掉落概率及六个联合分布，14 份来源、123 个可复现文件、29 页图录通过。 |

**材料限制**　香草纪元仅作只读玩法和模组列表参考，没有提取任何图片，贴图流程见[美术边界](ART_WORKFLOW.md)。外部模组单独验证，原版完整模组和依赖留在本机可选目录 `build/trails16/optional-expeditions/`，不收入 Git、不放入本体 JAR。四个世界生成模组只建议先在副本上体验。光影与截图均来自隔离开发实例。

**继续开发**　按[下一批工作单](CURRENT_TASK.md)分别验证十场从寻址或召唤开始的完整战斗、四职业实战消耗与通关时间、多人同箱探查与高延迟寻踪、更多光影组合。数值保持 PROPOSED。更新后先执行本页开头的交接检查，不用重新整理素材。

### DELIVERY · 0.16.0

- 6c26d53 已推送并回读 origin/main。随后增加的客户端联测与专服代码仅用于验证。
- 双客户端联测 a978c39 已推送，回读远端主分支一致。
- 活动 JAR 为 `absmod-neoforge-0.16.0+1.21.1.jar`。发布 SHA-256 为 `58cfd344db050e593dc7c820e897e8725f5ed5ab0a7a24e60ff0fe05eb18acc5`。45 张实机原帧与开发目录逐一核对，29 张单人光影对照、8 张路线及升级界面和 8 张双端画面均在 art/validation/0.16 下。未使用香草纪元的贴图。
- 本机早期 `build/trails16/absmod-0.16.0-1.21.1.zip` 已由本页末尾的 FTB 修订包取代。只含本体、主章、待合并的两份语言表、说明和校验值。不会把第三方模组带入玩家存档。实际安装必须备份旧包、主章和两份语言表，仅合并本项目条目，保留其他章节与玩家数据。
- **隔离回滚**　在 build/trails16/upgrade-rehearsal/instance 只复制 0.15.0 本体、已锁定的依赖和 FTB 配置。额外加入两条模拟本地翻译和一份合成的存档标记。分别在写完第 1、2、3、4 个文件后注入异常，四轮均恢复原文件哈希并移除新 JAR。正常升级后旧包及主章、双语文件的四份备份与原文件哈希一致，其他条目与标记保留。验证的是捕获异常后的恢复，不覆盖断电、磁盘损坏或强制结束进程。
- **正式包进旧世界副本**　只复制先前开发环境 0.15.0 九守世界 absmod-guardians-1798188863。在 build/trails16/isolated-live-1798196019 由独立测试模组读取已升级副本的发布 JAR 和 FTB。核对 GUARDIAN_PACKED、GUARDIAN_REOPEN、GUARDIAN_FTB_SCREEN 与 PACKAGED_RUNTIME_PASS。九位守护者进度、各一份奖励和终章保留。FTB 共 4 章 222 项，客户端本体主章 191 项。[终章原帧](../art/validation/0.16/field/upgraded-guardian-finale.png)。临时目录的 live 表示读取安装布局，本次输入是隔离副本，玩家的实际存档未打开。
- 本机安装目录需要 Windows 授权写入。2026-12-25 完成本体和 FTB 更新，次日按用户选择补装两款远征模组与一项依赖。最新验证及恢复边界见本页末尾。

### EXPEDITION-NATURAL · 暮色第一关

- 从 99cb475 继续。新增 1.21.1 测试源集 `src/courtyardverification` 和 `-PnagaTest`。测试用角色仅在预设的新世界执行。四款联动共存，验证真实水池投钻、接触传送门、地图两张配方与开图。使用结构查询和传送缩短路程，入场后由自然庭院刷怪方块触发。娜迦没有被改血或关闭 AI。
- 本机 `build/trails16/naga1.log` 暴露测试编译缺 FTB 类路径，已在专属开关下补齐。第 2 场服务端单独拉弓，客户端提前松弦，箭耗尽。第 3 场改为真实客户端按住和释放后通过。第 5 场遇树篱使长按会话停止，沿用旧会话无法续攻，测试角色未完成。改用客户端实际按键、避障和松开再按，保留服务器方块优先规则。第 7 场刀客通过。
- 3、4、6、7、8 场分别为弓、杖、铳、刀、弓。五次 NAGA_NATURAL_PASS 均同时复查 `twilightforest:progress_naga`、`absmod:expeditions/naga` 和 FTB `56D0715C1100003A`。[资源消耗与时间](BOSS_PRESSURE.md#娜迦庭院二阶实测)。仅首场外部挑战有实战数据，其他九种仍为受控死亡事件。未做全程人工探索，也未验证远程团队击杀。
- 个别日志有联动模组外部 supporters.json 加载失败、可选实体图标及材质提示。未下载或提取整合包贴图。正常构建不编译该测试类，继续以 RELEASE_1211.json 的哈希验证正式 JAR。

### 2026-12-26 · DELIVERY / EXPEDITION · 1.21.1 miao

- **CONFIRMED**　从已推送的 d0f680f 接续，玩家实例只加暮色森林 4.8.3287、灾变 3.33、Lionfish API 3.1，使用原有 Curios 9.6.0。新生魔艺、神秘学、附加库、Iris、Sodium 和光影包均未装入 miao。没有读取或复制香草纪元的贴图。历史目标未动。
- **安装前验证**　`1.21.1NeoForge/build/trail-chosen` 使用玩家原有的九项依赖和三个待装原版发布件，FTB 配置来自已更新的玩家实例。独立世界 `absmod-landmarks-2026122519` 的 `build/trails16/field-chosen19.log` 记录 TRAIL_UI_PASS、TRAIL_REROLL_PASS、HARMONY_PASS、PRESSURE_PASS、EXPEDITION_PASS available=8/10 与 TRAIL_CLIENT_PASS FTB=191。对应[手册原帧](../art/validation/0.16/field/expeditions-forest-cataclysm.png)直接取自开发客户端，显示受控击杀后的个人记录。其后无验证参数重建成功，见 release-chosen19.log。
- **写入与回读**　Windows 授权后，本机 `build/trails16/installed.json` 记录本体、主章和合并后的双语文件。`installed-expeditions.json` 仅记录三份新增 JAR。回读 13 个 JAR 的文件名和 SHA-256，与本体发布包及上述测试目录一致。已在 RELEASE_1211.json 的 local_dependencies 加入这三项，通用 runtime-mods.json 未变。第一版安装时 check_trails.py 仅比较导出文件，175 个旧任务各字段与备份一致，中英表分别为 483、215 条。后续在游戏写回时发现换号与覆盖，处理结果见下文。两版 4,920 张图片逐张一致。
- **正式包进旧世界**　从玩家实例只复制已安装的模组和任务，独立目录 `build/trails16/isolated-live-1798277325` 另挂本地检查模组，用 Java 21 打开 0.15.0 开发世界 `absmod-guardians-1798188863` 的新副本。qa.log 记录正式 JAR 路径、GUARDIAN_REOPEN 9/9、终章与奖励、GUARDIAN_FTB_SCREEN chapter=191、四章 222 项。程序正常退出，PACKAGED_RUNTIME_PASS live。未打开玩家世界，未验证 PCL 登录过程。
- **仍有日志提示**　此轮旧档测试有 98 条外部实体图标设置缺失、12 条灾变字幕缺失和 2 条标签错误。两个标签是 `carryon:block_blacklist` 与 `kaleidoscope_cookery:cookery_mod_items`，均指向森罗物语的 Quark 家具条目。实机可读任务、可进出世界。未自行补装其他依赖、替换第三方资源或修改外部模组。
- **恢复**　实例的 `absmod-backups/20261225-202859` 仅有旧 JAR、旧主章和两张旧语言表。不要把这四份文件当作世界备份。载入含新维度和地城的模组前另存完整世界，恢复时使用同一时间的世界、依赖和任务进度，避免对已写入新内容的世界直接卸载。下轮从 [CURRENT_TASK](CURRENT_TASK.md) 的剩余七场和团队实战继续，其他两场保持独立测试。

### 2026-12-26 · GUIDE / FTB 语言、编号和目标数量

- **问题复现**　装后复测在游戏关闭后再次对比配置，发现四个章节与英文语言表变化。FTB 2101.1.37 把行内中文写入 en_us。先去掉行内文字后，早期 17 个任务在两个世界使用不同的随机编号，34 个显示字段缺失。另有 12 个判定项被改号。对照运行时读取逻辑，旧的 16 位十六进制字符串超出有符号长整数范围。改用带负号字符串的实验恢复标题，但依赖仍只有 127/158。该方案没有安装。
- **修复**　1.21.1 主章只存结构，双语表各 483 键，补齐英文缺少的 268 项。对 [29 个无法解析的编号](../quest-packs/ftb-1.21.1/legacy-ids.json)建立固定映射并同步关联和翻译。其余有效编号不动。FTB 存盘时还把 15 项道途物品栈显示数改成 1，现将原数值放在判定项自身的 count 字段。未修改道途程序和奖励。详见[任务说明](FTB_1211.md)。
- **升级工具**　`tools/quests/prepare_update.py` 对照本实例已经保存的主章，按唯一进度保留已分配的有效编号，只生成新目录，发现重号或未知任务即停止。旧 `export_quests.py` 的 1.21.1 部分改写到 build/quest-history，防止损坏正式章，26.x 的历史文件未动。check_handoff.py 能核对 FTB 重存格式。check_trails.py 校验正数编号、依赖图、旧包对照、收集目标和双语。test_prepare_update.py 的四个测试覆盖两种输入、冲突、重复输出、保存格式和真实计数差异。
- **运行时**　测试材料均在 build/trails16。locale-zh_cn-1798278423 的 475 个显示字段及 15 个收集目标、重开后的 locale-en_us-1798278483 的 483 个字段全部匹配。对第一份 JAR 升级副本 isolated-live-1798277325 的已改号章节生成更新，再用旧世界副本打开 locale-zh_cn-1798278516。191 对任务与目标编号全部相同、中文 483 个显示字段全部匹配、主章前置 158 条。队伍文件 500 条开始、631 条完成和 284 条目标进度逐条相同。未实测个人存档或从零生存全流程。
- **回归**　第一次离线构建使用默认缓存未找到 ModDevGradle 2.0.146。后续命令将 GRADLE_USER_HOME 指向仓库的 .gradle-user-home，使用 JDK 25。恢复前置后 shop-locale2 中「落地拾穗」未结算，原夹具跳过了共鸣之心。RoseWorkshopTest 先让背包检测紫水晶碎片与共鸣之心，并额外断言根任务、共鸣与显现。shop-locale3 的 BLUSH_KEEPSAKES_CLIENT_PASS、ROSE_WORKSHOP_CLIENT_PASS、ROSE_ALLOY_CLIENT_PASS 全部通过。TrailChecks 新增客户端可读性与依赖断言。root-locale4、field-locale4、release-locale4 成功，联动 8/10、TRAIL_FTB_PASS 191 项标题与正文、158 条前置关系，正式 JAR 哈希不变。外部版本检查有连接超时。
- **恢复与离线包**　六个 FTB 文件的写入在隔离副本逐个注入异常，六次均恢复原哈希，正式更新前仍须备份。离线包 `build/trails16/absmod-0.16.0-1.21.1-ftb.zip` 已核对 12 个条目、内部校验表及随包迁移脚本。只含本体、任务及配套工具，不捆绑其他模组。

- **两种编号复验**　RoseWorkshopTest 改为沿任务实际关联回查显现、共鸣和根任务。默认编号与既有实例随机编号两套配置分别通过 shop-locale5、shop-upgrade5 的三项实机回归。release-locale5 无测试标志重建成功，JAR 哈希仍为 `58cfd344db050e593dc7c820e897e8725f5ed5ab0a7a24e60ff0fe05eb18acc5`。check_handoff.py 分别识别两套配置的 0 和 29 个本地编号，均核对通过。

### 2026-12-26 · DELIVERY · FTB 修正已安装

- **安装范围**　从 `8c86294` 接续，仅更新 1.21.1 miao 的四个 FTB 章节与两张语言表。本机清单 `build/trails16/installed-locales.json` 记录目标与哈希。旧六份配置备份在实例的 `absmod-backups/20261226-185029-ftb-900678`，旧文件与写入结果已逐份核对。本次无需保留额外的本地编号。保留已有 Curios，只额外安装暮色森林、灾变与 Lionfish API。未写入玩家世界。
- **装后复测**　以 miao 实际 13 个 JAR 和六份任务配置的新副本启动中文 Minecraft，用 0.15.0 九守开发世界的已升级副本重开。证据在本机 `build/trails16/locale-zh_cn-1798282239`。核对 `initial-ftb.json` 与安装清单，JAR 逐个比对。日志记录 GUARDIAN_REOPEN 9/9、终章与全部奖励，GUARDIAN_FTB_SCREEN 主章 191 项，客户端正常保存退出。FTB 重写四章后逐项核对 `rendered-links.json` 的四章 222 项、主章 158 条前置、任务和奖励编号、选做状态及 15 个多件收集数量。简中 `rendered-quests.json` 的 483 个字段与导出表完全一致。未从 PCL 登录，未进入个人存档。
- **下次接续**　按本页开头命令核对安装与远端。此次的六文件备份只用于还原本次任务修订。回到 0.15.0 需另外使用早期备份和对应世界副本，不能直接对已经载入新维度的世界移除模组。其余七场实战和团队数据仍在[任务单](CURRENT_TASK.md)中。核对 FieldGuideItem 的主副手和潜行条件后，已在 PLAYER_GUIDE、EXPEDITIONS、FTB_1211 中区分用于查战绩的原版地图与用于寻址的暮色魔法地图。同次更新 STATUS 和本页，正式 JAR 与已测任务内容保持不变。
