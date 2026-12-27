# 0.19.0 · 花信委托和六境远足

以下均为 Minecraft 1.21.1 NeoForge 实际窗口的原始 PNG。优先按[玩家路线](../../../docs/PLAYER_GUIDE.md)单人体验。原始场次留在本机的 `build/season19`，以 `forge18/` 开头的在 `build` 下。简中及英文各自在对应的客户端抓取。存档、模组依赖和光影包不随图片分发。

![选择茶点报酬](choice.png)

| 实机画面 | 场次与视角 | 原文件 |
| --- | --- | --- |
| [输入「樱晶 回响碎片」找到第 109 页](guide-search.png) | `index/1798342727625` | `05-body.png` |
| [英文手册回到上次阅读位置](guide-resume.png) | `index/1798342667971` | `08-reopen.png` |
| [从普通初阶看到九阶合计，悬停紫水晶块查看缺口](planner.png) | `planner/1798340561273` | `05-material.png` |
| [同刻交付前，甲给茶点选择碎片](choice.png) | `boardparty/1798342231764/PetalAlpha` | `initial-choice.png` |
| [重开后甲的个人足迹](owner.png) | `boardparty/1798342231764/PetalAlpha` | `reopen-stamps.png` |
| [同队乙的个人足迹](partner.png) | `boardparty/1798342231764/PetalBeta` | `reopen-stamps.png` |
| [报酬放不下时不扣材料](space.png) | `commission/1798342787230` | `04-no-space.png` |
| [委托六枚印记](stamps.png) | `commission/1798342787230` | `13-personal.png` |
| [在足迹里打开职业实战手册摘录](extract.png) | `commission/1798342787230` | `16-extract.png` |
| [FTB 狩猎说明](hunt.png) | `commission/1798342787230` | `12-hunt-quest.png` |
| [重启后仍有四味和五子棋的记录](tea.png) | `tea/1798341378361` | `tea-reopen.png` |
| [水磨的第一张纪念](postcard.png) | `outing/1798342514622/PetalAlpha` | `outing-mill.png` |
| [同一只猫的六境相册](album.png) | `outing/1798342514622/PetalAlpha` | `outing-second.png` |
| [六处原址回响和已领标志](echo.png) | `echo/1798341544170/PetalAlpha` | `echo-after-index.png` |
| [水磨同箱实测中的物品栏](chest.png) | `chest/1798340821672/PetalBeta` | `chest-inventory.png` |
| [第三项完成后的个人进度与 FTB 提示](trials.png) | `forge18/technique/1798342419790` | `three.png` |
| [实弹四拍](gun.png) | `forge18/technique/1798342419790` | `gun.png` |
| [光影下换弓检查技艺共用冷却](feedback.png) | `forge18/mastery-party/1798341142914/PetalAlpha` | `bow.png` |

## 验证范围

- [手册与收藏](../../../docs/GUIDE_INDEX.md)、[委托](../../../docs/COMMISSIONS.md)和[职业挑战](../../../docs/TECHNIQUE_TRIALS.md)来自程序控制的客户端。每项均实际读回界面、进度或落盘数据。委托前三单按生存交付，后十五单缩短等待、辅助计分和提供原料。六境移动及首领胜场由测试准备。技能挑战使用实机伤害路径与预置敌怪。
- [备料](../../../docs/UPGRADE_PLANNER.md)、[茶会](../../../docs/TEA_KEEPSAKES.md)、[六境回响](../../../docs/LANDMARK_ECHOES.md)、[战意](../../../docs/COMBAT_FEEDBACK.md)和同箱为本批较早候选，功能合并过后，手册又增加了页面和入口。其余原图使用 0.19.0 f。并非全部为最终包逐场复跑。
- [同队隔离](../../../docs/BOARD_PARTY.md)用于验证个人进度，游戏不强制联机。[猫咪远足](../../../docs/CAT_OUTINGS.md)在测试世界里用传送辅助到达真实地标，再按回窝行为结算。未验证猫自动横跨整个世界。
- 复测请先按[运行环境](../../../docs/PORT_1211.md)准备依赖，分别运行 [tools/field](../../../tools/field) 中的 `index.py`、`commission.py`、`board_party.py`、`planner.py`、`feedback.py`、`technique.py`、`echo.py`、`outing.py`、`tea.py`。指定当时的 `--jar`。有桌面客户端的场次逐个运行。具体输入和局限见各专题和[开发记录](../../../docs/DEVELOPMENT_LOG.md)。
