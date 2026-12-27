# 0.41 第一人称起手与收刀

[同机位、光影与修复实测](BLADE_WRIST_FIELD.md) · [五式慢放](../art/validation/0.41/blade-motion.mp4)

主手拿普通或暗黑喵刀，轻点一次攻击，再试连续按住和松开。第一人称会从上一次实际显示的握点起手。听锋后立刻还击时，也可以从刚才的防守姿势接过来。五式收刀各自经过不同的位置，最终回到已保存的持刀位置。动作衔接不占用下一刀的时间。

[持刀校准](BLADE_CALIBRATION.md)仍用右方括号 **]**。关闭待机显示后，画面中没有上一把静止的刀可接，第一刀直接用原起手。可以在[花下演武](BLADE_PRACTICE.md)里慢慢试两种显示方式。无需解锁、换武器或另设按键。

## 显示规则

1. 原有 [BladeMotionPlayer](../common/src/minecraft1211/java/com/abyssredemption/absmod/client/animation/BladeMotionPlayer.java) 按服务器确认产生一次 `Cue`。主手物品渲染器只借用本次轻斩的同一个对象辨别新的一刀。没有新监听、额外播放、伤害调用或排队。
2. [FirstPersonWrist](../common/src/minecraft1211/java/com/abyssredemption/absmod/client/animation/FirstPersonWrist.java) 记录镜像、投影和校准之前的手腕位置、三个展开角、原版物品下压量及校准权重。[WristTrack](../common/src/minecraft1211/java/com/abyssredemption/absmod/client/animation/WristTrack.java) 从上一帧的显示值向当前正在播放的采样值过渡。连续出刀随时接管，绝不等上一刀完整收回。
3. 时钟取本地世界刻加帧内比例。目标沿用原动作的追帧量。只有从第一帧到斩段中点至少还剩 0.125 刻才衔接。时长取 1.08 刻、斩段的 46% 和剩余时间三者中的最小值。首帧预先计入上一帧间隔的 55%，至多计入本次衔接的四分之一。按平滑曲线插值，最迟到斩段中点完全采用原采样。
4. [BladeGrip](../common/src/minecraft1211/java/com/abyssredemption/absmod/client/animation/BladeGrip.java) 仍只投影一次，保留左右手镜像和刀柄锚点。收招使用 [BladeView](../common/src/minecraft1211/java/com/abyssredemption/absmod/client/animation/BladeView.java) 的原始动作取样，以下控制点只在斩段结束后参与插值。收刀第 2.65 刻开始回归持刀位，最迟第 7 刻归位。表内角度是中间控制值，实际画面还受回腰、研磨和校准权重影响。

| 现有片段 | 斩面角 | 回腕方向角 | 到中间姿势的插值时长 |
| --- | ---: | ---: | ---: |
| A1 横切 | −10° | 72° | 3.55 刻 |
| A2 反切 | 170° | 12° | 3.10 刻 |
| A3 前段 | −61° | 102° | 3.65 刻 |
| A3 后段 | 138° | 24° | 3.25 刻 |
| A4 | 45° | 52° | 3.45 刻 |

以上数值均为 **PROPOSED** 客户端表现参数。原斩面角来自[已有动作资源](../art/animation/slashblade_baseline/NOTICE.md)。替换动作时，新的斩面角未匹配五式则仍按原 28°、3.6 刻回腕。暗黑重击与处决保留各自的动作。原刀图、刃光展开和透明度、第三人称持物、攻击授权、命中、成长与存档都不变。

## 生命周期与兼容

- 腕姿只归当前物品渲染器，玩家为弱引用。用当前玩家、动作资源代次、维度、主手、槽位、实际物品、阶段、研磨等级和已有身份核对。尚无剑魂与武器编号时，额外用弱引用检查当前物品栈。同槽替换或服务器重发一把未绑定的武器可能放弃一次衔接，保留原动作。不会因绘制创建武器编号。
- 主手改拿别的物品、原版使用物品、挖掘、打开界面、实际重击或处决时不继承上一帧。回到第一人称时若时间倒退或间隔超过 1.25 刻，直接采用当前动作，低帧率下不补播。副手绘制调用不更新主手记录。入口显式使用注入次序 1100，等 Iris 先过滤另一轮手部绘制。
- 不修改视场、相机晃动、光照或人物皮肤。原有贴图刀没有独立刀鞘或第一人称手臂模型。此处只优化握点衔接和回腰路径。

## 复核

暂存源码用 Java 21 与现有资源独立编译。原几何检查中，第一人称 179,136 对、持刀校准 821,504 对和 256 组待机、听锋 33,808 对及 135,232 帧人体、第三人称 53,480 帧通过。旧检查没有模拟物品渲染器在新确认前实际显示的最后一帧。[衔接测试和游戏实拍](BLADE_WRIST_FIELD.md)单独记录。

发行包用 `tools/field/stance.py --math-only --camera-check --jar <包>`、`tools/field/blade_view.py --jar <包>`、`tools/field/guard_geometry.py --jar <包>` 复查原边界。按[原听锋实拍](BLADE_CALIBRATION_FIELD.md)的取景对照轻斩、卸力后立即还击、左手五式、快速重按和只在出招时显示。另看切槽、换手、资源重载、挖掘、玻璃副手、重击和处决。需保留真实画面与授权次数，离线投影不能证明观感。
