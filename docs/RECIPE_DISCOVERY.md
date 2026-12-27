# 原版配方书的材料发现

适用 1.21.1 NeoForge 0.29.0。手册、共鸣之心、樱花采木、制香和烧炼共 18 项增加隐藏进度。玩家拿到关键材料就能在对应工位查看配方。**只解锁查看方式，不发放成品、材料或经验。** 原来的任务、试炼与工坊操作不变。

## 先试这三条

- 取得书或生鳕鱼，打开工作台的配方书，查「喵刀与猫咪观察手册」。再补齐另一件，即可无序合成。主手用手册，副手留空可查正文。
- 拿到紫水晶碎片可以查「共鸣之心」。合成仍需四份碎片、金锭、粉红色染料。升级和研磨分别参见[武器研磨](TEMPERING.md)与[原有成长](IMPLEMENTATION_PROGRESSION.md)。
- 拿到蜜脾可以查香薰基。合成后把基底和一种对应的花放在自己背包里，就能看该口味配方。实际合成还需要玻璃瓶，樱花款还需樱花树叶。[花庭入道](CHERRY_GARDEN.md)列出六种效果。

材料没凑齐时，先关闭「仅显示可合成」筛选。熔炉和高炉各用自己的配方书。操作不会绕过实际材料需求。

## 新增的 18 项

每项只对应同名配方。表中 `absmod:<路径>` 对应新进度 `absmod:recipes/<路径>`，文件放在 `1.21.1NeoForge/src/main/resources/data/absmod/advancement/recipes/<路径>.json`。加号表示这些材料须同时在玩家物品栏中，列出的是发现条件，完整用量请查看原配方。

| 配方 ID | 用途 | 发现材料 | 选择理由 |
| --- | --- | --- | --- |
| `absmod:field_guide` | 喵刀与猫咪观察手册 | `minecraft:book` 或 `minecraft:cod` | 拿到书或生鳕鱼其中一种，便能查看另一件原料。 |
| `absmod:resonance_heart` | 共鸣之心 | `minecraft:amethyst_shard` | 紫水晶碎片是四格用料，先发现配方再收集金锭和粉红染料。 |
| `absmod:cherry_crystal` | 樱晶 | `absmod:fragrant_cherry_blossom` | 收集香樱花即可了解旧区域的合成路线，不要求先挖到成品。 |
| `absmod:cherry_axe` | 樱花斧 | `absmod:cherry_crystal` | 首次获得樱晶就能查看用三颗晶体和两根木棍制斧的方法。 |
| `absmod:incense_base` | 香薰基 | `minecraft:honeycomb` | 从蜜脾了解基底用法，随后再收集木炭和糖。 |
| `absmod:cherry_incense` | 樱花香薰 | `absmod:incense_base` + `absmod:fragrant_cherry_blossom` | 香樱花代表樱花配方，合成时另需樱花树叶和玻璃瓶。 |
| `absmod:rose_incense` | 玫瑰香薰 | `absmod:incense_base` + `minecraft:rose_bush` | 玫瑰丛对应力量。 |
| `absmod:sun_incense` | 蒲公英香薰 | `absmod:incense_base` + `minecraft:dandelion` | 蒲公英对应速度。 |
| `absmod:meadow_incense` | 滨菊香薰 | `absmod:incense_base` + `minecraft:oxeye_daisy` | 滨菊对应急迫。 |
| `absmod:twilight_incense` | 矢车菊香薰 | `absmod:incense_base` + `minecraft:cornflower` | 矢车菊对应夜视。 |
| `absmod:tide_incense` | 兰花香薰 | `absmod:incense_base` + `minecraft:blue_orchid` | 兰花对应水下呼吸。 |
| `absmod:incense_diffuser` | 樱花香薰机 | `absmod:cherry_crystal` | 樱晶是设备中心用料。发现配方不会完成点香或扩香进度。 |
| `absmod:cherry_ore_smelting` | 樱花矿烧炼 | `absmod:cherry_ore` | 熔炉，樱花矿炼樱晶。 |
| `absmod:cherry_ore_blasting` | 樱花矿高炉 | `absmod:cherry_ore` | 高炉，樱花矿炼樱晶。 |
| `absmod:raw_rose_gold_smelting` | 粗玫瑰金烧炼 | `absmod:raw_rose_gold` | 熔炉，粗矿炼锭。 |
| `absmod:raw_rose_gold_blasting` | 粗玫瑰金高炉 | `absmod:raw_rose_gold` | 高炉，粗矿炼锭。 |
| `absmod:rose_gold_ore_smelting` | 玫瑰金矿烧炼 | `absmod:rose_gold_ore` | 熔炉，精准采集取得的原矿块也能炼锭。 |
| `absmod:rose_gold_ore_blasting` | 玫瑰金矿高炉 | `absmod:rose_gold_ore` | 高炉，精准采集取得的原矿块也能炼锭。 |

## 原有门槛和特殊入口

下面四项保留原有做法。它们没有普通配方书解锁奖励。

| 配方 ID | 实际类型 | 玩家入口与原因 |
| --- | --- | --- |
| `absmod:meow_blade` | `absmod:meow_blade_crafting` | 普通喵刀沿用手册第 2 页，原钻石剑属性通过合成代码转移。 |
| `absmod:dark_meow_blade` | `absmod:dark_blade_crafting` | 暗黑喵刀沿用第 2 页，使用下界合金剑。和普通刀一样是动态特殊配方。 |
| `absmod:arsenal/blossom_gun` | `tacz:gun_smith_table_crafting` | 安装 TaCZ 后用枪械工作台，见手册第 89、90 页。 |
| `absmod:arsenal/petal_charge` | `tacz:gun_smith_table_crafting` | 安装 TaCZ 后用弹药装配台，见第 90、95 页。 |

`MeowBladeRecipe` 继承原版 `CustomRecipe`。后者的 `isSpecial()` 返回真，原版 `ServerRecipeBook.addRecipes` 会跳过这两项。配方本身和原剑组件转移保留。普通樱花弓的 `BlossomBowRecipe` 继承的是 `ShapelessRecipe`，已有 `absmod:recipes/blossom_ways` 授予。弓杖后续各阶、暗樱起点与分支仍由原有进度授予相应锻造配方。

农夫乐事的 8 项粉樱厨具、森罗厨房的 33 项玫瑰金改造和 TaCZ 的 2 项枪台配方都保留其 `neoforge:conditions`。新增进度只依赖原版或 Ab's Mod 的既有材料。锻造台配方已有授予关系，也不在本次工作台、熔炉和高炉的界面范围内。

## 旧档与重复授予

- 每个隐藏进度以 `minecraft:recipes/root` 为父级，没有 `display`。这是原版配方进度的分类方式，父级没有额外达成要求。原树中的 `absmod:progression/field_guide`、`resonance` 等仍通过实际获得成品触发。
- `found_material` 使用 `minecraft:inventory_changed`。单个条件检查变动的物品栈。手册在一个物品条件中列书和生鳕鱼，两者任选。瓶装香薰在同一个触发器中列两个独立物品条件，由原版 `InventoryChangeTrigger` 检查同时持有基底和相应花材。单独拿到基底不会解锁六种瓶装配方。
- `has_the_recipe` 使用 `minecraft:recipe_unlocked`，只认同一个完整配方 ID。两个条件放在同一组 `requirements` 中，满足其一即可。每项 `rewards.recipes` 只含这一个 ID。某炉型的已知事件不会解锁另一炉型，拿到共同原料时才会各自触发。
- 原版 `ServerRecipeBook.addRecipes` 先检查已知集合，加入后才发出解锁事件。已知配方不会再触发一次。原版 `PlayerAdvancements.award` 只在进度由未完成变为完成时发放奖励。这些进度没有互相引用，也没有执行命令或套用物品奖励。
- 旧存档只持有成品时，读取手册或使用共鸣工坊都不会代替原料条件。下次实际获得书或生鳕鱼、紫水晶碎片即可分别发现手册和共鸣之心。已知配方会沿用玩家原有 `recipeBook.recipes`。加载存档本身不会为列表中的每一项重放 `recipe_unlocked`。以后有符合条件的背包变动时，缺少的隐藏进度也能独立完成。
- 同一件材料可同时触发旧进度。例如紫水晶碎片还会触发已有的寻脉镜，香樱花会触发花卉料理。它们各自检查背包。获得樱晶配方不会自动获得樱晶或解锁樱花斧，实际持有樱晶才会触发后续发现。

## 建议实测

使用隔离世界和配套客户端、服务端。下列是验收步骤，尚未执行。自然发现组不要预先授予配方或进度。需要区分原版配方书、可见进度和 FTB 队伍数据。

1. 用没有相关物品的两个新角色分别拿书和生鳕鱼。只拿一种时检查工作台中手册配方可见且缺另一件。原来的手册可见进度仍未达成。两件合成后再核对该进度。另用紫水晶碎片检查共鸣之心，不应直接拿到心、战意或任一升阶进度。
2. 先拿香樱花，确认可查樱晶。未取得樱晶时查樱花斧和香薰机应未发现。再取得樱晶，查看两项出现，采木、点香或扩香进度仍要求原活动。
3. 先单持基底，再轮换六种花材。每次只发现对应瓶型。换新角色先拿花再拿基底，也应满足。把花留在箱内、身上只留基底作反例。
4. 分别取得樱花矿、粗玫瑰金和玫瑰金矿。打开熔炉和高炉两本配方书，按真实输入检查每一对。用实际燃料炼出成品，并确认未额外得到配方以外的物品。
5. 用独立控制角色只解锁某一个烧炼配方，例如 `/recipe give @s absmod:raw_rose_gold_smelting`。事前不要持有对应原料。只应完成同名隐藏进度，不能同时得到高炉配方。该组仅验证已知事件，不计入自然发现。
6. 准备旧版存档副本。一组用实际拿到的旧手册与共鸣之心作为已有成品，无原料且配方未记入该角色。另一组保留已知配方。升级后重开，逐个拾取相关原料，再退出重开。核对两组的配方列表、原物品、原有进度、隐藏进度及亮起次数。不要通过已经完成隐藏进度后单独撤销配方来模拟新档。
7. 分别在无可选依赖及已装依赖的隔离实例检查加载日志和配方书实际界面。确认原有奶昔、饰品、弓杖、特殊刀、锻造及可选厨具路径保留。原生配方已发现仍需在相应工位打开、切换过滤器查看。

## 完整盘点

源码审阅基准为 `build/season24/path24-a/absmod-neoforge-0.24.0+1.21.1.jar`。检查包内 `data/<命名空间>/recipe/` 与 `data/<命名空间>/advancement/` 的完整路径，保留子目录。另核对 1.21.1 的原版与 NeoForge 源码、现有特殊配方和共同资源合并方式。以下为数据文件的静态盘点，包含可选依赖文件。实际加载数量会受安装模组与数据包影响。

| 配方类型 | 包内数量 | 已有奖励覆盖 | 本次新增 |
| --- | ---: | ---: | ---: |
| `minecraft:crafting_shapeless` | 52 | 42 | 10 |
| `minecraft:crafting_shaped` | 19 | 17 | 2 |
| `minecraft:smelting` | 8 | 5 | 3 |
| `minecraft:blasting` | 8 | 5 | 3 |
| `minecraft:smithing_transform` | 48 | 48 | 0 |
| `absmod:rose_upgrade` | 42 | 42 | 0 |
| `absmod:blossom_bow_crafting` | 1 | 1 | 0 |
| `absmod:meow_blade_crafting`、`absmod:dark_blade_crafting` | 2 | 0 | 0 |
| `tacz:gun_smith_table_crafting` | 2 | 0 | 0 |
| 合计 | 182 | 160 | 18 |

原先 161 条奖励引用对应 160 个不同配方。`absmod:cherry_tart` 既可通过香樱花发现，也可通过露樱桃发现。两条旧入口都保留。发行包核对为 179 条引用、178 个不同配方。另四项走特殊入口。[发行包核对和实机结果](GUIDE_RECIPE_FIELD.md)。

### 已有的 160 个配方授予关系

按配方类型展开。表内是原包的完整 ID，不创建第二份授予进度。

<details>
<summary>minecraft:crafting_shaped · 17 项</summary>

| 配方 | 已有授予进度 | 依赖 |
| --- | --- | --- |
| `absmod:blossom_spring_stone` | `absmod:recipes/orchard_flowers` | — |
| `absmod:bond_bell` | `absmod:recipes/bond_bell` | — |
| `absmod:cat_nest` | `absmod:recipes/cat_nest` | — |
| `absmod:cherry_blossom_lantern` | `absmod:recipes/blossom_ways` | — |
| `absmod:cherry_cat_cushion` | `absmod:recipes/cherry_joinery` | — |
| `absmod:cherry_display_cabinet` | `absmod:recipes/cherry_joinery` | — |
| `absmod:cherry_floor_lamp` | `absmod:recipes/blossom_glazing` | — |
| `absmod:cherry_flower_stand` | `absmod:recipes/cherry_joinery` | — |
| `absmod:cherry_scratching_post` | `absmod:recipes/cherry_joinery` | — |
| `absmod:cherry_table_lamp` | `absmod:recipes/blossom_glazing` | — |
| `absmod:cherry_tea_table` | `absmod:recipes/cherry_joinery` | — |
| `absmod:duplicate_rose_gold_template` | `absmod:recipes/rose_gold_upgrades` | — |
| `absmod:gentle_brush` | `absmod:recipes/gentle_brush` | — |
| `absmod:heart_mirror` | `absmod:recipes/heart_mirror` | — |
| `absmod:milkshake_tray` | `absmod:recipes/milkshake_tray` | — |
| `absmod:pink_glowing_glass_pane` | `absmod:recipes/blossom_glazing` | — |
| `absmod:rose_gold_block` | `absmod:recipes/rose_gold_storage` | — |

</details>

<details>
<summary>minecraft:crafting_shapeless · 42 项</summary>

| 配方 | 已有授予进度 | 依赖 |
| --- | --- | --- |
| `absmod:aurora_geode` | `absmod:recipes/aurora_geode` | — |
| `absmod:blossom_clip` | `absmod:recipes/blossom_clip` | — |
| `absmod:blossom_dumplings` | `absmod:recipes/orchard_flowers` | — |
| `absmod:blossom_staff` | `absmod:recipes/blossom_ways` | — |
| `absmod:blossom_tea` | `absmod:recipes/orchard_flowers` | — |
| `absmod:cherry_tart` | `absmod:recipes/orchard_flowers`、`absmod:recipes/orchard_fruit` | — |
| `absmod:chorus_milkshake_from_ingredients` | `absmod:recipes/milkshakes` | — |
| `absmod:chorus_milkshake_from_milkshake` | `absmod:recipes/milkshakes` | — |
| `absmod:cloud_mantle` | `absmod:recipes/rose_workshop` | — |
| `absmod:dew_cherry_cordial` | `absmod:recipes/orchard_fruit` | — |
| `absmod:dusk_ears` | `absmod:recipes/rose_workshop` | — |
| `absmod:ember_honing_file` | `absmod:recipes/ember_honing_file` | — |
| `absmod:fishbone_sash` | `absmod:recipes/rose_workshop` | — |
| `absmod:gold_milkshake_from_ingredients` | `absmod:recipes/milkshakes` | — |
| `absmod:gold_milkshake_from_milkshake` | `absmod:recipes/milkshakes` | — |
| `absmod:harmony/chest_whisper` | `absmod:harmony/unlock_books` | — |
| `absmod:harmony/lantern_feather` | `absmod:harmony/unlock_books` | — |
| `absmod:milkshake` | `absmod:recipes/milkshakes` | — |
| `absmod:moon_clip` | `absmod:recipes/moon_clip` | — |
| `absmod:paw_signet` | `absmod:recipes/rose_workshop` | — |
| `absmod:pink_display_frame` | `absmod:recipes/blossom_framing` | — |
| `absmod:pink_glowing_glass` | `absmod:recipes/blossom_glass` | — |
| `absmod:pink_milkshake` | `absmod:recipes/milkshakes` | — |
| `absmod:quarry_mittens` | `absmod:recipes/rose_workshop` | — |
| `absmod:rose_gold_ingot` | `absmod:recipes/rose_gold_alloy` | — |
| `absmod:rose_gold_ingot_from_block` | `absmod:recipes/rose_gold_storage` | — |
| `absmod:rose_gold_upgrade_template` | `absmod:recipes/rose_gold_alloy` | — |
| `absmod:rose_wayfinder` | `absmod:recipes/rose_wayfinder` | — |
| `absmod:spirit_adornment/bell_clip` | `absmod:recipes/spirit_adornment/bell_clip` | — |
| `absmod:spirit_adornment/berry_clip` | `absmod:recipes/spirit_adornment/berry_clip` | — |
| `absmod:spirit_adornment/butterfly_clip` | `absmod:recipes/spirit_adornment/butterfly_clip` | — |
| `absmod:spirit_adornment/cloud_clip` | `absmod:recipes/spirit_adornment/cloud_clip` | — |
| `absmod:spirit_adornment/crystal_clip` | `absmod:recipes/spirit_adornment/crystal_clip` | — |
| `absmod:spirit_adornment/leaf_clip` | `absmod:recipes/spirit_adornment/leaf_clip` | — |
| `absmod:spirit_adornment/paw_clip` | `absmod:recipes/spirit_adornment/paw_clip` | — |
| `absmod:spirit_adornment/shell_clip` | `absmod:recipes/spirit_adornment/shell_clip` | — |
| `absmod:spirit_adornment/star_clip` | `absmod:recipes/spirit_adornment/star_clip` | — |
| `absmod:spirit_adornment/velvet_bow` | `absmod:recipes/spirit_adornment/velvet_bow` | — |
| `absmod:spring_slippers` | `absmod:recipes/rose_workshop` | — |
| `absmod:star_tide_shuttle` | `absmod:recipes/star_tide_shuttle` | — |
| `absmod:tide_pendant` | `absmod:recipes/rose_workshop` | — |
| `absmod:vein_lens` | `absmod:recipes/vein_lens` | — |

</details>

<details>
<summary>minecraft:smelting · 5 项</summary>

| 配方 | 已有授予进度 | 依赖 |
| --- | --- | --- |
| `absmod:dawn_opal_ore_smelting` | `absmod:recipes/refine_dawn_opal_ore` | — |
| `absmod:deepslate_dawn_opal_ore_smelting` | `absmod:recipes/refine_deepslate_dawn_opal_ore` | — |
| `absmod:ember_silver_ore_smelting` | `absmod:recipes/refine_ember_silver_ore` | — |
| `absmod:raw_ember_silver_smelting` | `absmod:recipes/refine_raw_ember_silver` | — |
| `absmod:star_tide_ore_smelting` | `absmod:recipes/refine_star_tide_ore` | — |

</details>

<details>
<summary>minecraft:blasting · 5 项</summary>

| 配方 | 已有授予进度 | 依赖 |
| --- | --- | --- |
| `absmod:dawn_opal_ore_blasting` | `absmod:recipes/refine_dawn_opal_ore` | — |
| `absmod:deepslate_dawn_opal_ore_blasting` | `absmod:recipes/refine_deepslate_dawn_opal_ore` | — |
| `absmod:ember_silver_ore_blasting` | `absmod:recipes/refine_ember_silver_ore` | — |
| `absmod:raw_ember_silver_blasting` | `absmod:recipes/refine_raw_ember_silver` | — |
| `absmod:star_tide_ore_blasting` | `absmod:recipes/refine_star_tide_ore` | — |

</details>

<details>
<summary>minecraft:smithing_transform · 48 项</summary>

| 配方 | 已有授予进度 | 依赖 |
| --- | --- | --- |
| `absmod:blossom_bow_stage_2` | `absmod:progression/blossom_bow` | — |
| `absmod:blossom_bow_stage_3` | `absmod:progression/blossom_bow_stage_2` | — |
| `absmod:blossom_bow_stage_4` | `absmod:progression/blossom_bow_stage_3` | — |
| `absmod:blossom_bow_stage_5` | `absmod:progression/blossom_bow_stage_4` | — |
| `absmod:blossom_bow_stage_6` | `absmod:progression/blossom_bow_stage_5` | — |
| `absmod:blossom_bow_stage_7` | `absmod:progression/blossom_bow_stage_6` | — |
| `absmod:blossom_bow_stage_8` | `absmod:progression/blossom_bow_stage_7` | — |
| `absmod:blossom_bow_stage_9` | `absmod:progression/blossom_bow_stage_8` | — |
| `absmod:blossom_staff_stage_2` | `absmod:progression/blossom_staff` | — |
| `absmod:blossom_staff_stage_3` | `absmod:progression/blossom_staff_stage_2` | — |
| `absmod:blossom_staff_stage_4` | `absmod:progression/blossom_staff_stage_3` | — |
| `absmod:blossom_staff_stage_5` | `absmod:progression/blossom_staff_stage_4` | — |
| `absmod:blossom_staff_stage_6` | `absmod:progression/blossom_staff_stage_5` | — |
| `absmod:blossom_staff_stage_7` | `absmod:progression/blossom_staff_stage_6` | — |
| `absmod:blossom_staff_stage_8` | `absmod:progression/blossom_staff_stage_7` | — |
| `absmod:blossom_staff_stage_9` | `absmod:progression/blossom_staff_stage_8` | — |
| `absmod:dark_blossom_bow` | `absmod:progression/blossom_bow` | — |
| `absmod:dark_blossom_bow_stage_2` | `absmod:progression/dark_blossom_bow` | — |
| `absmod:dark_blossom_bow_stage_3` | `absmod:progression/dark_blossom_bow_stage_2` | — |
| `absmod:dark_blossom_bow_stage_4` | `absmod:progression/dark_blossom_bow_stage_3` | — |
| `absmod:dark_blossom_bow_stage_5` | `absmod:progression/dark_blossom_bow_stage_4` | — |
| `absmod:dark_blossom_bow_stage_6` | `absmod:progression/dark_blossom_bow_stage_5` | — |
| `absmod:dark_blossom_bow_stage_7` | `absmod:progression/dark_blossom_bow_stage_6` | — |
| `absmod:dark_blossom_bow_stage_8` | `absmod:progression/dark_blossom_bow_stage_7` | — |
| `absmod:dark_blossom_staff` | `absmod:progression/blossom_staff` | — |
| `absmod:dark_blossom_staff_stage_2` | `absmod:progression/dark_blossom_staff` | — |
| `absmod:dark_blossom_staff_stage_3` | `absmod:progression/dark_blossom_staff_stage_2` | — |
| `absmod:dark_blossom_staff_stage_4` | `absmod:progression/dark_blossom_staff_stage_3` | — |
| `absmod:dark_blossom_staff_stage_5` | `absmod:progression/dark_blossom_staff_stage_4` | — |
| `absmod:dark_blossom_staff_stage_6` | `absmod:progression/dark_blossom_staff_stage_5` | — |
| `absmod:dark_blossom_staff_stage_7` | `absmod:progression/dark_blossom_staff_stage_6` | — |
| `absmod:dark_blossom_staff_stage_8` | `absmod:progression/dark_blossom_staff_stage_7` | — |
| `absmod:rose_axe` | `absmod:recipes/rose_workshop` | — |
| `absmod:rose_bamboo_basket` | `absmod:recipes/rose_kitchen` | `farmersdelight` |
| `absmod:rose_boots` | `absmod:recipes/rose_workshop` | — |
| `absmod:rose_cabinet` | `absmod:recipes/rose_kitchen` | `farmersdelight` |
| `absmod:rose_chestplate` | `absmod:recipes/rose_workshop` | — |
| `absmod:rose_cooking_pot` | `absmod:recipes/rose_kitchen` | `farmersdelight` |
| `absmod:rose_cutting_board` | `absmod:recipes/rose_kitchen` | `farmersdelight` |
| `absmod:rose_helmet` | `absmod:recipes/rose_workshop` | — |
| `absmod:rose_hoe` | `absmod:recipes/rose_workshop` | — |
| `absmod:rose_knife` | `absmod:recipes/rose_kitchen` | `farmersdelight` |
| `absmod:rose_leggings` | `absmod:recipes/rose_workshop` | — |
| `absmod:rose_pickaxe` | `absmod:recipes/rose_workshop` | — |
| `absmod:rose_shovel` | `absmod:recipes/rose_workshop` | — |
| `absmod:rose_skillet` | `absmod:recipes/rose_kitchen` | `farmersdelight` |
| `absmod:rose_stove` | `absmod:recipes/rose_kitchen` | `farmersdelight` |
| `absmod:rose_wooden_basket` | `absmod:recipes/rose_kitchen` | `farmersdelight` |

</details>

<details>
<summary>absmod:blossom_bow_crafting · 1 项</summary>

| 配方 | 已有授予进度 | 依赖 |
| --- | --- | --- |
| `absmod:blossom_bow` | `absmod:recipes/blossom_ways` | — |

</details>

<details>
<summary>absmod:rose_upgrade · 42 项</summary>

| 配方 | 已有授予进度 | 依赖 |
| --- | --- | --- |
| `absmod:cookery_finish/bamboo_tray` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/barley_tea` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/biluochun` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/butter_tea` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/chopping_board` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/clay_pot_milk_tea` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/diamond_kitchen_knife` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/empty_cup` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/enamel_basin` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/flower_tea` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/fruit_basket` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/gold_kitchen_knife` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/iron_kitchen_knife` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/kitchen_shovel` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/kitchenware_racks` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/millstone` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/mystery_tea` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/netherite_kitchen_knife` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/oil_pot` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/oolong` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/pot` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/recipe_item` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/sakura_fubuki` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/shawarma_spit` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/sickle` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/steamer` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/stockpot` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/stockpot_lid` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/stove` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/teapot` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/tieguanyin` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/transmutation_lunch_bag` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:cookery_finish/trash_can` | `absmod:recipes/cookery_finishes` | `kaleidoscope_cookery` |
| `absmod:rose_gold_axe` | `absmod:recipes/rose_gold_upgrades` | — |
| `absmod:rose_gold_boots` | `absmod:recipes/rose_gold_upgrades` | — |
| `absmod:rose_gold_chestplate` | `absmod:recipes/rose_gold_upgrades` | — |
| `absmod:rose_gold_helmet` | `absmod:recipes/rose_gold_upgrades` | — |
| `absmod:rose_gold_hoe` | `absmod:recipes/rose_gold_upgrades` | — |
| `absmod:rose_gold_leggings` | `absmod:recipes/rose_gold_upgrades` | — |
| `absmod:rose_gold_pickaxe` | `absmod:recipes/rose_gold_upgrades` | — |
| `absmod:rose_gold_shovel` | `absmod:recipes/rose_gold_upgrades` | — |
| `absmod:rose_gold_sword` | `absmod:recipes/rose_gold_upgrades` | — |

</details>
