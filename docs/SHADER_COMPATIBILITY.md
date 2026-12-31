# 1.21.1 光影兼容与回归

## 0.51 · 晶盘准星引导和低帧率

验证使用 1.21.1 NeoForge 21.1.265，执行[从天然晶洞开采到晶盘收获](GEODE_SOUNDING_FIELD.md)。渲染包名和回退标志在每个取图点读取。前六场共 174 次。每场另核对十张 HUD 画面，包含三次正确命中、中央误刷、隐藏界面和换空手控制。通过采样中的图形检查，不代表所有帧、玩家瞄准难度或其他资源包已验收。

| 场次 | 客户端与限制 | 生长及刷边两段实际帧率 | 命中的三条边 | 构建 |
| --- | --- | --- | --- | --- |
| `1798725911422` | 无 Iris，英文 10 FPS | 9.99、9.99 | 北、西、北 | RC2 |
| `1798726193150` | Complementary Reimagined r5.9.3，30 FPS | 29.87、29.88 | 西、北、东 | RC3 |
| `1798726390924` | MakeUp Ultra Fast 9.6a，20 FPS | 19.96、19.96 | 西、东、西 | RC3 |
| `1798726593353` | Complementary Unbound r5.9.3，30 FPS | 29.89、29.92 | 东、南、东 | RC3 |
| `1798726792699` | Iris 开启，光影关闭，30 FPS | 29.88、29.89 | 东、西、东 | RC3 |
| `1798726992807` | 无 Iris，简中 60 FPS | 59.62、59.68 | 东、西、南 | RC3 |
| `1798727635421` | MakeUp Ultra Fast 9.6a，20 FPS | 19.96、19.96 | 东、西、南 | RC4 |
| `1798728238677` | 无 Iris，英文 10 FPS | 9.99、9.99 | 南、西、北 | RC4 |

第一行和最后一行为英文，其余为简中。启用 Iris 的场次使用 Iris 1.8.12 和 Sodium 0.6.13，无 Iris 场也没有 Sodium。帧率按客户端实际提交帧数和墙钟算，两段约 90 秒和 7 秒。八场合计 232 次渲染取样，均未报告回退。RC2 后改用 `isLoaded` 查客户端区块；RC3 到 RC4 只有英文语言文件变化，已逐项比对。截图见[渲染对照](../art/validation/0.51/README.md)。

### 金点的校验修正

第一次 MakeUp 场游戏正常收获，但复核脚本把金点预期位置固定在准星左方 32 像素。实际差值为 `(-32, -4)`，角色离开了默认站位。复核时从存档重建观察位置，按目标边、盘心及视线方向单独推算两个轴的偏移。原截图重新通过，未调整游戏判定或修图。从 `1798726792699` 起客户端在误刷及三次追边时另外记录四个眼位。最终包重跑 MakeUp，核对直接采样的眼位、29 张截图、金点和三次耐久消耗。

`tools/field/sounding.py --verify 场次号` 只读复核。开新场指定 `--run --jar 包路径 --profile makeup --fps 20`，配套资源需自行提供。RC4 的 `1798727841759` 在播种后中止，无完整关服记录，未计入以上场次。另一窗口的原生崩溃留下 `d3d11.dll` 堆栈，不能据此判定本场的原因。将图形场次错峰后，独立新档 `1798728238677` 通过 29 张取图、三次命中和关服复核。

## 0.50 · 樱泉晶盘与缺料清单

五次隔离单人生存使用同一份 0.50 正式本体，1.21.1 NeoForge 21.1.265，简中 960×720，界面倍率 2。四组使用 Iris 1.8.12、Sodium 0.6.13，另有一组不加载二者。每组按[首簇合成](HEART_FROM_SHARDS.md)操作，从采矿到播种、自然成熟、追亮边敲三声、双盘采收复种、合成心和刀、打开材料来源和手册再返回。图片来自实际游戏。[并列原图和场次](../art/validation/0.50/README.md)

|场次|真实渲染配置|返回前后清单矩形内差异像素数|
|---|---|---:|
|`1798714277705`|无 Iris 和 Sodium|0|
|`1798714094633`|安装 Iris，光影关闭|0|
|`1798713491736`|Complementary Reimagined r5.9.3|1|
|`1798713912474`|Complementary Unbound r5.9.3|0|
|`1798713729012`|MakeUp Ultra Fast 9.6a|7|

每场的 `TrayRendererProbe` 在 22 个取图点读取实际包名、开关、Iris 回退标志及 Sodium 状态，共 110 次。未发生回退。自然生长两次各 900 刻。五组都可看到三声提示。MakeUp 下盘身较暗，另外两套包的边缘和晶体高光较亮。蒸汽会短时飘过晶面。输入脚本能定位亮边，真人辨识难度尚未量化。

`TemperingScreen.panel` 的清单矩形 592×440，四角各 2×2 像素透出天空。Reimagined 首次复读时发现坐标 (774, 578) 相差 1 个色阶。按实际绘制的两个矩形核对 260,464 个不透明像素，保留文字、图标和所有绘制边框，零容差。表中所有差异都限于透明角，单通道差最多 1。修正后从原关服证据重新核对。以逐像素遍历交叉检查 20 份菜单，修改记录中包名、回退或取图次数等 30 个内存反例全部被拒。

`tools/field/heart_tray.py --profile` 可加 `plain`、`iris-off`、`prism`、`unbound` 或 `makeup`，检查所需本地输入的版本和哈希。只在新的 `build/season50/spring-tray` 子目录布置。重读只用 `--verify <上表场次号>`，不接收替换包和版本参数。具体启动参数见[合成实测](HEART_FROM_SHARDS.md)。无光影旧档缺渲染探针，用原始启动记录复查，不算入这 110 次。

五场各有 98 条 FTB 实体图标设置缺失、12 条灾变字幕缺失和 2 条外部标签加载错误。未修改这些模组的资源。本轮不覆盖挥刀、战斗特效、光影热切换、其他包和个人整合包。

## 0.41 · 主手刀只画一次

[实测记录](BLADE_WRIST_FIELD.md) · [玻璃副手原图](../art/validation/0.41/README.md)

0.16 对类优先级的判断需要更正。0.41-a 逐次记录时发现，手持玻璃开启 Reimagined 会把同一把刀画在同一位置两次。旧入口在 Iris 之前返回。0.41-b 使用 `@Inject(order = 1100)`，让 Iris 的默认 1000 先判断实心和半透明轮次，同时保留无 Iris 路径。无需安装 Iris。

本机 Reimagined r5.9.3、Unbound r5.9.3 各看到两次手部事件、一次主手喵刀提交。关闭 Iris 光影和无 Iris 各一次。左右手各五刀、两次原版持剑对照、一记暗黑重击。观察者记录实际绘制，并用 `wrist_pipeline.py` 复读导出类和中止路径。这一轮未覆盖 MakeUp 和其他外部动画。

## 0.34 · 第一人称校准和听锋

[实际五场](BLADE_CALIBRATION_FIELD.md)覆盖无 Iris、Iris 关闭光影、Complementary Reimagined 和 Unbound r5.9.3、MakeUp Ultra Fast 9.6a。早期用 K 会触发 Iris 停用光影，默认改为右方括号 **]**。更改后校准、冲步与反击期间各组保持所选管线。MakeUp 的刀面和敌人明显偏暗，未改写外部曝光。[实拍对照](../art/validation/0.34/README.md)。

## 0.18.3 · 持刀往返下界

[三场双端复测](BLADE_FIELD.md#0183-跨维度换刀)覆盖无 Iris、MakeUp-UltraFast 9.6a、Complementary Reimagined 与 Unbound r5.9.3。每次转移后分别核对持刀端与旁观端的实际光影包、Iris 的回退标志和本模组的柔和模式。两组开光影的场次中，Iris 1.8.12 和 Sodium 0.6.13 均回到各自选定的包。下界只由 MakeUp 和 Reimagined 持刀端进入，Unbound 只作主世界观察。

[游戏原图](../art/validation/0.18/README.md)里能看出下界的色调和环境光会使刀身偏红、亮度降低。旁观画面中的 MakeUp 会使受伤的靶子接近纯红。光影包的未知变量提示、部分第三方音效缺字幕和联网超时仍在。记录只说明所列环境的加载和动作情况，未覆盖其他包或外部手臂动画。

## 0.18.2 · 读条、换手与光影

[七场双端对照与复现](BLADE_FIELD.md#0182-战斗状态条) · [实拍视频](../art/validation/0.18/tempering-182.mp4) · [英文小窗口](../art/validation/0.18/hud-compact.png) · [简中重击](../art/validation/0.18/hud-owner.png)

- 验证原版管线、启用 Iris 但关闭光影、Iris 1.8.12 加 Sodium 0.6.13 配合 Complementary Reimagined / Unbound r5.9.3 与 MakeUp Ultra Fast 9.6a。分别覆盖了两端光影不同、对方关闭光影、资源重载、左右手、暗黑重击与中断。实际持刀、身体和刃光逻辑沿用 0.18.1。包体没有内置光影。
- 光影开启时仍保留准星和动作栏空间。战斗与战意在左边两行。小窗口左手抬刀时，刀刃可能从半透明文字背景后经过。当前实拍中仍能读数。重击和取消文字仍显示在原动作栏，可能被其他模组的动作栏提示替换。
- 本机通过截图核对进度条、状态和换槽。旁观者开启界面时看得到动作，没有收到持刀者本人的冷却。对其他分辨率、聊天框尺寸、色调映射和 HUD 模组须单独复测。结果不涉及异地网络、显卡对比或第三方动作模组。

## 0.18.1 · 换刀、蓄势与光影

[新双端录像](../art/validation/0.18/blade-181.mp4) · [延迟换刀与中途加入实测](BLADE_FIELD.md#0181-换刀与中途加入)

- 使用 [0.18.1 正式包](https://github.com/Johnson-Tang2019/AbsMod/blob/8fc87bc770d0ce480c284a98ea396d9aced87050/docs/RELEASE_1211.json) 的本地专服和双客户端，Iris 1.8.12、Sodium 0.6.13，Complementary Reimagined 和 Unbound r5.9.3 分别作操作端、旁观端再互换。两次都在最低粒子和资源重载后复核暗黑刀及重击。两边各收到 48 次出刀确认。本机切到钻石剑后有一次旧确认抵达，未触发额外动作。重击主目标损失 90，右键中断无命中或磨损。两轮的钻石剑对照仍有原版横扫。
- 两轮共 1,307 张原始截图。50 毫秒场旁观者初阶第 13 刻未采到，视频的初阶段使用 75 毫秒场的完整序列。没有补帧。记录表示本机两套包与指定设置的测试结果。两把未绑定刀换槽及蓄势中途进圈另用无 Iris 双端测量。本机跨维度另见 0.18.3。实际跨网抖动、其他光影包和第三方玩家动画仍待验证。

适用 Minecraft Java 1.21.1、NeoForge 21.1.265、Java 21。Iris 和 Sodium 均为可选客户端模组。发布代码没有直接引用其类。下列测试只在独立开发目录运行，光影包由测试客户端自行提供。

### 另测 MakeUp Ultra Fast 与关闭光影的旁观端

补测 1798312776249 的 P3 发行包。Iris 1.8.12、Sodium 0.6.13 在两个客户端均启用。操作端选择 MakeUp Ultra Fast 9.6a，旁观端在 Iris 里关闭光影。模拟单向 25 毫秒，重载资源前后都校验实际加载的光影名、柔光选择和粒子选项。

|实拍|检查结果|
|---|---|
|[九阶连斩](../art/validation/0.18/makeup-combo.png)与[同场旁观](../art/validation/0.18/iris-disabled-combo.png)|操作端自动柔化，旁观端保留原亮度。两端均收到同序 47 次确认。九阶主命中 26 次，叠到 20 层。旁观端第 78 刻未采到，用第 84 刻并排抽查。|
|[重击命中](../art/validation/0.18/makeup-impact.png)|重击命中 1 次，主目标损失 90，保留弧线与落地环。取消时无命中、无磨损。护手下劈时短暂经过冷却提示背景。|
|[逐风与战意](../art/validation/0.18/makeup-tailwind.png)与[满弦准星](../art/validation/0.18/makeup-bow.png)|另在 1798312926051 简中 320 × 240 界面检查两种入口和手动柔光。8 项个人进度、8 项任务、8 个任务目标、6 页手册均在关服后复核。|

本场第一人称与旁观端共采 327 + 326 张图。两边仍可见其他模组的 FTB 图标与灾变字幕错误，原有初阶刀图尺寸会使纹理图集的 mip 级别从 4 降为 1。MakeUp 另有 `betterendforge` 的方块属性和 `fixedTaaCorrection` 的 uniform 解析警告。没有观察到光影退回或着色器编译失败。单独场地的视觉抽查不代表其他整合包或硬件上的性能。

运行下方命令前，在 `1.21.1NeoForge/build/lantern-verification` 下的 `mods` 准备同版 Iris、Sodium，`shaderpacks` 准备 `MakeUp-UltraFast-9.6a.zip`。光影包摘要为 `3ae0912d6a53be2d8e2913348d5851571046adec11011402466f78701347489c`，Iris 关闭对照沿用 `build/trail-prism`。测试只复制校验匹配的本地依赖到隔离目录。用户实例与发布包均不附带这些文件。

```powershell
$jar = '1.21.1NeoForge/build/libs/absmod-neoforge-0.18.1+1.21.1.jar'
python -B -X utf8 tools/field/blade.py makeup --viewer iris-off --one-way-ms 25 --sweep-check --heavy-first --jar $jar
python -B -X utf8 tools/field/tempering.py --lang zh_cn --compact --profile makeup --jar $jar
```

## 0.18.0 · 动作、回流与柔光

客户端按当前 Iris API 的光影包状态选择刃光路径。只安装 Iris 但关闭光影时仍可使用常规绘制。其他渲染环境或希望减少高亮时，潜行使用共鸣之心，在右上角手动选择柔和模式。该选项只保留到退出客户端。最低粒子设置另行生效，战意提示与满弦准星依旧保留。

- 同一出刀确认驱动握点、玩家、腕部和光弧。持刀者用自己的服务器状态抬手，附近旁观者只接收蓄势的开始和结束通知。取消蓄势不生成攻击或刃光。
- 光影模式保留半透明刃线并减少叠亮和花瓣。条带分段后同一小面的四个顶点使用一致透明度，避免某些材质程序把三角形的一个顶点的颜色铺满全片。启用柔光时回流粒子也会减少。
- 左手镜像同时翻转厚度方向，正反剔除保持一致。无光影和双光影都可能出现的左手透条问题不能只按光影包处理。原始贴图未变动。
- [出刀与握点](BLADE_CHOREOGRAPHY.md) · [测试场次、光影版本与限制](BLADE_FIELD.md) · [原始连续截图](../art/validation/0.18/)

### 延迟下的两套光影

在 v7 发布包上使用 Reimagined 与 Unbound 互换操作和旁观端，专服与两个客户端入场后模拟每方向 50、75 毫秒接收延迟。两轮均完成资源重载，客户端各收到和服务端一致的 49 或 48 条攻击确认。第 15 刻切槽和第 21 刻旁观同步的换剑过程可在[双端视频](../art/validation/0.18/blade-dual.mp4)第 10.35 秒后查看。这是本机回环实测，范围和复测命令见[延迟记录](BLADE_FIELD.md#双端固定延迟)。

### 研磨和击破回流

0.18.0 发布包在同一台机器上用四个独立世界启动游戏。每次先检查初次击破，手动打开柔和模式并再点一次回到自动，接着检查研磨、逐风发动和拉满弓。表中「开」表示减光路径生效。Iris 组每次读取实际包名和启用状态，并要求没有回退。无 Iris 的控制组须同时没有 Sodium。

|本地场次|渲染环境|首次击破|强制柔和|返回自动|逐风|满弦|
|---|---|---|---|---|---|---|
|1798305572715|原版渲染|关|开|关|关|关|
|1798305488953|Iris 已装，光影关闭|关|开|关|关|关|
|1798305297280|Complementary Reimagined r5.9.3|开|开|开|开|开|
|1798305401487|Complementary Unbound r5.9.3|开|开|开|开|开|

四组各保留 17 张原始帧，重读各自的 8 个个人进度、8 个 FTB 任务、8 个子目标、手册 6 页和材料结算。Reimagined 的[战意回流](../art/validation/0.18/tailwind-shader.png)能看到回流粒子和左侧的「逐风 发动」。[弓的满弦标记](../art/validation/0.18/draw-shader.png)在准星两侧。Unbound 的研磨页切回自动后右上角显示「光效 · 光影」。本次使用 Iris 1.8.12 和 Sodium 0.6.13。光影组仅在隔离目录加载，其他光影版本和模组组合没有由此得到验证。

复测使用 `tools/field/tempering.py --profile`，可选 `plain`、`iris-off`、`prism`、`unbound` 或新增的 `makeup`。与挥刀测试共用 [shader_profile.py](../tools/field/shader_profile.py) 的本地目录和摘要检查，所有依赖需事先准备，测试不会从外部下载光影包。请一次完整退出一组测试后再开下一组。

## 0.16.0 的绘制改动

- **喵刀和地面预警**。在本机 Iris 1.8.12 中，世界绘制阶段会把 `RenderBuffers.bufferSource()` 替换为分批提交的缓冲。该实现的 `endBatch(RenderType)` 直接返回。刀光和预警原先在 `AFTER_PARTICLES` 仍调用这个方法，无法自行保证当帧显示。现在 [EffectBuffers](../common/src/minecraft1211/java/com/abyssredemption/absmod/client/EffectBuffers.java) 在遇到替代缓冲时复用专用的原版即时缓冲，只提交当前特效。原版直接使用原有缓冲。保留半透明、加亮、深度测试和预警范围，不提交其他模组的整批图元。
- **第一人称**。Iris 会在副手玻璃等情形分开绘制实心和半透明手持物。双方原来都在 `renderArmWithItem` 入口可取消注入。0.16 采用优先级 900，原意是让 Iris 先筛选。0.41 记录了相反的实际调用顺序，见上方修正。退出时恢复矩阵栈。首领动作、伤害判定、武器贴图与挥斩节奏保持原值。
- **剑灵面片**。场次 2026122504 的剑灵出现密集彩色噪点，场次 2026122505 关闭 Iris 与 Sodium 后恢复。1.21.1 的 Bedrock 加载器先构造 1×1 占位立方体，再填入实际面片。Sodium 0.6.13 的 `CubeMixin` 在构造时已缓存占位坐标，快速绘制时可能跳过后填的顶点和逐面 UV。[AuthoredCube](../common/src/minecraft1211/java/com/abyssredemption/absmod/bedrock/client/AuthoredCube.java) 沿用原版骨骼与姿态树，单独提交作者定义的顶点、法线和 UV。改动限于 1.21.1 客户端的 Bedrock 面片及旧剑灵几何读取器。共用读取器的引路人和试炼守卫仍需另测。
- **提灯、瞄具与首领本体**。提灯沿用客户端方块光照，佩戴检查和光照包重算保持原有逻辑。TaCZ 1.2.0-hotfix2 本身提供 `IrisCompat`，负责手持缓冲、阴影阶段查询和整批提交。织霞铳沿用 TaCZ 的模型与第一人称瞄具通道，枪口闪光使用原版半透明粒子。九守材质沿用实体纹理和附加自发光层。没有为某款光影强制改写曝光、着色器或阴影参数。

## 验证边界

| 组合 | 覆盖范围 |
| --- | --- |
| Iris 1.8.12、Sodium 0.6.13、Complementary Reimagined r5.9.3、TaCZ 1.2.0-hotfix2 | RTX 5070 Ti 独立客户端。首轮 2026122501 的第三人称挥刀、暗黑重击和预警同屏可辨。初次截图使用 F1 隐藏了第一人称双手，修正测试夹具后另开 2026122503。复测中副手玻璃和主手刀同时出现，静止、挥刀、收招姿态不同，截图中未见双刀。重载后暗黑刀身、紫色刀光与最低粒子下露羽鹤的粉色冲刺预警同屏，预警底色仍能透出地板。 |
| 未装 Iris 和 Sodium、已装 TaCZ 1.2.0-hotfix2 | 对照场次 2026122502 确认第三人称人物、喵刀、副手玻璃、粉色刀光和地面预警。面片修复后，场次 2026122507 使用原版缓冲，5 次动作确认及职业、灯光断言通过。第一人称挥刀时能看到副手玻璃，紫色暗黑刀光和粉色预警可同时辨认。剑灵在 1.7 格近景中脸、耳和服装细节清楚，4 格夜景中提灯照亮剑灵。 |
| 两种组合的职业与提灯对照 | 场次 2026122504 和 2026122505 均通过动作、弓箭、两种权杖、剑灵数量和提灯断言。弓射出 1 箭，权杖各耗 1 耐久。客户端提灯中心 14、三格外 11、熄灭后 0，服务端保持 0。2026122504 虽通过这些检查，截图仍显示剑灵贴图异常。 |
| 面片修复后，Complementary Reimagined r5.9.3 | 场次 2026122506 和 2026122508 各 5 次动作确认及职业、灯光断言通过。重载前后均为 `absmod:models/entity/nurse_wine_fox.geo.json`、`absmod:textures/entity/blade_spirit/nurse_wine_fox.png`，196 根骨骼，`fallback=false`。4 格正面可辨耳、脸、衣服和落地阴影，熄灯后地板与剑灵一起变暗。2026122508 的 1.7 格特写也未见彩色噪点，`staff-103` 可见普通权杖浅粉色粒子。 |
| 面片修复后，Complementary Unbound r5.9.3 | 场次 2026122509 的 5 次动作确认及职业、灯光断言通过。副手玻璃、粉色刀光、重载后紫色刀光、剑灵近景和夜间提灯均可辨。露羽鹤预警截图看得到边线和刀身，所选帧没有拍到紫色刀光，后续左主手场次已补拍两者同屏。 |
| 原版光照与上述 Iris、Sodium 搭配 MakeUp Ultra Fast 9.6a | [0.7.0 已有提灯测试](BLOSSOM_PATHS.md)记录了移动、切换、跨维度和区块光照更新，中心 14、三格外 11。历史记录与本次新场景分别计数。 |
| 左主手，Reimagined r5.9.3 | 场次 2026122510 设置左主手和 45 帧上限。游戏保存的上限为 40，未测实际平均帧率。首轮共 208 个绘制帧，收到 5 次动作确认。玻璃在右侧，喵刀静止在左侧，横斩和收招姿态不同。重载后的紫色刀光与粉色冲刺预警同屏，弓、杖、剑灵及灯光断言通过。 |
| 左主手，Unbound r5.9.3 | 场次 2026122511 使用 60 帧上限。5 次确认与职业、灯光断言通过。预警出现后从第 4 至第 9 刻分次取帧，第 5 和第 8 刻可同时辨认暗黑刀光与粉色预警。连续两刻有时读取同一渲染帧，不以截图数量推算帧率。 |
| 其他组合 | 仍需核对远端喵刀和剑灵、其余七守、全部九守半血和跨维度、实战连续按键、不同帧率下枪口闪光、不同显卡和其他光影包。 |

本机 Complementary Reimagined r5.9.3 配合 Iris 1.8.12 在 1.21.1 有未知变量警告，包括 `BIOME_PALE_GARDEN`、`BIOME_SULFUR_CAVES` 和 `endFlashIntensity`。这些日志与光影实际启用同时出现。涉及相应特性的画面仍需分别检查。另有 `rendertype_entity_translucent_emissive` 缺少 `Sampler2` 的警告，在场次 2026122506 与无光影的 2026122507 均出现。

## 实机原帧

下表 23 张归档与客户端原帧逐一核对，SHA-256 一致。其中 11 张来自场次 2026122506，5 张来自左主手场次 2026122510，另有 3 张来自场次 2026122511。

| 场景 | 截图与观察 |
| --- | --- |
| 第一、第三人称 | [副手玻璃和主手静止刀](../art/validation/0.16/shader/absmod-shaders-2026122506-glass-ready.png)、[横斩](../art/validation/0.16/shader/absmod-shaders-2026122506-glass-swing-89.png)、[正面挥刀](../art/validation/0.16/shader/absmod-shaders-2026122506-front-122.png)。第一人称能同时看清双手所持物品，第三人称能看见玩家和粉色刀光。 |
| 左主手对照 | [起手](../art/validation/0.16/shader/absmod-shaders-2026122510-glass-ready.png)、[横斩](../art/validation/0.16/shader/absmod-shaders-2026122510-glass-swing-86.png)、[第三人称](../art/validation/0.16/shader/absmod-shaders-2026122510-front-122.png)、[重载](../art/validation/0.16/shader/absmod-shaders-2026122510-reloaded-219.png)、[冲刺预警](../art/validation/0.16/shader/absmod-shaders-2026122510-crane-and-blade.png)。复测用独立的 prism-left 目录，在视频设置中限制帧率至 40，并在皮肤自定义中切换左主手。 |
| Unbound 左主手 | [玻璃副手](../art/validation/0.16/shader/absmod-shaders-2026122511-glass-swing-86.png)、[预警第 5 刻](../art/validation/0.16/shader/absmod-shaders-2026122511-crane-overlap-5.png)、[预警第 8 刻](../art/validation/0.16/shader/absmod-shaders-2026122511-crane-overlap-8.png)。 |
| 重载与首领 | [重载后暗黑挥刀](../art/validation/0.16/shader/absmod-shaders-2026122506-reloaded-219.png)、[刀光与露羽鹤冲刺预警](../art/validation/0.16/shader/absmod-shaders-2026122506-crane-and-blade.png)。粉色预警边线、地板和刀光同时可见。 |
| 远程职业 | [九阶弓满弦](../art/validation/0.16/shader/absmod-shaders-2026122506-bow-full.png)、[普通权杖施法后](../art/validation/0.16/shader/absmod-shaders-2026122506-staff-103.png)、[暗樱权杖施法后](../art/validation/0.16/shader/absmod-shaders-2026122506-staff-143.png)。暗樱粒子可辨，普通权杖此帧只看到持物。 |
| 剑灵和提灯 | [白天剑灵](../art/validation/0.16/shader/absmod-shaders-2026122506-spirit-day.png)、[夜间无灯](../art/validation/0.16/shader/absmod-shaders-2026122506-spirit-night.png)、[副手点灯](../art/validation/0.16/shader/absmod-shaders-2026122506-spirit-lit.png)。同一视角下地板和剑灵同时受光。 |

后续场次以相同的 1.7 格距离对照[原版光照](../art/validation/0.16/shader/absmod-shaders-2026122507-spirit-close.png)、[Reimagined](../art/validation/0.16/shader/absmod-shaders-2026122508-spirit-close.png) 和 [Unbound](../art/validation/0.16/shader/absmod-shaders-2026122509-spirit-close.png)。另有[普通权杖的浅粉粒子](../art/validation/0.16/shader/absmod-shaders-2026122508-staff-103.png)。

## 复测

在独立的 `1.21.1NeoForge/build/trail-prism/` 中准备开发依赖、Iris 与 Sodium，放入所选光影包，用 Iris 启用它。以下命令从仓库根执行。每次换用新的纯数字尾号。

```powershell
.\gradlew.bat -p 1.21.1NeoForge runClient -PtrailProfile=prism-left -PshaderTest=absmod-shaders-2026122510 -PverifyShader
.\gradlew.bat -p 1.21.1NeoForge runClient -PtrailProfile=unbound-left -PshaderTest=absmod-shaders-2026122511 -PverifyShader
.\gradlew.bat -p 1.21.1NeoForge runClient -PtrailProfile=plain -PshaderTest=absmod-shaders-2026122512
```

[测试夹具](../1.21.1NeoForge/src/shaderverification/java/com/abyssredemption/absmod/neoforge/ShaderVerification.java)只随 `-PshaderTest` 编译，创建新的超平坦世界，同名目录已存在时停止。刀光通过本地表现确认包触发，用于检查动作和重复包过滤。露羽鹤通过集成服务器的祭坛逻辑召唤，客户端必须收到预警几何。检查 `SHADER_BUFFERS`、`SHADER_CRANE_WARNING`、`SHADER_BLADE_PASS` 三条控制台输出。带 `-PverifyShader` 时还要通过 Iris API 确认光影包在用。去掉该参数只取消断言，无光影对照应改用未安装 Iris 的独立目录。

扩展场景在露羽鹤预警后移除测试首领，使用客户端道具操作拉满普通九阶弓、发射一箭，先后施放普通九阶和暗樱八阶权杖，随后显现剑灵、切为夜晚并开关副手提灯。测试中暂停剑灵跟随，固定相距 4 格，等待 90 刻并清除进度浮窗后开始拍摄。场次 2026122506 后增加相距 1.7 格的白天特写 `spirit-close`，随后回到 4 格测夜景。检查 `SHADER_ROLES_PASS` 和 `bow-*`、`staff-*`、`spirit-*` 截图。核对耳、脸、服饰的轮廓和花纹，比较夜晚地板、剑灵受光与熄灯后的变化。此场景不测剑灵跟随、箭矢命中伤害或术法控场强度。

打开所选目录 `screenshots/` 下以测试世界名开头的连续画面。先检查玻璃、主手刀和收招位置，再对照前后视角、重击、重载前后和露羽鹤出现的位置。预警轮廓应贴地，透明区域应能看到地板，刀光不应遮掉预警边缘。仅凭控制台通过不能判断实际画面。

提灯另用 `-PlanternVisualTest -PverifyLanternShader`。枪械与九守分别用 [1.21.1 开发入口](PORT_1211.md) 中的 `-ParsenalTest`、`-PguardianTest` 及各自存档副本。使用相同光影组合时要分别保存配置信息、日志和截图。TaCZ 可按下列命令单独启动。该夹具没有自动检查 Iris 启用状态，需从当次日志核实加载的光影包。重点查看 `arsenal-aim`、`arsenal-zoom`、`arsenal-shoot117` 到 `arsenal-shoot122`、`arsenal-reload` 和 `arsenal-after-reload`。

```powershell
.\gradlew.bat -p 1.21.1NeoForge runClient -PtrailProfile=prism -ParsenalTest=absmod-arsenal-2026122512
```


## TaCZ 1.2.0-hotfix2 · 0.16.0 单人实测

2026-12-25 在同一独立的 Iris、Sodium、Complementary Reimagined r5.9.3 环境运行枪械夹具。日志确认启用光影，1.8 倍开镜后实际切换倍率，镜框内可看见目标。连射后木桩实扣约 38.50，弹量随射击减少。检视、装填、前视角和重载后的持枪画面均已保留。17 个模型资源重载后通过索引和节点数检查。首轮在实验性存档确认界面等待，第二轮相邻两刻发出按下与释放时没有通过近战伤害断言。测试程序现在分开四刻并检查瞄准射线。第三轮用原授权通道，普通刀首击扣 7，四种接力通过。没有改变玩家按键逻辑和基础射击参数。该组未做高速逐帧枪口闪光分析。

[开镜变倍](../art/validation/0.16/shader/arsenal-zoom.png) · [开火](../art/validation/0.16/shader/arsenal-shoot119.png) · [换弹](../art/validation/0.16/shader/arsenal-reload.png) · [检视](../art/validation/0.16/shader/arsenal-inspect.png) · [第三人称](../art/validation/0.16/shader/arsenal-front.png) · [重载后](../art/validation/0.16/shader/arsenal-after-reload.png)

## 同机双客户端与独立服务端

在 127.0.0.1 上使用三份独立游戏目录。两位玩家均使用 Iris 1.8.12 与 Sodium 0.6.13，射手开启 Reimagined r5.9.3，观察者开启 Unbound r5.9.3。各客户端日志分别确认了使用的光影包。正式 JAR 不包含这套测试程序。

| 射手与观察者 | 画面 |
| --- | --- |
| 射手第一人称 | [镜内目标](../art/validation/0.16/peers/peer-aim.png) · [换弹](../art/validation/0.16/peers/peer-reload.png) |
| 第二位玩家的实际客户端 | [举枪](../art/validation/0.16/peers/peer-observer-78.png) · [枪口下压](../art/validation/0.16/peers/peer-observer-146.png) · [夜间觉醒灵鹿](../art/validation/0.16/peers/peer-moonveil.png) |

首轮客户端报 5 次射击输入成功，服务端确认 4 发，实扣 30.80。低于测试要求的 5 发，保留为未通过记录。测试程序把发射窗口从 26 刻延长到 48 刻，并后移换弹观察时点。未降低原有断言，也未改动射速或伤害。第二轮服务端确认 8 发，8 枚命中，16 段普通与穿甲伤害合计约 61.60，换弹后弹匣 40、储备 56。另一名玩家没有得到射手进度。跨维度进入近战花庭后开枪被取消。灵鹿战另验旁观无奖励、中途参战、满包重连只补发一次与撤退不多发。

实拍可比较持枪动作、枪身方向、镜内视野与觉醒灵鹿身体和鹿角的发光表现。两名测试角色通过回环地址联机，未覆盖外网延迟、不同显卡与每一帧的枪口闪光。首轮输入和确认差异仍需在帧耗及网络条件可控的环境下单独统计。

## 0.26.0 个人刀光

[真实刀光对比](../art/validation/0.26/README.md)以无 Iris 和 Reimagined r5.9.3 各测 37 次攻击。光影下自动进入柔和路径，Iris 未报告回退。暖色在明亮天空下较接近。Unbound、MakeUp、旁观、第一人称和夜景没有随这个选色功能复测。
