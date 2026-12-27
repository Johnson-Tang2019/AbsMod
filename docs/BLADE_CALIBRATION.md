# 0.34 持刀校准 · Blade framing

## 直接在手里调

拿普通喵刀或暗黑喵刀，切换到第一人称。找个安全落脚点，松开攻击和使用键，等收刀结束后按右方括号键 **]**。若快捷键冲突，在控制设置里搜索「校准第一人称持刀」并改键。校准期间游戏世界继续运行，受伤会关窗并放弃修改。

粉白色面板出现在持刀手的另一侧。直接看当前手里的刀，拖动四条滑杆，或用数字键 1–4 选中一项，按方向键 ← 和 → 微调。按 Home 将当前项归零，按住空格看进入面板前的样子。松开空格继续修改。

| 选项 | 调整方式 |
| --- | --- |
| 向外平移 | 正值往惯用手一侧移动，负值往画面中心移动。 |
| 抬高握柄 | 正值抬高手腕，负值把刀移到画面下方。 |
| 刀尖仰角 | 正值抬高刀尖，旋转中心在握柄。 |
| 刃尖出框 | 保持握柄不动，从握柄处放大，让更多刀尖伸出边缘。实际出框比例还取决于窗口和角度。 |

点击「待机时显示刀身」可改为「仅出招时显示」。重新打开显示后可继续调位置。点「恢复默认」只改当前预览。点「保存」才会生效。按 Esc 或点 × 保留原设置。校准只影响本机第一人称的持刀外观，人物姿态、攻击范围、伤害和其他玩家看到的动作均不改变。

## English controls

Hold a normal or dark Meow Blade in your main hand and switch to first person. Finish the swing, release Attack and Use, then press **]** (right bracket). Rebind **Calibrate first-person blade** in Controls if necessary. Find a safe spot first. The game keeps running and taking damage discards the preview.

The panel sits opposite your main hand. Drag a slider or select it with **1–4**, then use **Left / Right**. **Home** resets one value. Hold **Space** to compare with your saved view. Outward follows your main hand, Lift raises the grip, Blade tilt rotates around it, and Tip crop enlarges the blade around the same grip. The actual visible length depends on your window and angle.

Toggle **Show at rest** to switch to **Actions only**. Turn it back on to adjust the sliders. **Reset** previews the defaults. Choose **Save** to keep changes, or **Esc** / **×** to discard them. A read-only file permits temporary changes for this session.

## 显示与配置边界

- 只在原有第一人称主手物品通道变换一次。沿用原有的手持光照、物品渲染器、Iris 过滤优先级和左右手镜像。预览使用同一把刀，不在菜单里叠加另一个物品模型。保留原始九阶、暗黑图、动作样本和[来源说明](../art/animation/slashblade_baseline/NOTICE.md)。
- `BladeFraming` 在 `BladeGrip` 的自动深度修正之后应用偏移。平移单位为手持投影半宽、半高的百分之一，按原来 70 度手持视角取值。角度为度。出框参数使用以握点为原点的等比缩放，满值时约为原尺寸的 1.67 倍。默认值跳过附加矩阵操作。参数范围属于 PROPOSED 的客户端外观选项。
- `BladeView` 的本地 `view carry` 通道随收腰回到 1。轻斩起手和收腰时平滑过渡，完整出刀时校准权重为零。重击蓄势、下劈、处决、主动使用、挖掘和原版物品保持原入口。仅出招时显示不会让未激活自定义动画的原版绘制路径消失。原有柔光、战斗提示、刃色、步法、听锋和其他绑定保持原设置。
- 设置只放在当前游戏实例 `config/absmod-blade-view.json`。版本 1 保存 `outward`、`lift`、`tilt`、`crop`、`showIdle`。未改过的默认值不创建文件。无法识别、超范围、符号链接、重复字段、外部改动或写入失败时，保留原文件并提示临时应用。更换世界不会改玩家档案，编辑中的换槽、切手、资源重载或断线会丢弃当前预览。

## 独立验证

```powershell
py -3.14 -B -X utf8 tools/field/blade_view.py --jar $jar
py -3.14 -B -X utf8 tools/field/guard_geometry.py --jar $jar
py -3.14 -B -X utf8 tools/field/stance.py --jar $jar --math-only --camera-check
```

使用待验的 1.21.1 NeoForge 发行包作为 `$jar`。第一项读取包内的原始动作样本，验证 16 组滑杆端点、4 种宽高比、普通刀一阶和九阶、暗黑一阶和八阶、左右手、五式、听锋全姿势与处决控制样本。每个起手和斩击各采样 128 个间隔，收刀每刻 48 个间隔。通过时日志含 `BLADE_VIEW_STORE`、`BLADE_VIEW_MATH`、`BLADE_VIEW_OK`。临时配置验证默认不落盘、保存再读取、复原、外部改动与十种损坏或不支持的数据。其余两项复核听锋和原有招式的默认投影。测试类在 `1.21.1NeoForge/src/bladefield/checks`，不打入发行包。

实机逻辑窗口 320×240 时，面板宽 146、高 208，顶边为 `(height−208)/2`。左边界在右主手时为 8，在左主手时为 `width−154`。以下坐标皆相对于面板左上角。

| 操作 | 坐标 |
| --- | --- |
| 四条滑杆 | x 12–134，y 45、75、105、135 |
| 显隐 | (73, 155) |
| 恢复默认、保存、关闭 | (39, 189)、(107, 189)、(128, 13) |

还需在游戏里对照无光影、光影开启、左右手、玻璃或盾牌副手、切换物品、确认保存、未保存退出及关闭重开。离线采样无法确认手部光影、操作反馈、外部相机替换或世界实际画面。

## 发行包复查

[双启动、按键冲突和五套显示环境](BLADE_CALIBRATION_FIELD.md) · [画面与回放](../art/validation/0.34/README.md)。改键只涉及新增的校准功能，已有重击键与用户个人控制设置保持原值。
