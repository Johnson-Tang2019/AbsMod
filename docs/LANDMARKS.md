# 六境拾珍

**CONFIRMED**　1.21.1 NeoForge 的主世界按群系随机生成可探索建筑，设有宝藏箱。**PROPOSED**　以下六种造型、密度、概率与奖励为本次可玩的方案，后续按生存体验调节。

## 第一站

书和生鳕鱼无序合成猫咪观察手册。**副手放指南针，站立时主手右键使用手册**。点击目录中的地名查看群系和开箱路线。名字左边两个符号分别记录个人到访和藏品，绿色加号表示已记录。末页说明掉落规则。指南针用来翻阅图鉴，指针仍按原版逻辑转动。移开副手物品返回 100 页正文，换成樱晶查看九守，潜行仍打开猫咪收藏。

第一次出发可以找平原上的大水车。进建筑稍候一秒，沿楼梯去阁楼。带上樱晶、樱花木板和胡萝卜，另找平整空地挑战[铃芽灵兔](GUARDIANS.md)。开箱本身没有战斗。老存档往未探索区域走，已经生成的区块不重铺。

|地标和游戏实拍|寻找群系|箱子位置|独有藏品|对应首领阶|
|---|---|---|---|---|
|[花宴茶亭](../art/landmarks/validation/bloom_tea_house.png)|樱花树林|穿过临水茶席，在茶室后方找箱子|花宴茶盏|IV|
|[溪畔水磨](../art/landmarks/validation/brook_wheel.png)|平原、向日葵平原|从水车旁进屋，走右侧楼梯上阁楼|溪声水轮|I|
|[露羽观星台](../art/landmarks/validation/dew_observatory.png)|繁花森林、白桦林或原始白桦林|沿右侧楼梯登台，在望远镜旁找箱子|露羽星盘|II|
|[雪铃暖屋](../art/landmarks/validation/snow_bell_lodge.png)|积雪的平原、积雪的针叶林|穿过云杉木门，在暖屋后墙附近找箱子|雪绒铃|IV|
|[日晷遗迹](../art/landmarks/validation/sun_dial_ruins.png)|沙漠|绕过日晷，上一级台阶进入后方石室|琥珀日晷|I|
|[潮汐拱门](../art/landmarks/validation/tide_arch.png)|沙滩、积雪的沙滩|穿过贝壳拱门后右拐，进入灯塔|潮生珠贝|III|

[六箱完整掉落表](LANDMARK_LOOT.md) · [图鉴目录](../art/landmarks/validation/journal.png) · [茶亭详情](../art/landmarks/validation/journal-page.png) · [游戏内日晷双出](../art/landmarks/validation/sun_dial_ruins-chest.png) · [六件藏品原画](../art/landmarks/keepsakes.png)

![平原中的溪畔水磨](../art/landmarks/validation/brook_wheel.png)

每座只有一只共用的箱子。保底一颗樱晶、祭坛方块、祭品、口粮和三选一职业材料。另独立抽取当地藏品 35% 和香薰 10%，同箱都出的概率 3.5%。重新开箱不会刷新奖励。想找齐一件藏品，连续三只同类新箱至少出一件的概率约 72.54%，五只约 88.40%。允许交换，拿进物品栏即记录，交易不会虚构到访。六件可分次集齐，个人完成原版进度后获得 250 点经验，无需交出藏品。重复拾取不重复结算。

## 任务和旧档

原版到访由 `minecraft:location` 检查实际结构范围，收藏由 `minecraft:inventory_changed` 记录，不依赖 FTB。FTB 主章第 163–175 项 ID 前缀 `56D0715C110000`，任务前缀 `56D0715C220000`。后缀十六进制 27–2C 为上表顺序的六次到访，2D–32 为对应六件收藏，33 为总收藏。队伍共享 FTB 进度，图鉴和 250 经验取个人原版进度。新任务不强制玩家先打首领或安装枪械联动。

![FTB 六处到访、六件收藏与总收藏](../art/landmarks/validation/quests.png)

[潮汐拱门任务实拍](../art/landmarks/validation/quest-page.png)

## 生成与校验

原版随机扩散每个候选网格取一个候选区块，随后按群系和地表筛选，排除村庄结构集候选附近两区块。下表间距单位为区块，不能当成每多少格必有一座。入口朝向按种子随机。检测九个地形样点，排除深水中心、跨度大于六格的陡坡或入口落差超过一格的候选。承重底层按当前区块裁切，最多向下填十格可替换空间，保留栈桥下空隙。建筑依照原版可破坏规则，水车与望远镜为装饰。可用 `/locate structure #absmod:landmarks` 定位附近一处，或用 `/locate structure absmod:brook_wheel` 查指定建筑。命令需要相应权限。

下表为普通世界种子 `20261225` 的实际结果。中心与箱为 X、Y、Z。换种子、地形模组或老区块后坐标可能变化。后面三列为每表用原版战利品引擎单独抽取 10,000 次的次数。只统计抽中与否，同一物品叠数另计。

|结构 ID|间距 / 分离|实测群系|中心|箱|藏品|香薰|双出|
|---|---|---|---|---|---:|---:|---:|
|`bloom_tea_house`|9 / 4|cherry_grove|-4424, 89, -3576|-4429, 89, -3571|3496|1005|343|
|`brook_wheel`|24 / 10|plains|1624, 68, 408|1619, 73, 406|3491|999|348|
|`dew_observatory`|14 / 6|birch_forest|-424, 69, 8|-428, 74, 9|3497|999|352|
|`snow_bell_lodge`|19 / 8|snowy_plains|1384, 69, -568|1389, 69, -567|3489|998|350|
|`sun_dial_ruins`|20 / 8|desert|472, 73, 1704|463, 74, 1700|3494|1001|351|
|`tide_arch`|11 / 4|beach|-856, 67, 1464|-864, 67, 1455|3498|1001|334|

6 万次合计，藏品 20,965 次（34.94%），香薰 6,003 次（10.01%），双出 2,078 次（3.46%）。专服重启前后核对六处结构、旋转、箱位、箱内各物品总数及战利品表清空标记。简中客户端在该世界副本进入建筑并打开已生成的箱子。测试用传送在建筑间移动，用六件分次提供的样品单独验证图鉴、任务和经验。尚未覆盖多种子密度、整程生存寻路、多人抢箱或所有地形模组。

## 复测

1. 根目录执行 `python -B tools/landmarks/garden_sites.py --check`、`python -B tools/landmarks/frontier_sites.py --check`、`python -B tools/landmarks/check_loot.py`。详见[花园组说明](../art/landmarks/garden_sites.md)和[边境组说明](../art/landmarks/frontier_sites.md)。
2. 使用已同意游戏许可的独立开发专服目录 `1.21.1NeoForge/build/landmark-server`，server.properties 设置 server-ip=127.0.0.1、server-port=0、level-type=minecraft:normal、level-seed=20261225、generate-structures=true。每轮首次运行选未用过的 level-name。此测试会打开并写入箱子，只使用一次性世界。
3. 用 JDK 25 从根目录运行 `.\gradlew.bat -p 1.21.1NeoForge runServer -PlandmarkTest`，输出 LANDMARK_SERVER_PASS 后，同一世界再加 `-PlandmarkReopen`。保留首次生成的 `landmarks.tsv`。服务端用原版定位搜索，不运行放置命令。
4. 完整停服后将该一次性世界复制至 `1.21.1NeoForge/run/saves/absmod-landmarks-<数字>`，不复制 session.lock。把同一轮的 landmarks.tsv 放进副本根目录。按 [1.21.1 开发环境](PORT_1211.md) 准备简中、可选依赖与最新任务包。运行 `.\gradlew.bat -p 1.21.1NeoForge runClient -PlandmarkClient=absmod-landmarks-<数字>`，核对 LANDMARK_CLIENT_PASS、FTB 175 项与 screenshots/landmark-*.png。该夹具会在副本中切模式、移动、发放测试物和跳过实验性世界提示。
5. 无测试参数重新 build，确保 JAR 不含验证入口。玩家世界不需要任何测试代码。
