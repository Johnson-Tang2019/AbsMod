# 0.50 · 在研磨和升阶清单中查材料

适用于 Minecraft 1.21.1 NeoForge 21.1.265。新增操作仅用客户端在原有菜单中展示资料。材料卡没有新增联网消息，不能直接保存方案、交易或购买。

## 玩家操作

在研磨材料、升阶路线、备料计划或手册保存的清单中，把鼠标放在材料格上看提示，普通左键点击查看来源。可以查看已有的材料。左右方向键翻动来源和关联的手册正文，上下方向键在尚未备齐的材料间循环。保存的清单会跨页寻找，研磨和计划按当下所选的单步或合计查找。Esc、退格或左上角返回先退回材料说明，再回到进来时的菜单。原件被替换或清单失效时返回重查。

- 回响碎片可直达 151、119、120、109 页，了解三位下界守卫、地标、奖励、研磨和下界淬响。实际兑换仍需站立，主手观察手册，副手普通玫瑰金锭，对空使用后预演并确认，另备四片普通紫水晶碎片和背包位置。
- 紫水晶碎片和紫水晶块可直达 233、235、236、238 页。以一片碎片在樱泉岸边下种。樱晶可直达 234、235、237、77 页，了解成熟后染樱或原采矿路线。玫瑰金锭可直达 78、45、109、151 页。
- 普通手册的副手对照新增露樱桃和玫瑰金锭，共 16 项。点对照可查第 72、109 页，不会实际发起采收、尝鲜或交易。原角色手册和普通手册其他链接沿用原入口。
- 在普通手册中按 Ctrl+F 打开目录，Ctrl+R 查游玩路线，Ctrl+J 查个人足迹，Ctrl+K 查按键。目录支持用足迹卡上的操作短语找页。输入“染樱并刷满，收双晶”即可查第 238 页，在搜索框再按 Ctrl+F 全选查询，按 Enter 读正文。

## 验证边界

- 离线检查真实类的 280 套方案和 1,835 个单步或合计用料项，穷举一至十三行的 393,221 次前后查缺判断，检查从空书到 238 页的 239 种长度。额外检查发布包里的中英文键和 27 个正文目标。直接研磨的两种模组材料还要用真实客户端验证。
- 材料实机使用隔离平坦单人存档，种子 1919。测试程序提供武器、材料和 12 级，操作实际服务端菜单及客户端点击，主动增减回响碎片，再在服务端把同种武器换成副本。检查真实库存、经验、进度、计划及失效状态。每个语言同时测 320 × 240 和 440 × 272 逻辑窗口，每次显式保存一次计划，共 6 次开菜单和 36 张截图。测试物资不是玩家自然开荒所得。
- 关服后验比对配置中的每个模组哈希，在 `level.dat` 和玩家 NBT 各自核对 12 级经验、普通弓一阶转暗黑八阶的合计计划。个人进度里已有备料计划，未完成三级研磨和下界淬响兑换。用候选一原记录的临时副本分别改经验、目标、职业、转暗标记和三个进度，11 个反例全部拒绝。没有覆盖原测试记录。
- 对照实机另开隔离存档，检查 8 组建议、16 个副手入口、2 次配方物资变化、真实工作台七格制一把首刀。旧版 0.39 的两份记录 `1798392090902` 与 `1798392251834` 保持 13 个入口的严格校验。旧档记录复读不等同于重新启动旧客户端。
- 测试按键以客户端界面事件和明确的 GLFW 修饰位调用。没有改动系统键鼠或玩家按键。尚未验证真实键盘组合、任意第三方模组挂件、自定义字体、多人或玩家旧世界。

## 故障与恢复

候选一简中材料 `1798707246341` 的返回按钮左边框在窄屏被 FTB 按钮遮住约两像素。候选二将左上角按钮移到安全位置，保留原菜单标题下方的不可操作区域，避免二次点击碰到付费按钮。高度不足时只在底栏实际遮挡时压缩布局。材料清单失效后禁用页签，翻页立即清空旧行坐标。候选一副手场次 `1798707164922` 受夹具固定 232 页影响中止，改为按包版本校对普通手册后，简中 `1798707330039` 通过。

## 候选二实测

校对 JAR 的 SHA-256 为 `4161627b0ca06b7d7345dd575044903590add7a6919eb8a910a9f5cffab5ef9f`。分工目录中的 5 个生产类、4 个测试类、3 个脚本已合入工作树。主树后续为早期场次补了历史路径查找，复验时用主树当前脚本。

| 系列 | 简中 | 英文 | 结果 |
| --- | --- | --- | --- |
| 研磨、转暗、合计、清单 | `1798708085467` | `1798708165494` | 各 36 张，6 次开菜单，主动保存清单 1 次，无付费，关服后验通过 |
| 窄窗副手对照与建议 | `1798708313752` | `1798708243875` | 每语 14 张，8 种建议、16 个副手入口、2 次配方对照和 1 次实际制刀 |

每个窗口都测了能付费时打开材料卡再点原确认位置、点原清除位置找上一缺项、换同型武器后拒绝切页、清单翻页后旧坐标失效、连续返回及原页筛选恢复。用显式 Ctrl、Alt 和 Super 修饰位验证卡片不抢翻页、下移和退格，原地改成 512 × 240 再恢复，正文和选择未丢。512 × 240 只检查控件布局和状态，不作为独立截图窗口。

实拍 `320-05-route-source.png` 可见窄窗返回按钮完整避开 FTB 齿轮，英文第 151 页的页码会换到下一行，全部内容仍在卡片内。`320-18-stale.png` 显示原件或清单有变、页签和前后缺项禁用。`440-02-tint.png` 展示樱晶点击第 234 页后的染樱说明。

## 候选三的 FTB 复查

JAR 的 SHA-256 为 `0e3dcddfb361e3b41efc545dfcdd137b64c97b2614e96e1ac1b62f3a37bc2f49`。与候选二逐字节比对，材料卡和手册入口涉及的五个客户端类相同。两个语言文件的唯一变动键是 `message.absmod.spring_tray.tint_full`。此包离线检查通过。

两种语言都在主树的隔离工作区 `build/season50/quest-visual` 运行，均使用新建在本次版本预备区的六份任务文件、上一版预备区的 12 个配套模组和候选三。任务文件与主树导出一致。截屏尺寸 1320 × 816，逻辑窗口 440 × 272。测试程序仅在新建存档中开 FTB 任务和查阅对应页面，未替玩家完成挑战。

| 语言 | 场次 | 面板和显示 |
| --- | --- | --- |
| 简中 | `1798708391199` | 103 项通过。4C 和 DF 至 E4 的正文依次 11、10、9、8、7、6、10 行。|
| 英文 | `1798708591217` | 103 项通过。4C 和 DF 至 E4 的正文依次 12、10、9、8、8、7、11 行。|

4C 介绍左键点材料、上下查缺项、Esc 返回和保存清单。DF 对应 233，E0、E1、E2、E3、E4 分别对应 235、236、234、237、238。逐张复查两语这七张实拍，未发现文案被挡住或挤到屏外。实测这七项的内容高度均比容器可用高度小三个逻辑像素。进度和团队数据按关服后实际文件核对。材料卡的实机点击记录为候选二，候选三只复验二进制、语言和离线导航。

## 快捷键故障与复测

候选四的简中实机 `1798709242171` 与诊断场 `1798709426442` 都在普通手册 Ctrl+R 断言中止。FTB Quests 2101.1.37 把 `key.ftbquests.gui.search` 和 `key.ftbquests.gui_editor.toggle_crosshairs` 注册为 GUI 中的 Ctrl+F 和 Ctrl+R。检查其客户端字节码，前者仅供 `QuestScreen.keyReleased`，后者仅供 `QuestScreen.keyPressed`。同期 TaCZ 的 R 换弹与 Alt+R 退弹只有游戏内的按键上下文，未触发此次冲突。

候选五仅在普通手册会话和其子页中辨认这两个固定键名、GUI 上下文与原组合，不改 FTB 注册或按键文件，不放行其他未知冲突。副手交换裸 F 在书内不占 Ctrl+F，显式改成 Ctrl+F 后优先。外部输入框有焦点、额外按下 Shift 或 Alt、没有 Ctrl 时均不截取快捷键。

实测包 SHA-256 为 `727980b009c078e355fc28ea909a0bec0aacf9a0fcade9c6c64ebcfc702765dd`。两场均带 12 个清单依赖，使用 320 × 240 逻辑窗口，GUI 比例 3。每场实拍 23 张，关闭后核对 `last=238` 和 `stars=[117]`。

| 语言 | 场次 | 检索并按 Enter 直达 | 普通、地标、行旅、守卫的最大行数 |
| --- | --- | --- | --- |
| 简中 | `1798709659343` | 染樱并刷满，收双晶 → 满盘春响 | 13、11、13、14 |
| 英文 | `1798709871439` | Tint, chime, take two → Full Bloom | 14、12、13、14 |

每场通过 `INDEX_SHORTCUT_PASS chords=FRJK external=4 conflict=1 action=238`。测试通过 NeoForge 的按键事件入口和客户端屏幕方法传入组合键，检查实际开启的界面、返回原书与查询选区。临时修改的是隔离客户端内存中的副手交换键，检查后立即恢复。两语均查看 `screenshots/23-operation.png` 的唯一结果以及 `14-last.png` 的第 238 页正文。英文结果的摘要两侧会截短，标题和打开后的正文完整。

关服后逐条校对每语 238 页普通手册、15 页地标、22 页行旅和 47 页守卫，合计 644 页。检查当前语言、行数、宽度、页码和正文，保留其他书籍的链接与菜单断言。另用当前脚本复读八份历史日志，覆盖 0.45 至 0.48 和前期的 0.50。旧包没有 `GuideShortcut.class` 时保留原截图要求。

真实 JAR 离线检查另覆盖 1,024 种修饰位与焦点状态、9 项按键映射、两语各 132 条足迹操作，65,534 个随行按钮编码互异，前 256 个编码不变。候选五再验材料导航算法，`MaterialGuideScreen`、`MaterialPages`、`TemperingScreen`、`SupplyPlanScreen` 与候选二的字节码相同。副手对照界面更新了快捷键处理，其 16 项实机点击记录仍归候选二。未在候选五复测 FTB 编辑器键盘操作，也未模拟硬件按键时序。

## 候选五的材料卡复测

以同一份 `727980b009c0` 开头的 RC5 包再跑两场材料来源。沿用原夹具提供的测试物资和 12 级经验。两场均先用 320 × 240 窄窗口，再切到 440 × 272。使用主树 `tools/field/material_guide.py` 与 `plannerfield`，在隔离目录中运行。游戏和测试夹具编译器均为 JBR 21.0.10 的同一组 `java.exe` 和 `javac.exe`。

|语言|场次|两种窗口的实际结果|
|---|---|---|
|英文|`1798710435043`|36 张，6 次开菜单，0 次付费，主动保存 1 次，关服后验通过|
|简中|`1798710527882`|36 张，6 次开菜单，0 次付费，主动保存 1 次，关服后验通过|

两语的 `320-05-route-source.png` 都能看到完整的返回按钮和回响兑换条件。按上下键跨页查缺项，按 Esc 回到原来的弓手清单，`320-15-return.png` 和 `440-15-return.png` 都保留了第 2 页和只看缺项筛选。点紫水晶碎片可读第 233 页，替换成同种武器后旧资料页会禁用。玩家数据和 `level.dat` 均保留 12 级经验和普通弓一阶转暗黑八阶的合计计划，没有触发三级研磨和下界淬响兑换。

这两场仅复测材料界面。运行时使用当时的六份 FTB 文件，后续两语 DF 和 E1 的文案修订由单独的任务面板回归核对。

## 本机复验

在仓库根运行。使用 Windows、PowerShell、Python 3.14、JDK 25 和游戏用 Java 21。按 [1.21.1 开发环境](PORT_1211.md) 配置 NeoForge 21.1.265 和 ModDev。`1.21.1NeoForge/build/moddev` 下需要 `clientLegacyClasspath.txt`、`clientRunVmArgs.txt`、`clientRunProgramArgs.txt` 与 `artifacts/neoforge-21.1.265.jar`。路径不同可用 `FIELD_JAVA` 指向 Java 21 的 `java.exe`、`FIELD_JAVAC` 指向能编译 `--release 21` 的 `javac.exe`。离线 Java 检查使用 `JAVA_HOME` 或本机可用的 JDK 21 以上版本。

`FIELD_MODS` 指向按 `1.21.1NeoForge/runtime-mods.json` 与 `docs/RELEASE_1211.json` 的 `local_dependencies` 准备的依赖目录。启动前逐件核对哈希，Ab's Mod 本体只从 `--jar` 读取。下例用本机保存的候选包和任务导出，其他检出需替换为自己打包的文件和匹配的任务目录。`build` 下的包、存档和截图不随源码分发。

```powershell
$env:FIELD_MODS = (Resolve-Path "build/season49/prepared-profile/mods").Path
$quests = "build/season50/prepared-profile-final/config/ftbquests/quests"
$candidate = "build/season50/rc5/absmod-neoforge-0.50.0+1.21.1.jar"
py -3.14 -B -X utf8 tools/field/material_checks.py --jar $candidate
py -3.14 -B -X utf8 tools/field/guide_controls_check.py --jar $candidate
py -3.14 -B -X utf8 tools/field/guide_fit.py --jar $candidate --compact
foreach ($language in "zh_cn", "en_us") {
    py -3.14 -B -X utf8 tools/field/material_guide.py --jar $candidate --compact --lang $language
    py -3.14 -B -X utf8 tools/field/companion.py --jar $candidate --compact --lang $language
    py -3.14 -B -X utf8 tools/field/quest_visual.py --jar $candidate --workspace build/season50 --quests $quests --lang $language
}
```

`guide_fit.py` 会串行启动两次 `index.py` 的完整测试。只需单语回归可运行 `py -3.14 -B -X utf8 tools/field/index.py --jar $candidate --compact --lang zh_cn`。新场次按类型写到 `build/season19/index`、`build/season50/materials`、`build/forge18/companion` 与 `build/season50/quest-visual`。候选二的材料和副手记录位于 `build/season50/guide-dev` 中的相同相对路径，复读脚本会自动查找。

以下为已执行的关服后验，需保留相应隔离场次。复读不启动客户端。早期 FTB 记录使用场次自带的 `original-quests`，避免用后来修订的文案回验旧截屏。

```powershell
$rc2 = "build/season50/rc2/absmod-neoforge-0.50.0+1.21.1.jar"
$rc3 = "build/season50/rc3/absmod-neoforge-0.50.0+1.21.1.jar"
foreach ($case in @(@("zh_cn","1798708085467","1798708313752","1798708391199"),@("en_us","1798708165494","1798708243875","1798708591217"))) {
    py -3.14 -B -X utf8 tools/field/material_guide.py --jar $rc2 --compact --lang $case[0] --verify $case[1]
    if($LASTEXITCODE){throw "material $case"}
    py -3.14 -B -X utf8 tools/field/companion.py --jar $rc2 --compact --lang $case[0] --verify $case[2]
    if($LASTEXITCODE){throw "companion $case"}
    py -3.14 -B -X utf8 tools/field/quest_visual.py --jar $rc3 --workspace build/season50 --lang $case[0] --verify $case[3]
    if($LASTEXITCODE){throw "quests $case"}
}
$rc5 = "build/season50/rc5/absmod-neoforge-0.50.0+1.21.1.jar"
py -3.14 -B -X utf8 tools/field/guide_fit.py --jar $rc5 --compact --verify 1798709659343 1798709871439
py -3.14 -B -X utf8 tools/field/material_guide.py --jar $rc5 --compact --lang en_us --verify 1798710435043
py -3.14 -B -X utf8 tools/field/material_guide.py --jar $rc5 --compact --lang zh_cn --verify 1798710527882
```
