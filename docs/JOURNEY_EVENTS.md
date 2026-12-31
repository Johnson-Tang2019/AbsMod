# 个人足迹达成通知

## 0.51 · 叩石听晶

第 23 签依次对应 `sounding/{signal,closer,chord,cradle,cluster,sow}`。由服务端听到信号、靠近同一母岩、敲齐三色、检查有生长面的母岩、辨认连接正确的成熟簇和本人观察后成功播种触发。[触发条件](GEODE_SOUNDING.md) · [同队归属](TRAY_PARTY_FIELD.md)。两分钟的探路和洞壁记录不写入人物存档，个人进度仍随原版进度保存。

## 0.50 · 樱泉晶盘

第 22 签依次对应 `spring_tray/{seed,tint,chime,harvest,blossom,harmony}`。个人记录取真正下种、染色、刷出第三声及成功收取的人。满背包和错边不触发，完成三声的粉色收获同时满足最后两项。FTB 的 DF～E4 顺序按收成分路，详见[页码表](FTB_1211.md)。

### 22 签全表和跨维采矿

RC5 `1798710399691`。同一份隔离世界首次简中、重开英文。取得四份矿物样本，五种合成、十座炉子和回程检查通过。第 5、6 签的 12 项 `survey/*` 各自对应一次原版进度和一次新通知，重开均为零。FTB 对应 12 项和背包、经验无变化。重开后本轮新增的第 22 签仍为 0/6，未因浏览手册而达成。共 78 张截图，[第 18 签与第 22 签](../art/validation/0.50/README.md)可供对照。

`1798710131615` 在第 18 签停止。原夹具误以为采矿只会获得前两签的矿线印记。实际存档还完成了 `geology/first`、`geology/echo` 和 `geology/worlds`。`RoutePages`、`JourneyEventProbe` 和 `vein_route.py` 已改为核对这三项的名称、位置、完成状态和重开时间，其他同签三项仍须空白。通知监听仍仅统计 `survey/*`。没有改采矿或发奖代码。

## 0.42 · 矿脉附魔

第 20 签，手册 221–226 页，[附魔](ORE_CHARMS.md)对应 `ore_charms/{bind,trace,gather,silk,duet,bloom}`。取成书只发初次制作。循脉和拾辉在本次天然掉落实体实际生成后结算，放回的矿物不记。

## 0.40 · 备技

第 19 签，215–220 页。`reserve/{fit,trigger,refill,dawn,ember,tide}` 来自本人镶嵌、实际生效和续充。主技命中或打开界面不计。

## 0.38 · 矿记

第 18 签，第 209–214 页。`geology/{first,echo,layers,span,methods,worlds}` 在天然矿合格开采后检查。拾取、补登、查看手记和其他玩家付款不能触发。新旧矿来源见[手记](GEOLOGY.md)。

## 0.37 · 枪手

第 17 签、第 203–208 页，`gun_practice/{tempo,switch,loop,reload,follow,reserve}`。命中按[织霞节拍](GUN_PRACTICE.md)单次取样，换弹按服务端真实开始、战术装填与完成取样。不授予额外战意，不把队友的 FTB 成绩写成自己的命中。

## 0.36 · 弓杖

第 16 签、第 197–202 页，`ranged/{middle,close_in,all_ranges,left,right,reverse}`。与[原四试](TECHNIQUE_TRIALS.md)共用真实命中入口。会话结束只保留个人进度和原成绩，临时横移方向不写存档。[观风与折枝](RANGED_PRACTICE.md)

## 0.35 · 以六境藏卷串联地标和独战

第 15 签新增 `treasure/{riddle,trace,attune,clear,volumes,all}`，191–196 页。原址按模板旋转核对，不触碰共用战利品。最后一击等待九守独战结果和原武器的战意都已确认。[判定与记录](TREASURE_HUNT.md)

## 0.33 · 花下野餐

第 14 签追踪 `picnic/{share,wish,pair,camp,moon,album}`，185–190 页。每桌在真实消耗一份茶点时结算，一次可以点亮多种场景。六枚个人印记与按剑魂分别存放的 20 段故事是两套记录。换剑灵不继承另一册的故事。

## 0.32 · 听锋

追踪 `listening_guard/{ready,deflect,answer,night,sidestep,steadfast}`，均为本人进度。第 13 签首次出现第三组。首次起势与一次卸力可先后记录不同条目。打开行旅手记和重复翻书不会触发事件。

适用 1.21.1 NeoForge。单人照常游玩，无需成立队伍、安装额外模组或启用新设置。这个接口给未来的协作功能提供一条只读通知。完成进度、计入任务与结算报酬仍各自由原流程负责。

## 通知的范围

服务端仅在在线、存活的真实生存或冒险玩家刚完成个人印记时通知。检查服务器线程、连接、登记的玩家对象与当前进度定义。创造、旁观、模拟玩家、撤销条件、部分完成、同一条件重复授予、FTB 同队勾选均不触发这条通知。

名单直接读取 [JourneyLog.PAGES](../common/src/minecraft1211/java/com/abyssredemption/absmod/commission/JourneyLog.java)。仅包含其中命名空间和路径为 `absmod:progression/` 的条目。0.19 基线有 24 项，0.20 合入 12 项矿脉路线后共有 36 项。桥接器不写死条目数、不维护第二份名单。缺失或未列入足迹页的进度不会凭名称前缀自动加入。

原版读取进度存档时只恢复状态。桥接器没有登录扫描、补发、定时轮询、额外账本、实体或队伍缓存。已完成印记普通重登不会再次通知。如果管理员主动撤销某项进度，再让它重新达成，就产生了新的达成事件。原生授予指令和其他扩展调用同一授予入口时，没有可区分的来源标志。订阅者不要凭这条消息发放具有经济价值的一次性物品。

## 订阅与数据

在 NeoForge 的 `NeoForge.EVENT_BUS` 订阅 [JourneyMilestoneEvent](../1.21.1NeoForge/src/main/java/com/abyssredemption/absmod/neoforge/journey/JourneyMilestoneEvent.java)。回调运行在服务器主线程。事件不可取消，没有结果字段，不能提交改写后的进度。其 `milestone()` 返回 [JourneyMilestone](../common/src/minecraft1211/java/com/abyssredemption/absmod/api/journey/JourneyMilestone.java) 只读值。

| 读取方法 | 类型 | 含义 |
|---|---|---|
| `playerId()` | `UUID` | 亲自达成印记的玩家 |
| `dimension()` | `ResourceLocation` | 达成当刻所处维度，例如 `minecraft:the_nether` |
| `advancement()` | `ResourceLocation` | 完整个人进度 ID，例如 `absmod:progression/survey/silver` |
| `gameTime()` | `long` | 达成时所在维度的服务器游戏刻，同一刻可发生多件事 |

以下示例在自己的扩展中仅做调试记录，示例不随 Ab's Mod 注册。

```java
import com.abyssredemption.absmod.neoforge.journey.JourneyMilestoneEvent;
import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(modid = "example")
public final class JourneyObserver {
    @SubscribeEvent
    public static void onMilestone(JourneyMilestoneEvent event) {
        var mark = event.milestone();
        LogUtils.getLogger().debug("Journey milestone {} at {} tick {}",
                mark.advancement(), mark.dimension(), mark.gameTime());
    }
}
```

只在依赖已加载时注册订阅器。回调内不要反复发送收到的事件，不要授予同一进度，也不要阻塞服务器。以后若展示共享足迹，应由扩展独立处理组队、自愿分享、离队和隐私。这里不会读取队伍、广播坐标、代队友完成个人任务或追加奖励。

## 为什么监听条件

已检查 NeoForge 21.1.265 的 `PlayerAdvancements.award`。该版本把 `onAdvancementEarnedEvent` 放在 `display().ifPresent(...)` 内。只监听 `AdvancementEarnEvent` 会漏掉没有展示定义的进度。

[服务端桥接器](../1.21.1NeoForge/src/main/java/com/abyssredemption/absmod/neoforge/journey/JourneyMilestoneBridge.java) 使用 `AdvancementProgressEvent` 的 `GRANT` 分支，在本次条件已达成、整体要求满足、且排除本次条件后整体要求不满足时通知。这个判断直接读取事件里的条件状态，没有创建或修改进度。若一组“任选一项”已经满足，再完成另一项不会重复触发。

该条件事件位于原版授予过程内部。通知仅说明条件刚满足。此时原版奖励、聊天广播和其他任务系统未必已经全部处理完毕。若某个订阅者抛出运行时异常，桥接器记录错误并交回原授予流程。

同步订阅可能间接再次触发原版授予。在当前线程的分发调用栈内，以玩家 UUID 和进度 ID 为一对拦截自身递归以及 A → B → A。另一项印记仍可正常进入。离开调用栈时在 `finally` 中清理，包括异常路径。该保护限于本次同步桥接，跨游戏刻的主动撤销重授，以及第三方绕过桥接器自行重发事件，不在去重范围内。

## 验证记录

- 生产源码和 [单人路线监听探针](../1.21.1NeoForge/src/veinroutefield/java/test/local/absfield/JourneyEventProbe.java) 已用 Java 21 独立编译。0.19 的 24 项和 0.20 的 36 项分别通过了独立 JVM 检查。真实 `AdvancementProgress` 上验证了全选、任选、重复授予、撤销再授予。合成只读值检查了同项递归、不同项嵌套、调用环和异常后清理。这些检查没有启动游戏。
- 实机夹具在进入世界前分别监听原版条件与新通知，限定 `survey/*`。核对名单 36 个独立条目、首次路线 12 个真实条件与 12 个通知逐项对应、同一人的 UUID、三维度和游戏刻。第二次打开原存档应为 0 个新增矿脉条件和 0 个矿脉通知。首次查看面板的 `commissions/open` 不计入 12 项。
- 单人实机场次 `1798344351370` 使用 0.20.0 候选 b，JAR SHA-256 为 `54ce99ae8fe9fca62e2d7d1492fc97b21d2b1ddd0d29641da25651818fcbd8c3`。在 `build/season20/vein-route/1798344351370/` 的 `initial.log` 和 `reopen.log` 中，简中首次运行报告 `ROUTE_JOURNEY_EVENTS emitted=12 native=12 entries=36 reopen=false`，英文重开报告 `ROUTE_JOURNEY_EVENTS emitted=0 native=0 entries=36 reopen=true`。下界焰银记录在第 192 刻，末地星潮在第 730 刻，主世界的 `star` 与 `aurora` 同在第 1069 刻，两个印记都被保留。
- 同一玩家的 12 项个人进度、12 项 FTB 任务与背包、经验在重开时保持。夹具为操作测试搭建站台、摆放矿石样本并辅助跨维度移动，没有直接授予任务或进度。自然矿脉另见[矿脉取样](ORE_SURVEY.md)。本记录不覆盖多人实战、未接入的协作玩法或任意第三方订阅实现。

### 0.31 的足迹扩展

追加 `mineral_step` 六项后为 12 签共 72 项。签页以 6 签为一组，只影响客户端导航。同步编号保留 `page * 6 + row` 的原顺序，存档中仍是进度 ID。`1798383094060` 从简中采矿到英文重开，原版采样进度 12 条，对应事件 12 条，重开均为 0。此场次只观察 `survey/*`，步法自身的原版进度与 FTB 在另一个世界验收。
