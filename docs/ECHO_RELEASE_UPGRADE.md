# 下界淬响 · 0.49.0 双轮成交档升级到 0.50.0

2026-12-31 在 Minecraft 1.21.1、NeoForge 21.1.265 简中单人客户端验证。将 0.49.0 [第二次兑换](ECHO_REPEAT_FIELD.md)后正常关闭的测试档 `1798707044746` 分别复制到两个新目录。先以 RC5 和当时的四章 FTB 打开 `1798710020635`，再以 **RC6 和最终版任务包** 打开 `1798711025840`。两次都从同一原档开始，查看背包后正常保存退出，进程退出码均为 0。未操作玩家实例，也未再次兑换。

| 核对项 | 升级结果 |
| --- | --- |
| 个人账本 | 载入和退出时均无余印，已兑换 2 轮。快捷栏第 5 格仍有 2 枚回响碎片，玫瑰金锭和紫水晶碎片均为 0，总经验 100。 |
| 角色与战报 | `level.dat` 与 `playerdata` 中相同角色的持久数据、22 个占用格和经验记录一致，与升级前相同。 |
| 原有进度 | 个人进度 JSON 与 FTB 队伍 SNBT 分别与原档逐字节相同。D9–DE 全保留，DD、DE 完成时间仍为 `1798595213261`、`1798707089244`。 |
| 新增晶盘 | 主章 347 项，中英各 795 个键。DF–E4 六项均已加载，个人与团队均无提前完成或领用记录。 |

原档 74 个文件逐一核对 SHA-256，复制前后及关服后均一致。`session.lock` 未复制，原锁文件另核哈希不变。FTB 重存主章时省略空奖励和数量为 1 的图标字段，补写默认设置和空列表。按默认值还原后与输入完全一致。

证据在 `build/season50/echo-repeat/<场次>/`。两组 `source.json` 完全相同。逐场复核报告中的 13 份文件哈希和 `screenshots/restart.png`。RC6 依赖与 0.49.0 隔离环境一致。与 RC5 相比，新包修改 `GardenTimer.class` 并新增 `GardenTimer$1.class`。本组只测旧档升级，未测试晶盘区块卸载。

| 文件 | SHA-256 |
| --- | --- |
| 原档交易报告 | `97b4703a8e39e5057b303bddcaa34d6f3c5551fbc9ced715a69e9877aecc71f2` |
| RC5 JAR | `727980b009c078e355fc28ea909a0bec0aacf9a0fcade9c6c64ebcfc702765dd` |
| RC5 `echo-repeat-result.json` | `ca4d767a6fc7a83f3388337771e39142f01e2eb9d862e91dff574c1feb9671cd` |
| RC6 JAR | `4075c381d203355182406098d2b3e1e7d7fa5bde8df5119a7e32fa09ed966b2e` |
| RC6 `echo-repeat-result.json` | `cd3477b0b7f20b360d929d12ffdebdf1fcd8be60229e81efa711d767a94917cb` |
| RC6 输入 `chapters/absmod_progression.snbt` | `66b352e9d4a9765c8f514a0731f016a8c721c56d44ccd1cf1d993e44b78e4bd1` |
| RC6 输入 `lang/zh_cn.snbt` | `4a43f0746b1806fd608c8b7037e2655b093720835ba24844d271a6807ba73cba` |
| RC6 输入 `lang/en_us.snbt` | `3750a41800d9b0f54de3028212f9291d632591577db478d4bdf18861d98d8ef9` |

三份输入均在 FTB 写回前从场次目录核对。最终版相对 RC5 更新中文 DF、E0、E1 和英文 DF、E1 的说明，主章未变。FTB 写回后的主章 SHA-256 为 `6d40478df6dc1b4b85b71acc22b0946a4f50af38d91aa3dfe1cd34464f30cc31`。

在仓库根目录只读复核已封存记录。

```powershell
$jar = 'build/season50/rc6/absmod-neoforge-0.50.0+1.21.1.jar'
py -3.14 -B -X utf8 tools/field/echo_repeat.py --jar $jar --verify 1798711025840
py -3.14 -B -X utf8 tools/field/echo_repeat.py --verify 1798710020635 1798711025840
```

另开新副本复测时，沿用原测试依赖并显式指定新版任务。

```powershell
$env:FIELD_MODS = (Resolve-Path -LiteralPath 'build/season49/prepared-profile/mods').Path
$jar = 'build/season50/rc6/absmod-neoforge-0.50.0+1.21.1.jar'
py -3.14 -B -X utf8 tools/field/echo_repeat.py --jar $jar --upgrade 1798707044746 --quests build/season50/prepared-profile-final/config/ftbquests/quests
```
