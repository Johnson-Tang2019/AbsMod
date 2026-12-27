# 野外校刀的个人提示

适用 Minecraft 1.21.1 NeoForge。对应 0.30.0。试玩范围与时长属于 **PROPOSED**，客户端从服务端的阶段与研磨规则取值。

## 怎么读

主手观察手册、副手寻脉镜，背包里带一把已研磨 I 或更高的武器，站立对空气右键开始。同样操作可以取消。提示条右端的时间是本趟剩余的分和秒。计时到达最后一秒后，等待服务端确认结果。

| 左上角 | 下一步 |
| --- | --- |
| 校刀 1/3 | 用合格的镐开采本维度指定的天然矿。此时不显示待采矿的方向或距离。 |
| 击破 2/3 | 换用研磨过的武器，亲手取得一次有效战意击破。本人和敌人都要位于已采矿点周围水平 32 格、高差 16 格以内。 |
| 归位 3/3 | 回到已采矿点 4 格内，主手换回取得这次击破的同一件武器，副手拿寻脉镜。双脚落地，保持在同一格潜行 20 刻。短线只展示服务端已确认的站定进度。 |

方向表示从本人脚下朝已采矿点的最大偏移轴，例如「上」表示先解决高差。距离是三维直线格距向上取整，超过 999 显示 999+。击破阶段的水平与高差要求独立判断，单看这个距离不能判定敌人合格。

在控制设置中绑定「折叠或展开野外校刀提示」，游玩时按一次收成单行，再按一次展开。默认不占键。关闭战斗提示也会隐藏校刀，再次开启可继续查看。折叠只改变本地显示，不暂停、不取消。更换角色、世界或连接后清除本次状态。

## 界面与隔离

- 使用现有随行提示的布局边界。左上角没有个人目标时从 `x=6, y=5` 开始，有随行目标或备料清单时从 `y=35` 开始。宽度为 `min(198, GUI宽 − 174)`，正常高度 25，紧凑高度 14。首领条迫近时先避让，空间不足先折叠再隐藏，原有提示优先。没有增加贴图。
- 菜单、重载遮罩、F1、调试界面、睡眠、死亡与旁观时隐藏。客户端只接收本人当前连接、世界和实体的状态。跨维度、死亡换人和退出均清理。超出 60 个本地玩家刻未获新样本时不再显示预测，下一份有效快照可恢复。
- 不发送坐标、装备唯一编号或客户端完成请求。服务端下发到本人，沿用其已确认的采掘、击破和站定结果。开场、阶段变更、站定开始与中断、结束即时同步。通常每 20 刻更新，站定中每 5 刻更新。原始值与范围来自 `survey.FieldTemper`。

## 平台接线

合并 `common` 与 `1.21.1NeoForge` 下四个文件和双语增量。`JourneyPinEvents` 已有客户端事件订阅，一处处理画面、客户端刻与退出。无需再注册第二组绘制监听。

在公共的 `network.ClientPayloadBridge` 保持无客户端类的空回调。平台注册消息时传入原连接，服务端启动阶段只安装一次以下发送和生命周期回调。

```java
public static java.util.function.BiConsumer<FieldTemperPayload, net.minecraft.network.Connection> fieldTemper =
        (payload, connection) -> {};
```

```java
event.registrar("1").playToClient(FieldTemperPayload.TYPE, FieldTemperPayload.CODEC,
        (payload, context) -> ClientPayloadBridge.fieldTemper.accept(payload, context.connection()));
```

```java
FieldTemperEvents.register();
FieldTemper.bindUpdates((player, snapshot) ->
        PacketDistributor.sendToPlayer(player, FieldTemperPayload.of(player, snapshot)));
```

`neoforge.growth.FieldTemperEvents` 与 `survey.FieldTemper` 在挑战服务端模块中。`snapshot == null` 明确表示清除，不能略过或改为重读。更新仅由该回调触发。专服不得引用客户端绘制类。

在 `AbsModNeoForgeClient` 的 `RegisterKeyMappingsEvent` 中加入 `event.register(FieldTemperHud.FOLD)`。客户端桥接在主线程上比对连接后交给界面。

```java
ClientPayloadBridge.fieldTemper = (payload, connection) -> {
    var mc = Minecraft.getInstance();
    var listener = mc.getConnection();
    if (listener != null && listener.getConnection() == connection && connection.isConnected()) {
        FieldTemperHud.accept(mc, payload);
    }
};
```

## 验收边界

[发行包实测](FIELD_TEMPER_FIELD.md)说明本轮启动的场次和未覆盖项。建议简中 320×240 及英文窗口逐项检查三阶段、时间、交付中断、完成/取消、跨维度与重登、F1、折叠、备料或随行并存、首领条避让和客户端重载。常规饰条为 `0xFFAE6997`，位于 `x+1..x+2` 与 `y+3..y+高度−4`。不得用像素出现代替文案及实际状态验收。

## 折叠键回归

`1798356274305` 和 `1798356733223` 在实际客户端经游戏键盘处理器确认隐藏期间的按键被消耗，关闭调试或恢复界面后保持原先折叠状态。计时仍由服务端维持。未覆盖物理键盘失焦和自定义输入模组。
