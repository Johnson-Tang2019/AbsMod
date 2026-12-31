# 0.52 · 樱泉垂钓与空背包开荒

截图来自 1.21.1 NeoForge 隔离客户端。每张均从会话目录原样复制，未绘制或改色。图中物品、天气与操作反馈是该帧实际状态。统计、付费与防重另核对关服数据。

## 把收获带回岸边

|检查点|中文|English|
|---|---|---|
|落漂提示|[樱泉](angling/zh-01-warm.png)|[Warm cast](angling/en-01-warm.png)|
|第一尾，第二尾，第三尾|[鲑鱼](angling/zh-catch-1.png) · [鳕鱼](angling/zh-catch-2.png) · [鲑鱼](angling/zh-catch-3.png)|[Salmon](angling/en-catch-1.png) · [Cod](angling/en-catch-2.png) · [Salmon](angling/en-catch-3.png)|
|自家剑灵|[赠鱼](angling/zh-02-gift.png)|[Gift](angling/en-02-gift.png)|
|换热源与超时|[停火](angling/zh-heat-stopped.png) · [超时](angling/zh-time-stopped.png)|[No heat](angling/en-heat-stopped.png) · [Timeout](angling/en-time-stopped.png)|
|煨鱼|[下碗](angling/zh-03-start.png) · [可收](angling/zh-04-ready.png) · [熟鱼](angling/zh-05-steam.png)|[Start](angling/en-03-start.png) · [Ready](angling/en-04-ready.png) · [Meal](angling/en-05-steam.png)|

两场用候选三 `8fb9c2584403`，测试物资与环境预先布置，设夜晚，钓竿为饵钓 III。`1798731159216` 简中等 5 客户端刻，`1798731803119` 英文等 12 刻。测试模组监听真实咬钩并控制收线，干预一次取消。各自三次有效渔获、三次煨鱼中断、鱼竿磨损四点。详见[规则与验证](../../../docs/SPRING_FISHING.md)。

## 任务说明

|目标|中文|English|
|---|---|---|
|245 · EB|[静水落漂](ftb/zh-eb.png)|[Cast](ftb/en-eb.png)|
|246 · EC|[樱泉初钓](ftb/zh-ec.png)|[Catch](ftb/en-ec.png)|
|247 · ED|[灯下收线](ftb/zh-ed.png)|[Lantern](ftb/en-ed.png)|
|248 · EE|[两种鱼](ftb/zh-ee.png)|[Two fish](ftb/en-ee.png)|
|249 · EF|[煨鱼](ftb/zh-ef.png)|[Supper](ftb/en-ef.png)|
|250 · F0|[赠礼](ftb/zh-f0.png)|[Gift](ftb/en-f0.png)|

任务面板来自 `1798731309583` 简中和 `1798731487800` 英文，使用拟安装的四章任务和两份语言文件。每种语言实开 390 个任务面板。

## 空包开荒与升级

[完整会话表和测试边界](../../../docs/EMPTY_PACK_FIELD.md)。下列 0.51.0 图片均来自已关服的普通世界。仅最后两个迁移视图使用 0.52.0。测试知道资源位置并缩短了赶路。没有使用玩家本机存档。

1. [开局](campaign/00-spawn.png) · [铁具](campaign/04-iron.png) · [晶洞](campaign/06-geode.png) · [四片](campaign/07-shards.png)
2. [铜](campaign/11-copper.png) · [木炭](campaign/13-charcoal.png) · [钻石](campaign/13-diamond.png) · [炉中取铜](campaign/15-copper-ready.png)
3. [香樱花](campaign/18-blossom.png) · [晶盘](campaign/19-trays.png) · [海岸](campaign/23-ocean-2.png) · [水桶](campaign/24-bucket.png) · [刷子](campaign/27-brush.png)
4. [双盘](campaign/29-two-trays.png) · [刷满一盘](campaign/first-note-3.png) · [首轮余量](campaign/first-balance.png) · [共鸣之心](campaign/30-heart.png) · [一阶刀](campaign/31-blade.png) · [复种后二阶用料](campaign/second-balance.png)
5. [赠礼](campaign/gift-first.png) · [每日上限](campaign/gift-limit.png) · [同行](campaign/walk-bond-4.png) · [未达标](campaign/bench-blocked.png)
6. [次日交谈](campaign/talk-second.png) · [再次赠礼](campaign/gift-second.png) · [同行至 9](campaign/walk-bond-9.png) · [同行至 10](campaign/walk-bond-10.png)
7. [付费前](campaign/bench-upgrade.png) · [付费后](campaign/bench-paid.png) · [取回原剑](campaign/return-upgrade.png) · [同版重开](campaign/bench-reload.png) · [升版重开](campaign/bench-migrate.png) · [再次取回](campaign/return-migrate.png)

## 双人和恢复补测

[同一刻下碗](../../../docs/POND_PARTY_FIELD.md)列出双端操作和物品收支。[甲出锅](pond-party/alpha-serve-after.png) · [乙重进后](pond-party/beta-serve-after.png) · [乙再钓后](pond-party/beta-new-serve-after.png)

[0.51 从备份恢复](campaign/bench-restore.png) · [0.52 再次进入](campaign/bench-recheck.png) · [验证记录](../../../docs/EMPTY_PACK_FIELD.md#实际从-zip-重进旧版)
