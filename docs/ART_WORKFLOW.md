# 贴图重绘工作台

## 0.50 · 樱泉晶盘

[生成器](../tools/art/spring_crystal_tray.py)是可编辑几何源。托盘用方解石、去皮樱木、樱花木板和铜镶边，角钉、亮边和晶簇按成熟、染粉与敲击状态组合。各面直接使用原版 `minecraft:block/` 材质名和随几何投影的面 UV。高亮面写 NeoForge 的方块光照属性，仅作读数提示。无新绘、重绘或打包的第三方贴图，无需图像模型。

调整轮廓、材质引用或状态条件后，在根目录执行 `python tools/art/spring_crystal_tray.py`，再加 `--check` 对比十份 JSON。检查 `assets/absmod/blockstates/spring_crystal_tray.json`、方块模型和物品模型，在游戏里分别从四边试刷，核对金边方向、四角与比较器。重新构建后执行 `python tools/art/texture_inventory.py --check --jar <发行包>`。仍沿用原有 PNG 及其重绘清单。

## 0.48 · 授粉枝第三颗果实

沿用[七张果园贴图](textures/orchard.md)，本次无新画或改色。资源根为 `1.21.1NeoForge/src/main/resources/assets/absmod/`。`blockstates/hanging_cherries.json` 用 multipart 在原有四份 `models/block/hanging_cherries_0…3.json` 上叠加对应的 [extra_cherry_0](../1.21.1NeoForge/src/main/resources/assets/absmod/models/block/orchard/extra_cherry_0.json) 至 [extra_cherry_3](../1.21.1NeoForge/src/main/resources/assets/absmod/models/block/orchard/extra_cherry_3.json)。只在 `pollinated=true` 出现。空枝和正常成熟的轮廓不变。

七个元素为三段果梗、果身和底面、前后两面高光。共增加 42 面，按原版方块局部坐标自动投影 UV，不烘焙新图。果实中线 x=8，z=4.82。由粉色羊毛、黄绿色陶瓦、白色陶瓦过渡到自有浅粉 `ripe_cherry_skin.png`。第三颗低于原果底缘，成熟时点击区底面 y=2。还原原版模型的材质槽时，同时核对额外挂果的同名槽。重绘需按上方 GPT Image 2 要求保留原图和工作稿，用南北视角查看高光与垂坠轮廓，再用清单脚本核对发布 JAR。重画果皮不能取代几何调整。

**2026-12-25 美术边界**　香草纪元：食旅纪行的任何贴图均不得直接使用，不导出、改色、转贴、截取入库或写入 Ab's Mod。其作用限于只读参考模组列表、任务组织和玩法。FTB 的图标用现有注册物品 ID。光影对照图是独立测试客户端的实机截图，不作为贴图原稿。

先在 [4,933 张入包 PNG 索引](TEXTURE_REPAINT.md) 按主题查文件。每一行保留原尺寸、可见区域、透明像素数、五个以内的代表色和 SHA-256，点「源码」可直接查看当前图。完整美术约定见 [ART_GUIDE](ART_GUIDE.md)。本文补充图集坐标、重绘时应锁定的位置和样片验收方法。

## 只换一张图

1. 先确认正在玩的版本、物品 ID 与状态。例如想改满弦弓，打开[弓的索引](textures/bows.md)，找到对应阶的 `_pulling_2`，一起对照静止、初拉、半拉三张。若实际游戏有更高优先级资源包，先检查其同路径文件。
2. 点击源图另存为参考。记录该行的宽高、透明外框及 RGB 色样。以原图左上为 (0,0)。右边界、下边界是下一格的位置。例子中若外框写 2,4,30,31，在 32×32 画布内保留左 2、上 4、右 2、下 1 像素的空白。外框包含透明度很低的光晕。握点、眼睛和接缝要对照原图另标。
3. 使用用户指定的 GPT Image 2，以当前图做编辑输入。只提供用户同意的参考。工具只暴露内置图像生成入口时，在清单中如实标记版本未知。图集保留大图、实际提示词、输入来源、坐标和导出工具。旧图无记录时将以下描述当作重绘建议。
4. 可先在游戏资源包目录制作一个试样包。根目录放 `pack.mcmeta` 和 `assets`。示例内容为 `{"pack":{"pack_format":34,"description":"Ab's Mod 1.21.1 · 美术试样"}}`。按清单路径原样放一张图，例如 `assets/absmod/textures/item/bloom_tea_house_keepsake.png`。内嵌厨具包从自己的 `assets` 层开始，保留原命名空间与署名。置顶启用，F3+T 重载再比对。退出试样只需停用该包。正式改图回到源码路径。
5. 两条路线共享的模型、骨骼、物品 ID 和存档数据默认不动。更换源图后，先在副本执行对应打包器，核对输出差异，再替换获准修改的文件。保留原九阶喵刀。动画图连同 .mcmeta 一起比较。工具生成的索引页会被覆盖，长期说明写在本页或 [索引脚本](../tools/art/texture_inventory.py) 的分组说明中。

### 可复制的重绘提示词

下列模版为后续重绘建议。把方括号替换为索引中的实际值，同时上传该张源 PNG 和同组对照图。

> 编辑第一张 PNG，第二张只用作同系列材质对照。制作 Minecraft Java 1.21.1 的[物品图标或逐面 UV 材质]。画布[宽高]，保留原始长宽比、朝向、透明边缘及[外框]。固定[手柄、耳尖、眼睛、接缝等锚点]。保留[色样]的明暗层级，主光从左上照下，边缘在深色和浅色底都要可辨。本次只重画[部件]，让[轮廓差异]在 16 像素快捷栏里仍然可见。透明区域保持真正的 Alpha，无文字、阴影底板、水印或棋盘格。只输出正投影平面纹理。若为图集，所有格心、格线、朝向和留白跟第一张完全一致。

对模型蒙皮，将最后的光照改成均匀漫反射，保留原有明暗层级。材质图只绘制摊平的毛、布、金属、晶体等局部，不生成整只角色立绘。上一次打包成功的图作为套准参照。若输出尺寸不符，装配时先按整张画布等比对齐，再核对每个部位。缺块和串格需要回到绘制步骤修正。

## 0.20.0 · 矿面和器具

[13 个文件的尺寸、色样、引用及路径](textures/survey.md)与[两份原画、提示词和格位表](../art/vein_atlas/README.md)配套。矿面以暗红下界岩和象牙色末地石区分维度，普通石和深板岩里的欧泊都保留蜜桃色与薄荷绿碎屑。手持镜和锉的握点都在左下角。更换时保留图集顺序、透明边和物品模型的握点。原图通过图像生成服务绘制，请求 GPT Image 2，服务没有回传可核实的修订号。代码只按像素中心抽取格子并打包。

运行 `java tools/art/PackVeinAtlas.java` 后按本页末尾重建，检查 4 个方块、4 种产物和 5 件器具。切换自然光、提灯和光影，在实机检查相邻矿面和物品栏，避免将小窗截图当作原稿。

## 0.15.0 图集复原

### 六境藏品

[未裁切原稿](../art/landmarks/keepsakes.png) · [生成提示词与原图哈希](../art/landmarks/sources.json) · [裁切代码](../tools/art/PackLandmarkKeepsakes.java) · [成品](textures/landmarks.md)

原图为透明 1536×1024，三列两行，格宽格高 512。每格单独完整缩放到 128×128 透明画布的 (1,1) 至 (127,127) 内，四边留一像素，预乘 Alpha 和双三次插值。要求不同轮廓，局部梅紫描线，象牙高光与少量樱粉统一六件。只需替换单件时锁定其余五格，复查未动图的哈希。

|格子左上|物品|重绘时保留的识别点|
|---|---|---|
|0,0|花宴茶盏|粉釉杯碟、金边、液面一枚花瓣，杯耳在右|
|512,0|溪声水轮|木轮辐、轴心粉晶、下方蓝绿水花|
|1024,0|露羽星盘|蓝金弯月、金星、斜向白羽，羽尖与弧线留空|
|0,512|雪绒铃|淡紫铃体、白绒边、蓝紫蝴蝶结与铃舌|
|512,512|琥珀日晷|沙岩底座、三角晷针、金色刻度和琥珀日轮|
|1024,512|潮生珠贝|贝壳朝上打开，粉白珍珠与两侧弯浪|

### 九守常态与觉醒

[六张实体图](textures/guardians.md) · [奖励小图](textures/trophies.md) · [实拍](GUARDIANS.md)

每对图都在同一组 UV 上切换。两相对应的纹理块必须重合。像素区间方向以代码中起止值为准，部分 V 轴倒序。换贴图可调颜色和纹理，耳长、羽翼形状、角度和尾长要改对应 Form 的几何。

|组别|画面安排|坐标与原提示词|
|---|---|---|
|兔、鹤、狐、狮|1254 方图，第一排珍珠、绒、羽、波纹，第二排金、墨、丝、锦，第三排玫瑰、玉、春叶、余烬，末排四双眼。眼睛保持横向位置和高光方向。|[WildPaint](../common/src/minecraft1211/java/com/abyssredemption/absmod/client/boss/WildPaint.java) · [原始记录](../art/wild_guardians/atlas-sources.json)|
|月绮灵鹿|左上象牙和腮红共用毛色，右上晶体存在翻转坐标，左下金饰、丝带、深色和天空，眼部取 (637,681) 至 (1250,1117)。|[HartMesh.Surface](../common/src/minecraft1211/java/com/abyssredemption/absmod/client/boss/HartMesh.java) · [原始记录](../art/moonveil_hart/atlas-sources.json)|
|螯、凰、鳐、龙|4×4 材质格。列行从 0 数，每格起点 (列×313+8, 行×313+8)，终点加 297。另留 (7,728) 至 (28,749) 的墨色及 (1072,529) 至 (1087,549) 的反光。|[AstralForm.Material](../common/src/minecraft1211/java/com/abyssredemption/absmod/client/boss/AstralForm.java) · [原始记录](../art/astral_guardians/atlas-sources.json)|

八徽[原稿与创作说明](../art/guardians/sources.json)为 1774×887，四列两行。上排兔、鹤、狐、狮，下排螯、凰、鳐、龙。按 [PackGuardianCrests](../tools/art/PackGuardianCrests.java) 从 x=0、444、887、1331 分别取宽 443，分行 y=438。每件预留耳尖、翅尖、钳角和底部空白。灵鹿的[月绮之心](../art/moonveil_hart/sources.json)为另一张 1254 方图，经 PackPetalSprites 单独缩为 128 方图。检查副手反面和挤出边缘，避免透明小碎点。

### 织霞铳

[原稿及创作说明](../art/petalweaver/sources.json) · [打包器](../tools/art/PackPetalSprites.java) · [运行时纹理](textures/petalweaver.md) · [瞄准实拍](PETALWEAVER.md)

- 主图 daydream 与 moonlight 均为 2172×724。枪口朝左，枪托朝右，圆角方镜在上，大弹匣在下。保留珍珠白、缎带、细碎花瓣和粉紫晶体，暗线改为淡紫。避免完整五瓣花、方块堆砌和用户否决的旧侧视小图。换弹时弹匣和主体分离，不能把接缝绘成连续图案。
- 最终 UV 为 2172×1978，主图贴 (0,0)。opal 为 1254 方图，贴 (0,724)。eyepiece 从 1402×1122 缩至 900×720，贴 (1262,732)。[PetalShell](../1.21.1NeoForge/src/main/java/com/abyssredemption/absmod/neoforge/arsenal/PetalShell.java) 决定局部轮廓，[PetalMesh](../1.21.1NeoForge/src/main/java/com/abyssredemption/absmod/neoforge/arsenal/PetalMesh.java) 以图集宽高归一化，[PetalLens](../1.21.1NeoForge/src/main/java/com/abyssredemption/absmod/neoforge/arsenal/PetalLens.java) 区分离轴反光与开镜准星。九阶和暗黑八阶分别共用底图，阶段嵌饰由模型控制。
- 主图旋转 −0.769 弧度后置入 384 方格，HUD 为 576×192。镜具图截取 daydream 的 (919,0) 宽 896 高 221，再旋转 −0.48 弧度。effects 是 1254 方图，左上普通闪光、右上暗线闪光、左下弹药，格宽 627。两相闪光另缩至 64×64 粒子。检查弹匣空满、开镜正中、鸣枪闪光、换弹时双手及第三人称。
- 改画仅需打包 PNG。枪骨骼和索引导出器 [blossom_arsenal.py](../tools/art/blossom_arsenal.py) 还会写配方与战斗数据，单纯换色不必运行。

## 旧版素材与难点

- [刀](textures/blades.md)、[弓](textures/bows.md)、[杖](textures/staves.md) 分开处理。刀的护手、柄根及斜率决定握持。弓杖沿用樱枝、花蕾和枝冠，不加猫元素。弓的弦线跟随拉距，17 组各四帧。杖保留握点再变顶端形状。普通九阶刀不覆盖，暗刀实际阶段查 dusk_blade。刀光还依赖 [几何](../common/src/minecraft1211/java/com/abyssredemption/absmod/client/MeowSlashGeometry.java) 和渲染透明度，切勿把挥刀残影烘焙在实剑图上。
- [猫纹理示例](textures/cats-pink.md)中每种底色有 512 个路径。改底色时对照成年、幼年、重点色、白斑和眼睛，先验证一只，再考虑整组同步。相同 SHA 的文件可能属于不同基因。避免直接对整组替换同一个文件。遗传逻辑和外观有独立入口。
- [剑灵](textures/spirits.md) 先确认实际加载的模型和 fallback。要换脸或衣服，先取同版模型的逐面 UV，按骨骼填充。原设计稿、测试 PNG 和现用模型分开保存。检查背面头发、裙片、耳尾和走动时的接缝。[花庭角色](textures/court.md) 的旧脚本能同时覆盖图和几何，重绘前先保存新版原稿。
- [工坊](textures/workshop.md)、[护甲](textures/armor.md)、[饰品](textures/charms.md) 先定浅粉主体轮廓，再用梅紫窄边分开粉色和白色，极小部件只保留一个金属或宝石亮点。图标与穿戴层分别制作。护腿的纹理不写进头盔和胸甲层。
- [灯纸](textures/furniture.md)、[香薰和矿石](textures/garden.md)、[果园](textures/orchard.md)、[奶昔](textures/drinks.md) 的小尺寸图标先检查轮廓。可平铺的纸、矿石边缘和玻璃高光还需在三块相邻方块上检查。灯光亮度、透明层和 GUI 色彩还受代码控制。
- [农夫乐事](textures/kitchen.md) 与[森罗物语](textures/cookery.md) 要保持版本 UV、动画帧顺序、命名空间和许可文件。原版方块拼装的六座建筑没有单独的建筑 PNG，若改屋顶与外形应改 [花园组](../art/landmarks/garden_sites.md) 或 [边境组](../art/landmarks/frontier_sites.md) 生成器并在新世界验证。

## 复现与留档

在根目录运行 `$env:JAVA_HOME="C:/Program Files/Java/jdk-25"` 和 `python -B tools/art/verify_sources.py`。脚本在临时目录重新打包 0.15.0 原稿和枪械数据，逐字节比较，不改源码资源。换图后更新清单中对应原稿的哈希及真实制作记录，再按 [清单说明](TEXTURE_REPAINT.md#复查与重新生成) 更新索引。保留最少一张快捷栏实拍和一张世界中实拍，另记资源重载、可选模组和回退情况。

每次补记日期、任务号、原文件与输入许可、工具实际报告的版本、提示词、裁切和朝向、UV/模型改动、生成后 SHA、游戏截图和遗留缺陷。若找不到早期原始提示词，保留「画法待核」和可执行重绘建议。
