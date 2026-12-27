# 喵刀实机回放

## 0.34 · 第一步到反击

`tools/field/guard_reel.py <场次号> --jar <当场模组包> --ffmpeg <编码器路径>` 读取 `guard_showcase.py` 实拍。丢刻的场次只看单帧，不能导出连续录像。按 20 刻每秒存为 `guard-20.mp4`，逐帧 RGB 回读。可选 `--fps 10` 导出半速，追加 `--verify` 可复查原图、游戏证据、哈希和录像。录像没有重绘、插值或合成声轨。仓库的[五份浏览器版](../art/validation/0.34/README.md)是另行转码的 H.264 4∶2∶0，按原尺寸、顺序和速率保留。验证边界见[实测](BLADE_CALIBRATION_FIELD.md)。

`tools/field/stance_reel.py` 读取 1.21.1 NeoForge 隔离测试保存的真实截图。它不会启动游戏，也不会把录像或编码器装入模组。动作、命中及光影环境的验收仍按 [持刀检查](BLADE_STANCE.md) 和 [实战检查](BLADE_FIELD.md) 执行。

## 连续采集与回读

1. 使用 `py -3.14 -B -X utf8 tools/field/stance.py plain --continuous --camera-check --jar <候选包>` 运行单人测试。按需把 `plain` 换成已配置的光影。每只手从预备到收招按第 92 至 184 刻连续截取 93 张，右手关闭刀光，左手开启。机位为斜前方。行走、侧面、斜后、下蹲和钻石剑对照仍留作单张原图。
2. 关闭测试并核对结果后，运行 `py -3.14 -B -X utf8 tools/field/stance_reel.py --stance <场次编号> --continuous --fps 20 --label <新名称> --jar <候选包> --ffmpeg <编码器路径>`。需 FFmpeg 启用 libx264rgb，已在 PATH 或当前 Python 环境可用 imageio-ffmpeg 时可省略路径。可单独用 `--blade <场次编号>` 回放原实战夹具的第一人称及正背面片段。两种编号可同时提供，脚本要求受测 JAR 完全相同。
3. 成品保存在 `build/season20/reels/<新名称>/`。相同命令追加 `--verify` 会重读原图、视频和清单，核对每帧 RGB、顺序、时长、分辨率和校验值。导出拒绝覆盖同名目录。原图保留在 `build/forge18/stance/<编号>/screenshots/` 和 `build/forge18/blade/<编号>/PetalBlade/screenshots/`，复查时需保留原场次。

## 读取结果

`orbit.mp4` 为斜前双手连斩，`first-person.mp4` 为第一人称，`third-person.mp4` 为正面和背面。重击及中断按该场镜头设置分配。各段直接切换，无声、无绘制、无补帧、无缩放。源图保留透明通道，录像按解码后的 RGB 校验。播放器需支持 H.264 RGB 4∶4∶4。若硬件播放器不支持，使用支持该格式的软件解码器或直接查看对应 PNG。

目录内 `README.md` 给出各段首尾帧、现场间隔和累计误差。`frames.csv` 按视频逐帧列出原图路径、游戏刻、单调时钟毫秒和确认序号。`manifest.json` 记录包、原图及视频 SHA-256。每刻取一帧，按 20 TPS 计算，20 帧每秒为常速，默认 10 帧每秒为半速。它不能展示刻间插值、瞬时帧率或所有玩家视角。旧的非连续采集只能省略 `--continuous` 分段回看，缺帧处切段，无法据此确认连斩衔接。
