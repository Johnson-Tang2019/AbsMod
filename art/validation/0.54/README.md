# 原刀升三阶 · 0.54.0 实拍

[玩家操作](../../../docs/BOND_GUIDE.md) · [逐站记录](../../../docs/THIRD_STAGE_FIELD.md) · [八张双语 FTB 面板](../../../docs/FTB_1211.md)

Minecraft 1.21.1，NeoForge 21.1.265。画面均来自本次隔离游戏，保留原像素。下方生存与双人是两种不同测试。

## 从原来的二阶存档继续

|场景|客户端画面|
|---|---|
|取得材料|[天然矿](third/ore.png) · [海岸取鱼](third/coast.png) · [晶盘复种](third/trays.png)|
|同浴和日常互动|[扩泉](third/pool.png) · [同浴](third/bath.png) · [交谈](third/talk.png) · [赠鱼](third/gift.png) · [同行](third/walk.png)|
|查看备料|[手册](third/guide.png) · [清单](third/plan.png) · [预估用量](third/quote.png) · [未选目标](third/empty.png)|

## 两个客户端各看自己的原刀

预置两位玩家、四把已绑定的原刀和不同的每日记录。局域独立服场次 `1798737470148`，920×556。每格均是本人客户端的真实悬停画面。以服务器同步完毕后的槽位与提示为准。

|操作|甲|乙|
|---|---|---|
|第一次打开|[同浴](pair/alpha-owner.png)|[赠鱼](pair/beta-owner.png)|
|日照锁定并回拨|[保留记录](pair/alpha-rewind.png)|[保留记录](pair/beta-rewind.png)|
|越过原记录日|[重新交谈](pair/alpha-tomorrow.png)|[重新交谈](pair/beta-tomorrow.png)|
|换成本人的另一把|[同行](pair/alpha-second.png)|[迎战](pair/beta-second.png)|
|双方互借|[身份提示](pair/alpha-borrow.png)|[身份提示](pair/beta-borrow.png)|
|归还原主|[恢复同行](pair/alpha-recover.png)|[恢复迎战](pair/beta-recover.png)|

两位玩家都拿回自己的物品，借来的刀不显示原主日账。共 19 步、30 组菜单对照、12 个悬停读回。`tools/field/bond_privacy_replay.py` 用 57 个内存反例核对回放器。未测试公网延迟、第三方权限插件或长时间拥堵。

## 离三阶还差一点

|画面|中文|English|
|---|---|---|
|320×240|[移动至好感处](third/zh-compact.png)|[Bond hint](third/en-advice.png)|
|460×278|[当日机会](third/zh-advice.png)|[Daily limits](third/en-wide.png)|

[放入原刀和两堆材料](third/blocked.png) · [条件不足取回全部材料](third/returned.png)。两种材料栏中实际放入 2 颗钻石和 21 颗青金石，报价分别是 2 和 16。

## 工坊付款与重进

[好感满足](third/ready.png) · [三阶到账](third/paid.png) · [取回余料](third/taken.png) · [原清单完成](third/after.png) · [重新启动后放回原刀](third/reopen.png) · [再次收回原刀](third/kept.png)

`1798739342080` 付款后中间还余 5 颗青金石，右侧 25 / 45 表示下一步四阶。`1798739419371` 重新进世界，原来的 25 点保留。两站都检查了重复请求。
